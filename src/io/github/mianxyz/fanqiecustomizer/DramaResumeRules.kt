package io.github.mianxyz.fanqiecustomizer

/** The automatic history pendant and explicit background player use different native modes. */
object DramaResumeRules {
    const val KEY: String = "hide_drama_resume"
    const val MAIN: String = "com.dragon.read.pages.main.MainFragmentActivity"

    @JvmStatic
    fun automatic(enabled: Boolean, video: Boolean, playerMode: Boolean): Boolean =
        enabled && video && !playerMode

    @JvmStatic
    fun attach(enabled: Boolean, video: Boolean, playerMode: Boolean, activity: String?): Boolean =
        MAIN == activity && automatic(enabled, video, playerMode)
}
