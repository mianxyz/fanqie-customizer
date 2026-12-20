package io.github.mianxyz.fanqiecustomizer

/** Advertising popup allowlist; unrelated dialogs keep their normal behavior. */
object ReaderAdRules {
    @JvmStatic
    fun adPopup(name: String?): Boolean =
        name == "not_standard_ad_dialog" || name == "marketing_task_dialog" ||
            name == "marketing_task_dialog_p0" || name == "watch_video_for_no_ad_dialog" ||
            name == "bookmall_ad_popup" || name == "live_streaming_top_banner"

    @JvmStatic
    fun blockLivePromotion(enabled: Boolean, ownerClass: String?, readerVisible: Boolean): Boolean =
        enabled && (BookRules.isReaderPage(ownerClass) || readerVisible)

    @JvmStatic
    fun adWindow(className: String?): Boolean = className == "lh.a" || className == "mb3.b"

    @JvmStatic
    fun blockAdWindow(enabled: Boolean, ownerClass: String?, readerVisible: Boolean, className: String?): Boolean =
        blockLivePromotion(enabled, ownerClass, readerVisible) && adWindow(className)

    @JvmStatic
    fun livePlayer(name: String?): Boolean = name == "com.dragon.read.plugin.live.XsLivePlayerActivity"

    @JvmStatic
    fun blockLiveLaunch(
        enabled: Boolean,
        liveGuard: Boolean,
        ownerClass: String?,
        readerVisible: Boolean,
        targetClass: String?
    ): Boolean = liveGuard && livePlayer(targetClass) && blockLivePromotion(enabled, ownerClass, readerVisible)

    @JvmStatic
    fun blockLiveTransition(
        enabled: Boolean,
        liveGuard: Boolean,
        lastPage: String?,
        sinceReaderPaused: Long,
        targetClass: String?
    ): Boolean = enabled && liveGuard && livePlayer(targetClass) && BookRules.isReaderPage(lastPage) &&
        sinceReaderPaused in 0..1500

    @JvmStatic
    fun blockDynamicPage(enabled: Boolean, ownerClass: String?): Boolean =
        enabled && BookRules.isReaderPage(ownerClass)

    @JvmStatic
    fun adExitTitle(title: String?): Boolean =
        title != null && title.contains("关闭广告") && title.contains("退出")

    @JvmStatic
    fun blockPopup(enabled: Boolean, ownerClass: String?, readerVisible: Boolean, name: String?): Boolean =
        enabled && (BookRules.isReaderPage(ownerClass) || readerVisible) && adPopup(name)
}
