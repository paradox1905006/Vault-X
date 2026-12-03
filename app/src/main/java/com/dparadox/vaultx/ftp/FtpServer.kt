package com.dparadox.vaultx.ftp

import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.Channels
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Small FTP server (RFC 959 + the usual extensions: PASV/EPSV, MLSD, SIZE, MDTM, REST, UTF8) so that other apps
 * with an FTP client can browse and copy the files of this phone. One user, one password, everything below [root].
 * Plain FTP is not encrypted: use it on a network you trust.
 */
class FtpServer(
    private val root: File,
    private val port: Int,
    private val user: String,
    private val pass: String,
    private val showHidden: Boolean,
    private val readOnly: Boolean,
    /** Called for DELE; return true when the file was handled (moved to the recycle bin). null = delete for good. */
    private val onDelete: ((File) -> Boolean)? = null
) {
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    @Volatile private var running = false
    private val sessions = AtomicInteger(0)
    private val openSockets: MutableSet<Socket> = Collections.synchronizedSet(HashSet())
    private val rootCanon: String = root.canonicalPath

    /** Throws (for example BindException) when the port cannot be opened. */
    fun start() {
        require(pass.isNotEmpty()) { "A password is required" }
        val s = ServerSocket()
        s.reuseAddress = true
        s.bind(InetSocketAddress(port))
        server = s
        running = true
        pool.execute {
            while (running) {
                val c = try { s.accept() } catch (e: IOException) { break }
                if (sessions.get() >= 10) {
                    runCatching { c.getOutputStream().write("421 Too many connections\r\n".toByteArray()); c.close() }
                    continue
                }
                sessions.incrementAndGet()
                pool.execute { try { Session(c).run() } finally { sessions.decrementAndGet() } }
            }
        }
    }

    fun stop() {
        running = false
        runCatching { server?.close() }
        synchronized(openSockets) { openSockets.toList() }.forEach { runCatching { it.close() } }
        pool.shutdownNow()
    }

    private fun isInside(f: File): Boolean = runCatching {
        val c = f.canonicalPath
        c == rootCanon || c.startsWith("$rootCanon/")
    }.getOrDefault(false)

    private inner class Session(private val ctl: Socket) {
        private val input = java.io.BufferedReader(InputStreamReader(ctl.getInputStream(), Charsets.UTF_8))
        private val output = ctl.getOutputStream()
        private var cwd = "/"
        private var userOk = false
        private var authed = false
        private var failures = 0
        private var pasv: ServerSocket? = null
        private var active: InetSocketAddress? = null
        private var rest = 0L
        private var renameFrom: File? = null

        private fun reply(line: String) { output.write((line + "\r\n").toByteArray(Charsets.UTF_8)); output.flush() }
        private fun reply(code: Int, text: String) = reply("$code $text")

        fun run() {
            openSockets.add(ctl)
            try {
                ctl.soTimeout = 300_000
                reply(220, "Vault X FTP server ready")
                while (true) {
                    val line = input.readLine() ?: break
                    if (line.isBlank()) continue
                    val sp = line.indexOf(' ')
                    val cmd = (if (sp < 0) line else line.substring(0, sp)).uppercase(Locale.ROOT)
                    val arg = if (sp < 0) "" else line.substring(sp + 1).trim()
                    if (!handle(cmd, arg)) break
                }
            } catch (e: IOException) {
                // client went away
            } finally {
                closePasv()
                openSockets.remove(ctl)
                runCatching { ctl.close() }
            }
        }

        // ---- paths ----
        private fun segs(arg: String): List<String> {
            val out = ArrayList<String>()
            if (!arg.startsWith("/")) out.addAll(cwd.split('/').filter { it.isNotEmpty() })
            for (p in arg.split('/')) {
                when (p) {
                    "", "." -> {}
                    ".." -> if (out.isNotEmpty()) out.removeAt(out.size - 1)
                    else -> out.add(p)
                }
            }
            return out
        }

        private fun vpath(s: List<String>) = "/" + s.joinToString("/")

        private fun resolve(arg: String): File? {
            val s = segs(arg)
            val f = if (s.isEmpty()) root else File(root, s.joinToString("/"))
            return if (isInside(f)) f else null
        }

        private fun denyWrite(): Boolean {
            if (readOnly) { reply(550, "This server is read-only"); return true }
            return false
        }

        // ---- data connection ----
        private fun closePasv() { runCatching { pasv?.close() }; pasv = null }

        private fun openData(): Socket? {
            return try {
                val p = pasv
                val a = active
                when {
                    p != null -> {
                        p.soTimeout = 30_000
                        val s = p.accept()
                        closePasv()
                        if (s.inetAddress != ctl.inetAddress) { s.close(); null } else s
                    }
                    a != null -> {
                        active = null
                        val s = Socket()
                        s.connect(a, 15_000)
                        s
                    }
                    else -> null
                }
            } catch (e: IOException) {
                closePasv()
                null
            }
        }

        private fun withData(block: (Socket) -> Unit) {
            val d = openData()
            if (d == null) { reply(425, "Cannot open the data connection"); return }
            reply(150, "Opening data connection")
            try {
                d.soTimeout = 60_000
                block(d)
                d.close()
                reply(226, "Transfer complete")
            } catch (e: IOException) {
                runCatching { d.close() }
                reply(426, "Transfer aborted")
            }
        }

        // ---- listing ----
        private fun listLine(cmd: String, f: File, recent: SimpleDateFormat, old: SimpleDateFormat, utc: SimpleDateFormat): String {
            val dir = f.isDirectory
            return when (cmd) {
                "NLST" -> f.name
                "MLSD" -> "type=${if (dir) "dir" else "file"};size=${if (dir) 0 else f.length()};modify=${utc.format(Date(f.lastModified()))}; ${f.name}"
                else -> {
                    val mod = f.lastModified()
                    val date = if (System.currentTimeMillis() - mod < 180L * 86_400_000L) recent.format(Date(mod)) else old.format(Date(mod))
                    val perm = if (dir) "drwxr-xr-x" else "-rw-r--r--"
                    "$perm 1 vaultx vaultx ${if (dir) 4096 else f.length()} $date ${f.name}"
                }
            }
        }

        private fun handle(cmd: String, arg: String): Boolean {
            when (cmd) {
                "USER" -> { userOk = arg == user; authed = false; reply(331, "Password required"); return true }
                "PASS" -> {
                    if (userOk && MessageDigest.isEqual(arg.toByteArray(), pass.toByteArray())) {
                        authed = true; reply(230, "Logged in")
                    } else {
                        authed = false; failures++
                        Thread.sleep(1000)
                        reply(530, "Login incorrect")
                        if (failures >= 3) return false
                    }
                    return true
                }
                "QUIT" -> { reply(221, "Goodbye"); return false }
                "SYST" -> { reply(215, "UNIX Type: L8"); return true }
                "NOOP" -> { reply(200, "OK"); return true }
                "OPTS" -> { reply(200, "OK"); return true }
                "FEAT" -> {
                    reply("211-Features:\r\n UTF8\r\n MLSD\r\n SIZE\r\n MDTM\r\n REST STREAM\r\n EPSV\r\n211 End")
                    return true
                }
            }
            if (!authed) { reply(530, "Please log in with USER and PASS"); return true }

            when (cmd) {
                "PWD", "XPWD" -> reply(257, "\"${cwd.replace("\"", "\"\"")}\" is the current directory")
                "CWD", "XCWD" -> {
                    val f = resolve(arg)
                    if (f != null && f.isDirectory) { cwd = vpath(segs(arg)); reply(250, "Directory changed") } else reply(550, "No such directory")
                }
                "CDUP", "XCUP" -> { cwd = vpath(segs("..")); reply(250, "Directory changed") }
                "TYPE", "MODE", "STRU" -> reply(200, "OK")
                "ALLO" -> reply(202, "Not needed")
                "ABOR" -> reply(226, "Nothing to abort")
                "PASV" -> {
                    closePasv(); active = null
                    val addr = ctl.localAddress.address
                    if (addr.size != 4) { reply(502, "Use EPSV") } else {
                        val s = ServerSocket(0)
                        pasv = s
                        val p = s.localPort
                        reply(227, "Entering Passive Mode (${addr[0].toInt() and 255},${addr[1].toInt() and 255},${addr[2].toInt() and 255},${addr[3].toInt() and 255},${p shr 8},${p and 255})")
                    }
                }
                "EPSV" -> {
                    closePasv(); active = null
                    val s = ServerSocket(0)
                    pasv = s
                    reply(229, "Entering Extended Passive Mode (|||${s.localPort}|)")
                }
                "PORT" -> {
                    val p = arg.split(',').mapNotNull { it.trim().toIntOrNull() }
                    val ip = if (p.size == 6) "${p[0]}.${p[1]}.${p[2]}.${p[3]}" else ""
                    if (p.size != 6 || p.any { it !in 0..255 } || ip != ctl.inetAddress.hostAddress) {
                        reply(504, "Only the connecting address is allowed")
                    } else {
                        closePasv()
                        active = InetSocketAddress(ctl.inetAddress, p[4] * 256 + p[5])
                        reply(200, "PORT accepted")
                    }
                }
                "LIST", "NLST", "MLSD" -> {
                    val a = if (arg.startsWith("-")) arg.substringAfter(' ', "") else arg
                    val target = resolve(a)
                    if (target == null || !target.exists()) { reply(550, "No such file or directory"); return true }
                    val entries: List<File> = if (target.isDirectory) {
                        (target.listFiles()?.filter { showHidden || !it.name.startsWith(".") } ?: emptyList())
                            .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
                    } else listOf(target)
                    withData { d ->
                        val recent = SimpleDateFormat("MMM dd HH:mm", Locale.US)
                        val old = SimpleDateFormat("MMM dd  yyyy", Locale.US)
                        val utc = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                        val w = BufferedWriter(OutputStreamWriter(d.getOutputStream(), Charsets.UTF_8))
                        for (e in entries) { w.write(listLine(cmd, e, recent, old, utc)); w.write("\r\n") }
                        w.flush()
                    }
                }
                "REST" -> {
                    val n = arg.toLongOrNull()
                    if (n == null || n < 0) reply(501, "Bad offset") else { rest = n; reply(350, "Restarting at $n") }
                }
                "RETR" -> {
                    val f = resolve(arg)
                    if (f == null || !f.isFile) { reply(550, "File not found"); return true }
                    val skip = rest; rest = 0
                    withData { d ->
                        FileInputStream(f).use { i ->
                            if (skip > 0) i.channel.position(skip)
                            i.copyTo(d.getOutputStream(), 64 * 1024)
                        }
                        d.getOutputStream().flush()
                    }
                }
                "STOR", "APPE" -> {
                    if (denyWrite()) return true
                    val f = resolve(arg)
                    if (f == null || f.isDirectory || f.parentFile?.isDirectory != true) { reply(553, "Cannot store this file"); return true }
                    val skip = rest; rest = 0
                    withData { d ->
                        if (cmd == "STOR" && skip > 0) {
                            RandomAccessFile(f, "rw").use { raf ->
                                raf.seek(skip)
                                d.getInputStream().copyTo(Channels.newOutputStream(raf.channel), 64 * 1024)
                            }
                        } else {
                            FileOutputStream(f, cmd == "APPE").use { o -> d.getInputStream().copyTo(o, 64 * 1024) }
                        }
                    }
                }
                "DELE" -> {
                    if (denyWrite()) return true
                    val f = resolve(arg)
                    if (f != null && f.isFile && (onDelete?.invoke(f) ?: f.delete())) reply(250, "Deleted") else reply(550, "Cannot delete")
                }
                "MKD", "XMKD" -> {
                    if (denyWrite()) return true
                    val f = resolve(arg)
                    if (f != null && !f.exists() && f.mkdirs()) reply(257, "\"${vpath(segs(arg))}\" created") else reply(550, "Cannot create the folder")
                }
                "RMD", "XRMD" -> {
                    if (denyWrite()) return true
                    val f = resolve(arg)
                    if (f != null && f != root && f.isDirectory && f.delete()) reply(250, "Folder removed") else reply(550, "Cannot remove (is it empty?)")
                }
                "RNFR" -> {
                    if (denyWrite()) return true
                    val f = resolve(arg)
                    if (f != null && f != root && f.exists()) { renameFrom = f; reply(350, "Ready for RNTO") } else reply(550, "Not found")
                }
                "RNTO" -> {
                    if (denyWrite()) return true
                    val from = renameFrom; renameFrom = null
                    val to = resolve(arg)
                    if (from != null && to != null && !to.exists() && from.renameTo(to)) reply(250, "Renamed") else reply(550, "Cannot rename")
                }
                "SIZE" -> {
                    val f = resolve(arg)
                    if (f != null && f.isFile) reply(213, f.length().toString()) else reply(550, "File not found")
                }
                "MDTM" -> {
                    val f = resolve(arg)
                    if (f != null && f.exists()) {
                        val utc = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                        reply(213, utc.format(Date(f.lastModified())))
                    } else reply(550, "File not found")
                }
                else -> reply(502, "Command not implemented")
            }
            return true
        }
    }
}
