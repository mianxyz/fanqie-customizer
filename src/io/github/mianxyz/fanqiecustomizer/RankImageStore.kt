package io.github.mianxyz.fanqiecustomizer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Private image files, never a preference key or a persisted gallery URI. */
object RankImageStore {
    const val REVISION: String = "rank-image-revision"
    const val PREFIX: String = "rank-image-"
    const val MAX_EDGE: Int = 1440
    const val MAX_BYTES: Int = 2097152
    private const val MAX_REVISION_BYTES: Long = 128L
    private val HEX_64 = Regex("[0-9a-f]{64}")
    private val HEX_CHARS = charArrayOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f')

    @JvmStatic
    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = HEX_CHARS[v ushr 4]
            out[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(out)
    }

    // API 28 streams do not expose readNBytes or transferTo. Reject oversize input before publishing it.
    @JvmStatic
    @Throws(IOException::class)
    fun readBounded(input: InputStream): ByteArray {
        val bytes = ByteArrayOutputStream()
        copyBounded(input, bytes)
        return bytes.toByteArray()
    }

    @JvmStatic
    @Throws(IOException::class)
    fun copyBounded(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(8192)
        var remaining = MAX_BYTES
        while (true) {
            val n = input.read(buffer, 0, min(remaining + 1, buffer.size))
            if (n < 0) return
            if (n > remaining) throw IOException("Image size")
            output.write(buffer, 0, n)
            remaining -= n
        }
    }

    @JvmStatic
    fun validRevision(s: String?): Boolean = s != null && (s == "default" || HEX_64.matches(s))

    @JvmStatic
    fun fileName(revision: String?): String {
        if (!validRevision(revision) || revision == "default") throw IllegalArgumentException("image revision")
        return "$PREFIX$revision.jpg"
    }

    @JvmStatic
    fun revision(c: Context?): String = try {
        if (c == null) "default"
        else {
            val f = File(c.filesDir, REVISION)
            if (!f.isFile || f.length() !in 1L..MAX_REVISION_BYTES) "default"
            else String(Files.readAllBytes(f.toPath()), StandardCharsets.US_ASCII).trim()
        }
    } catch (_: IOException) {
        "default"
    }

    @JvmStatic
    fun custom(c: Context?): Boolean {
        val r = revision(c)
        return validRevision(r) && r != "default"
    }

    @JvmStatic
    fun sampleSize(w: Int, h: Int): Int {
        var s = 1
        while (max(w, h) / s > MAX_EDGE * 2) s *= 2
        return s
    }

    @JvmStatic
    @Synchronized
    @Throws(Exception::class)
    fun save(c: Context, uri: Uri): String {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) throw IOException("Invalid image")
        opts.inSampleSize = sampleSize(opts.outWidth, opts.outHeight)
        opts.inJustDecodeBounds = false
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888
        val decoded = c.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: throw IOException("Image decode failed")
        var scaled = decoded
        try {
            val scale = min(1f, MAX_EDGE / max(decoded.width, decoded.height).toFloat())
            if (scale < 1f) {
                scaled = Bitmap.createScaledBitmap(
                    decoded,
                    max(1, (decoded.width * scale).roundToInt()),
                    max(1, (decoded.height * scale).roundToInt()),
                    true
                )
            }
            val bytes = ByteArrayOutputStream()
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, 88, bytes)) throw IOException("Image encode failed")
            val data = bytes.toByteArray()
            if (data.size > MAX_BYTES) throw IOException("Compressed image too large")
            val revision = sha256Hex(data)
            atomic(File(c.filesDir, fileName(revision)), data)
            setRevision(c, revision)
            return revision
        } finally {
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }

    @JvmStatic
    @Synchronized
    @Throws(IOException::class)
    fun clear(c: Context) {
        setRevision(c, "default")
    }

    @Throws(IOException::class)
    private fun setRevision(c: Context, r: String) {
        atomic(File(c.filesDir, REVISION), r.toByteArray(StandardCharsets.US_ASCII))
        c.filesDir.listFiles()?.forEach { f ->
            if (f.name.startsWith(PREFIX) && f.name != REVISION &&
                (r == "default" || f.name != fileName(r))
            ) f.delete()
        }
    }

    @Throws(IOException::class)
    private fun atomic(f: File, bytes: ByteArray) {
        val a = AtomicFile(f)
        val out = a.startWrite()
        var committed = false
        try {
            out.write(bytes)
            a.finishWrite(out)
            committed = true
        } finally {
            if (!committed) a.failWrite(out)
        }
    }
}
