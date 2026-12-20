package io.github.mianxyz.fanqiecustomizer

/** One read per sync. Keep absent flags absent and supply every slider's effective value. */
class SettingsSnapshot(saved: Map<String, *>) {
    @JvmField
    val flags: MutableMap<String, Boolean> = HashMap()

    @JvmField
    val ints: MutableMap<String, Int> = HashMap()

    init {
        for ((key, value) in saved) {
            if (!PrivacyRules.settingKey(key)) continue
            if (Rules.isIntKey(key)) {
                if (value is Int) ints[key] = Rules.clampInt(key, value)
            } else if (value is Boolean) {
                flags[key] = value
            }
        }
        for (key in Rules.INT_KEYS) {
            if (!ints.containsKey(key)) ints[key] = Rules.intDefault(key)
        }
    }
}
