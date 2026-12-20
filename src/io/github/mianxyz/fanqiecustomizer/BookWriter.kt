package io.github.mianxyz.fanqiecustomizer

import io.github.mianxyz.fanqiecustomizer.OfflineIndex.Book
import io.github.mianxyz.fanqiecustomizer.OfflineIndex.Entry
import java.io.BufferedWriter
import java.io.IOException
import java.io.InterruptedIOException
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Read each chapter once. Output streams and their publication belong to the caller. */
object BookWriter {
    fun interface Source {
        @Throws(Exception::class)
        fun read(chapter: Entry): String?
    }

    fun interface Artwork {
        @Throws(Exception::class)
        fun load(source: String): ByteArray?
    }

    @JvmRecord
    data class Part(val text: String?, val images: List<String>)

    fun interface Illustrated {
        @Throws(Exception::class)
        fun read(chapter: Entry): Part
    }

    fun interface Progress {
        @Throws(IOException::class)
        fun update(chapters: Int)
    }

    private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
    private const val XHTML =
        "<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" xml:lang=\"zh-CN\"><head><title>"
    private val INVALID_FILE_CHARS = Regex("[\\p{Cntrl}\\\\/:*?\"<>|]")
    private val EDGE_DOTS_SPACES = Regex("^\\.+|[. ]+$")
    private val CHAPTER_PREFIX = Regex("^第[零〇一二三四五六七八九十百千两0-9]+章\\s*")
    private val CHAPTER_HEADING = Regex("^第[零〇一二三四五六七八九十百千两0-9]+章.*")
    private val CHAPTER_SPLIT = Regex("^(第[零〇一二三四五六七八九十百千两0-9]+章)\\s*")
    private val IDEOGRAPHIC_INDENT = Regex("^　　")

    private fun clean(s: String): String {
        val len = s.length
        var needsClean = false
        var i = 0
        while (i < len) {
            val ch = s[i]
            val code = ch.code
            if (code == 13 || (code < 32 && code != 9 && code != 10) ||
                code in 0xd800..0xdfff || code == 0xfffe || code == 0xffff
            ) {
                needsClean = true
                break
            }
            i++
        }
        if (!needsClean) return s
        val out = StringBuilder(len)
        i = 0
        while (i < len) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            if (cp == 13) {
                if (i < len && s[i] == '\n') continue
                out.append('\n')
            } else if (cp == 9 || cp == 10 || (cp in 32..<0xd800) || (cp in 0xe000..0xfffd) || cp >= 65536) {
                out.appendCodePoint(cp)
            }
        }
        return out.toString()
    }

    @JvmStatic
    fun fileName(title: String): String {
        val s = title.replace(INVALID_FILE_CHARS, "_").trim().replace(EDGE_DOTS_SPACES, "").trim()
        if (s.isEmpty()) return "未命名"
        return s.substring(0, s.offsetByCodePoints(0, minOf(48, s.codePointCount(0, s.length))))
    }

    @JvmStatic
    fun available(title: String, used: Set<String>): String {
        val base = fileName(title)
        var stem = base
        var i = 1
        while (used.contains("$stem.txt") || used.contains("$stem.epub") || used.contains("$stem.jpg")) {
            stem = "$base ($i)"
            i++
        }
        return stem
    }

    private fun subtitle(e: Entry): String = e.title.trim().replaceFirst(CHAPTER_PREFIX, "")

    private fun xml(s: String): String =
        clean(s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    @Throws(IOException::class)
    private fun put(z: ZipOutputStream, path: String, data: ByteArray) {
        z.putNextEntry(ZipEntry(path))
        z.write(data)
        z.closeEntry()
    }

    @Throws(IOException::class)
    private fun page(z: ZipOutputStream, file: String, title: String, body: String) {
        put(
            z,
            "EPUB/$file",
            (XML + XHTML + xml(title) +
                "</title><link rel=\"stylesheet\" type=\"text/css\" href=\"book.css\"/></head><body>" +
                body + "</body></html>").toByteArray(UTF_8)
        )
    }

    @Throws(IOException::class)
    private fun contents(z: ZipOutputStream, b: Book, cover: ByteArray?, showContents: Boolean, images: Int) {
        put(
            z,
            "META-INF/container.xml",
            (XML + "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles><rootfile full-path=\"EPUB/book.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>")
                .toByteArray(UTF_8)
        )
        put(
            z,
            "EPUB/book.css",
            "body{margin:5%;line-height:1.75}h1{font-size:1.45em;line-height:1.45;margin:1.5em 0}p{text-indent:2em;margin:.45em 0}img{display:block;width:100%;height:auto}li{margin:.6em 0}a{text-decoration:none;color:inherit}"
                .toByteArray(UTF_8)
        )
        val manifest = StringBuilder(
            "<item id=\"style\" href=\"book.css\" media-type=\"text/css\"/><item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>"
        )
        val spine = StringBuilder()
        val toc = StringBuilder("<nav epub:type=\"toc\" id=\"toc\"><h1>目录</h1><ol>")
        if (cover != null) {
            put(z, "EPUB/cover.jpg", cover)
            page(z, "cover.xhtml", b.title, "<div><img src=\"cover.jpg\" alt=\"封面\"/></div>")
            manifest.append("<item id=\"art\" properties=\"cover-image\" href=\"cover.jpg\" media-type=\"image/jpeg\"/><item id=\"cover\" href=\"cover.xhtml\" media-type=\"application/xhtml+xml\"/>")
            spine.append("<itemref idref=\"cover\"/>")
        }
        if (showContents) spine.append("<itemref idref=\"nav\"/>")
        var i = 0
        for (chapter in b.entries) {
            val key = "c${++i}"
            manifest.append("<item id=\"").append(key).append("\" href=\"").append(key).append(".xhtml\" media-type=\"application/xhtml+xml\"/>")
            spine.append("<itemref idref=\"").append(key).append("\"/>")
            toc.append("<li><a href=\"").append(key).append(".xhtml\">").append(xml(chapter.title)).append("</a></li>")
        }
        page(z, "nav.xhtml", "目录", toc.append("</ol></nav>").toString())
        for (n in 1..images) {
            manifest.append("<item id=\"img").append(n).append("\" href=\"art/").append(n).append(".jpg\" media-type=\"image/jpeg\"/>")
        }
        val opf = XML + "<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"uid\">" +
            "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:identifier id=\"uid\">urn:uuid:${UUID.randomUUID()}</dc:identifier>" +
            "<dc:title>${xml(b.title)}</dc:title><dc:creator>${xml(b.author)}</dc:creator><dc:language>zh-CN</dc:language>" +
            "<meta property=\"dcterms:modified\">${Instant.now().truncatedTo(ChronoUnit.SECONDS)}</meta>" +
            (if (cover == null) "" else "<meta name=\"cover\" content=\"art\"/>") +
            "</metadata><manifest>$manifest</manifest><spine>$spine</spine></package>"
        put(z, "EPUB/book.opf", opf.toByteArray(UTF_8))
    }

    @JvmStatic
    @Throws(Exception::class)
    fun write(
        b: Book,
        source: Source,
        txt: OutputStream?,
        epub: OutputStream?,
        cover: ByteArray?,
        toc: Boolean,
        progress: Progress
    ) {
        illustrated(b, Illustrated { e -> Part(source.read(e), emptyList()) }, null, txt, epub, cover, toc, progress)
    }

    @Throws(IOException::class)
    private fun firstEntry(z: ZipOutputStream) {
        val mime = "application/epub+zip".toByteArray(UTF_8)
        val crc = CRC32()
        crc.update(mime)
        val first = ZipEntry("mimetype")
        first.method = ZipEntry.STORED
        first.size = mime.size.toLong()
        first.compressedSize = mime.size.toLong()
        first.crc = crc.value
        z.putNextEntry(first)
        z.write(mime)
        z.closeEntry()
    }

    @JvmStatic
    @Throws(Exception::class)
    fun illustrated(
        b: Book,
        source: Illustrated,
        artwork: Artwork?,
        txt: OutputStream?,
        epub: OutputStream?,
        cover: ByteArray?,
        toc: Boolean,
        progress: Progress
    ) {
        val images = HashMap<String, Int>()
        if (b.entries.isEmpty() || (txt == null && epub == null)) throw IllegalArgumentException()
        val zip = epub?.let { ZipOutputStream(it) }
        val w = txt?.let { BufferedWriter(OutputStreamWriter(it, UTF_8)) }
        var primaryError: Throwable? = null
        try {
            if (w != null) {
                w.write("\ufeff${b.title}\r\n${b.author}\r\n\r\n")
                if (toc) {
                    w.write("目录\r\n")
                    var index = 0
                    for (e in b.entries) w.write("〔${++index}〕 ${subtitle(e)}\r\n")
                    w.write("\r\n────────\r\n")
                }
            }
            if (zip != null) firstEntry(zip)
            var i = 0
            for (e in b.entries) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                val part = source.read(e)
                val raw = part.text ?: throw IOException("Missing chapter")
                var body = clean(raw).trim()
                if (body.startsWith("${e.title}\n")) body = body.substring(e.title.length).trim()
                if (body.isEmpty() || body == e.title) throw IOException("Empty chapter")
                i++
                if (w != null) {
                    var heading = e.title.trim()
                    if (!CHAPTER_HEADING.matches(heading)) heading = "第${i}章 $heading"
                    w.write(
                        "\r\n" + heading.replaceFirst(CHAPTER_SPLIT, "$1\r\n") +
                            "\r\n\r\n" + body.replace("\ufffc", "〔插图〕").replace("\n", "\r\n") + "\r\n"
                    )
                }
                if (zip != null) {
                    val html = StringBuilder("<h1>").append(xml(e.title)).append("</h1>")
                    var image = 0
                    val lines = if (body.indexOf('\ufffc') >= 0) {
                        body.replace("\ufffc", "\n\ufffc\n").split('\n')
                    } else {
                        body.split('\n')
                    }
                    for (line in lines) {
                        if (line == "\ufffc") {
                            if (image >= part.images.size) throw IOException("Image position")
                            val url = part.images[image++]
                            var number = images[url]
                            if (number == null) {
                                number = images.size + 1
                                val bytes = artwork?.load(url)
                                if (bytes == null || bytes.isEmpty()) throw IOException("Missing image")
                                put(zip, "EPUB/art/$number.jpg", bytes)
                                images[url] = number
                            }
                            html.append("<div><img src=\"art/").append(number).append(".jpg\" alt=\"插图 ").append(image).append("\"/></div>")
                            continue
                        }
                        val s = line.trim().replaceFirst(IDEOGRAPHIC_INDENT, "")
                        if (s.isNotEmpty()) html.append("<p>").append(xml(s)).append("</p>")
                    }
                    if (image != part.images.size) throw IOException("Image position")
                    page(zip, "c$i.xhtml", e.title, html.toString())
                }
                progress.update(i)
            }
            if (zip != null) contents(zip, b, cover, toc, images.size)
        } catch (t: Throwable) {
            primaryError = t
            throw t
        } finally {
            try {
                w?.close()
            } catch (t: Throwable) {
                if (primaryError != null) primaryError.addSuppressed(t) else primaryError = t
            }
            try {
                zip?.close()
            } catch (t: Throwable) {
                if (primaryError != null) primaryError.addSuppressed(t) else primaryError = t
            }
            if (primaryError != null) throw primaryError
        }
    }
}
