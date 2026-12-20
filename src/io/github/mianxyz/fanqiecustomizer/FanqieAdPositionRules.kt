package io.github.mianxyz.fanqiecustomizer

/**
 * Passive ad-position filtering rules and verified per-build ad-gate targets.
 *
 * Adapted from afwfv/FanqieHook (Copyright (c) 2026 afwfv, MIT License),
 * commit 9f964049ede7e8f10c93f23e2802b9db4502e470:
 * app/src/main/java/dev/operit/fanqiehook/hooks/AdHooks.kt.
 * See docs/licenses/LICENSE-MIT-FANQIEHOOK.txt and docs/THIRD_PARTY_NOTICES.md.
 */
object FanqieAdPositionRules {
    /** Known passively displayed ad slots (22 from FanqieHook + 3 verified in CN 7.5.1.17 vk3.a). */
    @JvmField
    val PASSIVE_POSITIONS: Set<String> = setOf(
        "splash_ad",
        "page_front_ad",
        "page_middle_ad",
        "page_end_ad",
        "reader_banner",
        "reader_text_link_ad",
        "reader_disconnected_ad",
        "reader_ad_for_sati",
        "video_reader_ad",
        "series_pause_ad",
        "comment_list_ad",
        "series_comment_ad",
        "story_ad",
        "creator_ad",
        "processed_ad",
        "landscape_short_series_ad",
        "landscape_short_series_pause_ad",
        "short_series_ad",
        "short_series_banner",
        "audio_info_flow_ad",
        "audio_patch_ad",
        "recommend_video",
        "intelligence_ad",
        "play_end_patch_ad",
        "screen_off_ad"
    )

    /** User-initiated reward / coin video positions preserved verbatim. */
    @JvmField
    val PRESERVED_POSITIONS: Set<String> = setOf(
        "reader_gold_coin_popup",
        "video_tts_ad",
        "video_voice_ad",
        "video_reward_gift_ad",
        "video_reader_end_urge_update",
        "gold_coin_reward_box_other",
        "gold_coin_reward_box_welfare",
        "gold_coin_reward_dialog_ad_audio_page",
        "gold_coin_reward_dialog_ad_general",
        "gold_coin_reward_dialog_ad_open_treasure",
        "video_gold_coin_reward_dialog_audio_page",
        "video_gold_coin_reward_dialog_general",
        "video_gold_coin_reward_dialog_open_treasure",
        "listen_coin",
        "video_coin_ad",
        "video_chapter_front",
        "video_chapter_middle",
        "video_book_download",
        "video_comic_book_download",
        "video_reader_ad_free_dialog",
        "video_reader_auto_page_turn",
        "video_reader_offline_reading",
        "video_reading_latest_chapter",
        "video_short_story"
    )

    @JvmStatic
    fun classify(position: String?): String = when {
        position != null && PRESERVED_POSITIONS.contains(position) -> "reward"
        position == "splash_ad" -> "splash"
        position != null && PASSIVE_POSITIONS.contains(position) -> "passive"
        else -> "unnamed"
    }

    @JvmStatic
    fun shouldBlock(master: Boolean, hideReaderAds: Boolean, hideSplashAd: Boolean, position: String?): Boolean {
        if (!master) return false
        if (position != null && PRESERVED_POSITIONS.contains(position)) return false
        return if (position == "splash_ad") hideSplashAd else hideReaderAds
    }

    /** DEX-verified NsAdConfigManagerApi implementation class per package and versionCode. */
    @JvmStatic
    fun adConfigImpl(pkg: String?, code: Long): String? {
        if (Rules.TARGET != pkg) return null
        return when (code) {
            73932L -> "eg3.a"
            74732L -> "tj3.a"
            74932L -> "ck3.a"
            75117L -> "vk3.a"
            else -> null
        }
    }

    /** DEX-verified ExperimentUtil static getter reading SeriesAdConfig.enableMultiSeriesFlowAd. */
    @JvmStatic
    fun seriesFlowMethod(pkg: String?, code: Long): String? {
        if (Rules.TARGET != pkg) return null
        return when (code) {
            73932L -> "p"
            74732L, 74932L, 75117L -> "q"
            else -> null
        }
    }

    /** DEX-verified ExperimentUtil static getter reading ShortSeriesLandscapeInsertAdConfig.landscapeInsertAdEnable. */
    @JvmStatic
    fun landscapeInsertMethod(pkg: String?, code: Long): String? {
        if (Rules.TARGET != pkg) return null
        return when (code) {
            73932L -> "s0"
            74732L -> "y0"
            74932L -> "z0"
            75117L -> "E0"
            else -> null
        }
    }
}
