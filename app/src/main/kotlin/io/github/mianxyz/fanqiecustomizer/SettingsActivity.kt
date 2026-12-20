package io.github.mianxyz.fanqiecustomizer

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.mianxyz.fanqiecustomizer.ui.components.SettingsDialog
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.github.mianxyz.fanqiecustomizer.ui.settings.SettingsShell
import io.github.mianxyz.fanqiecustomizer.ui.theme.ApplySystemBars
import io.github.mianxyz.fanqiecustomizer.ui.theme.FanqieCustomizerTheme

/**
 * 模块设置界面（Compose 承载）。
 *
 * 类名与包名保持不变：AndroidManifest 里的 LSPosed 入口、LauncherAlias，
 * 以及用户从 LSPosed 打开模块设置的习惯路径全部继续有效。
 *
 * 关键点——本类不包含任何 Hook 逻辑，只做三件事：
 *   1. 通过 [ConfigBridge] 读写既有 SharedPreferences（"settings"）
 *   2. 通过 [SettingsApp] 复用既有的框架同步通道
 *   3. 渲染 Compose 界面
 * 因此重写界面不会触及 ModuleHook / Rules 或任何既有 Hook 类的行为。
 */
class SettingsActivity : ComponentActivity() {

    private lateinit var bridge: ConfigBridge

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // 平板（尤其 API 29+）默认会给状态栏/导航栏强加一层半透明白底来保证
        // 图标对比度，结果是液态玻璃背景铺到顶部却still被那层白压住。
        // 这里显式关掉强制对比度，背景才能真正无缝延伸到状态栏下方。
        if (Build.VERSION.SDK_INT in 29..34) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        } else if (Build.VERSION.SDK_INT >= 35) {
            window.isNavigationBarContrastEnforced = false
        }
        bridge = ConfigBridge(this)

        val app = application as? SettingsApp

        setContent {
            val localPrefs = remember { io.github.mianxyz.fanqiecustomizer.ui.settings.LocalPrefs(this@SettingsActivity) }
            val systemDark = isSystemInDarkTheme()
            val dark = when (localPrefs.themeMode) {
                1 -> false
                2 -> true
                else -> systemDark
            }

            var dialog by rememberSaveable { mutableStateOf<Panel?>(null) }
            var showThemeMode by rememberSaveable { mutableStateOf(false) }
            var pendingImport by remember { mutableStateOf<SettingsBackup.Result?>(null) }
            val labels = remember { settingLabels() }
            val groups = remember { settingGroups() }
            val dupLabels = remember(labels) {
                labels.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            }
            var launcherHidden by remember { mutableStateOf(false) }
            var synced by remember { mutableStateOf(app?.synced() ?: false) }
            var statusText by remember { mutableStateOf(app?.status() ?: "当前处于内嵌模式，配置通过本机文件保存。") }
            LaunchedEffect(dialog, pendingImport) {
                if (dialog == Panel.ImportPreview && pendingImport == null) dialog = null
            }
            val hostSummary = remember { hostSummaryLine() }
            val exportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/json"),
            ) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                val json = try {
                    bridge.exportBackupJson()
                } catch (e: Throwable) {
                    Toast.makeText(this@SettingsActivity, "导出失败：" + PrivacyRules.errorType(e), Toast.LENGTH_LONG).show()
                    return@rememberLauncherForActivityResult
                }
                val appCtx = applicationContext
                val runTask: (Runnable) -> Unit = if (app != null) {
                    { task -> app.runIo(task) }
                } else {
                    { task -> Thread(task, "Pulp-export-io").apply { isDaemon = true }.start() }
                }
                val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
                runTask(Runnable {
                    val err = try {
                        val data = json.toByteArray(Charsets.UTF_8)
                        val stream = try {
                            appCtx.contentResolver.openOutputStream(uri, "wt")
                        } catch (_: IllegalArgumentException) {
                            appCtx.contentResolver.openOutputStream(uri)
                        }
                        stream?.use { it.write(data) }
                            ?: throw IllegalStateException("openOutputStream null")
                        null
                    } catch (e: Throwable) {
                        e
                    }
                    mainHandler.post {
                        if (err == null) {
                            Toast.makeText(appCtx, "已导出配置备份", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(appCtx, "导出失败：" + PrivacyRules.errorType(err), Toast.LENGTH_LONG).show()
                        }
                    }
                })
            }
            val importLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                val appCtx = applicationContext
                val runTask: (Runnable) -> Unit = if (app != null) {
                    { task -> app.runIo(task) }
                } else {
                    { task -> Thread(task, "Pulp-import-io").apply { isDaemon = true }.start() }
                }
                val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
                runTask(Runnable {
                    var parsed: SettingsBackup.Result? = null
                    val err = try {
                        val bytes = appCtx.contentResolver.openInputStream(uri)?.use { input ->
                            val buf = java.io.ByteArrayOutputStream()
                            val chunk = ByteArray(4096)
                            var total = 0
                            while (true) {
                                val n = input.read(chunk)
                                if (n < 0) break
                                total += n
                                if (total > SettingsBackup.MAX_BYTES) throw IllegalArgumentException("file too large")
                                buf.write(chunk, 0, n)
                            }
                            buf.toByteArray()
                        } ?: throw IllegalStateException("openInputStream null")
                        parsed = SettingsBackup.decode(bytes.toString(Charsets.UTF_8))
                        null
                    } catch (e: Throwable) {
                        e
                    }
                    val result = parsed
                    mainHandler.post {
                        if (err == null && result != null) {
                            if (isFinishing || isDestroyed) return@post
                            pendingImport = result
                            dialog = Panel.ImportPreview
                        } else {
                            Toast.makeText(appCtx, "导入失败：" + PrivacyRules.errorType(err), Toast.LENGTH_LONG).show()
                        }
                    }
                })
            }

            // 同步结果由 Java listener 通知；配置开关由桥接层的快照状态直接驱动。
            DisposableEffect(app, lifecycle) {
                val listener = Runnable {
                    synced = app?.synced() ?: false
                    statusText = app?.status() ?: "当前处于内嵌模式，配置通过本机文件保存。"
                }
                val observer = object : DefaultLifecycleObserver {
                    override fun onResume(owner: LifecycleOwner) {
                        app?.sync()
                        launcherHidden = LauncherIconBridge.isHidden(this@SettingsActivity)
                            .getOrDefault(false)
                    }
                }
                app?.setListener(listener)
                lifecycle.addObserver(observer)
                listener.run()
                launcherHidden = LauncherIconBridge.isHidden(this@SettingsActivity).getOrDefault(false)
                onDispose {
                    lifecycle.removeObserver(observer)
                    app?.clearListener(listener)
                }
            }

            FanqieCustomizerTheme(darkTheme = dark) {
                ApplySystemBars(darkTheme = dark)

                SettingsShell(
                    bridge = bridge,
                    synced = synced,
                    launcherHidden = launcherHidden,
                    onLauncherHiddenChange = { want ->
                        if (SettingsApp.runningInsideHost(this@SettingsActivity)) {
                            Toast.makeText(this@SettingsActivity, "内嵌模式下不支持隐藏宿主桌面图标", Toast.LENGTH_SHORT).show()
                        } else {
                            LauncherIconBridge.setHidden(this@SettingsActivity, want)
                                .onSuccess { launcherHidden = want }
                                .onFailure { e ->
                                    Toast.makeText(
                                        this@SettingsActivity,
                                        "图标设置失败：" + PrivacyRules.errorType(e),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                    launcherHidden = LauncherIconBridge
                                        .isHidden(this@SettingsActivity)
                                        .getOrDefault(false)
                                }
                        }
                    },
                    onToggle = { key, value ->
                        if (!bridge.set(key, value)) {
                            Toast.makeText(this@SettingsActivity, "保存失败，请重试", Toast.LENGTH_LONG)
                                .show()
                        } else {
                            app?.sync()
                        }
                    },
                    onStartupTab = { key ->
                        if (bridge.setStartupTab(key)) {
                            app?.sync()
                        } else {
                            Toast.makeText(this@SettingsActivity, "保存失败，请重试", Toast.LENGTH_LONG)
                                .show()
                        }
                    },
                    onStatusClick = { dialog = Panel.Sync },
                    onOpenTarget = { openTarget() },
                    onOpenGithub = { openGithub() },
                    onLogGuide = { dialog = Panel.Log },
                    onResetAll = { dialog = Panel.Reset },
                    onSetCategoryAll = { title, keys, enabled ->
                        if (bridge.setCategoryAll(keys, enabled)) {
                            val action = if (enabled) "全部开启" else "全部关闭"
                            Toast.makeText(this@SettingsActivity, "已将「$title」$action", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this@SettingsActivity, "操作失败，请重试", Toast.LENGTH_LONG).show()
                        }
                    },
                    onViewChanges = { dialog = Panel.Changes },
                    onCopyBackup = {
                        val json = bridge.exportBackupJson()
                        val cm = getSystemService(android.content.ClipboardManager::class.java)
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("Pulp 配置备份", json))
                        Toast.makeText(this@SettingsActivity, "已复制配置备份 JSON", Toast.LENGTH_SHORT).show()
                    },
                    onHealthCheck = { dialog = Panel.Health },
                    localPrefs = localPrefs,
                    onThemeMode = { showThemeMode = true },
                    onControlCatalog = { dialog = Panel.Catalog },
                    hostSummary = hostSummary,
                    onExportBackup = {
                        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                        try {
                            exportLauncher.launch("pulp-settings-$stamp.json")
                        } catch (_: android.content.ActivityNotFoundException) {
                            Toast.makeText(this@SettingsActivity, "系统文件选择器不可用", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onImportBackup = {
                        try {
                            importLauncher.launch(arrayOf("application/json", "text/plain"))
                        } catch (_: android.content.ActivityNotFoundException) {
                            Toast.makeText(this@SettingsActivity, "系统文件选择器不可用", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
                if (showThemeMode) {
                    io.github.mianxyz.fanqiecustomizer.ui.components.ThemeModeDialog(
                        current = localPrefs.themeMode,
                        onDismiss = { showThemeMode = false },
                        onSelect = { mode ->
                            localPrefs.updateThemeMode(mode)
                            showThemeMode = false
                        },
                    )
                }
                dialog?.let { panel ->
                    val displayName: (String) -> String = { k ->
                        val title = labels[k] ?: k
                        if (title in dupLabels) "${groups[k] ?: "其它"} · $title" else title
                    }
                    val message = when (panel) {
                        Panel.Sync -> statusText
                        Panel.Log -> Rules.LOG_GUIDE
                        Panel.Catalog -> remember(panel) { controlCatalogText() }
                        Panel.Health -> remember(panel, synced, launcherHidden) { healthCheckText(synced, launcherHidden) }
                        Panel.Changes -> remember(panel) {
                            val diffToggles = bridge.changedToggles()
                            val diffInts = bridge.changedInts()
                            if (diffToggles.isEmpty() && diffInts.isEmpty()) {
                                "当前所有可见开关与参数均保持默认值。"
                            } else {
                                buildString {
                                    appendLine("共 ${diffToggles.size + diffInts.size} 项与默认不同（开关 ${diffToggles.size}、参数 ${diffInts.size}）：")
                                    if (diffToggles.isNotEmpty()) {
                                        val grouped = diffToggles.groupBy { groups[it] ?: "其它" }
                                        grouped.forEach { (grp, keys) ->
                                            appendLine()
                                            appendLine("【$grp】")
                                            keys.forEach { k ->
                                                val state = if (bridge.get(k)) "开启" else "关闭"
                                                appendLine("· ${displayName(k)}：$state")
                                            }
                                        }
                                    }
                                    if (diffInts.isNotEmpty()) {
                                        appendLine()
                                        appendLine("【参数】")
                                        diffInts.forEach { k ->
                                            val cur = bridge.getInt(k)
                                            val def = Rules.intDefault(k)
                                            appendLine("· ${displayName(k)}：$cur（默认 $def）")
                                        }
                                    }
                                }.trimEnd()
                            }
                        }
                        Panel.Reset -> "将关闭番茄定制选项和书籍编号工具入口，不改变桌面图标设置。重新打开番茄后生效。"
                        Panel.ImportPreview -> remember(pendingImport) {
                            val next = pendingImport ?: return@remember "未读取到备份内容。"
                            val diff = bridge.diffBackup(next)
                            buildString {
                                appendLine("有效项：${next.flags.size} 项开关、${next.ints.size} 项参数")
                                if (next.skipped > 0) appendLine("已忽略无效项：${next.skipped} 项")
                                appendLine("将实际修改：${diff.totalChanges()} 项（开关 ${diff.flagChanges}、参数 ${diff.intChanges}）")
                                if (diff.previewKeys.isNotEmpty()) {
                                    appendLine()
                                    appendLine("变动预览：")
                                    diff.previewKeys.forEach { raw ->
                                        val key = raw.substringBefore("：")
                                        val rest = raw.substringAfter("：", "")
                                        appendLine("· ${displayName(key)}：$rest")
                                    }
                                    if (diff.totalChanges() > diff.previewKeys.size) appendLine("· …等共 ${diff.totalChanges()} 项")
                                } else {
                                    appendLine("当前设置与目标方案完全一致。")
                                }
                            }.trimEnd()
                        }
                    }
                    SettingsDialog(panel.title, message, panel.action, panel == Panel.Reset,
                        onDismiss = {
                            dialog = null
                            if (panel == Panel.ImportPreview) pendingImport = null
                        },
                        onConfirm = {
                            dialog = null
                            when (panel) {
                                Panel.Sync -> app?.sync()
                                Panel.Catalog -> {
                                    val cm = getSystemService(android.content.ClipboardManager::class.java)
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Pulp 控件清单", message))
                                    Toast.makeText(this@SettingsActivity, "已复制清单", Toast.LENGTH_SHORT).show()
                                }
                                Panel.Health -> {
                                    val cm = getSystemService(android.content.ClipboardManager::class.java)
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Pulp 健康自检", message))
                                    Toast.makeText(this@SettingsActivity, "已复制诊断报告", Toast.LENGTH_SHORT).show()
                                }
                                Panel.Changes -> {
                                    val cm = getSystemService(android.content.ClipboardManager::class.java)
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Pulp 改动摘要", message))
                                    Toast.makeText(this@SettingsActivity, "已复制改动摘要", Toast.LENGTH_SHORT).show()
                                }
                                Panel.Reset -> if (bridge.resetAll()) app?.sync() else {
                                    Toast.makeText(this@SettingsActivity, "保存失败，请重试", Toast.LENGTH_LONG).show()
                                }
                                Panel.ImportPreview -> {
                                    val next = pendingImport
                                    pendingImport = null
                                    if (next != null && bridge.importBackup(next)) {
                                        Toast.makeText(
                                            this@SettingsActivity,
                                            "已导入 ${next.flags.size} 项开关、${next.ints.size} 项参数",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    } else {
                                        Toast.makeText(this@SettingsActivity, "导入保存失败，请重试", Toast.LENGTH_LONG).show()
                                    }
                                }
                                else -> Unit
                            }
                        },
                    )
                }
            }
        }
    }

    private enum class Panel(val title: String, val action: String? = null) {
        Sync("配置同步状态", "重新同步"),
        Log("采集命中日志"),
        Catalog("版本与控件清单", "复制清单"),
        Changes("已改动设置摘要", "复制摘要"),
        Health("模块健康自检", "复制报告"),
        Reset("关闭全部定制？", "关闭全部"),
        ImportPreview("确认导入配置备份？", "确认导入"),
    }

    private fun controlCatalogText(): String {
        val all = ControlCatalog.all() + ControlCatalog.grouped()
        val hits = ControlCatalog.observed(this)
        val body = buildString {
            for (pkg in Rules.TARGET_PACKAGES) {
                val info = try {
                    packageManager.getPackageInfo(pkg, 0)
                } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                    continue
                } catch (_: SecurityException) {
                    continue
                }
                val edition = if (pkg == Rules.TARGET) "国内版" else "谷歌版"
                val status = when {
                    Legacy60832Hooks.isLegacy60832(pkg, info.longVersionCode) -> "已适配（6.0.8.32 专版 / FPA·NPatch·LSPosed）"
                    !Rules.supportedPackage(pkg, info.longVersionCode) -> "自动适配（运行时校验）"
                    else -> "已列入适配清单"
                }
                appendLine("$edition "+info.versionName+" · $status")
            }
            if (isEmpty()) appendLine("未读取到番茄版本，请检查应用是否已安装。")
            appendLine()
            val hitCount = all.count { hits.contains(it.id) }
            appendLine("已登记 ${all.size} 个控件，已命中 $hitCount 个。")
            appendLine(if (hits.isEmpty()) "没有收到运行记录，无法判断哪些功能已生效。"
                       else "✓ 表示曾收到运行记录。")
            appendLine()
            var page = ""
            all.forEach { entry ->
                if (entry.page != page) {
                    page = entry.page
                    appendLine("【" + page + "】")
                }
                val mark = if (hits.contains(entry.id)) "✓" else "·"
                appendLine(mark + " " + entry.label)
            }
        }

        return body.trimEnd()
    }

    private fun settingLabels(): Map<String, String> = buildMap {
        put("enabled", "总开关")
        io.github.mianxyz.fanqiecustomizer.ui.settings.Catalog.pages
            .flatMap { it.groups }.flatMap { it.toggles }.forEach { put(it.key, it.title) }
        (io.github.mianxyz.fanqiecustomizer.ui.settings.Catalog.featureCards +
            io.github.mianxyz.fanqiecustomizer.ui.settings.Catalog.themeCards)
            .flatMap { it.categories }.forEach { cat ->
                cat.toggles.forEach { put(it.key, it.title) }
                cat.sliders.forEach { put(it.key, it.title) }
            }
    }

    private fun settingGroups(): Map<String, String> = buildMap {
        put("enabled", "总开关与诊断")
        put("debug", "总开关与诊断")
        put("trace_ab", "总开关与诊断")
        ConfigBridge.STARTUP_KEYS.forEach { put(it, "默认启动页") }
        (io.github.mianxyz.fanqiecustomizer.ui.settings.Catalog.featureCards +
            io.github.mianxyz.fanqiecustomizer.ui.settings.Catalog.themeCards)
            .flatMap { it.categories }.forEach { cat ->
                cat.toggles.forEach { put(it.key, cat.title) }
                cat.sliders.forEach { put(it.key, cat.title) }
            }
    }

    private fun healthCheckText(synced: Boolean, launcherHidden: Boolean): String {
        val allControls = ControlCatalog.all() + ControlCatalog.grouped()
        val hits = ControlCatalog.observed(this)
        val hiddenTabs = Rules.TAB_KEYS.count { bridge.get(it) }
        val hiddenChannels = Rules.CHANNEL_KEYS.count { bridge.get(it) }
        val legacyDocked = bridge.get("glass_bottom_bar_docked")
        val barEnabled = bridge.get("glass_bottom_bar_floating") || legacyDocked
        val effectiveStyle = if (legacyDocked) 1 else bridge.getInt("glass_bar_style")
        val styleName = when (effectiveStyle) {
            1 -> "贴底玻璃"
            2 -> "液态玻璃"
            3 -> "经典胶囊"
            else -> "磨砂悬浮"
        }
        val info = try { packageManager.getPackageInfo(packageName, 0) } catch (_: Throwable) { null }
        val selfVer = if (info != null) "${info.versionName ?: "未知"} (${info.longVersionCode})" else "未知"
        return buildString {
            appendLine("模块版本：$selfVer")
            appendLine("运行模式：${if (SettingsApp.runningInsideHost(this@SettingsActivity)) "内嵌（NPatch 本地）" else "独立模块"}")
            appendLine(hostSummaryLine())
            appendLine("框架同步：${if (synced) "已同步" else "未同步（请检查 LSPosed 是否启用）"}")
            appendLine("总开关：${if (bridge.get("enabled")) "已开启" else "已关闭"}")
            appendLine("已存键值：${bridge.storedKeyCount()} 项 · 改动项：${bridge.changedTotal()} 项")
            appendLine("桌面图标：${if (launcherHidden) "已隐藏" else "已显示"}")
            appendLine("底栏状态：${if (barEnabled) "已开启（$styleName）" else "已关闭"}")
            appendLine("导航保留：${Rules.TAB_KEYS.size - hiddenTabs} / ${Rules.TAB_KEYS.size} 个（隐藏 $hiddenTabs）")
            appendLine("频道保留：${Rules.CHANNEL_KEYS.size - hiddenChannels} / ${Rules.CHANNEL_KEYS.size} 个（隐藏 $hiddenChannels）")
            appendLine("命中统计：已命中 ${allControls.count { hits.contains(it.id) }} / ${allControls.size} 个控件")
            if (hiddenTabs >= Rules.TAB_KEYS.size) appendLine("⚠ 提示：底部导航已全部隐藏，模块会自动保留至少一个入口。")
            if (hiddenChannels >= Rules.CHANNEL_KEYS.size) appendLine("⚠ 提示：书城频道已全部隐藏，模块会自动保留至少一个频道。")
        }.trimEnd()
    }

    private fun hostSummaryLine(): String {
        val found = mutableListOf<String>()
        for (pkg in Rules.TARGET_PACKAGES) {
            val info = try {
                packageManager.getPackageInfo(pkg, 0)
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            }
            val edition = if (pkg == Rules.TARGET) "国内版" else "谷歌版"
            val status = when {
                Legacy60832Hooks.isLegacy60832(pkg, info.longVersionCode) -> "已适配·6.0.8.32 专版"
                Rules.supportedPackage(pkg, info.longVersionCode) -> "已适配"
                else -> "自动适配"
            }
            found += "$edition ${info.versionName ?: "未知"}（$status）"
        }
        return if (found.isEmpty()) "宿主：未检测到番茄免费小说" else "宿主：" + found.joinToString(" · ")
    }

    private fun openGithub() {
        val intent = Intent(Intent.ACTION_VIEW, GITHUB_URL.toUri())
        try {
            startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "未找到可打开链接的应用", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openTarget() {
        val intent = Rules.TARGET_PACKAGES.firstNotNullOfOrNull { target ->
            packageManager.getLaunchIntentForPackage(target)
        }
        if (intent != null) {
            try {
                startActivity(intent)
            } catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(this, "未找到番茄免费小说", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "未找到番茄免费小说", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val GITHUB_URL = "https://github.com/mianxyz/fanqie-customizer"
    }
}
