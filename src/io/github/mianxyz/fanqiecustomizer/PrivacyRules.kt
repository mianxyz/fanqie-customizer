package io.github.mianxyz.fanqiecustomizer

/** Keep diagnostic and preference keys limited to names defined by this module. */
object PrivacyRules {
    @JvmStatic
    fun errorType(error: Throwable?): String {
        if (error == null) return "UnknownError"
        // Do not log Throwable.toString, messages, causes' messages or stack traces.
        // A bounded walk also handles unusual cyclic cause chains.
        var cur: Throwable = error
        var i = 0
        while (i < 8 && cur.cause != null && cur.cause !== cur) {
            cur = cur.cause!!
            i++
        }
        return cur.javaClass.simpleName
    }

    @JvmStatic
    fun knownConfigName(name: String?): Boolean = when (name) {
        "reader_hiden_audio_btn_v561",
        "new_post_bookstore_entrance_config_v717",
        "bookshelf_unfold_config_v685",
        "key_check_book_status",
        "key_show_reward_entrance_latest_chapter" -> true
        else -> false
    }

    /** 是否为受管的整型参数键（滑块）。供 Kotlin 侧 ConfigBridge 使用。 */
    @JvmStatic
    fun isIntKey(key: String?): Boolean = Rules.isIntKey(key)

    // Construct only on the first preference lookup. The registry is fixed for this APK.
    private object Settings {
        val KEYS: Set<String> = HashSet(Rules.allSettingKeys().asList())
    }

    @JvmStatic
    fun settingKey(key: String?): Boolean = key != null && Settings.KEYS.contains(key)
}
