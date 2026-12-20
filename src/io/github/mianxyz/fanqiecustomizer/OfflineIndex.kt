package io.github.mianxyz.fanqiecustomizer

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.util.BitSet
import java.util.regex.Pattern
import kotlin.math.min

/** Offline inventory of one book. Never deserialize a host file or decode its body. */
object OfflineIndex {
    @JvmRecord
    data class Entry(val id: String, val title: String)

    @JvmRecord
    data class Book(val id: String, val title: String, val author: String, val entries: List<Entry>)

    @JvmRecord
    data class Result(val book: Book, val found: BitSet, val bytes: Long, val free: Long, val suspect: Int) {
        fun size(): Int = book.entries.size
        fun saved(): Int = found.cardinality()
        fun full(): Boolean = size() > 0 && saved() == size()
        fun summary(): String = "${saved()} / ${size()} 章"

        fun missingRanges(): String {
            val label = StringBuilder()
            var count = 0
            var i = found.nextClearBit(0)
            while (i < size()) {
                if (count++ == 3) return label.append("…").toString()
                if (label.isNotEmpty()) label.append("、")
                var end = found.nextSetBit(i)
                if (end < 0) end = size()
                label.append(i + 1)
                if (end > i + 1) label.append("–").append(end)
                i = found.nextClearBit(end)
            }
            return label.toString()
        }

        fun filter(missingOnly: Boolean, search: String): IntArray {
            val term = search.trim()
            val indices = IntArray(size())
            var n = 0
            val number = validId(term)
            for (i in 0 until size()) {
                if (missingOnly && found.get(i)) continue
                if (if (number) (i + 1).toString() != term else !book.entries[i].title.contains(term)) continue
                indices[n++] = i
            }
            return indices.copyOf(n)
        }
    }

    // Measurements describe observed file growth, never the state of a host task.
    class Pace {
        private var last = -1
        private var sampled = 0L
        private var advanced = 0L
        private var rate = 0.0

        fun sample(count: Int, now: Long) {
            if (last < 0 || count < last || now < sampled || now - advanced > 6000) {
                rate = 0.0
                sampled = now
                advanced = now
            } else if (count > last && now > sampled) {
                val delta = (count - last) * 1000.0 / (now - sampled)
                rate = if (rate > 0) rate * 0.5 + delta * 0.5 else delta
                sampled = now
                advanced = now
            }
            last = count
        }

        fun rate(): Double = rate
    }

    private val BOOK = Pattern.compile("\"book_id\"\\s*:\\s*\"(\\d+)\"")
    private val CHAPTER = Pattern.compile("\"chapter_id\"\\s*:\\s*\"(\\d+)\"")

    @JvmStatic
    fun validId(s: String?): Boolean = s != null && s == BookRules.bookId(s)

    private fun matches(key: Pattern, header: String, expected: String): Boolean {
        val m = key.matcher(header)
        return m.find() && expected == m.group(1)
    }

    @Throws(IOException::class)
    private fun valid(file: RandomAccessFile, length: Long, entry: Entry, bookId: String, buf: ByteArray): Boolean {
        if (length < 64) return false
        val count = min(length, buf.size.toLong()).toInt()
        file.readFully(buf, 0, count)
        val prefix = String(buf, 0, count, StandardCharsets.UTF_8)
        if (!matches(BOOK, prefix, bookId) || !matches(CHAPTER, prefix, entry.id) || !prefix.contains("\"content\":\"")) {
            return false
        }
        if (prefix.contains("\"content\":\"\"")) return false
        file.seek(length - 1)
        return file.read() == '}'.code
    }

    // One inventory per open panel, never shared across books or accounts.
    class Inventory @Throws(IOException::class) constructor(
        private val files: File,
        account: String?,
        private val book: Book
    ) {
        private val dir: File
        private val names: Array<String>
        private val lengths: LongArray
        private val buffer = ByteArray(1024)

        init {
            if (account == null || !(account == "0" || validId(account)) || !validId(book.id) || book.entries.isEmpty()) {
                throw IOException("invalid catalog")
            }
            dir = File(File(files, account), "prefix_public_${book.id}")
            val seen = HashSet<String>()
            names = Array(book.entries.size) { i ->
                val id = book.entries[i].id
                if (!validId(id) || !seen.add(id)) throw IOException("invalid chapter")
                id.hashCode().toString()
            }
            lengths = LongArray(names.size)
        }

        // Reuse checked files while the task progresses. Always recheck every file before 100%.
        @Throws(IOException::class)
        fun scan(refresh: Boolean): Result {
            val items = dir.list()
            if (items == null && dir.exists()) throw IOException("unreadable directory")
            val present: Set<String> = items?.toHashSet() ?: emptySet()
            val found = BitSet(names.size)
            var bytes = 0L
            var suspect = 0
            var reused = false
            for (i in names.indices) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                val name = names[i]
                if (!present.contains(name)) {
                    lengths[i] = 0
                    continue
                }
                if (refresh || lengths[i] == 0L) {
                    lengths[i] = 0
                    try {
                        RandomAccessFile(File(dir, name), "r").use { file ->
                            val length = file.length()
                            if (valid(file, length, book.entries[i], book.id, buffer)) lengths[i] = length
                        }
                    } catch (_: IOException) {
                        // Host may be replacing this file.
                    }
                } else {
                    reused = true
                }
                if (lengths[i] == 0L) {
                    suspect++
                    continue
                }
                found.set(i)
                bytes += lengths[i]
            }
            if (reused && found.cardinality() == names.size) return scan(true)
            return Result(book, found, bytes, files.usableSpace, suspect)
        }
    }
}
