package io.github.mianxyz.fanqiecustomizer.ui.settings

import android.content.ActivityNotFoundException
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import io.github.mianxyz.fanqiecustomizer.RankImageStore
import io.github.mianxyz.fanqiecustomizer.SettingsApp
import top.yukonga.miuix.kmp.preference.ArrowPreference
import java.util.concurrent.Executors

private val rankImageFallbackIo = Executors.newSingleThreadExecutor { r ->
    Thread(r, "Pulp-rank-select").apply { isDaemon = true }
}

@Composable
fun RankImageActions(enabled: Boolean) {
    val context = LocalContext.current
    val appCtx = context.applicationContext
    var custom by remember { mutableStateOf(RankImageStore.custom(appCtx)) }
    var busy by remember { mutableStateOf(false) }
    val main = remember { Handler(Looper.getMainLooper()) }
    fun save(uri: android.net.Uri?) {
        if (busy) return
        busy = true
        val work = Runnable {
            var error: Throwable? = null
            var isCustom = custom
            try {
                if (uri == null) RankImageStore.clear(appCtx) else RankImageStore.save(appCtx, uri)
                isCustom = RankImageStore.custom(appCtx)
                (appCtx as? SettingsApp)?.publishRankImage()
            } catch (e: Throwable) {
                error = e
                isCustom = try { RankImageStore.custom(appCtx) } catch (_: Throwable) { isCustom }
            }
            val resultCustom = isCustom
            main.post {
                custom = resultCustom
                busy = false
                if (error != null) Toast.makeText(appCtx, "底图保存失败，请重试", Toast.LENGTH_SHORT).show()
            }
        }
        val app = appCtx as? SettingsApp
        if (app != null) app.runIo(work) else rankImageFallbackIo.execute(work)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) save(uri)
    }
    Column {
        ArrowPreference(
            title = "选择推荐榜底图",
            summary = if (busy) "正在保存底图…" else if (custom) "已自定义底图" else "默认磨砂",
            enabled = enabled && !busy,
            onClick = {
                try {
                    picker.launch("image/*")
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(appCtx, "系统图片选择器不可用", Toast.LENGTH_SHORT).show()
                }
            },
        )
        ArrowPreference(title = "恢复默认磨砂", enabled = enabled && custom && !busy, onClick = { save(null) })
    }
}
