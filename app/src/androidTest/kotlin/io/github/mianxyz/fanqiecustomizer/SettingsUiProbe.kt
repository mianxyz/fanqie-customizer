package io.github.mianxyz.fanqiecustomizer

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.github.mianxyz.fanqiecustomizer.ui.settings.Catalog
import java.io.File

/** Walk the real settings activity. Never toggle a preference or confirm a reset. */
class SettingsUiProbe(private val runner: Instrumentation) {
    private val report = StringBuilder()
    private val metrics get() = runner.targetContext.resources.displayMetrics
    private val rail get() = metrics.widthPixels > metrics.heightPixels && metrics.heightPixels / metrics.density >= 600
    private val automation get() = runner.uiAutomation
    private fun nodes(): List<AccessibilityNodeInfo> = buildList {
        fun visit(n: AccessibilityNodeInfo) {
            if (n.isVisibleToUser) add(n)
            for (i in 0 until n.childCount) n.getChild(i)?.let(::visit)
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) automation.clearCache()
        val root = automation.rootInActiveWindow ?: return@buildList
        check(root.packageName == runner.targetContext.packageName)
        visit(root)
    }

    private fun rect(n: AccessibilityNodeInfo) = Rect().also(n::getBoundsInScreen)
    private fun find(label: String) = nodes().firstOrNull {
        it.text?.toString() == label || it.contentDescription?.toString() == label
    }

    private fun waitFor(label: String): AccessibilityNodeInfo {
        repeat(20) {
            find(label)?.let { return it }
            SystemClock.sleep(80)
        }
        error("Missing $label, visible " + nodes().mapNotNull { it.text }.joinToString().take(300))
    }

    private fun tap(label: String) {
        val r = rect(waitFor(label))
        val start = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, r.exactCenterX(), r.exactCenterY(), 0)
            e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            try { check(automation.injectInputEvent(e, true)) } finally { e.recycle() }
            if (action == MotionEvent.ACTION_DOWN) SystemClock.sleep(40)
        }
        SystemClock.sleep(500)
    }

    private fun scroll() {
        val x = metrics.widthPixels * 2 / 3
        val h = metrics.heightPixels
        automation.executeShellCommand("input swipe $x ${h * 3 / 4} $x ${h / 3} 600").use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
        }
        SystemClock.sleep(1550)
    }

    private fun capture(name: String) {
        val bitmap = checkNotNull(automation.takeScreenshot())
        try {
            val out = File(runner.targetContext.cacheDir, "settings-ui-probe").apply { mkdirs() }
            File(out, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun checkLabels(labels: List<String>) {
        val missing = labels.toMutableSet()
        repeat(5) {
            missing.removeAll(nodes().mapNotNull { it.text?.toString() }.toSet())
            if (missing.isEmpty()) return
            scroll()
        }
        error("Unreachable rows: $missing")
    }

    private fun walkCategories(categories: List<io.github.mianxyz.fanqiecustomizer.ui.settings.CategorySpec>, headline: String) {
        categories.forEachIndexed { index, cat ->
            val threshold = if (rail) .88 else .81
            val node = find(cat.title)
            if (node == null || rect(node).centerY() > metrics.heightPixels * threshold) scroll()
            if (index >= 7) SystemClock.sleep(350)
            val before = rect(waitFor(cat.title))
            report.appendLine("Open ${cat.id} $before")
            automation.executeShellCommand("input tap ${before.centerX()} ${before.centerY()}").use {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
            }
            SystemClock.sleep(500)
            waitFor("返回")
            waitFor(cat.toggles.first().title)
            if (cat.id in listOf("global_glass", "glass_nav", "mine", "tablet", "rank", "shelf", "book_id", "prompts")) capture(cat.id)
            val labels = cat.toggles.map { it.title } + cat.sliders.map { it.title }
            checkLabels(labels)
            if (index % 2 == 0) tap("返回") else {
                runner.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                SystemClock.sleep(450)
            }
            waitFor(headline)
            if (index >= 7) SystemClock.sleep(200)
            val after = rect(waitFor(cat.title))
            check(kotlin.math.abs(before.centerY() - after.centerY()) < metrics.density * 3) {
                "Lost scroll position ${cat.id} $before -> $after"
            }
            report.appendLine("PASS ${cat.id} ${labels.size} rows and return")
        }
    }

    private fun walk() {
        waitFor("总开关")
        SystemClock.sleep(700)
        val tabs = Catalog.pages.map { rect(waitFor(it.label)) }
        if (rail) {
            check(tabs.all { it.right < metrics.density * 76 } && tabs.zipWithNext().all { it.first.bottom < it.second.top })
        } else {
            check(tabs.all { it.centerY() > metrics.heightPixels * .78 } && tabs.zipWithNext().all { it.first.right < it.second.left })
        }
        report.appendLine("PASS navigation bounds $tabs")
        capture("dashboard")
        tap("赞赏")
        waitFor("微信收款码")
        tap("支付宝")
        waitFor("支付宝收款码")
        tap("关闭")
        waitFor("总开关")
        report.appendLine("PASS dashboard + both QR choices")
        tap("功能")
        waitFor("底部导航入口")
        capture("features")
        val input = nodes().first { it.isEditable }
        check(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "催更")
        }))
        SystemClock.sleep(600)
        waitFor("平板专属入口")
        waitFor("「我的」功能入口")
        check(find("底部导航入口") == null)
        capture("search")
        runner.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        SystemClock.sleep(450)
        waitFor("底部导航入口")
        report.appendLine("PASS search phone + tablet")
        walkCategories(Catalog.featureCards.flatMap { it.categories }, "功能开关")
        val last = Catalog.featureCards.last().categories.last().title
        val beforeSwitch = rect(waitFor(last))
        tap("主题")
        waitFor("全局玻璃")
        for (label in listOf("模块外观", "模块毛玻璃", "标准", "极致")) check(find(label) == null) { label }
        report.appendLine("PASS module blur controls absent")
        capture("theme")
        walkCategories(Catalog.themeCards.flatMap { it.categories }, "主题与外观")
        tap("功能")
        check(rect(waitFor(last)) == beforeSwitch)
        report.appendLine("PASS theme + retained tab scroll")
        tap("关于")
        waitFor("配置同步")
        capture("about")
        tap("配置同步")
        waitFor("配置同步状态")
        tap("重新同步")
        tap("查看番茄版本与控件清单")
        waitFor("版本与控件清单")
        scroll()
        capture("catalog")
        tap("关闭")
        checkLabels(Catalog.about.groups.flatMap { it.toggles }.map { it.title } + "关闭全部定制")
        tap("采集命中日志的步骤")
        waitFor("采集命中日志")
        tap("关闭")
        tap("关闭全部定制")
        waitFor("关闭全部定制？")
        capture("reset")
        tap("取消")
        waitFor("关闭全部定制")
        report.appendLine("PASS about, sync, catalog, log guide, cancel reset")
    }

    fun run() {
        var activity: Activity? = null
        val prefs = runner.targetContext.getSharedPreferences("settings", 0)
        val before = prefs.all
        val result = runCatching {
            activity = runner.startActivitySync(Intent(runner.targetContext, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            report.appendLine("Layout ${metrics.widthPixels} x ${metrics.heightPixels}, rail=$rail")
            try { walk() } catch (error: Throwable) {
                if (automation.rootInActiveWindow?.packageName == runner.targetContext.packageName) capture("debug")
                throw error
            }
            check(before == prefs.all)
            report.appendLine("PASS ${before.size} preferences unchanged")
        }
        runner.runOnMainSync { activity?.finish() }
        runner.finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            Bundle().apply { putString("stream", report.toString() + (result.exceptionOrNull()?.stackTraceToString() ?: "SettingsUiProbe: PASS")) })
    }
}
