package io.github.mianxyz.fanqiecustomizer

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import io.github.libxposed.api.XposedModule
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** One asynchronous revision check per resume; image bytes only when content changes. */
object RankImageClient {
    @JvmField
    @Volatile
    var bitmap: Bitmap? = null

    @JvmField
    @Volatile
    var revision: String = "default"

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var worker: ExecutorService? = null
    @Volatile private var loading = false
    @Volatile private var postedRevision: String? = null

    private fun executor(): ExecutorService =
        worker ?: synchronized(RankImageClient::class.java) {
            worker ?: Executors.newSingleThreadExecutor { r ->
                Thread(r, "Pulp-rank-image").apply { isDaemon = true }
            }.also { worker = it }
        }

    @JvmStatic
    fun refresh(module: XposedModule, app: Application) {
        synchronized(RankImageClient::class.java) {
            if (loading) return
            loading = true
        }
        executor().execute {
            try {
                var remote = true
                // listRemoteFiles is metadata-only: unchanged images incur no image file reads.
                val names: Array<String>? = try {
                    module.listRemoteFiles()
                } catch (_: Throwable) {
                    null
                }
                var next: String? = null
                if (names != null) {
                    for (n in names) {
                        if (n.startsWith("rank-current-")) {
                            val r = n.substring(13)
                            if (RankImageStore.validRevision(r)) next = r
                        }
                    }
                }
                if (next == null) {
                    remote = false
                    val b = app.contentResolver.call(
                        Uri.parse("content://${SettingsProvider.AUTHORITY}"),
                        "rank_image_revision", null, null
                    )
                    next = b?.getString("revision", "default") ?: "default"
                }
                if (!RankImageStore.validRevision(next) || next == revision || next == postedRevision) return@execute
                var decoded: Bitmap? = null
                if (next != "default") {
                    val fd = if (remote) {
                        module.openRemoteFile(RankImageStore.fileName(next))
                    } else {
                        app.contentResolver.openFileDescriptor(
                            Uri.parse("content://${SettingsProvider.AUTHORITY}/rank/$next"), "r"
                        )
                    } ?: throw IOException("No image descriptor")
                    ParcelFileDescriptor.AutoCloseInputStream(fd).use { input ->
                        val bytes = RankImageStore.readBounded(input)
                        if (bytes.size > RankImageStore.MAX_BYTES) throw IOException("Image size")
                        if (next != RankImageStore.sha256Hex(bytes)) throw IOException("Image hash mismatch")
                        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                        if (o.outWidth <= 0 || o.outHeight <= 0 ||
                            maxOf(o.outWidth, o.outHeight) > RankImageStore.MAX_EDGE
                        ) throw IOException("Image dimensions")
                        o.inJustDecodeBounds = false
                        decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                            ?: throw IOException("Image decode")
                    }
                }
                val image = decoded
                val accepted = next
                postedRevision = accepted
                mainHandler.post {
                    bitmap = image
                    revision = accepted
                    if (postedRevision == accepted) postedRevision = null
                    NativeCoverGlass.imageChanged()
                    AsyncLog.log(module, Log.INFO, "FanqieCustomizer", "Rank image updated revision=$accepted")
                }
            } catch (e: Throwable) {
                AsyncLog.log(module, Log.WARN, "FanqieCustomizer", "Rank image read: ${e.javaClass.simpleName}")
            } finally {
                synchronized(RankImageClient::class.java) { loading = false }
            }
        }
    }
}
