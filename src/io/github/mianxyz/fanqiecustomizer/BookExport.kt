package io.github.mianxyz.fanqiecustomizer

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import io.github.mianxyz.fanqiecustomizer.OfflineIndex.Book
import io.github.mianxyz.fanqiecustomizer.OfflineIndex.Entry
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Objects
import java.util.TreeSet
import java.util.concurrent.TimeUnit

object BookExport {
    @JvmRecord
    data class Options(
        val text: Boolean,
        val epub: Boolean,
        val toc: Boolean,
        val cover: Boolean,
        val image: Uri?,
        val tree: Uri?
    )

    class Failure(s: String) : IOException(s)

    // Only ask the active reader for chapters of its own, already downloaded book.
    private class Reader(
        private val book: Book,
        private val client: Any,
        l: ClassLoader
    ) : BookWriter.Source {
        private val service: Any?
        private val read: Method
        private val timeout: Method
        private val await: Method
        private val destroyed: Method
        private val bookId: Field
        private val chapterId: Field
        private val content: Field

        init {
            val reader = l.loadClass("com.dragon.reader.lib.ReaderClient")
            val api = l.loadClass("com.dragon.read.reader.services.t")
            val info = l.loadClass("com.dragon.read.reader.download.ChapterInfo")
            val single = l.loadClass("io.reactivex.Single")
            service = api.getField("a").get(null)
            read = api.getMethod(HostSymbols.books()!!.readerMethod, reader, String::class.java, String::class.java)
            destroyed = reader.getMethod("isDestroy")
            timeout = single.getMethod("timeout", Long::class.javaPrimitiveType, TimeUnit::class.java)
            await = single.getMethod("blockingGet")
            bookId = info.getField("bookId")
            chapterId = info.getField("chapterId")
            content = info.getField("content")
        }

        @Throws(Exception::class)
        override fun read(chapter: Entry): String? {
            if (java.lang.Boolean.TRUE == destroyed.invoke(client)) throw InterruptedIOException()
            val request = read.invoke(service, client, book.id, chapter.id)
            val value = await.invoke(timeout.invoke(request, 12L, TimeUnit.SECONDS))
            if (book.id != bookId.get(value) || chapter.id != chapterId.get(value)) throw IOException("identity")
            return content.get(value) as String?
        }
    }

    @Throws(IOException::class)
    private fun jacket(context: Context, book: Book, image: Uri?): ByteArray {
        val bmp: Bitmap
        if (image != null) {
            val opt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(image).use { input ->
                BitmapFactory.decodeStream(input, null, opt)
            }
            if (opt.outWidth <= 0 || opt.outHeight <= 0) throw Failure("封面图片无法读取，请重新选择")
            opt.inJustDecodeBounds = false
            opt.inSampleSize = 1
            while (maxOf(opt.outWidth, opt.outHeight) / opt.inSampleSize > 1920) opt.inSampleSize *= 2
            bmp = context.contentResolver.openInputStream(image).use { input ->
                BitmapFactory.decodeStream(input, null, opt)
            } ?: throw Failure("封面图片无法读取，请重新选择")
        } else {
            bmp = Bitmap.createBitmap(900, 1280, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(0xff123c36.toInt())
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = 0xffd8e791.toInt()
            c.drawRect(70f, 105f, 184f, 116f, p)
            p.textSize = 30f
            p.letterSpacing = 0.16f
            c.drawText("PULP     /     藏书", 70f, 180f, p)
            val t = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = if (book.title.length > 34) 66f else 84f
                color = 0xfffffceb.toInt()
                isFakeBoldText = true
            }
            val title = StaticLayout.Builder.obtain(book.title, 0, book.title.length, t, 760)
                .setMaxLines(6)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(14f, 1f)
                .build()
            c.save()
            c.translate(66f, 305f)
            title.draw(c)
            c.restore()
            p.letterSpacing = 0f
            p.textSize = 38f
            p.color = 0xfffffceb.toInt()
            c.drawText(TextUtils.ellipsize(book.author, TextPaint(p), 760f, TextUtils.TruncateAt.END).toString(), 70f, 1100f, p)
            p.color = 0xffd8e791.toInt()
            p.textSize = 27f
            c.drawText("全 ${book.entries.size} 章", 70f, 1180f, p)
        }
        val data = ByteArrayOutputStream()
        try {
            if (!bmp.compress(Bitmap.CompressFormat.JPEG, 90, data)) throw IOException()
        } finally {
            bmp.recycle()
        }
        return data.toByteArray()
    }

    @JvmStatic
    fun location(tree: Uri?): String {
        if (tree == null) return "下载 / Pulp"
        val id = DocumentsContract.getTreeDocumentId(tree)
        return if (id.startsWith("primary:")) id.substring(8) else id
    }

    @Throws(Exception::class)
    private fun create(cr: ContentResolver, tree: Uri?, name: String, mime: String): Uri {
        if (tree != null) {
            val base = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            return DocumentsContract.createDocument(cr, base, mime, name)
                ?: throw Failure("无法创建导出文件")
        }
        if (Build.VERSION.SDK_INT < 29) throw Failure("请先选择保存文件夹")
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Pulp/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
            ?: throw Failure("无法创建导出文件")
    }

    @Throws(IOException::class)
    private fun available(cr: ContentResolver, tree: Uri?, title: String): String {
        val folder = if (tree != null) {
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        } else {
            if (Build.VERSION.SDK_INT < 29) throw Failure("请先选择保存文件夹")
            MediaStore.Downloads.EXTERNAL_CONTENT_URI
        }
        val filter = if (tree == null) "${MediaStore.MediaColumns.RELATIVE_PATH}=?" else null
        val used = TreeSet<String>(String.CASE_INSENSITIVE_ORDER)
        cr.query(
            folder,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            filter,
            if (tree == null) arrayOf("Download/Pulp/") else null,
            null
        ).use { c ->
            if (c == null) throw IOException("folder")
            while (c.moveToNext()) if (!c.isNull(0)) used.add(c.getString(0))
        }
        return BookWriter.available(title, used)
    }

    @Synchronized
    @Throws(Exception::class)
    private fun save(context: Context, options: Options, title: String, files: Map<File, Array<String>>): String {
        val cr = context.contentResolver
        val tree = options.tree
        val created = ArrayList<Uri>()
        val names = ArrayList<String>()
        var complete = false
        try {
            val stem = available(cr, tree, title)
            for ((file, type) in files) {
                var fileName = stem + type[0]
                val dst = create(cr, tree, fileName, type[1])
                created.add(dst)
                FileInputStream(file).use { input ->
                    cr.openOutputStream(dst, "w")!!.use { output ->
                        val bytes = ByteArray(65536)
                        while (true) {
                            val n = input.read(bytes)
                            if (n == -1) break
                            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                            output.write(bytes, 0, n)
                        }
                    }
                }
                cr.query(dst, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null).use { c ->
                    if (c != null && c.moveToFirst()) {
                        if (!c.isNull(0)) fileName = c.getString(0)
                        if (!c.isNull(1) && c.getLong(1) != file.length()) throw IOException("short write")
                    }
                }
                names.add(fileName)
            }
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
            if (tree == null) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                for (uri in created) if (cr.update(uri, done, null, null) != 1) throw IOException()
            }
            complete = true
            return names.joinToString("\n")
        } finally {
            if (!complete) {
                for (uri in created) {
                    try {
                        if (tree == null) cr.delete(uri, null, null)
                        else DocumentsContract.deleteDocument(cr, uri)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    @Throws(IOException::class)
    private fun stage(c: Context, files: MutableMap<File, Array<String>>, suffix: String, mime: String): File {
        val tmp = File.createTempFile("pulp-book-", ".part", c.cacheDir)
        files[tmp] = arrayOf(suffix, mime)
        return tmp
    }

    @JvmStatic
    @Throws(Exception::class)
    fun run(
        c: Context,
        book: Book,
        client: Any,
        url: String?,
        o: Options,
        progress: BookWriter.Progress
    ): String {
        val reader = Reader(book, client, c.classLoader)
        val pictures = BookPictures(c, ShelfBooks(c).account(), book.id)
        return generate(
            c,
            book,
            url,
            o,
            progress,
            BookWriter.Illustrated { e -> BookPictures.parse(reader.read(e)) },
            BookWriter.Artwork { pictures.load(it) }
        )
    }

    @JvmStatic
    @Throws(Exception::class)
    fun generate(
        c: Context,
        book: Book,
        url: String?,
        o: Options,
        progress: BookWriter.Progress,
        source: BookWriter.Illustrated,
        art: BookWriter.Artwork
    ): String {
        val files = LinkedHashMap<File, Array<String>>()
        try {
            var cover: ByteArray? = null
            if (o.cover) {
                if (o.image == null && !url.isNullOrEmpty()) {
                    try {
                        cover = art.load(url)
                    } catch (interrupted: InterruptedException) {
                        throw interrupted
                    } catch (interrupted: InterruptedIOException) {
                        throw interrupted
                    } catch (_: Exception) {
                        // A title cover is usable even when the server image is offline.
                    }
                }
                if (cover == null) cover = jacket(c, book, o.image)
            }
            val txt = if (o.text) FileOutputStream(stage(c, files, ".txt", "text/plain")) else null
            val epub = if (o.epub) FileOutputStream(stage(c, files, ".epub", "application/epub+zip")) else null
            try {
                BookWriter.illustrated(book, source, art, txt, epub, cover, o.toc, progress)
            } finally {
                txt?.close()
                epub?.close()
            }
            if (o.text && cover != null) {
                FileOutputStream(stage(c, files, ".jpg", "image/jpeg")).use { pic -> pic.write(cover) }
            }
            return try {
                save(c, o, book.title, files)
            } catch (_: SecurityException) {
                throw Failure("没有文件夹权限，请重新选择保存位置")
            }
        } finally {
            for (f in files.keys) f.delete()
        }
    }
}
