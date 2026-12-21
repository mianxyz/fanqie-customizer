package io.github.mianxyz.fanqiecustomizer.ui.settings

import androidx.compose.ui.graphics.vector.ImageVector
import io.github.mianxyz.fanqiecustomizer.Rules
import io.github.mianxyz.fanqiecustomizer.ui.icons.AppIcons

/**
 * 声明式配置清单。
 *
 * 唯一的硬约束：这里出现的每个 key 必须与 Java 侧 [io.github.mianxyz.fanqiecustomizer.Rules]
 * 以及 [io.github.mianxyz.fanqiecustomizer.PrivacyRules.settingKey] 的集合完全一致。
 * 否则 SettingsApp.sync() 会把该键过滤掉，开关就会「点了不生效」。
 * 这条契约由 tests/SettingsKeyContractTest.java 守护。
 */
data class ToggleSpec(
    val key: String,
    val title: String,
    val description: String? = null,
    val enabledWhen: String? = null,
)

/**
 * 整型参数滑块。
 *
 * 与 [ToggleSpec] 共用同一条同步通道，但存的是 Int：
 * SettingsApp.sync() 会用 putInt 写进远程偏好，ModuleHook 用 intValue 读回。
 * 因此这里的 key 必须出现在 Java 侧 Rules.INT_KEYS 里。
 */
data class SliderSpec(
    val key: String,
    val title: String,
    val description: String? = null,
    val min: Int,
    val max: Int,
    val default: Int,
    /** 单位后缀，例如 "%" 或 "dp"。 */
    val unit: String = "",
    /** 仅当这个布尔项开启时才显示该滑块。null 表示始终显示。 */
    val visibleWhen: String? = null,
    val options: List<String> = emptyList(),
)

data class GroupSpec(
    val title: String,
    val description: String? = null,
    val toggles: List<ToggleSpec> = emptyList(),
    val note: String? = null,
)

/** 页面顶部说明性备注。 */
data class PageSpec(
    val label: String,
    val headline: String,
    val subhead: String,
    val groups: List<GroupSpec>,
)

/**
 * 功能页二级分类。
 *
 * 一级页只渲染分类入口（图标 + 标题 + 已开启数 / 总数 + 箭头），
 * 点进去才是开关列表。
 */
/** 宿主主题色参数（-1 = 跟随番茄默认，0..0xFFFFFF = 24 位 RGB）。 */
data class ColorSpec(
    val key: String,
    val title: String,
    val description: String,
    val isNight: Boolean,
    val default: Int = -1,
)

data class CategorySpec(
    val id: String,
    val title: String,
    val blurb: String,
    val icon: ImageVector,
    val toggles: List<ToggleSpec>,
    val note: String? = null,
    /** 该分类下的整型参数滑块，渲染在开关列表之后。 */
    val sliders: List<SliderSpec> = emptyList(),
    /** 该分类下的颜色参数，渲染在自定义配色页。 */
    val colors: List<ColorSpec> = emptyList(),
)

/**
 * 一级页的一张分组卡片：把相关分类聚到一起。
 * 例如「界面精简」下挂底部导航 / 书城频道 / 悬浮入口 / 书架展示。
 */
data class CardSpec(
    val title: String,
    val categories: List<CategorySpec>,
)

object Catalog {

    /** 与宿主共享同一默认值来源；全局玻璃主开关默认关闭，两个子项默认开启。 */
    fun defaultOn(key: String): Boolean = Rules.defaultOn(key)

    /** 底部导航五个入口——顺序与 Rules.TAB_KEYS / TAB_LABELS 严格一致。 */
    private val tabs = Rules.TAB_KEYS.mapIndexed { i, k ->
        ToggleSpec(k, "隐藏" + Rules.TAB_LABELS[i], null)
    }

    private val channels = Rules.CHANNEL_KEYS.mapIndexed { i, k ->
        ToggleSpec(k, "隐藏" + Rules.CHANNEL_LABELS[i], null)
    }

    private val mineEntries = Rules.MINE_KEYS.mapIndexed { i, k ->
        val description = when (k) {
            "mine_vip" -> "隐藏会员中心入口，保留我的书币。"
            "mine_urge_update" -> "同时隐藏下方的「继续阅读」卡片。仅手机布局生效。"
            "mine_shop" -> "只隐藏「我的」里的商城入口，书城的商城频道可单独设置。"
            else -> null
        }
        val suffix = if (k.startsWith("phone_")) "（手机）" else ""
        ToggleSpec(k, "隐藏" + Rules.MINE_LABELS[i] + suffix, description)
    }

    private val tabletEntries = TabletEntry.KEYS.mapIndexed { i, k ->
        ToggleSpec(k, "隐藏" + TabletEntry.LABELS[i],
            if (k == "pad_urge_update") "同时隐藏下方的「继续阅读」卡片。仅平板布局生效。" else null)
    }

    val dashboard = PageSpec(
        label = "仪表盘",
        headline = "Pulp",
        subhead = "",
        groups = listOf(
            GroupSpec(
                title = "总开关",
                toggles = listOf(
                    ToggleSpec("enabled", "启用界面定制", null),
                ),
            ),
            GroupSpec(
                title = "默认打开的底部导航",
                toggles = StartupEntry.KEYS.mapIndexed { i, k ->
                    ToggleSpec(k, "默认打开「" + Rules.TAB_LABELS[i] + "」", null)
                },
            ),
            GroupSpec(
                title = "桌面图标",
                toggles = listOf(
                    ToggleSpec(LauncherEntry.KEY, "隐藏桌面图标", null),
                ),
            ),
        ),
    )

    private val catNav = CategorySpec(
        id = "nav",
        title = "底部导航入口",
        blurb = "选择书城、书架、我的等入口。至少保留一个。",
        icon = AppIcons.NavigationTabs,
        toggles = tabs,
    )

    private val catChannels = CategorySpec(
        id = "channels",
        title = "书城频道",
        blurb = "保留至少一个频道；只剩一个时自动折叠频道栏。",
        icon = AppIcons.BookChannels,
        toggles = channels,
    )

    private val catMallLayout = CategorySpec(
        id = "mall_layout",
        title = "搜索与刷新",
        blurb = "搜索栏、分类入口和下拉刷新确认。",
        icon = AppIcons.LayoutTrim,
        toggles = listOf(
            ToggleSpec("hide_search_bar", "隐藏搜索栏和分类", "折叠搜索栏与分类整行，让下方内容顶上去。"),
            ToggleSpec("refresh_confirm", "下拉刷新确认", "下拉刷新时弹出确认框"),
        ),
    )

    private val catShelf = CategorySpec(
        id = "shelf",
        title = "书架与下载",
        blurb = "批量下载、导出电子书、展开书架和隐藏金币。",
        icon = AppIcons.MenuBook,
        toggles = listOf(
            ToggleSpec("book_download", "书籍下载", "已适配的国内版和谷歌版可在书架多选后台下载，也可从正文顶部导出 TXT 或带插图的 EPUB。"),
            ToggleSpec("auto_expand_shelf", "自动展开全部", null),
            ToggleSpec("hide_coin", "隐藏金币控件", null),
        ),
    )

    private val catBookId = CategorySpec(
        id = "book_id",
        title = "书籍编号与搜索",
        blurb = "显示、复制或搜索书籍编号，管理工具入口。",
        icon = AppIcons.Article,
        toggles = listOf(
            ToggleSpec("show_book_id", "显示书籍内部编号", "点击编号可复制。"),
            ToggleSpec("book_id_search", "编号搜索直达", "搜索书籍编号直达详情。"),
            ToggleSpec("in_app_entry", "在番茄设置中显示书籍编号工具", null),
        ),
    )

    private val catBookData = CategorySpec(
        id = "book_data",
        title = "下架书籍与阅读数据",
        blurb = "下架书籍访问和原始阅读计数。",
        icon = AppIcons.CloudOff,
        toggles = listOf(
            ToggleSpec("force_open_removed", "尝试打开下架书籍", null),
            ToggleSpec("raw_read_counts", "显示接口原始阅读计数", "显示接口原始值。"),
        ),
    )

    private val catReader = CategorySpec(
        id = "reader",
        title = "阅读界面",
        blurb = "章末入口、听书按钮与阅读页间距排版。",
        icon = AppIcons.ChromeReaderMode,
        toggles = listOf(
            ToggleSpec("hide_reader_video_entry", "隐藏章末免广告入口", null),
            ToggleSpec("hide_reader_audio", "隐藏快捷听书按钮"),
            ToggleSpec("reader_custom_layout", "自定义阅读页间距", "调整页边距（曲面屏推荐）、行距与段距；暂不支持字距，重启番茄生效。"),
        ),
        sliders = listOf(
            SliderSpec(
                key = "reader_margin_horizontal", title = "左右页边距增加",
                min = 0, max = 48, default = 0, unit = "dp",
                description = "两侧对称内缩，曲面屏推荐 8–20dp；分页与滚动均生效。",
            ),
            SliderSpec(
                key = "reader_margin_vertical", title = "上下页边距增加",
                min = 0, max = 48, default = 0, unit = "dp",
                description = "上下对称内缩；仅分页模式生效，上下滚动保持原样。",
            ),
            SliderSpec(
                key = "reader_line_space", title = "行距缩放",
                min = 70, max = 220, default = 100, unit = "%",
                description = "按番茄当前行距百分比缩放（100% 为原样）。",
            ),
            SliderSpec(
                key = "reader_para_space", title = "段距缩放",
                min = 0, max = 300, default = 100, unit = "%",
                description = "按番茄当前段距百分比缩放（100% 为原样）。",
            ),
        ),
    )

    private val catListen = CategorySpec(
        id = "listen",
        title = "自动阅读与听书",
        blurb = "自动阅读、听书免广告与本地书在线朗读设置。",
        icon = AppIcons.Bolt,
        toggles = listOf(
            ToggleSpec("unlimited_autoread", "自动阅读不中断（免广告）", "让自动阅读额度判定恒为已授权，不再中断。"),
            ToggleSpec("unlimited_listen", "听书不中断（免广告）", "让听书额度判定恒为已授权，不再弹「看广告继续」。"),
            ToggleSpec("local_book_online_tts", "本地书在线音色与字幕", "让本地导入书显示并使用番茄在线朗读音色与同步字幕（需联网由番茄服务器合成；切换后重启番茄生效）。"),
        ),
    )

    private val catAds = CategorySpec(
        id = "ads",
        title = "广告与游戏",
        blurb = "开屏、横幅、直播推广与章末小游戏。",
        icon = AppIcons.Block,
        toggles = listOf(
            ToggleSpec("hide_splash_ad", "屏蔽启动开屏广告", "让宿主按「未命中投放」处理，启动流程照常。"),
            ToggleSpec("hide_banner", "隐藏原生横幅广告", null),
            ToggleSpec("hide_reader_ads", "隐藏阅读广告组件", null),
            ToggleSpec("hide_reader_live_popup", "屏蔽阅读页直播弹窗", "需同时开启「隐藏阅读广告组件」。"),
            ToggleSpec("hide_games", "隐藏章末小游戏"),
        ),
    )

    private val catPrompts = CategorySpec(
        id = "prompts",
        title = "弹窗与通知",
        blurb = "消息通知、优惠券、更新与桌面卡片提示。",
        icon = AppIcons.GestureConfirm,
        toggles = listOf(
            ToggleSpec("hide_push_prompt", "伪装已开启消息通知", "仅让番茄跳过通知引导，系统通知权限保持原样。"),
            ToggleSpec("hide_coupon_popup", "隐藏电商惊喜券弹窗", "隐藏书城弹出的领券广告，不领取优惠券，也不授权抖音。"),
            ToggleSpec("hide_update_popup", "关闭自动更新弹窗", null),
            ToggleSpec(
                "hide_widget_prompt", "伪装已开启创建卡片权限",
                "跳过番茄的添加桌面卡片提示，不修改系统权限。手动添加卡片前请先关闭此项并重启番茄。",
            ),
        ),
    )

    private val catFloatEntries = CategorySpec(
        id = "floating",
        title = "浮窗与快捷入口",
        blurb = "福利、发帖和短剧续播浮窗。",
        icon = AppIcons.FloatingShortcut,
        toggles = listOf(
            ToggleSpec("hide_welfare_float", "隐藏福利与任务浮图", null),
            ToggleSpec("hide_post_float", "隐藏发帖快捷入口", null),
            ToggleSpec("hide_drama_resume", "隐藏短剧继续播放浮窗", "仅隐藏自动续播浮窗。"),
        ),
    )

    private val catMine = CategorySpec(
        id = "mine",
        title = "「我的」功能入口",
        blurb = "逐项隐藏「我的」页面的九宫格入口。",
        icon = AppIcons.Person,
        toggles = mineEntries,
    )

    private val catTablet = CategorySpec(
        id = "tablet",
        title = "平板专属入口",
        blurb = "600dp 以上大屏布局。",
        icon = AppIcons.Tablet,
        toggles = tabletEntries,
    )

    private val catIncome = CategorySpec(
        id = "income",
        title = "收益与游戏",
        blurb = "「我的」页面的收益卡片与游戏区域。",
        icon = AppIcons.Savings,
        toggles = listOf(
            ToggleSpec("hide_income", "隐藏收益记录与收益卡片", "可能同时隐藏余额显示区域。"),
            ToggleSpec("hide_frequent_games", "隐藏常玩游戏", null),
        ),
    )

    private val catVip = CategorySpec(
        id = "vip",
        title = "VIP 与实验功能",
        blurb = "本地 VIP 判断。",
        icon = AppIcons.WorkspacePremium,
        toggles = listOf(
            ToggleSpec("local_vip", "本地 VIP 判断 Hook", "仅影响本地判断。"),
        ),
    )

    private val catGlobalGlass = CategorySpec(
        id = "global_glass",
        title = "全局玻璃",
        blurb = "控制书卡、页面面板与弹窗的玻璃效果（不含推荐榜）。",
        icon = AppIcons.GlassLayers,
        toggles = listOf(
            ToggleSpec("glass_global_enabled", "启用全局玻璃", "总开关：同时控制书卡、页面面板与「推荐榜外观」中的玻璃效果。"),
            ToggleSpec("glass_global_card_text", "书卡文字区模糊", "为推荐流书卡与帖子卡文字区添加模糊玻璃，封面与文字保持清晰。", enabledWhen = "glass_global_enabled"),
            ToggleSpec("glass_global_panels", "页面面板与弹窗玻璃", "为书城、我的、书架、短剧与刷新确认弹窗启用分级玻璃（不影响推荐榜）。", enabledWhen = "glass_global_enabled"),
        ),
        sliders = listOf(
            SliderSpec(
                key = "glass_global_material", title = "组件材质",
                description = "合并原「书城液态」「我的液态」，统一作用于书城搜索/分类与「我的」顶部组件（Android 13+）。",
                min = 0, max = 1, default = 0,
                options = listOf("磨砂", "液态"),
            ),
            SliderSpec(
                key = "glass_global_mist", title = "面板雾面浓度",
                description = "调节书城、我的、书架与短剧面板的雾面遮罩透明度（默认 55%）。",
                min = 10, max = 95, default = 55, unit = "%",
            ),
            SliderSpec(
                key = "glass_global_blur", title = "面板模糊强度",
                description = "统一缩放面板高斯模糊半径（默认「标准」）。",
                min = 0, max = 2, default = 1,
                options = listOf("轻", "标准", "强"),
            ),
        ),
    )

    private val catGlassNav = CategorySpec(
        id = "glass_nav",
        title = "底部导航栏",
        blurb = "试调底栏样式、圆角和间距，预览滑块。",
        icon = AppIcons.GlassDock,
        toggles = listOf(
            ToggleSpec(
                "glass_bottom_bar_floating", "启用玻璃底栏",
                "使用下方选择的样式（磨砂悬浮 / 贴底玻璃 / 液态玻璃 / 经典胶囊）。点「试调」可先看效果再保存。",
            ),
            ToggleSpec(
                "glass_bottom_bar_swipe", "液态滑块与横向滑动切换",
                "左右滑动切换页面，仍可点按切换。",
                enabledWhen = "glass_bar_enabled",
            ),
            ToggleSpec(
                "glass_bar_legacy_icons", "显示老版本官方图标",
                "恢复 6.0.x 经典底栏官方图标（书城 / 短剧 / 赚钱 / 书架 / 我的），自动适配明暗与选中态。",
            ),
            ToggleSpec(
                "glass_bar_icons_only", "仅显示底栏图标",
                "隐藏底栏文字，仅保留居中的图标（需开启「显示老版本官方图标」）。",
                enabledWhen = "glass_bar_legacy_icons",
            ),
        ),
        sliders = listOf(
            SliderSpec(key = "glass_bar_style", title = "底栏样式", min = 0, max = 3, default = 0, options = listOf("磨砂悬浮", "贴底玻璃", "液态玻璃", "经典胶囊")),
            SliderSpec(
                key = "glass_bar_alpha", title = "背景不透明度",
                description = "越高越不透明，越低越通透。",
                min = 10, max = 90, default = 55, unit = "%",
                visibleWhen = null,
            ),
            SliderSpec(
                key = "glass_bar_blur", title = "模糊强度",
                description = "高斯模糊：0 关闭；磨砂悬浮/贴底 1 = 16dp、2 = 64dp；经典胶囊 1 = 10dp、2 = 24dp；液态 1 = 1dp、2 = 2.5dp（Android 13+）。",
                min = 0, max = 2, default = 1,
                visibleWhen = null,
            ),
            SliderSpec(
                key = "glass_bar_bounce", title = "液态滑块 Q 弹度",
                description = "调节液态玻璃底栏滑块的弹性回弹与果冻形变幅度（默认 50%，仅液态玻璃生效）。",
                min = 0, max = 100, default = 50, unit = "%",
            ),
            SliderSpec(
                key = "glass_bar_icon_size", title = "底栏图标大小",
                description = "调节老版本官方图标显示尺寸（默认 22dp，仅开启「显示老版本官方图标」时生效）。",
                min = 16, max = 32, default = 22, unit = "dp",
            ),
            SliderSpec(
                key = "glass_bar_width", title = "悬浮底栏长度",
                description = "调节悬浮底栏占屏幕宽度的比例（默认 100%）。磨砂悬浮、液态玻璃与经典胶囊均生效。",
                min = 50, max = 100, default = 100, unit = "%",
                visibleWhen = "glass_bottom_bar_floating",
            ),
            SliderSpec(
                key = "glass_bar_corner", title = "悬浮圆角",
                description = "0dp = 纯直角矩形，36dp = 全胶囊圆角。磨砂悬浮、液态玻璃与经典胶囊均生效。",
                min = 0, max = 36, default = 24, unit = "dp",
                visibleWhen = "glass_bottom_bar_floating",
            ),
            SliderSpec(
                key = "glass_bar_margin", title = "悬浮左右边距",
                description = "磨砂悬浮、液态玻璃与经典胶囊均生效。",
                min = 0, max = 32, default = 12, unit = "dp",
                visibleWhen = "glass_bottom_bar_floating",
            ),
            SliderSpec(
                key = "glass_bar_bottom", title = "悬浮底部间距",
                description = "磨砂悬浮、液态玻璃与经典胶囊均生效。",
                min = 0, max = 40, default = 16, unit = "dp",
                visibleWhen = "glass_bottom_bar_floating",
            ),
        ),
    )

    private val catTopVisual = CategorySpec(
        id = "top_visual",
        title = "顶栏与状态栏",
        blurb = "顶部毛玻璃渐变和系统状态栏显示。",
        icon = AppIcons.TopFade,
        toggles = listOf(
            ToggleSpec("glass_top_bar", "顶部栏毛玻璃渐变", "在顶栏上叠加一层渐变玻璃，内容从下方透出。"),
            ToggleSpec("hide_status_bar", "常驻隐藏系统状态栏", "内容延伸到状态栏下方；需要时从顶部下滑仍可见。"),
        ),
    )

    private val catHostTheme = CategorySpec(
        id = "host_theme",
        title = "番茄主题色",
        blurb = "分别自定义番茄日间与夜间的主色调、强调色、背景色和底栏色。",
        icon = AppIcons.Palette,
        toggles = listOf(
            ToggleSpec(
                "host_theme_enabled", "启用番茄自定义主题色",
                "替换番茄原生界面色彩、品牌强调色、窗口与底栏颜色；阅读纸张背景不受影响，重启番茄完整生效。",
            ),
        ),
        colors = listOf(
            ColorSpec("host_theme_day_primary", "主色调", "顶部栏与系统状态栏底色", isNight = false),
            ColorSpec("host_theme_day_accent", "强调色", "按钮、选中态、标签与品牌高亮", isNight = false),
            ColorSpec("host_theme_day_bg", "背景色", "页面与窗口底色（卡片自动留层次）", isNight = false),
            ColorSpec("host_theme_day_bar", "底部操作栏颜色", "底部导航栏与系统导航条底色", isNight = false),
            ColorSpec("host_theme_night_primary", "主色调", "夜间顶部栏与系统状态栏底色", isNight = true),
            ColorSpec("host_theme_night_accent", "强调色", "夜间按钮、选中态、标签与品牌高亮", isNight = true),
            ColorSpec("host_theme_night_bg", "背景色", "夜间页面与窗口底色（卡片自动留层次）", isNight = true),
            ColorSpec("host_theme_night_bar", "底部操作栏颜色", "夜间底部导航栏与系统导航条底色", isNight = true),
            ColorSpec("host_theme_day_square_accent", "书荒广场强调色", "书荒广场「去发表」按钮与话题高亮；未设时跟随强调色", isNight = false),
            ColorSpec("host_theme_day_square_bg", "书荒广场背景色", "书荒广场独立页底色；未设时跟随背景色", isNight = false),
            ColorSpec("host_theme_night_square_accent", "书荒广场强调色", "夜间书荒广场按钮与话题高亮；未设时跟随强调色", isNight = true),
            ColorSpec("host_theme_night_square_bg", "书荒广场背景色", "夜间书荒广场独立页底色；未设时跟随背景色", isNight = true),
        ),
    )

    private val catRank = CategorySpec(
        id = "rank",
        title = "推荐榜外观",
        blurb = "与「全局玻璃」中的面板开关相互独立；玻璃与羽化需开启全局玻璃总开关。",
        icon = AppIcons.ViewCarousel,
        toggles = listOf(
            ToggleSpec("glass_global_rank_cover", "启用推荐榜玻璃背景", "在推荐榜后方绘制独立玻璃背景（极光/书封取色/晶透），与面板开关解耦，自动适配明暗。", enabledWhen = "glass_global_enabled"),
            ToggleSpec("glass_rank_edge_feather", "推荐榜边缘轻微羽化", "将推荐榜左右两侧边缘改为柔和透明羽化过渡，避免内容硬裁切（默认关闭）。", enabledWhen = "glass_global_enabled"),
            ToggleSpec("rank_equal_columns", "推荐榜多列均分铺满", "将推荐榜所有列强制均分铺满当前屏幕（适合平板宽屏；手机端建议关闭，保持默认每页 8 本横向滑动）。"),
        ),
        sliders = listOf(
            SliderSpec(
                key = "glass_rank_style", title = "玻璃风格",
                description = "可随时切换三种推荐榜背景，保存后立即生效。",
                min = 0, max = 2, default = 1,
                options = listOf("极光氛围", "书封取色", "晶透液态"),
            ),
            SliderSpec(
                key = "glass_rank_radius", title = "圆角大小",
                description = "0dp 为直角矩形，默认 16dp。",
                min = 0, max = 32, default = 16, unit = "dp",
            ),
            SliderSpec(
                key = "glass_rank_mist", title = "白雾遮罩浓度",
                description = "越高文字越清晰，越低底色越鲜明（同时作用于自定义底图）。",
                min = 0, max = 95, default = 55, unit = "%",
            ),
            SliderSpec(
                key = "glass_rank_blur", title = "书封晕染强度",
                description = "调节封面色彩晕染的模糊半径（仅「书封取色」生效）。",
                min = 12, max = 64, default = 40, unit = "dp",
            ),
            SliderSpec(
                key = "glass_rank_saturation", title = "书封色彩饱和度",
                description = "调节封面晕染的鲜艳程度（仅「书封取色」生效，默认 160%）。",
                min = 60, max = 220, default = 160, unit = "%",
            ),
            SliderSpec(
                key = "glass_rank_rim", title = "高光描边强度",
                description = "调节外侧细线与内侧立体白光描边亮度（0% 关闭描边）。",
                min = 0, max = 100, default = 65, unit = "%",
            ),
            SliderSpec(
                key = "glass_rank_sheen", title = "顶部光泽亮度",
                description = "调节顶部柔光（及「晶透液态」斜向高光带）亮度。",
                min = 0, max = 100, default = 60, unit = "%",
            ),
        ),
    )

    val featureCards: List<CardSpec> = listOf(
        CardSpec("书城与导航", listOf(catNav, catChannels, catMallLayout)),
        CardSpec("书架与书籍", listOf(catShelf, catBookId, catBookData)),
        CardSpec("阅读与听书", listOf(catReader, catListen)),
        CardSpec("广告与弹窗", listOf(catAds, catPrompts, catFloatEntries)),
        CardSpec("我的与账户", listOf(catMine, catTablet, catIncome, catVip)),
    )

    val themeCards: List<CardSpec> = listOf(
        CardSpec("配色与主题", listOf(catHostTheme)),
        CardSpec("番茄外观", listOf(catGlobalGlass, catGlassNav, catTopVisual, catRank)),
    )

    /** 按 id 查分类，搜索和详情页共享同一份目录。 */
    private val categories = (featureCards + themeCards).flatMap { it.categories }
    fun category(id: String): CategorySpec? = categories.firstOrNull { it.id == id }

    val customizationKeys = categories.flatMap { it.toggles }.map { it.key }
    val featureIntKeys = categories.flatMap { it.sliders }.map { it.key }

    /**
     * 互斥组：开启其中任意一项，必须关闭同组其余项。
     * 底栏样式只能有一种——悬浮和贴底同时生效会互相覆盖。
     */
    val mutexGroups: List<List<String>> = listOf(
        listOf("glass_bottom_bar_floating", "glass_bottom_bar_docked"),
    )

    /** 返回与 [key] 互斥的其它键。 */
    fun mutexOf(key: String): List<String> =
        mutexGroups.firstOrNull { key in it }?.filter { it != key } ?: emptyList()

    val features = PageSpec(
        label = "功能",
        headline = "功能开关",
        subhead = "",
        groups = emptyList(),
    )

    val theme = PageSpec(
        label = "主题",
        headline = "主题与外观",
        subhead = "",
        groups = emptyList(),
    )

    val about = PageSpec(
        label = "关于",
        headline = "日志与关于",
        subhead = "",
        groups = listOf(
            GroupSpec(
                title = "诊断日志",
                toggles = listOf(
                    ToggleSpec("debug", "输出命中日志", null),
                    ToggleSpec("trace_ab", "记录实验配置名称", "需同时开启「输出命中日志」。"),
                ),
            ),
        ),
    )

    val pages = listOf(dashboard, features, theme, about)

    /** 所有受管 key（含非布尔项）。用于「关闭全部定制」的精确复位。 */
    val allToggleKeys: List<String> = (
        pages.flatMap { it.groups }.flatMap { it.toggles }.map { it.key } +
            customizationKeys
        ).distinct()
}

/** StartupTabRules.KEYS 的只读镜像（Java 侧为包级可见）。 */
object StartupEntry {
    const val PREFIX = "start_"
    val KEYS = listOf("start_store", "start_series", "start_earn", "start_shelf", "start_mine")
}

object TabletEntry {
    val LABELS = listOf("视频创作", "兴趣偏好", "我的笔记", "看过的人", "番茄指南", "我的钱包", "活动中心", "我的公益", "我的催更")
    val KEYS = listOf(
        "pad_video_creation", "pad_interest", "pad_notes", "pad_seen_people",
        "pad_guide", "pad_wallet", "pad_activity", "pad_public_welfare", "pad_urge_update",
    )
}

/** 桌面图标不是 SharedPreferences 项，归属 PackageManager。 */
object LauncherEntry {
    const val KEY = "__launcher_hidden__"
}
