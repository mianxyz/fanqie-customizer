package io.github.mianxyz.fanqiecustomizer

/** Only the native floating editor root on the main activity is a shortcut target. */
object PostShortcutRules {
    const val KEY: String = "hide_post_float"
    const val MAIN: String = "com.dragon.read.pages.main.MainFragmentActivity"
    const val ROOT: String = "dd5.o"

    @JvmStatic
    fun suppress(enabled: Boolean, activity: String?, view: String?): Boolean =
        enabled && MAIN == activity && ROOT == view

    @JvmStatic
    fun visibility(enabled: Boolean, activity: String?, view: String?, requested: Int): Int =
        if (suppress(enabled, activity, view)) 8 else requested
}
