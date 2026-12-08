package com.dparadox.vaultx.ui.screens

import android.app.Application
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.dparadox.vaultx.VaultXApp
import com.dparadox.vaultx.data.db.Favorite
import com.dparadox.vaultx.data.db.Recent
import com.dparadox.vaultx.data.files.FileOps
import com.dparadox.vaultx.data.files.SortMode
import com.dparadox.vaultx.work.Uploads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class FilesViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val sl = (app as VaultXApp).sl

    var current by mutableStateOf<File?>(saved.get<String>("cur")?.let { File(it) }?.takeIf { it.exists() })   // null = dashboard
    var items by mutableStateOf<List<File>>(emptyList())
    var selected by mutableStateOf<Set<String>>(emptySet())
    var sort by mutableStateOf(SortMode.DATE)
    var showHidden by mutableStateOf(false)
    var grid by mutableStateOf(false)
    var clip by mutableStateOf<List<File>>(emptyList())
    var cut by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    var volumes by mutableStateOf<List<FileOps.Volume>>(emptyList())

    val recents = sl.db.favDao().recents().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val favorites = sl.db.favDao().favorites().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init { refreshVolumes(); reload() }

    fun refreshVolumes() {
        viewModelScope.launch { volumes = withContext(Dispatchers.IO) { runCatching { FileOps.volumes(getApplication()) }.getOrDefault(emptyList()) } }
    }

    fun go(dir: File?) { current = dir; saved["cur"] = dir?.path; selected = emptySet(); query = ""; reload() }

    fun reload() {
        val d = current ?: return
        viewModelScope.launch { items = withContext(Dispatchers.IO) { FileOps.list(d, showHidden, sort) } }
    }

    /** @return true if the back press was consumed. */
    fun up(): Boolean {
        val c = current ?: return false
        val p = c.parentFile
        if (volumes.any { it.root == c } || p == null) go(null) else go(p)
        return true
    }

    fun toggle(f: File) {
        selected = if (f.path in selected) selected - f.path else selected + f.path
        com.dparadox.vaultx.ui.Feedback.select(getApplication())
    }
    fun selectAll() { selected = items.map { it.path }.toSet(); com.dparadox.vaultx.ui.Feedback.select(getApplication()) }
    fun selectedFiles(): List<File> { val m = items.associateBy { it.path }; return selected.map { m[it] ?: File(it) } }

    fun search(q: String) {
        query = q
        val d = current ?: return
        if (q.isBlank()) { reload(); return }
        viewModelScope.launch { items = withContext(Dispatchers.IO) { FileOps.search(d, q) } }
    }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            busy = true
            try { withContext(Dispatchers.IO) { block() } } catch (e: Exception) { message = e.message ?: "Failed" }
            finally { busy = false; selected = emptySet(); reload(); refreshVolumes() }
        }
    }

    /** [permanent] = skip the recycle bin. */
    fun delete(permanent: Boolean = false) {
        val fs = selectedFiles()
        run {
            fs.forEach { if (permanent) sl.trash.deleteNow(it) else sl.trash.trash(it) }
            com.dparadox.vaultx.ui.Feedback.delete(getApplication())
        }
    }

    fun copyOrCut(isCut: Boolean) { clip = selectedFiles(); cut = isCut; selected = emptySet(); message = "${clip.size} item(s) ${if (isCut) "cut" else "copied"}" }

    /**
     * Pastes the clipboard into [targets] (default: the open folder). With several folders selected, the items go into
     * every one of them; for Cut, the originals are moved into the last folder and copied into the others.
     * The clipboard is emptied after a successful paste, so the Paste button disappears.
     */
    fun paste(targets: List<File> = listOfNotNull(current)) {
        if (targets.isEmpty()) return
        val files = clip; val isCut = cut
        run {
            files.forEach { src ->
                val s = src.canonicalPath
                targets.forEach { dir ->
                    val d = dir.canonicalPath
                    // compare whole path segments: "/a/foobar" is NOT inside "/a/foo"
                    require(!(src.isDirectory && (d == s || d.startsWith(s + File.separator)))) { "Cannot paste a folder into itself" }
                }
                targets.forEachIndexed { i, dir ->
                    val last = i == targets.lastIndex
                    if (isCut && src.parentFile?.canonicalPath == dir.canonicalPath) return@forEachIndexed   // already there
                    val t = FileOps.unique(dir, src.name)
                    if (isCut && last) FileOps.moveTo(src, t) else FileOps.copyTo(src, t)
                }
            }
            clip = emptyList()
            message = "Pasted ${files.size} item(s) into ${targets.size} folder(s)"
        }
    }

    fun rename(f: File, name: String) = run {
        val t = File(f.parentFile, name)
        require(!t.exists()) { "Name already exists" }
        if (com.dparadox.vaultx.data.files.PrivilegedAccess.shouldUse(f)) com.dparadox.vaultx.data.files.PrivilegedAccess.move(f, t)
        else require(f.renameTo(t)) { "Rename failed" }
    }

    fun newFolder(name: String) {
        val d = current ?: return
        run {
            if (com.dparadox.vaultx.data.files.PrivilegedAccess.shouldUse(d)) com.dparadox.vaultx.data.files.PrivilegedAccess.mkdir(File(d, name))
            else require(File(d, name).mkdirs()) { "Could not create folder" }
        }
    }
    fun newFile(name: String) { val d = current ?: return; run { require(File(d, name).createNewFile()) { "Could not create file" } } }

    fun compress(format: String, name: String) {
        val d = current ?: return
        val files = selectedFiles()
        run { FileOps.compress(files, FileOps.unique(d, "$name.$format"), format) }
    }

    fun extract(f: File) {
        val d = f.parentFile ?: return
        val base = f.name.removeSuffix(".tar.gz").removeSuffix(".tgz").substringBeforeLast('.')
        run { FileOps.extract(f, FileOps.unique(d, base)) }
    }

    fun extractTo(f: File, dest: File) {
        val base = f.name.removeSuffix(".tar.gz").removeSuffix(".tgz").substringBeforeLast('.')
        run { FileOps.extract(f, FileOps.unique(dest, base)) }
        message = "Extracting to ${dest.path}"
    }

    fun toggleFavorite(f: File) = viewModelScope.launch(Dispatchers.IO) {
        val dao = sl.db.favDao()
        if (dao.isFav(f.path) > 0) dao.removeFav(f.path) else dao.addFav(Favorite(f.path, System.currentTimeMillis()))
        selected = emptySet()
    }

    fun markOpened(f: File) = viewModelScope.launch(Dispatchers.IO) { sl.db.favDao().addRecent(Recent(f.path, System.currentTimeMillis())) }

    /** @param chats channel keys to send to; null = every channel that is ticked in the Cloud tab. */
    fun upload(files: List<File>, chats: List<String>? = null) {
        viewModelScope.launch {
            // Files inside Android/data are copied to the cache first, because Telegram upload reads them with normal file access.
            val ready = withContext(Dispatchers.IO) {
                files.map { f ->
                    if (!com.dparadox.vaultx.data.files.PrivilegedAccess.shouldUse(f)) f
                    else {
                        val t = File(getApplication<Application>().cacheDir, "priv_upload/" + f.name).also { it.parentFile?.mkdirs() }
                        runCatching { com.dparadox.vaultx.data.files.PrivilegedAccess.copy(f, t) }.getOrNull()
                        if (t.exists()) t else f
                    }
                }
            }
            Uploads.enqueue(getApplication(), sl, ready, chats)
            message = "Queued ${files.size} item(s) for Telegram"; selected = emptySet()
        }
    }

    /** Copies a file out of Android/data (Root/Shizuku) into the cache and returns the copy. */
    suspend fun pullToCache(f: File): File = withContext(Dispatchers.IO) {
        val t = File(getApplication<Application>().cacheDir, "priv_open/" + f.name).also { it.parentFile?.mkdirs() }
        com.dparadox.vaultx.data.files.PrivilegedAccess.pull(f, t)
        t
    }

    fun storageRoot(): File = Environment.getExternalStorageDirectory()
}
