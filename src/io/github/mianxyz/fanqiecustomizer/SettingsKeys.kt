package io.github.mianxyz.fanqiecustomizer

import android.content.SharedPreferences
import android.os.Bundle

/**
 * [SettingsProvider] 与 [SettingsResponder] 共用的序列化。
 * 只导出 prefs 里确实存在的受管键，绝不拿 [Rules.defaultOn] 补齐。
 */
object SettingsKeys {
    /** 只导出宿主 prefs 里确实存在的受管键（布尔 + 整型）；空表表示「这里没有配置」。 */
    @JvmStatic
    fun dump(prefs: SharedPreferences?): Bundle {
        val reply = Bundle()
        if (prefs == null) return reply
        val all: Map<String, *> = try {
            prefs.all
        } catch (_: Throwable) {
            return reply
        }
        for ((key, value) in all) {
            if (!PrivacyRules.settingKey(key)) continue
            if (value is Boolean) {
                reply.putBoolean(key, value)
            } else if (value is Int && Rules.isIntKey(key)) {
                reply.putInt(key, value)
            }
        }
        return reply
    }

    /** 收集布尔配置。 */
    @JvmStatic
    fun collect(extras: Bundle?, target: MutableMap<String, Boolean>?) {
        if (extras == null || target == null) return
        for (key in extras.keySet()) {
            if (Rules.isIntKey(key)) continue
            val value = accept(key, extras.getBoolean(key))
            if (value != null) target[key] = value
        }
    }

    /** 收集整型参数。缺省值由调用方按 [Rules.intDefault] 补齐。 */
    @JvmStatic
    fun collectInts(extras: Bundle?, target: MutableMap<String, Int>?) {
        if (extras == null || target == null) return
        for (key in extras.keySet()) {
            if (!Rules.isIntKey(key)) continue
            val value = extras.getInt(key, Rules.intDefault(key))
            val accepted = acceptInt(key, value)
            if (accepted != null) target[key] = accepted
        }
    }

    /** 单键过滤规则（与 Android 类型解耦，便于单元测试）。 */
    @JvmStatic
    fun accept(key: String?, value: Boolean): Boolean? =
        if (!PrivacyRules.settingKey(key)) null else value

    /** 整型键的过滤与范围钳制；非整型键返回 null。 */
    @JvmStatic
    fun acceptInt(key: String?, value: Int): Int? =
        if (!Rules.isIntKey(key)) null else clamp(key, value)

    /** 把滑块值钳到合法区间；委托 Rules，保持唯一事实来源。 */
    @JvmStatic
    fun clamp(key: String?, value: Int): Int = if (key == null) value else Rules.clampInt(key, value)

    /** 把旧单一底栏开关迁移成两个新样式键。 */
    @JvmStatic
    fun migrate(values: MutableMap<String, Boolean>?) {
        if (values == null) return
        val legacy = values.remove(Rules.LEGACY_GLASS_BAR)
        if (legacy == null || !legacy) return
        if (!values.containsKey("glass_bottom_bar_floating") &&
            !values.containsKey("glass_bottom_bar_docked")
        ) {
            values["glass_bottom_bar_docked"] = true
        }
    }

    @JvmStatic
    fun hasUserConfig(values: Map<String, Boolean>?): Boolean =
        values != null && values.containsKey("enabled")
}
