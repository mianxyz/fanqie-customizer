package io.github.mianxyz.fanqiecustomizer

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.Executors

/** Private local settings mirrored into the framework's remote preferences. */
class SettingsApp : Application() {
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Pulp-settings-io").apply { isDaemon = true }
    }
    private var service: XposedService? = null
    private var listener: Runnable? = null
    private var status: String = "等待框架连接。请在 LSPosed 中启用本模块，再重新打开设置页。"
    private var synced = false
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        try {
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(bound: XposedService) {
                    main.post {
                        service = bound
                        sync()
                        io.execute {
                            try {
                                publishRankImage()
                            } catch (e: IOException) {
                                Log.w("Pulp", "Rank image publish", e)
                            }
                        }
                    }
                }

                override fun onServiceDied(dead: XposedService) {
                    main.post {
                        if (service === dead) {
                            service = null
                            synced = false
                            status = "框架连接已断开。重新打开设置页后重试。"
                            notifyListener()
                        }
                    }
                }
            })
        } catch (_: Throwable) {
            // 内嵌框架没有 XposedServiceHelper；后备通道仍然可用。
        }
        main.post { sync() }
    }

    private fun runningInsideHost(): Boolean = runningInsideHost(this)

    fun local(): SharedPreferences = getSharedPreferences(Rules.PREFS, MODE_PRIVATE)
    fun runIo(task: Runnable) {
        io.execute(task)
    }
    fun status(): String = status
    fun synced(): Boolean = synced
    fun setListener(listener: Runnable?) { this.listener = listener }
    fun clearListener(expected: Runnable?) { if (listener === expected) listener = null }
    private fun notifyListener() { listener?.run() }

    @Synchronized
    @Throws(IOException::class)
    fun publishRankImage() {
        val svc = service ?: return
        val revision = RankImageStore.revision(this)
        val existing: Set<String> = svc.listRemoteFiles().toHashSet()
        if (revision != "default" && !existing.contains(RankImageStore.fileName(revision))) {
            val name = RankImageStore.fileName(revision)
            FileInputStream(File(filesDir, name)).use { input ->
                ParcelFileDescriptor.AutoCloseOutputStream(svc.openRemoteFile(name)).use { output ->
                    RankImageStore.copyBounded(input, output)
                }
            }
        }
        val marker = "rank-current-$revision"
        ParcelFileDescriptor.AutoCloseOutputStream(svc.openRemoteFile(marker)).use { out ->
            out.write(1)
        }
        for (name in svc.listRemoteFiles()) {
            if ((name.startsWith("rank-current-") && name != marker) ||
                (name.startsWith(RankImageStore.PREFIX) && name != RankImageStore.REVISION &&
                    (revision == "default" || name != RankImageStore.fileName(revision)))
            ) svc.deleteRemoteFile(name)
        }
    }

    private fun pendingSync(): Boolean {
        synced = false
        status = "设置已保存到本机，等待框架连接后同步。"
        notifyListener()
        return false
    }

    fun sync(): Boolean {
        val embedded = runningInsideHost()
        val snapshot = SettingsSnapshot(local().all)
        val svc = service
        if (embedded && svc == null) {
            val mirror = getSharedPreferences(EMBEDDED_MIRROR, MODE_PRIVATE).edit().clear()
            for ((k, v) in snapshot.flags) mirror.putBoolean(k, v)
            for ((k, v) in snapshot.ints) mirror.putInt(k, v)
            val saved = mirror.commit()
            if (SettingsKeys.hasUserConfig(snapshot.flags)) {
                val flagsCopy = snapshot.flags
                val intsCopy = snapshot.ints
                io.execute { EmbeddedPrefs.writeHost(flagsCopy, intsCopy) }
            }
            synced = saved
            status = if (saved) "内嵌模式（NPatch 本地）已保存。强行停止并重新打开番茄生效。"
            else "内嵌模式保存失败，请重试。"
            notifyListener()
            return saved
        }
        if (!embedded) {
            val flagsCopy = snapshot.flags
            val intsCopy = snapshot.ints
            io.execute { EmbeddedPrefs.write(this, flagsCopy, intsCopy) }
        }
        if (svc == null) return pendingSync()
        return try {
            val editor = svc.getRemotePreferences(Rules.PREFS).edit().clear()
            for ((k, v) in snapshot.flags) editor.putBoolean(k, v)
            for ((k, v) in snapshot.ints) editor.putInt(k, v)
            if (!editor.commit()) throw IllegalStateException("框架未确认保存")
            status = "配置已同步到 LSPosed。修改后请强行停止并重新打开番茄。"
            synced = true
            notifyListener()
            true
        } catch (error: Throwable) {
            synced = false
            status = "同步失败：${error.javaClass.simpleName}。请重新打开设置页重试。"
            notifyListener()
            false
        }
    }

    companion object {
        /** NPatch 本地内嵌模式专用的私有镜像表，避免与宿主自身的 "settings" prefs 混淆。 */
        const val EMBEDDED_MIRROR: String = "pulp_embedded_mirror"

        @JvmStatic
        fun runningInsideHost(context: Context?): Boolean {
            if (context == null) return false
            return try {
                Rules.PACKAGE != context.packageName
            } catch (_: Throwable) {
                false
            }
        }
    }
}
