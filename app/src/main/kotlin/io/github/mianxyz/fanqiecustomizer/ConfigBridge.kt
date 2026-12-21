package io.github.mianxyz.fanqiecustomizer

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.Snapshot
import io.github.mianxyz.fanqiecustomizer.ui.settings.Catalog

/**
 * Compose 界面与既有 Java 配置层之间的唯一桥梁。
 *
 * 硬约束（务必保持）：
 * 1. 存储介质必须是 [Rules.PREFS]（"settings"）——settings 目录下同一个
 *    SharedPreferences 文件，Java 侧 SettingsApp / ModuleHook 读的就是它。
 * 2. 写入必须走 commit()，不能只写 apply()。SettingsApp.sync() 会立刻读取
 *    local().getAll() 并推送到 XposedService 的远程偏好；若异步落盘，
 *    推送的可能是旧快照。
 * 3. 每个 key 必须通过 [PrivacyRules.settingKey] 白名单，否则同步时被静默丢弃。
 *
 * 这里刻意不持有任何 Hook 状态：界面只负责读写布尔值，Hook 行为完全由
 * Java 侧的 ModuleHook / Rules 决定，因此重写界面不会改变任何已有功能。
 */
@Stable
class ConfigBridge(context: Context) {

    private val settingsApp = context.applicationContext as? SettingsApp

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(Rules.PREFS, Context.MODE_PRIVATE)

    /** 每个读取开关的组合直接订阅对应值，保存成功后才发布变更。 */
    private val state = mutableStateMapOf<String, Boolean>()
    private val ints = mutableStateMapOf<String, Int>()

    init {
        val saved = SettingsSnapshot(prefs.all)
        state.putAll(defaultState())
        state.putAll(saved.flags)
        ints.putAll(saved.ints)
        if (!prefs.contains("glass_global_material") &&
            (saved.flags["glass_global_store_liquid"] == true || saved.flags["glass_global_mine_liquid"] == true)
        ) {
            ints["glass_global_material"] = 1
        }
    }

    private fun defaultState(): Map<String, Boolean> =
        (Catalog.allToggleKeys + STARTUP_KEYS).associateWith(Catalog::defaultOn)

    /** 读整型参数；没存过就用 Rules 里的缺省值。 */
    fun getInt(key: String): Int = ints[key] ?: Rules.intDefault(key)

    /**
     * 写整型参数。
     *
     * 与布尔一样走 commit()：SettingsApp.sync() 会立刻读 prefs 推送，
     * 用 apply() 可能把旧值推上去。
     * 越界值按 Rules 的区间钳制，避免滑块溢出写进宿主。
     */
    fun setInt(key: String, value: Int): Boolean = setInts(mapOf(key to value))

    /** 试调只提交发生变化的参数。旧版贴底开关在切换样式时一起迁移。 */
    fun setInts(values: Map<String, Int>): Boolean {
        val changes = mutableMapOf<String, Int>()
        val legacyDocked = get("glass_bottom_bar_docked")
        for ((key, value) in values) {
            if (!PrivacyRules.isIntKey(key)) return false
            val clamped = Rules.clampInt(key, value)
            val current = if (key == "glass_bar_style" && legacyDocked) 1 else getInt(key)
            if (clamped != current) changes[key] = clamped
        }
        if (changes.isEmpty()) return true
        val editor = prefs.edit()
        for ((key, value) in changes) editor.putInt(key, value)
        val migrateDocked = "glass_bar_style" in changes && legacyDocked
        val legacyLiquid = state["glass_global_store_liquid"] == true || state["glass_global_mine_liquid"] == true
        val migrateLiquid = "glass_global_material" in changes && legacyLiquid
        if (migrateDocked) editor.putBoolean("glass_bottom_bar_floating", true).putBoolean("glass_bottom_bar_docked", false)
        if (migrateLiquid) editor.putBoolean("glass_global_store_liquid", false).putBoolean("glass_global_mine_liquid", false)
        val ok = editor.commit()
        if (ok) Snapshot.withMutableSnapshot {
            ints.putAll(changes)
            if (migrateDocked) { state["glass_bottom_bar_floating"] = true; state["glass_bottom_bar_docked"] = false }
            if (migrateLiquid) { state["glass_global_store_liquid"] = false; state["glass_global_mine_liquid"] = false }
        }
        if (ok) settingsApp?.sync()
        return ok
    }

    /** 读取布尔项，缺省值来自 [Catalog.defaultOn]（与 Java 侧 Rules.defaultOn 一致）。 */
    fun get(key: String): Boolean = state[key] ?: Catalog.defaultOn(key)

    /** 写入布尔项。返回是否成功落盘。 */
    fun set(key: String, value: Boolean): Boolean {
        // 桌面图标占位项由 LauncherIconBridge 管理，不写入模块偏好。
        if (!PrivacyRules.settingKey(key) || PrivacyRules.isIntKey(key)) return false
        val others = if (value) Catalog.mutexOf(key).filter(::get) else emptyList()
        val migrateDocked = key == "glass_bottom_bar_floating" && get("glass_bottom_bar_docked")
        val editor = prefs.edit().putBoolean(key, value)
        for (other in others) editor.putBoolean(other, false)
        if (migrateDocked) {
            // Migrate legacy docked-only switch seamlessly into the single master switch + style=1.
            editor.putBoolean("glass_bottom_bar_docked", false)
            if (value) editor.putInt("glass_bar_style", 1)
        }
        val ok = editor.commit()
        if (ok) Snapshot.withMutableSnapshot {
            state[key] = value
            for (other in others) state[other] = false
            if (migrateDocked) {
                state["glass_bottom_bar_docked"] = false
                if (value) ints["glass_bar_style"] = 1
            }
        }
        return ok
    }

    /**
     * 默认启动页是单选：开启一项必须关闭其余项。
     * 空列表表示「自动（避开隐藏入口）」。
     */
    fun setStartupTab(preferredKey: String?): Boolean {
        if (preferredKey != null && preferredKey !in STARTUP_KEYS) return false
        val editor = prefs.edit()
        for (k in STARTUP_KEYS) editor.remove(k)
        if (preferredKey != null) editor.putBoolean(preferredKey, true)
        val ok = editor.commit()
        if (ok) Snapshot.withMutableSnapshot {
            for (key in STARTUP_KEYS) state[key] = key == preferredKey
        }
        return ok
    }

    fun startupTab(): String? = STARTUP_KEYS.firstOrNull { state[it] == true }

    /**
     * 把当前布尔项推送到框架。复用 Java 侧 [SettingsApp.sync]，不重复实现
     * XposedService 交互逻辑。
     */
    fun syncToFramework(app: SettingsApp) {
        app.sync()
    }

    /**
     * 关闭全部定制：清空偏好，显式关闭独立入口。
     * 行为与原 SettingsActivity 的「关闭全部定制」完全一致。
     */
    fun resetAll(): Boolean {
        val ok = prefs.edit()
            .clear()
            .putBoolean("in_app_entry", false)
            .putBoolean("book_download", false)
            .putBoolean("hide_reader_live_popup", false)
            .commit()
        if (ok) {
            Snapshot.withMutableSnapshot {
                state.clear()
                ints.clear()
                state.putAll(defaultState())
                state["in_app_entry"] = false
                state["book_download"] = false
                state["hide_reader_live_popup"] = false
            }
        }
        return ok
    }

    /** 导出全部已保存键值，用于「配置同步状态」对话框。 */
    fun snapshot(): Map<String, Boolean> =
        prefs.all.entries
            .filter { PrivacyRules.settingKey(it.key) && it.value is Boolean }
            .associate { it.key to (it.value as Boolean) }

    /** 导出当前配置为 JSON 备份文本（自动迁移旧贴底开关，不含未登记键）。 */
    fun exportBackupJson(): String {
        val snap = SettingsSnapshot(prefs.all)
        return SettingsBackup.encode(snap.flags, snap.ints)
    }

    /** 将独立分类下的开关全部开启或全部关闭，一次 commit 并同步。 */
    fun setCategoryAll(keys: List<String>, enabled: Boolean): Boolean {
        val valid = keys.filter { PrivacyRules.settingKey(it) && !PrivacyRules.isIntKey(it) }
        if (valid.isEmpty()) return true
        val editor = prefs.edit()
        for (k in valid) editor.putBoolean(k, enabled)
        val ok = editor.commit()
        if (ok) Snapshot.withMutableSnapshot {
            for (k in valid) state[k] = enabled
        }
        if (ok) settingsApp?.sync()
        return ok
    }

    /** 全部可见项（94 开关 + 8 参数）中与默认值不同的键。 */
    fun changedToggles(): List<String> =
        (Catalog.customizationKeys + listOf("enabled", "debug", "trace_ab") + STARTUP_KEYS)
            .distinct()
            .filter { get(it) != Catalog.defaultOn(it) }

    fun changedInts(): List<String> =
        Catalog.featureIntKeys.filter { getInt(it) != Rules.intDefault(it) }

    fun changedTotal(): Int = changedToggles().size + changedInts().size

    /** 预览导入备份将带来的实际变动项数。 */
    fun diffBackup(result: SettingsBackup.Result): SettingsBackup.Diff {
        val snap = SettingsSnapshot(prefs.all)
        return SettingsBackup.diff(snap.flags, snap.ints, result)
    }

    /** 已写入模块偏好的键总数（用于健康自检，不含默认值推导）。 */
    fun storedKeyCount(): Int = prefs.all.size

    /** 原子导入经过白名单校验和区间钳制的配置备份并立即同步。 */
    fun importBackup(result: SettingsBackup.Result): Boolean {
        val editor = prefs.edit().putBoolean("glass_bottom_bar_docked", false)
        for ((k, v) in result.flags) editor.putBoolean(k, v)
        for ((k, v) in result.ints) editor.putInt(k, v)
        val ok = editor.commit()
        if (ok) Snapshot.withMutableSnapshot {
            state["glass_bottom_bar_docked"] = false
            for ((k, v) in result.flags) state[k] = v
            for ((k, v) in result.ints) ints[k] = v
        }
        if (ok) settingsApp?.sync()
        return ok
    }

    companion object {
        val STARTUP_KEYS = listOf(
            "start_store", "start_series", "start_earn", "start_shelf", "start_mine",
        )
    }
}
