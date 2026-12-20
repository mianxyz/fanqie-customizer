package io.github.mianxyz.fanqiecustomizer

/** Resolve a startup destination against the actual server-provided bottom tabs. */
object StartupTabRules {
    @JvmField
    val KEYS: Array<String> = arrayOf("start_store", "start_series", "start_earn", "start_shelf", "start_mine")

    @JvmField
    val TYPES: Array<String> = arrayOf("BookStore", "VideoSeriesFeedTab", "LuckyBenefit", "BookShelf", "MyProfile")

    private val INTERNAL_MAIN = Regex("(?i)^(?:dragon1967|sslocal)://main/?(?:\\?[^#]*)?(?:#.*)?$")

    @JvmStatic
    fun preferred(values: Map<String, *>): String? {
        for (i in KEYS.indices) if (values[KEYS[i]] == true) return TYPES[i]
        return null
    }

    @JvmStatic
    fun internalMain(data: String?): Boolean = data != null && INTERNAL_MAIN.matches(data)

    @JvmStatic
    fun normalEntry(
        restored: Boolean,
        action: String?,
        data: String?,
        tabName: String?,
        numericTarget: Int?
    ): Boolean {
        if (restored || (data != null && !internalMain(data)) ||
            (action != null && action != "android.intent.action.MAIN")
        ) return false
        // AppNavigator.h supplies bookmall even for an ordinary startup. Other names are explicit routes.
        val trimmed = tabName?.trim()
        if (!trimmed.isNullOrEmpty() && !trimmed.equals("bookmall", ignoreCase = true)) return false
        return numericTarget == null || numericTarget == 0
    }

    @JvmStatic
    fun choose(
        enabled: Boolean,
        preferred: String?,
        actual: List<String?>?,
        hidden: Set<String>,
        original: String?
    ): String? {
        if (!enabled || actual.isNullOrEmpty()) return original
        val visible = ArrayList<String>()
        for (name in actual) if (name != null && !hidden.contains(name)) visible.add(name)
        // Match the bottom-bar guard if a server subset happens to contain only hidden tabs.
        if (visible.isEmpty()) return actual[0]
        if (preferred != null && visible.contains(preferred)) return preferred
        if (original != null && visible.contains(original)) return original
        return visible[0]
    }
}
