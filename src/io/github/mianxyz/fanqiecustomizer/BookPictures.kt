package io.github.mianxyz.fanqiecustomizer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.text.Html
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.regex.Pattern
import kotlin.math.max

class BookPictures(c: Context, account: String, id: String) {
    private val loader: ClassLoader = c.classLoader
    private val local: File = run {
        if (!(account == "0" || OfflineIndex.validId(account)) || !OfflineIndex.validId(id)) {
            throw IllegalArgumentException("invalid book path")
        }
        File(c.filesDir, "$account/prefix_public_$id/image")
    }

    private class FrescoHandles(loader: ClassLoader) {
        val requestClass: Class<*> = loader.loadClass("com.facebook.imagepipeline.request.ImageRequest")
        val dataClass: Class<*> = loader.loadClass("com.facebook.datasource.DataSource")
        val getPipeline = loader.loadClass("com.facebook.drawee.backends.pipeline.Fresco").getMethod("getImagePipeline")
        val fromUri = requestClass.getMethod("fromUri", Uri::class.java)
        val isFinished = dataClass.getMethod("isFinished")
        val getResult = dataClass.getMethod("getResult")
        val closeSource = dataClass.getMethod("close")
        val refGet = loader.loadClass("com.facebook.common.references.CloseableReference").getMethod("get")
        @Volatile var fetchDecodedImage: java.lang.reflect.Method? = null
        val underlyingBitmapMethods: MutableMap<Class<*>, java.lang.reflect.Method> =
            java.util.Collections.synchronizedMap(java.util.WeakHashMap())
    }

    @Volatile private var handles: FrescoHandles? = null

    @Throws(Exception::class)
    private fun handles(): FrescoHandles =
        handles ?: synchronized(this) { handles ?: FrescoHandles(loader).also { handles = it } }

    @Throws(Exception::class)
    private fun fetch(value: String): ByteArray {
        var uri = Uri.parse(if (value.startsWith("//")) "https:$value" else value)
        val host = uri.host
        if (host == null || uri.userInfo != null || uri.port != -1 ||
            !(uri.scheme == "https" || uri.scheme == "http") || !ALLOWED_HOST.matcher(host).matches()
        ) throw IOException("image host")
        if (uri.scheme == "http") uri = uri.buildUpon().scheme("https").build()
        val h = handles()
        val pipeline = h.getPipeline.invoke(null) ?: throw IOException("pipeline")
        val r = h.fromUri.invoke(null, uri) ?: throw IOException("request")
        val fetchMethod = h.fetchDecodedImage ?: pipeline.javaClass
            .getMethod("fetchDecodedImage", h.requestClass, Any::class.java)
            .also { h.fetchDecodedImage = it }
        val source = fetchMethod.invoke(pipeline, r, null) ?: throw IOException("source")
        var ref: Any? = null
        try {
            val end = SystemClock.elapsedRealtime() + 10000
            while (h.isFinished.invoke(source) != true) {
                if (SystemClock.elapsedRealtime() > end) throw IOException("timeout")
                Thread.sleep(45)
            }
            ref = h.getResult.invoke(source) ?: throw IOException("image")
            val decoded = h.refGet.invoke(ref) ?: throw IOException("decoded")
            val bmpMethod = h.underlyingBitmapMethods[decoded.javaClass]
                ?: decoded.javaClass.getMethod("getUnderlyingBitmap").also {
                    h.underlyingBitmapMethods[decoded.javaClass] = it
                }
            val bitmap = bmpMethod.invoke(decoded) as? Bitmap
            return jpeg(bitmap)
        } finally {
            try {
                if (ref is Closeable) ref.close()
            } finally {
                h.closeSource.invoke(source)
            }
        }
    }

    @Throws(Exception::class)
    fun load(url: String?): ByteArray {
        if (url.isNullOrEmpty()) throw IOException("image")
        val file = File(local, url.hashCode().toString())
        if (file.isFile && file.length() in 1L..MAX_CACHE_BYTES) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, o)
            if (o.outWidth > 0 && o.outHeight > 0) {
                o.inJustDecodeBounds = false
                o.inSampleSize = 1
                while (max(o.outWidth, o.outHeight) / o.inSampleSize > 2400) o.inSampleSize *= 2
                val b = BitmapFactory.decodeFile(file.path, o)
                if (b != null) {
                    try {
                        return jpeg(b)
                    } finally {
                        b.recycle()
                    }
                }
            }
        }
        return fetch(url)
    }

    companion object {
        private const val MAX_CACHE_BYTES = 16L * 1024 * 1024
        private val TAG = Pattern.compile("(?is)<img\\b[^>]*>")
        private val SRC = Pattern.compile("(?i)\\bsrc\\s*=\\s*['\"]([^'\"]+)['\"]")
        private val FOOTNOTE = Pattern.compile("(?is)<img\\b[^>]*\\bclass\\s*=\\s*['\"][^'\"]*\\bbdFootnote\\b[^'\"]*['\"][^>]*>")
        private val BASE64_LIKE = Regex("[A-Za-z0-9+/=\\r\\n]+")
        private val ALLOWED_HOST = Pattern.compile(
            "(?i)[a-z0-9.-]+\\.(fqnovelpic|byteimg|toutiaoimg|fanqienovel|bytedance|pstatp|fqnovel|douyinpic|bytecdn|bytetos)\\.com"
        )

        @JvmStatic
        fun noteMarkers(text: String): String = FOOTNOTE.matcher(text).replaceAll("〔注〕")

        @JvmStatic
        @Throws(IOException::class)
        fun parse(html: String?): BookWriter.Part {
            if (html == null || html.trim().isEmpty() || (html.length > 128 && BASE64_LIKE.matches(html))) {
                throw IOException("missing")
            }
            val urls = ArrayList<String>()
            var content = noteMarkers(html).replace("\ufffc", "")
            val tags = TAG.matcher(content)
            while (tags.find()) {
                val source = SRC.matcher(tags.group())
                if (!source.find()) throw BookExport.Failure("未识别插图，已保留进度")
                urls.add(source.group(1)!!.replace("&amp;", "&"))
            }
            if (urls.isNotEmpty() || content.contains("<p") || content.contains("<div") ||
                content.contains("<html") || content.contains("<br")
            ) {
                content = Html.fromHtml(tags.replaceAll("\ufffc"), Html.FROM_HTML_MODE_COMPACT).toString()
            }
            return BookWriter.Part(content, urls)
        }

        @Throws(IOException::class)
        private fun jpeg(image: Bitmap?): ByteArray {
            if (image == null || image.width <= 0 || image.height <= 0) throw IOException()
            val w = image.width
            val h = image.height
            var target = image
            var scaled: Bitmap? = null
            if (max(w, h) > 2400) {
                val scale = 2400f / max(w, h)
                scaled = Bitmap.createScaledBitmap(
                    image,
                    max(1, (w * scale).toInt()),
                    max(1, (h * scale).toInt()),
                    true
                )
                target = scaled
            }
            try {
                val b = ByteArrayOutputStream()
                if (!target.compress(Bitmap.CompressFormat.JPEG, 91, b)) throw IOException()
                val out = b.toByteArray()
                if (out.size.toLong() > MAX_CACHE_BYTES) throw IOException("image size")
                return out
            } finally {
                if (scaled != null && scaled !== image) scaled.recycle()
            }
        }
    }
}
