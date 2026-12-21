package io.github.mianxyz.fanqiecustomizer

import java.util.Collections

object Rules {
    const val PACKAGE = "io.github.mianxyz.fanqiecustomizer"
    const val TARGET = "com.dragon.read"

    /**
     * Google Play 海外版包名。
     *
     * 它不是国内版的换皮分发：独立包名、独立签名、独立类表。
     * 但已用四个版本的 Play APK 逐个核对，本模块依赖的 8 个关键类
     * （SplashActivity、AttributionManager、NewBookMallFragment、
     * FanqieMineFragmentV2、ReaderAdManager、PopProxy、
     * NsUtilsDependImpl、OpeningScreenADActivity）全部存在且同名，
     * 稳定入口存在仅说明可探测；精确类/方法/字段/资源由 HostSymbols 按包名与版本独立解析。
     */
    const val TARGET_PLAY = "com.dragon.read.oversea.gp"

    /** 本模块适配的全部宿主包名。 */
    @JvmField val TARGET_PACKAGES = arrayOf(TARGET, TARGET_PLAY)

    /** 是否为受支持的宿主包名。 */
    @JvmStatic
    fun isTargetPackage(name: String?): Boolean {
        if (name == null) return false
        for (pkg in TARGET_PACKAGES) if (pkg == name) return true
        return false
    }

    const val PREFS = "settings"

    /**
     * 整型参数键（滑块）。与布尔开关分开管理：
     * 布尔走 EXTRA_KEYS，整型走 INT_KEYS，两者共用同一条同步通道。
     */
    @JvmField val INT_KEYS = arrayOf(
        "glass_bar_alpha",      // 底栏背景不透明度 10..90（百分比）
        "glass_bar_blur",       // 模糊强度档 0..2
        "glass_bar_corner",     // 悬浮圆角 dp 0..36（0 = 纯直角矩形）
        "glass_bar_margin",     // 悬浮左右边距 dp 0..32
        "glass_bar_bottom",     // 悬浮底部间距 dp 0..40
        "glass_bar_style",
        "glass_bar_bounce",     // 液态弹性 0..100
        "glass_bar_width",      // 悬浮底栏宽度百分比 50..100
        "glass_bar_icon_size",  // 底栏图标大小 dp 16..32
        "reader_margin_horizontal", // 阅读页左右额外边距 dp 0..48
        "reader_margin_vertical",   // 阅读页上下额外边距 dp 0..48
        "reader_line_space",        // 阅读页行距缩放 % 70..220
        "reader_para_space",        // 阅读页段距缩放 % 0..300
        "host_theme_day_primary",   // 日间主色调 RGB，-1 为默认
        "host_theme_day_accent",    // 日间强调色 RGB，-1 为默认
        "host_theme_day_bg",        // 日间背景色 RGB，-1 为默认
        "host_theme_day_bar",       // 日间底栏色 RGB，-1 为默认
        "host_theme_night_primary", // 夜间主色调 RGB，-1 为默认
        "host_theme_night_accent",  // 夜间强调色 RGB，-1 为默认
        "host_theme_night_bg",      // 夜间背景色 RGB，-1 为默认
        "host_theme_night_bar",     // 夜间底栏色 RGB，-1 为默认
        "host_theme_day_square_accent",   // 日间书荒广场强调色 RGB，-1 为跟随强调色
        "host_theme_day_square_bg",       // 日间书荒广场背景色 RGB，-1 为跟随背景色
        "host_theme_night_square_accent", // 夜间书荒广场强调色 RGB，-1 为跟随强调色
        "host_theme_night_square_bg",     // 夜间书荒广场背景色 RGB，-1 为跟随背景色
        "glass_rank_style",               // 推荐榜玻璃风格 0=极光氛围 1=书封取色 2=晶透液态
        "glass_rank_radius",              // 推荐榜圆角 dp 0..32
        "glass_rank_mist",                // 推荐榜白雾遮罩浓度 % 0..95
        "glass_rank_blur",                // 推荐榜书封晕染强度 dp 12..64
        "glass_rank_saturation",          // 推荐榜书封色彩饱和度 % 60..220
        "glass_rank_rim",                 // 推荐榜高光描边强度 % 0..100
        "glass_rank_sheen",               // 推荐榜顶部光泽亮度 % 0..100
        "glass_global_material",          // 全局面板组件材质 0=磨砂 1=液态
        "glass_global_mist",              // 全局面板雾面浓度 % 10..95
        "glass_global_blur"               // 全局面板模糊强度 0=轻 1=标准 2=强
    )

    /**
     * 已退役的旧键。只用于把老配置平滑迁移到新键，**不进任何导出列表**。
     *
     * glass_bottom_bar 是 5.3.5 及更早版本的单一底栏开关，
     * 现在拆成 floating / docked 两个互斥样式。
     */
    const val LEGACY_GLASS_BAR = "glass_bottom_bar"

    /** 整型参数默认值，顺序与 INT_KEYS 一致。 */
    @JvmField val INT_DEFAULTS = intArrayOf(
        55, 1, 24, 12, 16, 0, 50, 100, 22,
        0, 0, 100, 100,
        -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1,
        1, 16, 55, 40, 160, 65, 60,
        0, 55, 1
    )

    @JvmStatic
    fun intDefault(key: String?): Int {
        for (i in INT_KEYS.indices) if (INT_KEYS[i] == key) return INT_DEFAULTS[i]
        return 0
    }

    @JvmStatic
    fun isIntKey(key: String?): Boolean {
        if (key == null) return false
        for (k in INT_KEYS) if (k == key) return true
        return false
    }

    /**
     * 把滑块值钳到该键的合法区间。
     *
     * 与 SettingsKeys.clamp 同源：GUI 侧写入前钳一次，
     * 宿主侧读取时再钳一次——两边都做，避免任何一侧漏掉越界值。
     */
    @JvmStatic
    fun clampInt(key: String, value: Int): Int = when (key) {
        "glass_bar_alpha" -> value.coerceIn(10, 90)
        "glass_bar_blur" -> value.coerceIn(0, 2)
        "glass_bar_corner" -> value.coerceIn(0, 36)
        "glass_bar_margin" -> value.coerceIn(0, 32)
        "glass_bar_bottom" -> value.coerceIn(0, 40)
        "glass_bar_style" -> value.coerceIn(0, 3)
        "glass_bar_bounce" -> value.coerceIn(0, 100)
        "glass_bar_width" -> value.coerceIn(50, 100)
        "glass_bar_icon_size" -> value.coerceIn(16, 32)
        "reader_margin_horizontal" -> value.coerceIn(0, 48)
        "reader_margin_vertical" -> value.coerceIn(0, 48)
        "reader_line_space" -> value.coerceIn(70, 220)
        "reader_para_space" -> value.coerceIn(0, 300)
        "host_theme_day_primary", "host_theme_day_accent", "host_theme_day_bg", "host_theme_day_bar",
        "host_theme_night_primary", "host_theme_night_accent", "host_theme_night_bg", "host_theme_night_bar",
        "host_theme_day_square_accent", "host_theme_day_square_bg",
        "host_theme_night_square_accent", "host_theme_night_square_bg" ->
            HostThemeRules.clampColor(value)
        "glass_rank_style" -> value.coerceIn(0, 2)
        "glass_rank_radius" -> value.coerceIn(0, 32)
        "glass_rank_mist" -> value.coerceIn(0, 95)
        "glass_rank_blur" -> value.coerceIn(12, 64)
        "glass_rank_saturation" -> value.coerceIn(60, 220)
        "glass_rank_rim" -> value.coerceIn(0, 100)
        "glass_rank_sheen" -> value.coerceIn(0, 100)
        "glass_global_material" -> value.coerceIn(0, 1)
        "glass_global_mist" -> value.coerceIn(10, 95)
        "glass_global_blur" -> value.coerceIn(0, 2)
        else -> value
    }

    @JvmField val EXTRA_KEYS = arrayOf(
        "enabled", "in_app_entry", "book_download", "debug", "trace_ab", "local_vip",
        "hide_welfare_float", "hide_post_float", "hide_drama_resume", "auto_expand_shelf", "hide_coin",
        "hide_reader_video_entry", "hide_reader_audio", "reader_custom_layout",
        "hide_banner", "hide_reader_ads", "hide_reader_live_popup", "hide_splash_ad", "hide_games",
        "hide_status_bar",
        "unlimited_listen", "unlimited_autoread", "local_book_online_tts",
        "hide_search_bar", "hide_widget_prompt",
        "glass_bottom_bar_swipe", "glass_bar_legacy_icons", "glass_bar_icons_only",
        "glass_bottom_bar_floating", "glass_bottom_bar_docked", "glass_top_bar", "refresh_confirm",
        "hide_income", "hide_frequent_games", "show_book_id", "book_id_search",
        "force_open_removed", "raw_read_counts", "hide_update_popup", "hide_push_prompt", "hide_coupon_popup",
        "glass_global_enabled", "glass_global_card_text", "glass_global_panels", "glass_global_rank_cover",
        "glass_global_store_liquid", "glass_global_mine_liquid", "rank_equal_columns", "glass_rank_edge_feather",
        "host_theme_enabled"
    )

    const val LOG_GUIDE =
        "开启模块中的‘输出命中日志’，确认配置已同步。强行停止并重新打开番茄，在问题页面复现后，进入 LSPosed → 日志 → 模块日志，导出并保存日志。\n\n日志可能包含个人信息，分享前请检查并遮盖敏感内容。"

    /** 国内版版本列表。跨发行版判断必须包含包名。 */
    @JvmField val SUPPORTED_VERSION_CODES = longArrayOf(73932L, 74132L, 74332L, 74532L, 74732L, 74932L, 75117L)
    @JvmField val SUPPORTED_VERSION_NAMES = arrayOf("7.3.9.32", "7.4.1.32", "7.4.3.32", "7.4.5.32", "7.4.7.32", "7.4.9.32", "7.5.1.17")

    @JvmStatic
    fun supportedPackage(pkg: String?, code: Long): Boolean =
        (TARGET == pkg && code == 73932L) || HostSymbolData.index(pkg, code) >= 0

    @JvmStatic
    fun supported(versionCode: Long, versionName: String?): Boolean {
        for (code in SUPPORTED_VERSION_CODES) if (code == versionCode) return true
        return false
    }

    @JvmField val TAB_KEYS = arrayOf("hide_store", "hide_series", "hide_earn", "hide_shelf", "hide_mine")
    @JvmField val TAB_LABELS = arrayOf("书城", "短剧", "赚钱", "书架", "我的")
    @JvmField val CHANNEL_LABELS = arrayOf("推荐", "小说", "听书", "看剧", "经典", "短篇", "视频", "知识", "漫画", "新书", "商城")
    @JvmField val CHANNEL_KEYS = arrayOf(
        "channel_recommend", "channel_novel", "channel_audio", "channel_drama", "channel_classic",
        "channel_story", "channel_video", "channel_knowledge", "channel_comic", "channel_new", "channel_shop"
    )
    @JvmField val MINE_LABELS = arrayOf(
        "我的订单", "浏览记录", "我的消息", "创作中心", "我的预约", "我的点赞", "我的下载", "游戏中心",
        "反馈与帮助", "会员中心", "商城", "我的催更", "视频创作", "兴趣偏好", "我的笔记", "看过的人",
        "番茄指南", "我的钱包", "活动中心", "我的公益"
    )
    @JvmField val MINE_KEYS = arrayOf(
        "mine_order", "mine_history", "mine_message", "mine_creator", "mine_reservation", "mine_like",
        "mine_download", "mine_game", "mine_help", "mine_vip", "mine_shop", "mine_urge_update",
        "phone_video_creation", "phone_interest", "phone_notes", "phone_seen_people", "phone_guide",
        "phone_wallet", "phone_activity", "phone_public_welfare"
    )

    /**
     * 全部受管开关键名（三组 + 启动页 + 平板 + 分组外）。
     * 后备通道与内容提供者按此列表导出，顺序不影响语义。
     * 只影响本模块自己界面外观的键（glass_level）刻意不在其中。
     */
    @JvmStatic
    fun allSettingKeys(): Array<String> {
        val keys = ArrayList<String>()
        Collections.addAll(keys, *TAB_KEYS)
        Collections.addAll(keys, *CHANNEL_KEYS)
        Collections.addAll(keys, *MINE_KEYS)
        Collections.addAll(keys, *StartupTabRules.KEYS)
        Collections.addAll(keys, *TabletRules.KEYS)
        Collections.addAll(keys, *EXTRA_KEYS)
        Collections.addAll(keys, *INT_KEYS)
        return keys.toTypedArray()
    }

    @JvmStatic
    fun defaultOn(key: String?): Boolean =
        key == "in_app_entry" || key == "book_download" ||
            key == "glass_global_card_text" || key == "glass_global_panels"

    @JvmStatic
    fun tabKey(name: String?): String? = when (name) {
        "BookStore" -> "hide_store"
        "LuckyBenefit" -> "hide_earn"
        "Bookshelf", "BookShelf" -> "hide_shelf"
        "MyProfile" -> "hide_mine"
        "VideoSeriesFeedTab" -> "hide_series"
        else -> null
    }

    @JvmStatic
    fun allTabsHidden(values: Map<String, *>): Boolean {
        for (key in TAB_KEYS) if (java.lang.Boolean.TRUE != values[key]) return false
        return true
    }

    @JvmStatic
    fun allChannelsHidden(values: Map<String, *>): Boolean {
        for (key in CHANNEL_KEYS) if (java.lang.Boolean.TRUE != values[key]) return false
        return true
    }

    @JvmStatic
    fun channelKey(title: String?, type: Int): String? {
        if (title != null) {
            val trimmed = title.trim()
            for (i in CHANNEL_LABELS.indices) if (CHANNEL_LABELS[i] == trimmed) return CHANNEL_KEYS[i]
        }
        return when (type) {
            2 -> CHANNEL_KEYS[0]
            25 -> CHANNEL_KEYS[1]
            5 -> CHANNEL_KEYS[2]
            8, 17, 37, 38 -> CHANNEL_KEYS[3]
            11, 6 -> CHANNEL_KEYS[4]
            13 -> CHANNEL_KEYS[5]
            4, 16 -> CHANNEL_KEYS[6]
            7, 12 -> CHANNEL_KEYS[7]
            9, 32 -> CHANNEL_KEYS[8]
            3, 31 -> CHANNEL_KEYS[9]
            15 -> CHANNEL_KEYS[10]
            else -> null
        }
    }

    @JvmStatic
    fun menuKey(tablet: Boolean, title: String?, type: String?): String? {
        val key = mineKey(title, type)
        if (key != null && !key.startsWith("phone_") && key != "mine_urge_update") return key
        return TabletRules.layoutKey(tablet, title, type)
    }

    @JvmStatic
    fun mineKey(title: String?, type: String?): String? {
        val normalized = title?.replace('\u00a0', ' ')
        if (normalized != null) {
            val trimmed = normalized.trim()
            for (i in MINE_LABELS.indices) if (MINE_LABELS[i] == trimmed) return MINE_KEYS[i]
        }
        if (type == null) return null
        return when (type) {
            // CN 7.4.7.32, 7.4.9.32 and 7.5.1.17 use AD_ORDER for the untitled native mall card.
            // Named items were resolved above. Leave unknown labels and RPC orders alone.
            "AD_ORDER" -> if (HostSymbols.usesMallCard()) {
                if (normalized.isNullOrBlank()) "mine_shop" else null
            } else "mine_order"
            "MyOrder" -> if (HostSymbols.usesMallCard()) null else "mine_order"
            "ReadHistory", "ReadHistoryAll", "ReadHistoryVideo", "READING_HISTORY", "MINE_HISTORY_CARD" -> "mine_history"
            "MyMessage", "MY_MESSAGE" -> "mine_message"
            "WriterCenter", "CreatorCenter", "CreationCenter", "WRITER_CENTER", "CREATION_CENTER" -> "mine_creator"
            "VideoSubscribe", "VIDEO_BOOKING" -> "mine_reservation"
            "MyDigg", "DiggContent", "DiggVideo", "VIDEO_LIKE", "DIGG_CONTENT", "MINE_LIKE" -> "mine_like"
            "Download", "BOOK_DOWNLOAD" -> "mine_download"
            "GameCenter", "MINI_GAME" -> "mine_game"
            "FeedbackHelp", "FEEDBACK_AND_HELP" -> "mine_help"
            "MemberCenter", "VIP" -> "mine_vip"
            "MyUrge", "MY_URGE_UPDATE" -> "mine_urge_update"
            "GoldBalance", "POLARIS", "CREATION_INCOME" -> "hide_income"
            else -> null
        }
    }

    @JvmStatic
    fun viewRule(name: String): String? = when (name) {
        "com.bytedance.ug.sdk.kmp.novel.pendant.w",
        "com.bytedance.ug.sdk.kmp.novel.pendant.widget.InnerPendantView",
        "com.bytedance.ug.sdk.kmp.novel.pendant.widget.PendantHideView",
        "com.bytedance.ug.sdk.luckydog.task.tasktimer.view.LuckyCommonPendantView" -> "hide_welfare_float"
        "com.dragon.read.ad.banner.ui.BaseBannerView",
        "com.dragon.read.reader.extend.banner.BannerBackgroundView",
        "com.dragon.read.reader.extend.banner.CoverView" -> "hide_banner"
        "com.dragon.read.ad.brand.ui.BrandChapterFrontAdView",
        "com.dragon.read.ad.brand.ui.BrandChapterFrontTopView",
        "com.dragon.read.ad.cartoon.ui.CartoonCardAdView" -> "hide_reader_ads"
        "com.dragon.read.component.biz.impl.bookshelf.polaris.BookshelfCoinBarView",
        "com.dragon.read.widget.GoldCoinStickerView",
        "com.dragon.read.goldcoinbox.widget.GoldCoinBoxCircleTipView",
        "com.dragon.read.goldcoinbox.widget.GoldCoinBoxTextView",
        "com.dragon.read.ad.coinreward.ui.BaseCoinRewardView" -> "hide_coin"
        "com.dragon.read.ad.chapterend.view.ChapterEndGameCenterItemView" -> "hide_games"
        else -> null
    }
}
