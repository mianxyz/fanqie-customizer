package io.github.mianxyz.fanqiecustomizer

import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32

/** Files belong to one pending book. A torn/corrupt chapter is fetched again. */
class ChapterStore @Throws(IOException::class) constructor(private val folder: File) {
    init {
        if (!folder.mkdirs() && !folder.isDirectory) throw IOException("checkpoint")
    }

    private fun file(key: String): File {
        if (!key.matches(KEY_PATTERN)) throw IllegalArgumentException()
        return File(folder, key)
    }

    @Throws(IOException::class)
    fun load(key: String): ByteArray? {
        val f = file(key)
        val len = f.length()
        if (!f.isFile || len < 9L || len > MAX_FILE_BYTES) return null
        return try {
            DataInputStream(FileInputStream(f)).use { input ->
                val sum = input.readLong()
                val bytes = ByteArray((len - 8L).toInt())
                input.readFully(bytes)
                val crc = CRC32()
                crc.update(bytes)
                if (sum == crc.value) bytes else null
            }
        } catch (_: EOFException) {
            null
        }
    }

    @Throws(IOException::class)
    fun put(key: String, data: ByteArray) {
        if (data.size.toLong() > MAX_FILE_BYTES - 8L) throw IOException("checkpoint size")
        val target = file(key)
        val part = File.createTempFile("part-", ".tmp", folder)
        val crc = CRC32()
        crc.update(data)
        try {
            DataOutputStream(BufferedOutputStream(FileOutputStream(part))).use { out ->
                out.writeLong(crc.value)
                out.write(data)
            }
            try {
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (part.exists()) part.delete()
        }
    }

    companion object {
        private const val MAX_FILE_BYTES = 32L * 1024 * 1024
        private val KEY_PATTERN = Regex("[a-z0-9_-]{1,128}")

        @JvmStatic
        fun remove(folder: File) {
            folder.listFiles()?.forEach { f -> if (f.isFile) f.delete() }
            folder.delete()
        }
    }
}
