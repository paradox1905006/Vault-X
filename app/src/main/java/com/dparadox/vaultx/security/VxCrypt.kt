package com.dparadox.vaultx.security

import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted upload format ("VXENC1"). Works on streams of any size without loading the file into memory.
 *
 *   header : "VXENC1" (6 bytes) + key id (8 bytes) + random nonce prefix (8 bytes)
 *   body   : chunks of 1 MiB, each sealed with AES-256-GCM (16-byte tag added)
 *            nonce = nonce prefix + 4-byte chunk counter; the associated data is 1 for the last chunk, else 0,
 *            so a file that was cut short or had chunks reordered fails to decrypt.
 */
object VxCrypt {
    const val EXT = ".vxenc"
    private val MAGIC = "VXENC1".toByteArray(Charsets.US_ASCII)
    private const val CHUNK = 1 shl 20
    private const val TAG = 16
    private const val KID_LEN = 8
    private const val PREFIX_LEN = 8
    private const val HEADER = 6 + KID_LEN + PREFIX_LEN
    private const val T = "AES/GCM/NoPadding"
    private val rng = SecureRandom()

    /** The file needs a key that is not in this phone's keyring. */
    class MissingKeyException(val kid: String) :
        IOException("Keystore for this file is not imported (key id $kid). Settings → Encrypted upload → Import keystore.")

    fun isEncryptedName(name: String) = name.endsWith(EXT)
    fun plainName(name: String) = name.removeSuffix(EXT)

    fun newKey(): ByteArray = ByteArray(32).also { rng.nextBytes(it) }

    /** Short public id of a key (safe to show and to store in the file header). */
    fun kidOf(key: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(key).copyOf(KID_LEN).joinToString("") { "%02x".format(it) }

    /** Size of the original file, worked out from the size of its encrypted copy. */
    fun plainSize(encSize: Long): Long {
        val body = encSize - HEADER
        if (body < TAG) return encSize
        val unit = (CHUNK + TAG).toLong()
        val full = body / unit
        val rem = body % unit
        return full * CHUNK + (if (rem >= TAG) rem - TAG else 0L)
    }

    private fun nonce(prefix: ByteArray, counter: Long): ByteArray {
        require(counter in 0..0xFFFF_FFFFL) { "File too large" }
        val n = ByteArray(12)
        System.arraycopy(prefix, 0, n, 0, PREFIX_LEN)
        for (i in 0 until 4) n[8 + i] = (counter shr (24 - 8 * i)).toByte()
        return n
    }

    private fun readBlock(ins: InputStream, n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = ins.read(buf, off, n - off)
            if (r < 0) break
            off += r
        }
        return if (off == n) buf else buf.copyOf(off)
    }

    private fun cipher(mode: Int, key: SecretKeySpec, prefix: ByteArray, counter: Long, last: Boolean): Cipher {
        val c = Cipher.getInstance(T)
        c.init(mode, key, GCMParameterSpec(128, nonce(prefix, counter)))
        c.updateAAD(byteArrayOf(if (last) 1 else 0))
        return c
    }

    // ---- random access (used for streaming an encrypted video without downloading all of it) ----
    const val HEADER_LEN = 6 + KID_LEN + PREFIX_LEN
    const val CHUNK_PLAIN = CHUNK
    const val CHUNK_SEALED = CHUNK + TAG

    /** Reads key id and nonce prefix from the first [HEADER_LEN] bytes of an encrypted file. */
    fun parseHeader(head: ByteArray): Pair<String, ByteArray> {
        if (head.size < HEADER || !head.copyOf(6).contentEquals(MAGIC)) throw IOException("Not a Vault X encrypted file")
        val kid = head.copyOfRange(6, 6 + KID_LEN).joinToString("") { "%02x".format(it) }
        return kid to head.copyOfRange(6 + KID_LEN, HEADER)
    }

    /** Opens one sealed chunk. [last] must be true for the final chunk of the file. */
    fun decryptChunk(key: ByteArray, prefix: ByteArray, index: Long, last: Boolean, sealed: ByteArray): ByteArray = try {
        cipher(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), prefix, index, last).doFinal(sealed)
    } catch (e: AEADBadTagException) {
        throw IOException("Encrypted file is damaged or cut short")
    }

    fun encryptStream(input: InputStream, out: OutputStream, key: ByteArray) {
        val sk = SecretKeySpec(key, "AES")
        val prefix = ByteArray(PREFIX_LEN).also { rng.nextBytes(it) }
        out.write(MAGIC)
        out.write(kidOf(key).chunked(2).map { it.toInt(16).toByte() }.toByteArray())
        out.write(prefix)
        var cur = readBlock(input, CHUNK)
        var counter = 0L
        while (true) {
            val next = readBlock(input, CHUNK)   // empty = the current block is the last one
            val last = next.isEmpty()
            out.write(cipher(Cipher.ENCRYPT_MODE, sk, prefix, counter, last).doFinal(cur))
            if (last) break
            cur = next; counter++
        }
        out.flush()
    }

    fun encryptFile(src: File, dst: File, key: ByteArray) {
        dst.parentFile?.mkdirs()
        src.inputStream().buffered(256 * 1024).use { i -> dst.outputStream().buffered(256 * 1024).use { o -> encryptStream(i, o, key) } }
    }

    /** @param keyFor returns the key for a key id, or null when it is not known. */
    fun decryptStream(input: InputStream, out: OutputStream, keyFor: (String) -> ByteArray?) {
        val head = readBlock(input, HEADER)
        if (head.size < HEADER || !head.copyOf(6).contentEquals(MAGIC)) throw IOException("Not a Vault X encrypted file")
        val kid = head.copyOfRange(6, 6 + KID_LEN).joinToString("") { "%02x".format(it) }
        val key = keyFor(kid) ?: throw MissingKeyException(kid)
        val sk = SecretKeySpec(key, "AES")
        val prefix = head.copyOfRange(6 + KID_LEN, HEADER)
        var cur = readBlock(input, CHUNK + TAG)
        if (cur.size < TAG) throw IOException("Encrypted file is damaged")
        var counter = 0L
        while (true) {
            val next = readBlock(input, CHUNK + TAG)
            val last = next.isEmpty()
            val plain = try {
                cipher(Cipher.DECRYPT_MODE, sk, prefix, counter, last).doFinal(cur)
            } catch (e: AEADBadTagException) {
                throw IOException("Encrypted file is damaged or cut short")
            }
            out.write(plain)
            if (last) break
            cur = next; counter++
        }
        out.flush()
    }

    fun decryptFile(src: File, dst: File, keyFor: (String) -> ByteArray?) {
        dst.parentFile?.mkdirs()
        src.inputStream().buffered(256 * 1024).use { i -> dst.outputStream().buffered(256 * 1024).use { o -> decryptStream(i, o, keyFor) } }
    }
}

/**
 * The key file the user keeps ("keystore", .vxkey): the 256-bit data key, locked with a password
 * (PBKDF2-HMAC-SHA256, 200 000 rounds, then AES-256-GCM). Without the password the file is useless.
 */
object KeystoreFile {
    const val EXT = ".vxkey"
    private const val ITER = 200_000
    private val rng = SecureRandom()

    class Opened(val key: ByteArray, val kid: String)

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    private fun derive(password: CharArray, salt: ByteArray, iter: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iter, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    /** Locks [key] with [password]; returns the text of the keystore file. */
    fun wrap(key: ByteArray, password: CharArray): String {
        val kid = VxCrypt.kidOf(key)
        val salt = ByteArray(16).also { rng.nextBytes(it) }
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, derive(password, salt, ITER), GCMParameterSpec(128, iv))
        c.updateAAD(kid.toByteArray(Charsets.US_ASCII))
        return JSONObject()
            .put("app", "VaultX").put("type", "keystore").put("v", 1)
            .put("kid", kid).put("iter", ITER)
            .put("salt", b64(salt)).put("iv", b64(iv)).put("key", b64(c.doFinal(key)))
            .toString(2)
    }

    /** @throws IllegalArgumentException for a wrong password or a file that is not a Vault X keystore. */
    fun open(text: String, password: CharArray): Opened {
        val j = runCatching { JSONObject(text) }.getOrNull()
        if (j == null || j.optString("app") != "VaultX" || j.optString("type") != "keystore") {
            throw IllegalArgumentException("This is not a Vault X keystore file")
        }
        val kid = j.optString("kid")
        val key = try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, derive(password, unb64(j.getString("salt")), j.optInt("iter", ITER)), GCMParameterSpec(128, unb64(j.getString("iv"))))
            c.updateAAD(kid.toByteArray(Charsets.US_ASCII))
            c.doFinal(unb64(j.getString("key")))
        } catch (e: AEADBadTagException) {
            throw IllegalArgumentException("Wrong password")
        } catch (e: Exception) {
            throw IllegalArgumentException("Keystore file is damaged")
        }
        if (key.size != 32 || VxCrypt.kidOf(key) != kid) throw IllegalArgumentException("Keystore file is damaged")
        return Opened(key, kid)
    }
}

/** The keys this phone knows: the one used for new uploads, and older / imported ones for decrypting. */
class EncKeyring(val active: String?, val entries: List<Entry>) {
    /** [wrapped] is the password-locked keystore text, kept so the user can export the file again. */
    class Entry(val kid: String, val key: ByteArray, val wrapped: String)

    fun activeKey(): ByteArray? = entries.firstOrNull { it.kid == active }?.key
    fun activeEntry(): Entry? = entries.firstOrNull { it.kid == active }
    fun keyFor(kid: String): ByteArray? = entries.firstOrNull { it.kid == kid }?.key

    fun with(e: Entry, makeActive: Boolean): EncKeyring =
        EncKeyring(if (makeActive || active == null) e.kid else active, entries.filter { it.kid != e.kid } + e)

    fun toJson(): String {
        val arr = org.json.JSONArray()
        entries.forEach { arr.put(JSONObject().put("kid", it.kid).put("key", Base64.encodeToString(it.key, Base64.NO_WRAP)).put("wrapped", it.wrapped)) }
        return JSONObject().put("active", active ?: "").put("keys", arr).toString()
    }

    companion object {
        val EMPTY = EncKeyring(null, emptyList())

        fun fromJson(s: String?): EncKeyring = runCatching {
            if (s.isNullOrBlank()) return EMPTY
            val j = JSONObject(s)
            val arr = j.getJSONArray("keys")
            val list = (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Entry(o.getString("kid"), Base64.decode(o.getString("key"), Base64.NO_WRAP), o.optString("wrapped"))
            }
            EncKeyring(j.optString("active").ifBlank { null }, list)
        }.getOrDefault(EMPTY)
    }
}
