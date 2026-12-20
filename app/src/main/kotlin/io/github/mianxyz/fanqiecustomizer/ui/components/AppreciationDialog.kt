package io.github.mianxyz.fanqiecustomizer.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import android.os.Handler
import android.os.Looper
import io.github.mianxyz.fanqiecustomizer.R
import io.github.mianxyz.fanqiecustomizer.SettingsApp

@Composable
fun ThemeModeDialog(current: Int, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    WindowDialog(show = true, title = "模块界面主题", onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "只影响 Pulp 设置页外观，不影响番茄小说自身日间/夜间模式。",
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.body2,
            )
            Card(modifier = Modifier.fillMaxWidth()) {
                listOf(
                    0 to "跟随系统",
                    1 to "浅色",
                    2 to "深色",
                ).forEach { (mode, label) ->
                    top.yukonga.miuix.kmp.preference.RadioButtonPreference(
                        title = label,
                        selected = current == mode,
                        onClick = { onSelect(mode) },
                        radioButtonLocation = top.yukonga.miuix.kmp.preference.RadioButtonLocation.End,
                    )
                }
            }
            TextButton("取消", onDismiss, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun SettingsDialog(
    title: String, message: String, action: String?, destructive: Boolean,
    onDismiss: () -> Unit, onConfirm: () -> Unit,
) {
    WindowDialog(show = true, title = title, onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(
                message,
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.body1,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(if (destructive) "取消" else "关闭", onDismiss, Modifier.weight(1f))
                if (action != null) {
                    val colors = if (destructive) ButtonDefaults.textButtonColorsPrimary(color = MiuixTheme.colorScheme.error)
                        else ButtonDefaults.textButtonColorsPrimary()
                    TextButton(action, onConfirm, Modifier.weight(1f), colors = colors)
                }
            }
        }
    }
}

@Composable
fun AppreciationDialog(onDismiss: () -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val appCtx = context.applicationContext
    val main = remember { Handler(Looper.getMainLooper()) }

    // 资源固定为两个分支，文件名与相册文件名一一对应。
    val current = if (selected == 0) {
        QrAsset(R.drawable.qr_wechat, "Pulp_WeChat_QR.png", "微信收款码")
    } else {
        QrAsset(R.drawable.qr_alipay, "Pulp_Alipay_QR.png", "支付宝收款码")
    }

    fun saveCurrent() {
        if (saving) return
        saving = true
        val work = Runnable {
            val result = QrSaver.save(appCtx, current.resId, current.fileName)
            main.post {
                saving = false
                QrSaver.toast(appCtx, result)
            }
        }
        val app = appCtx as? SettingsApp
        if (app != null) app.runIo(work) else Thread(work, "Pulp-qr-save").apply { isDaemon = true }.start()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) saveCurrent()
        else QrSaver.toast(appCtx, QrSaver.Result.Failed("未授予存储权限"))
    }

    WindowDialog(show = true, title = "赞赏", onDismissRequest = onDismiss) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TabRowWithContour(listOf("微信", "支付宝"), selected, { selected = it })
                Image(
                    painter = painterResource(current.resId),
                    contentDescription = current.contentDescription,
                    modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth().aspectRatio(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton("关闭", onDismiss, Modifier.weight(1f))
                TextButton(if (saving) "保存中…" else "保存到相册", {
                    val needsLegacyPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                        PackageManager.PERMISSION_GRANTED
                    if (needsLegacyPermission) permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    else saveCurrent()
                }, Modifier.weight(1.3f), enabled = !saving, colors = ButtonDefaults.textButtonColorsPrimary())
            }
        }
    }
}

/** 一枚收款码的资源、相册文件名与无障碍描述。 */
private data class QrAsset(
    val resId: Int,
    val fileName: String,
    val contentDescription: String,
)
