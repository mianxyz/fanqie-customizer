package io.github.mianxyz.fanqiecustomizer

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Dedicated publishable native-View adaptation for Fanqie CN 6.0.8.32 (versionCode 60832, arm64-v8a),
 * targeting Root LSPosed as well as non-root FPA (API 102) and NPatch (embedded / manager mode).
 *
 * All class names, method signatures, field names, and popup IDs are verified
 * read-only against `番茄免费小说v6.0.8.32.apk` (pre-Compose, 12 DEX, arm64-v8a).
 */
object Legacy60832Hooks {
    const val VERSION_CODE = 60832L
    private const val BAR = "com.dragon.read.widget.BottomTabBarLayout"
    private const val TAB_ITEM = "com.dragon.read.widget.b.a"
    private const val NS_UTILS = "com.dragon.read.component.NsUtilsDependImpl"
    private const val NS_VIP = "com.dragon.read.component.biz.impl.NsVipImpl"
    private const val NS_COMMON = "com.dragon.read.component.NsCommonDependImpl"
    private const val POP_IMPL = "com.dragon.read.pop.e"
    private const val POP_PROP = "com.dragon.read.pop.c"
    private const val BIG_RED_PACKET = "com.bytedance.ug.sdk.luckycat.impl.bigredpacket.a"
    private const val APP_WIDGET_MGR = "android.appwidget.AppWidgetManager"
    private const val BASE_BANNER = "com.dragon.read.ad.banner.ui.BaseBannerView"
    private const val FRONT_BANNER = "com.dragon.read.ad.brand.ui.BrandChapterFrontBanner"
    private const val FRONT_TOP_BANNER = "com.dragon.read.ad.brand.ui.BrandChapterFrontTopBanner"
    private const val MINE_EC_SINGLE = "com.dragon.read.component.biz.impl.mine.ec.b"
    private const val MINE_EC_GAME = "com.dragon.read.component.biz.impl.mine.ec.c"
    private const val MINE_ADAPTER = "com.dragon.read.component.biz.impl.mine.ui.d"
    private const val BASE_ADAPTER = "com.dragon.read.recyler.d"
    private const val BOOKMALL_FRAG = "com.dragon.read.component.biz.impl.bookmall.NewBookMallFragment"
    private const val BOOKMALL_TAB_DATA = "com.dragon.read.component.biz.impl.bookmall.model.tabmodel.BookMallDefaultTabData"
    private const val MINE_FRAG = "com.dragon.read.component.biz.impl.mine.FanqieMineFragment"
    private const val CONSTRAINT_LP = "androidx.constraintlayout.widget.ConstraintLayout\$LayoutParams"

    private val MINE_VIP_FIELDS = arrayOf(
        "vipContainer", "vipArea", "lynxVipArea", "vipBannerListContainer",
        "vipBannerList", "naviVipIcon", "vipStatusIcon"
    )
    private val MINE_INCOME_FIELDS = arrayOf(
        "coinBalanceLayout", "cashBalanceLayout", "lyWithDraw", "taskView", "creationIncomeLayout"
    )
    private val MINE_EARN_FIELDS = arrayOf(
        "inviteFriend", "fillInviteCode", "inviteCodeDivider"
    )

    private const val GLASS_BAR_TAG = 0x506C7021
    private const val TAB_PILL_TAG = 0x506C7022
    private val MISSING_FIELD: Field = Legacy60832Hooks::class.java.getDeclaredField("MISSING_FIELD")
    private val MISSING_METHOD: Method = Legacy60832Hooks::class.java.getDeclaredMethod("missingSentinel")
    private val FIELD_CACHE: MutableMap<Class<*>, ConcurrentHashMap<String, Field>> =
        Collections.synchronizedMap(WeakHashMap())
    private val TAB_NAME_METHOD_CACHE: MutableMap<Class<*>, Method> =
        Collections.synchronizedMap(WeakHashMap())
    private val TAB_TYPE_METHOD_CACHE: MutableMap<Class<*>, Method> =
        Collections.synchronizedMap(WeakHashMap())

    @Suppress("unused")
    private fun missingSentinel() {}

    @JvmStatic
    fun isLegacy60832(pkg: String?, versionCode: Long): Boolean =
        Rules.TARGET == pkg && versionCode == VERSION_CODE

    @JvmStatic
    fun tabKeyFor(itemTypeName: String?): String? =
        if (itemTypeName == "UgcTab") "hide_series" else Rules.tabKey(itemTypeName)

    /** Maps 6.0.8.32 bookstore channel names (including "买书" / "最新上架") to Pulp channel keys. */
    @JvmStatic
    fun channelKeyFor(title: String?, type: Int): String? {
        if (title != null) {
            val t = title.trim()
            if (t == "买书") return "channel_shop"
            if (t == "最新上架") return "channel_new"
        }
        return Rules.channelKey(title, type)
    }

    /** Maps 6.0.8.32 Mine grid / treble item labels to Pulp Mine keys. */
    @JvmStatic
    fun mineKeyFor(titleObj: CharSequence?, type: String?): String? {
        val title = titleObj?.toString()?.trim()
        if (title != null) {
            when (title) {
                "成为作家" -> return "mine_creator"
                "笔记书摘" -> return "phone_notes"
                "阅读偏好" -> return "phone_interest"
                "赞过的短剧" -> return "mine_like"
                "看过的人" -> return "phone_seen_people"
                "浏览历史" -> return "mine_history"
                "书城" -> return null
            }
        }
        return Rules.mineKey(title, type)
    }

    /** Exact DEX-verified PopDefiner$Pop ID filtering for 6.0.8.32. Leaves functional/privacy dialogs untouched. */
    @JvmStatic
    fun blockReasonForPop(popName: String?, flags: Map<String, Boolean>?): String? {
        if (popName == null || flags == null) return null
        return when (popName) {
            "ecommerce_coupon_dialog",
            "ecommerce_coupon_dialog_unblock",
            "expend_ec_coupon_bottom_banner" -> if (isOn(flags, "hide_coupon_popup")) "hide_coupon_popup" else null
            "enable_notification_remind_dialog",
            "enable_notification_remind_dialog_v2" -> if (isOn(flags, "hide_push_prompt")) "hide_push_prompt" else null
            "force_upgrade_dialog",
            "gray_upgrade_dialog",
            "official_upgrade_dialog" -> if (isOn(flags, "hide_update_popup")) "hide_update_popup" else null
            "live_streaming_top_banner" -> if (isOn(flags, "hide_reader_ads") && isOn(flags, "hide_reader_live_popup")) "hide_reader_live_popup" else null
            "play_games_guide_tips",
            "game_center_top_banner" -> if (isOn(flags, "hide_games")) "hide_games" else null
            "not_standard_ad_dialog" -> if (isOn(flags, "hide_reader_ads")) "hide_reader_ads" else null
            "red_envelope_dialog" -> if (isOn(flags, "hide_earn")) "hide_earn" else null
            "little_widget_redpacket_top_banner",
            "reading_book_red_envelope_bottom_banner" -> if (isOn(flags, "hide_welfare_float")) "hide_welfare_float" else null
            "benefits_page_coins_guide_tips" -> if (isOn(flags, "hide_coin")) "hide_coin" else null
            else -> null
        }
    }

    private fun isOn(flags: Map<String, Boolean>, key: String): Boolean =
        flags[key] ?: Rules.defaultOn(key)

    interface Host {
        fun on(key: String): Boolean
        fun intValue(key: String): Int
        fun snapshot(): Map<String, Boolean>
        fun log(message: String)
        fun hide(view: View, reason: String)
    }

    @JvmStatic
    fun install(module: XposedModule, app: Application, loader: ClassLoader?, host: Host) {
        var groups = 0
        if (installBottomTabs(module, app, loader, host)) groups++
        if (installBookmallChannels(module, app, loader, host)) groups++
        if (installSplash(module, app, loader, host)) groups++
        if (installPopups(module, app, loader, host)) groups++
        if (installBigRedPacket(module, app, loader, host)) groups++
        if (installWidgetPrompt(module, app, loader, host)) groups++
        if (installBanners(module, app, loader, host)) groups++
        if (installMineEntries(module, app, loader, host)) groups++
        if (installMineListFilter(module, app, loader, host)) groups++
        if (installVip(module, loader, host)) groups++
        if (installFragmentHooks(module, app, loader, host)) groups++
        if (host.on("hide_status_bar")) {
            try {
                ImmersiveHooks(module, object : NativeUiHooks.Host {
                    override fun on(key: String): Boolean = host.on(key)
                    override fun intValue(key: String): Int = host.intValue(key)
                    override fun log(text: String) = host.log(text)
                    override fun forceHide(view: View, reason: String) = host.hide(view, reason)
                    override fun dataChanged() {}
                    override fun mineRoot(root: View) {}
                    override fun pageShown(name: String?) {}
                    override fun readerVisible(): Boolean = false
                    override fun tabletLayout(): Boolean = false
                }, loader).install()
                groups++
            } catch (e: Throwable) {
                host.log("Legacy60832 statusbar skip: ${e.javaClass.simpleName}")
            }
        }
        host.log("Legacy60832Hooks ready: groups=$groups (FPA/NPatch/LSPosed native mode)")
    }

    private fun installBottomTabs(module: XposedModule, app: Application, loader: ClassLoader?, host: Host): Boolean {
        return try {
            val barCls = Class.forName(BAR, false, loader)
            val itemCls = Class.forName(TAB_ITEM, false, loader)
            val listField = barCls.getDeclaredField("a").apply { isAccessible = true }
            val getTabType = itemCls.getMethod("getTabType")
            val getView = itemCls.getMethod("getView")
            val addTab = barCls.getDeclaredMethod("a", itemCls)
            module.hook(addTab).intercept { chain ->
                val result = chain.proceed()
                applyTabBar(app, chain.thisObject, listField, getTabType, getView, host, null)
                result
            }
            val setChecked = barCls.getDeclaredMethod("setChecked", itemCls)
            module.hook(setChecked).intercept { chain ->
                val result = chain.proceed()
                applyTabBar(app, chain.thisObject, listField, getTabType, getView, host, chain.getArg(0))
                result
            }
            true
        } catch (e: Throwable) {
            host.log("Legacy60832 tabs skip: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun applyTabBar(
        app: Application,
        bar: Any?,
        listField: Field,
        getTabType: Method,
        getView: Method,
        host: Host,
        checkedItem: Any?
    ) {
        try {
            val flags = host.snapshot()
            val items = listField.get(bar) as? List<*> ?: return
            ControlCatalog.reportHit(app, BAR)
            if (!Rules.allTabsHidden(flags)) {
                for (item in items) {
                    if (item == null) continue
                    val typeObj = getTabType.invoke(item) ?: continue
                    val key = tabKeyFor(typeObj.toString())
                    if (key == null || !host.on(key)) continue
                    val view = getView.invoke(item) as? View ?: continue
                    host.hide(view, key)
                    ControlCatalog.reportHit(app, key)
                }
            }
            val iconsOnly = host.on(LegacyTabIcons.ICONS_ONLY_KEY)
            val iconSizeDp = Rules.clampInt(LegacyTabIcons.ICON_SIZE_KEY, host.intValue(LegacyTabIcons.ICON_SIZE_KEY))
            if (iconsOnly) {
                for (item in items) {
                    if (item == null) continue
                    val view = getView.invoke(item) as? View ?: continue
                    if (view.visibility != View.GONE) hideTabLabelAndCenterIcon(view, iconSizeDp)
                }
            }
            if (bar is ViewGroup && host.on("glass_bottom_bar_floating")) {
                bar.post { styleFloatingBottomBar(app, bar, items, getView, checkedItem, host) }
            }
        } catch (_: Throwable) {
        }
    }

    private fun hideTabLabelAndCenterIcon(tabView: View, iconSizeDp: Int) {
        val tv = findFirstOf(tabView, TextView::class.java, 4)
        if (tv != null && tv.visibility != View.GONE) tv.visibility = View.GONE
        val iv = findFirstOf(tabView, ImageView::class.java, 4)
        if (iv != null) {
            val sizePx = dp(tabView.context, iconSizeDp.toFloat()).roundToInt()
            val lp = iv.layoutParams
            if (lp != null && (lp.width != sizePx || lp.height != sizePx)) {
                lp.width = sizePx
                lp.height = sizePx
                iv.layoutParams = lp
            }
            LegacyTabIcons.centerIconVertically(tabView, iv)
        }
    }

    private fun <T : View> findFirstOf(root: View?, type: Class<T>, depth: Int): T? {
        if (root == null || depth < 0) return null
        if (type.isInstance(root)) return type.cast(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val hit = findFirstOf(root.getChildAt(i), type, depth - 1)
                if (hit != null) return hit
            }
        }
        return null
    }

    private fun styleFloatingBottomBar(
        app: Application,
        bar: ViewGroup,
        items: List<*>,
        getView: Method,
        checkedItem: Any?,
        host: Host
    ) {
        try {
            val ctx = bar.context ?: return
            val dark = HostTheme.isNight(ctx)
            val style = host.intValue("glass_bar_style")
            val alphaPct = Rules.clampInt("glass_bar_alpha", host.intValue("glass_bar_alpha"))
            var cornerDp = Rules.clampInt("glass_bar_corner", host.intValue("glass_bar_corner"))
            var marginDp = Rules.clampInt("glass_bar_margin", host.intValue("glass_bar_margin"))
            var bottomDp = Rules.clampInt("glass_bar_bottom", host.intValue("glass_bar_bottom"))
            var widthPct = Rules.clampInt("glass_bar_width", host.intValue("glass_bar_width"))
            if (style == 1) {
                cornerDp = minOf(cornerDp, 12)
                bottomDp = 0
                marginDp = 0
                widthPct = 100
            }
            val bgAlpha = if (style == 3) (alphaPct * 2.55f).roundToInt().coerceIn(185, 242)
            else (alphaPct * 2.55f).roundToInt().coerceIn(40, 238)
            val baseRgb = if (dark) Color.rgb(30, 32, 38) else Color.rgb(252, 252, 254)
            val bgColor = Color.argb(bgAlpha, Color.red(baseRgb), Color.green(baseRgb), Color.blue(baseRgb))
            val strokeAlpha = when (style) {
                2 -> if (dark) 96 else 165
                3 -> if (dark) 96 else 175
                else -> if (dark) 64 else 115
            }
            val strokeColor = Color.argb(strokeAlpha, 255, 255, 255)
            val cornerPx = dp(ctx, cornerDp.toFloat())

            val bg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = cornerPx
                setColor(bgColor)
                setStroke(maxOf(1, dp(ctx, 1f).roundToInt()), strokeColor)
            }
            bar.background = bg
            bar.elevation = dp(ctx, if (style == 1) 4f else 12f)
            bar.clipToOutline = true
            bar.clipChildren = true
            bar.minimumHeight = dp(ctx, 60f).roundToInt()
            bar.setPadding(
                dp(ctx, 10f).roundToInt(), dp(ctx, 4f).roundToInt(),
                dp(ctx, 10f).roundToInt(), dp(ctx, 4f).roundToInt()
            )

            val parent = bar.parent as? ViewGroup
            if (parent != null) {
                parent.clipChildren = false
                parent.clipToPadding = false
                val gp = parent.parent as? ViewGroup
                if (gp != null) {
                    gp.clipChildren = false
                    gp.clipToPadding = false
                }
                val parentW = if (parent.width > 0) parent.width else ctx.resources.displayMetrics.widthPixels
                val targetW = if (widthPct >= 100) ViewGroup.LayoutParams.MATCH_PARENT
                else maxOf(
                    dp(ctx, 220f).roundToInt(),
                    (parentW * (widthPct / 100f)).roundToInt() - dp(ctx, marginDp * 2f).roundToInt()
                )
                val targetH = dp(ctx, 60f).roundToInt()
                val lp = bar.layoutParams
                if (lp is ViewGroup.MarginLayoutParams) {
                    val newH = maxOf(lp.height, targetH)
                    val newBottom = dp(ctx, bottomDp.toFloat()).roundToInt()
                    val newLeft = if (widthPct >= 100) dp(ctx, marginDp.toFloat()).roundToInt() else 0
                    val newRight = if (widthPct >= 100) dp(ctx, marginDp.toFloat()).roundToInt() else 0
                    var changed = lp.width != targetW || lp.height != newH ||
                        lp.bottomMargin != newBottom || lp.leftMargin != newLeft || lp.rightMargin != newRight
                    lp.width = targetW
                    lp.height = newH
                    lp.bottomMargin = newBottom
                    lp.leftMargin = newLeft
                    lp.rightMargin = newRight
                    if (lp is FrameLayout.LayoutParams) {
                        val newGravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                        if (lp.gravity != newGravity) {
                            lp.gravity = newGravity
                            changed = true
                        }
                    } else if (CONSTRAINT_LP == lp.javaClass.name) {
                        setIntField(lp, "leftToLeft", 0)
                        setIntField(lp, "rightToRight", 0)
                        setIntField(lp, "bottomToBottom", 0)
                        changed = true
                    }
                    if (changed) bar.layoutParams = lp
                }
                if (style != 1 && parent.height > 0 && parent.height <= dp(ctx, 130f).roundToInt()) {
                    parent.setBackgroundColor(Color.TRANSPARENT)
                }
            }

            val pillColor = if (dark) {
                Color.argb(if (style == 2) 70 else if (style == 3) 58 else 52, 255, 255, 255)
            } else {
                Color.argb(if (style == 2) 42 else if (style == 3) 36 else 26, 20, 24, 34)
            }
            val pillRadius = dp(ctx, maxOf(10f, cornerDp - 4f))
            for (item in items) {
                if (item == null) continue
                val v = getView.invoke(item) as? View ?: continue
                if (v.visibility == View.GONE) continue
                val isSelected = if (checkedItem != null) item === checkedItem else v.isSelected
                if (isSelected) {
                    val pill = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = pillRadius
                        setColor(pillColor)
                    }
                    v.background = pill
                    v.setTag(TAB_PILL_TAG, java.lang.Boolean.TRUE)
                } else if (java.lang.Boolean.TRUE == v.getTag(TAB_PILL_TAG)) {
                    v.background = null
                    v.setTag(TAB_PILL_TAG, null)
                }
            }

            if (java.lang.Boolean.TRUE != bar.getTag(GLASS_BAR_TAG)) {
                bar.setTag(GLASS_BAR_TAG, java.lang.Boolean.TRUE)
                host.log("Legacy60832 glass bar applied: style=$style alpha=$alphaPct corner=$cornerDp width=$widthPct bottom=$bottomDp")
                ControlCatalog.reportHit(app, "glass_bottom_bar_floating")
            }
        } catch (e: Throwable) {
            host.log("Legacy60832 glass bar skip: ${e.javaClass.simpleName}")
        }
    }

    private fun installBookmallChannels(module: XposedModule, app: Application, loader: ClassLoader?, host: Host): Boolean {
        return try {
            val dataCls = Class.forName(BOOKMALL_TAB_DATA, false, loader)
            val getList = dataCls.getMethod("getBookMallTabDataList")
            val getSelect = dataCls.getMethod("getSelectIndex")
            val shrank = ThreadLocal<Boolean>()
            module.hook(getList).intercept { chain ->
                val res = chain.proceed()
                val list = res as? List<*> ?: return@intercept res
                if (list.isEmpty()) return@intercept res
                val flags = host.snapshot()
                if (Rules.allChannelsHidden(flags)) return@intercept res
                val kept = ArrayList<Any?>(list.size)
                var removed = 0
                for (tab in list) {
                    if (tab == null) continue
                    var name: String? = null
                    var type = -1
                    try {
                        val m = cachedNoArgMethod(TAB_NAME_METHOD_CACHE, tab.javaClass, "getTabName")
                        if (m !== MISSING_METHOD) name = m.invoke(tab) as? String
                    } catch (_: Throwable) {
                    }
                    try {
                        val m = cachedNoArgMethod(TAB_TYPE_METHOD_CACHE, tab.javaClass, "getTabType")
                        if (m !== MISSING_METHOD) {
                            val t = m.invoke(tab)
                            if (t is Int) type = t
                        }
                    } catch (_: Throwable) {
                    }
                    val key = channelKeyFor(name, type)
                    if (key != null && host.on(key)) {
                        removed++
                        ControlCatalog.reportHit(app, key)
                    } else {
                        kept.add(tab)
                    }
                }
                if (kept.isEmpty() || removed == 0) return@intercept res
                shrank.set(true)
                host.log("Legacy60832 channels filtered: kept=${kept.size} removed=$removed")
                kept
            }
            module.hook(getSelect).intercept { chain ->
                val res = chain.proceed()
                if (shrank.get() == true) {
                    shrank.remove()
                    return@intercept 0
                }
                res
            }
            true
        } catch (e: Throwable) {
            host.log("Legacy60832 channels skip: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun installSplash(module: XposedModule, app: Application, loader: ClassLoader?, host: Host): Boolean {
        if (!host.on("hide_splash_ad")) return false
        return try {
            val cls = Class.forName(NS_UTILS, false, loader)
            val canShow = cls.getDeclaredMethod("canShowScreenAd", Any::class.java)
            module.hook(canShow).intercept {
                ControlCatalog.reportHit(app, "hide_splash_ad")
                ControlCatalog.reportHit(app, "com.dragon.read.pages.splash.AttributionManager")
                java.lang.Boolean.FALSE
            }
            true
        } catch (e: Throwable) {
            host.log("Legacy60832 splash skip: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun installPopups(module: XposedModule, app: Application, loader: ClassLoader?, host: Host): Boolean {
        return try {
            val popCls = Class.forName(POP_IMPL, false, loader)
            var hooked = 0
            // In 6.0.8.32, popup dispatch moved to pop.e#a(Activity, pop.c, ..., b$a, String).
            for (method in popCls.declaredMethods) {
                if (method.name != "a") continue
                val params = method.parameterTypes
                if (params.size != 5 || POP_PROP != params[1].name) continue
                module.hook(method).intercept { chain ->
                    val name = readPopName(chain.getArg(1))
                    val reason = blockReasonForPop(name, host.snapshot())
                    if (reason != null) {
                        ControlCatalog.reportHit(app, "com.dragon.read.pop.PopProxy")
                        ControlCatalog.reportHit(app, reason)
                        host.log("Legacy60832 pop blocked: $name ($reason)")
                        val cb = chain.getArg(3)
                        if (cb != null) {
                            try {
                                cb.javaClass.getMethod("a").invoke(cb)
                            } catch (_: Throwable) {
                            }
                        }
                        return@intercept null
                    }
                    chain.proceed()
                }
                hooked++
            }
            hooked > 0
        } catch (e: Throwable) {
            host.log("Legacy60832 popups skip: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun installBigRedPacket(module: XposedModule, app: Application, loader: ClassLoader?, host: Host): Boolean {
        if (!host.on("hide_earn") && !host.on("hide_welfare_float")) return false
        return try {
            val cls = Class.forName(BIG_RED_PACKET, false, loader)
            var hooked = 0
            for (m in cls.declaredMethods) {
                if (m.name != "a") continue
                val p = m.parameterTypes
                if (p.size == 2 && p[0].name == "android.app.Activity" && m.returnType == Boolean::class.javaPrimitiveType) {
                    module.hook(m).intercept {
                        host.log("Legacy60832 big red packet blocked")
                        ControlCatalog.reportHit(app, "hide_earn")
                        java.lang.Boolean.FALSE
                    }
                    hooked++
                } else if (p.size == 3 && p[0].name == "android.app.Activity" && m.returnType == Void.TYPE) {
                    val cbIdx = if (p[1].name == "java.lang.String") 2 else 1
                    module.hook(m).intercept { chain ->
                        host.log("Legacy60832 big red packet blocked (3-arg)")
                        ControlCatalog.reportHit(app, "hide_earn")
                        val cb = chain.getArg(cbIdx)
                        if (cb != null) {
                            try {
                                cb.javaClass.getMethod("a", Int::class.javaPrimitiveType, String::class.java)
                                    .invoke(cb, 90080, "server_not_pop")
                            } catch (_: Throwable) {
                            }
                        }
                        null
                    }
                    hooked++
                }
            }
            hooked > 0
        } catch (e: Throwable) {
            host.log("Legacy60832 big red packet skip: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun installWidgetPrompt(module: XposedModule, app: Application, loader: ClassLoader?, host: Host): Boolean {
        if (!host.on("hide_widget_prompt")) return false
        return try {
            val mgrCls = Class.forName(APP_WIDGET_MGR, false, loader)
            var hooked = 0
            for (m in mgrCls.declaredMethods) {
                if (m.name == "requestPinAppWidget") {
                    module.hook(m).intercept {
                        host.log("Legacy60832 widget pin prompt blocked")
                        ControlCatalog.reportHit(app, "hide_widget_prompt")
                        java.lang.Boolean.FALSE
                    }
                    hooked++
                }
            }
            hooked > 0
        } catch (e: Throwable) {
            host.log("Legacy60832 widget prompt skip: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun readPopName(def: Any?): String? {
        if (def == null) return null
        if (def is Enum<*>) return def.name
        try {
            val id = def.javaClass.getMethod("getID").invoke(def)
            if (id is String && id.isNotEmpty()) return id
        } catch (_: Throwable) {
        }
        try {
            val priv = def.javaClass.getMethod("getPrivateName").invoke(def)
            if (priv is String && priv.isNotEmpty()) return priv
        } catch (_: Throwable) {
        }
        return null
    }

    private fun installBanners(module: XposedModule, app: Application, loader: ClassLoader?, host: Host): Boolean {
        var hooked = 0
        if (host.on("hide_banner")) {
            try {
                val baseBanner = Class.forName(BASE_BANNER, false, loader)
                val attach = baseBanner.getDeclaredMethod("onAttachedToWindow")
                module.hook(attach).intercept { chain ->
                    val res = chain.proceed()
                    val v = chain.thisObject
                    if (v is View) {
                        host.hide(v, "hide_banner")
                        ControlCatalog.reportHit(app, "hide_banner")
                    }
                    res
                }
                hooked++
            } catch (e: Throwable) {
                host.log("Legacy60832 banner skip: ${e.javaClass.simpleName}")
            }
        }
        if (host.on("hide_reader_ads")) {
            for (clsName in arrayOf(FRONT_BANNER, FRONT_TOP_BANNER)) {
                try {
                    val cls = Class.forName(clsName, false, loader)
                    for (ctor in cls.declaredConstructors) {
                        module.hook(ctor).intercept { chain ->
                            val res = chain.proceed()
                            val v = chain.thisObject
                            if (v is View) {
                                host.hide(v, "hide_reader_ads")
                                ControlCatalog.reportHit(app, "com.dragon.read.reader.ad.ReaderAdManager")
                                ControlCatalog.reportHit(app, "hide_reader_ads")
                            }
                            res
                        }
                    }
                    hooked++
                } catch (_: Throwable) {
                }
            }
        }
        return hooked > 0
    }

    private fun installMineEntries(module: XposedModule, app: Application, loader: ClassLoader?, host: Host): Boolean {
        if (!host.on("mine_shop") && !host.on("mine_game")) return false
        var hooked = 0
        try {
            if (host.on("mine_shop")) {
                val single = Class.forName(MINE_EC_SINGLE, false, loader)
                for (ctor in single.declaredConstructors) {
                    module.hook(ctor).intercept { chain ->
                        val res = chain.proceed()
                        val v = chain.thisObject
                        if (v is View) {
                            host.hide(v, "mine_shop")
                            ControlCatalog.reportHit(app, "mine_shop")
                        }
                        res
                    }
                }
                hooked++
            }
        } catch (_: Throwable) {
        }
        try {
            val combo = Class.forName(MINE_EC_GAME, false, loader)
            val getEc = combo.getMethod("getEcLayout")
            val getGame = combo.getMethod("getGameLayout")
            val getDivider = combo.getMethod("getDivider")
            for (m in combo.declaredMethods) {
                if (m.name == "a" && m.parameterCount == 2) {
                    module.hook(m).intercept { chain ->
                        val res = chain.proceed()
                        try {
                            val target = chain.thisObject
                            if (host.on("mine_shop")) {
                                (getEc.invoke(target) as? View)?.let {
                                    host.hide(it, "mine_shop")
                                    ControlCatalog.reportHit(app, "mine_shop")
                                }
                            }
                            if (host.on("mine_game")) {
                                (getGame.invoke(target) as? View)?.let {
                                    host.hide(it, "mine_game")
                                    ControlCatalog.reportHit(app, "mine_game")
                                }
                            }
                            if (host.on("mine_shop") && host.on("mine_game")) {
                                (getDivider.invoke(target) as? View)?.let { host.hide(it, "mine_shop") }
                            }
                        } catch (_: Throwable) {
                        }
                        res
                    }
                    hooked++
                }
            }
        } catch (_: Throwable) {
        }
        return hooked > 0
    }

    private fun installMineListFilter(module: XposedModule, app: Application, loader: ClassLoader?, host: Host): Boolean {
        return try {
            val mineAdapterCls = Class.forName(MINE_ADAPTER, false, loader)
            val baseAdapterCls = Class.forName(BASE_ADAPTER, false, loader)
            var hooked = 0
            for (m in baseAdapterCls.declaredMethods) {
                if (m.name != "a") continue
                val p = m.parameterTypes
                if ((p.size == 1 && p[0] == List::class.java) ||
                    (p.size == 2 && p[0] == List::class.java && p[1] == Boolean::class.javaPrimitiveType)
                ) {
                    module.hook(m).intercept { chain ->
                        val self = chain.thisObject
                        if (self != null && mineAdapterCls.isInstance(self)) {
                            val raw = chain.getArg(0) as? List<*>
                            if (!raw.isNullOrEmpty()) {
                                val filtered = ArrayList<Any?>(raw.size)
                                var removed = 0
                                for (item in raw) {
                                    if (item == null) continue
                                    val label = readCharSeqField(item, "a")
                                    val type = readStringField(item, "i")
                                    val key = mineKeyFor(label, type)
                                    if (key != null && host.on(key)) {
                                        removed++
                                        ControlCatalog.reportHit(app, key)
                                    } else {
                                        filtered.add(item)
                                    }
                                }
                                if (removed > 0) {
                                    val keptNames = filtered.joinToString(",") {
                                        "${readCharSeqField(it, "a")}/${readStringField(it, "i")}"
                                    }
                                    host.log("Legacy60832 mine items filtered: kept=${filtered.size} removed=$removed keptItems=[$keptNames]")
                                    return@intercept if (p.size == 1) {
                                        chain.proceed(arrayOf(filtered))
                                    } else {
                                        chain.proceed(arrayOf(filtered, chain.getArg(1)))
                                    }
                                }
                            }
                        }
                        chain.proceed()
                    }
                    hooked++
                }
            }
            hooked > 0
        } catch (e: Throwable) {
            host.log("Legacy60832 mine filter skip: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun installVip(module: XposedModule, loader: ClassLoader?, host: Host): Boolean {
        if (!host.on("local_vip")) return false
        var hooked = 0
        for (clsName in arrayOf(NS_VIP, NS_COMMON)) {
            try {
                val cls = Class.forName(clsName, false, loader)
                for (m in cls.declaredMethods) {
                    val n = m.name
                    if (m.returnType == Boolean::class.javaPrimitiveType &&
                        (n == "isAnyVip" || n == "isVip" || n == "isSpecificVipOrHigher")
                    ) {
                        module.hook(m).intercept { java.lang.Boolean.TRUE }
                        hooked++
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return hooked > 0
    }

    private fun installFragmentHooks(module: XposedModule, app: Application, loader: ClassLoader?, host: Host): Boolean {
        return try {
            val absFrag = Class.forName("com.dragon.read.base.AbsFragment", false, loader)
            val onResume = absFrag.getDeclaredMethod("onResume")
            module.hook(onResume).intercept { chain ->
                val res = chain.proceed()
                val self = chain.thisObject
                if (self != null) {
                    when (self.javaClass.name) {
                        BOOKMALL_FRAG -> {
                            ControlCatalog.reportHit(app, "com.dragon.read.component.biz.impl.NewBookMallFragment")
                            applyBookmallHeader(app, self, host)
                        }
                        MINE_FRAG -> {
                            ControlCatalog.reportHit(app, "com.dragon.read.component.biz.impl.mine.FanqieMineFragmentV2")
                            applyMineSections(app, self, host)
                        }
                    }
                }
                res
            }
            true
        } catch (e: Throwable) {
            host.log("Legacy60832 fragment hooks skip: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun applyBookmallHeader(app: Application, frag: Any, host: Host) {
        if (!host.on("hide_search_bar")) return
        try {
            // In 6.0.8.32 NewBookMallFragment, m is SearchWordDisplayView and n is SlidingTabLayout.
            val search = readViewField(frag, "m") ?: return
            val tabs = readViewField(frag, "n")
            search.visibility = View.GONE
            var target: View = search
            for (depth in 0 until 3) {
                val parent = target.parent as? ViewGroup ?: break
                if (tabs != null && containsView(parent, tabs)) break
                if (parent.height > 0 && parent.height > dp(search.context, 96f).roundToInt()) break
                target = parent
            }
            target.visibility = View.GONE
            val lp = target.layoutParams
            if (lp != null && lp.height != 0) {
                lp.height = 0
                target.layoutParams = lp
            }
            host.hide(target, "hide_search_bar")
            ControlCatalog.reportHit(app, "hide_search_bar")
        } catch (_: Throwable) {
        }
    }

    private fun applyMineSections(app: Application, frag: Any, host: Host) {
        try {
            if (host.on("mine_vip")) {
                for (f in MINE_VIP_FIELDS) {
                    readViewField(frag, f)?.let {
                        host.hide(it, "mine_vip")
                        ControlCatalog.reportHit(app, "mine_vip")
                    }
                }
            }
            if (host.on("hide_income") || host.on("hide_coin")) {
                val coin = readViewField(frag, "coinBalanceLayout")
                val cash = readViewField(frag, "cashBalanceLayout")
                for (f in MINE_INCOME_FIELDS) readViewField(frag, f)?.let { host.hide(it, "hide_income") }
                val card = findCommonSmallAncestor(coin, cash)
                if (card != null && !containsAny(card, readViewField(frag, "userInfoLayout"))) {
                    host.hide(card, "hide_income")
                    val p = card.parent as? ViewGroup
                    if (p != null && p.childCount <= 2) {
                        var sibling: View? = null
                        for (i in 0 until p.childCount) {
                            val c = p.getChildAt(i)
                            if (c !== card) sibling = c
                        }
                        if (sibling is TextView && sibling.text?.toString()?.contains("赚钱") == true) {
                            host.hide(p, "hide_income")
                        }
                    }
                }
                ControlCatalog.reportHit(app, "hide_income")
            }
            if (host.on("mine_shop")) {
                readViewField(frag, "ecEntranceSingleLayout")?.let {
                    host.hide(it, "mine_shop")
                    ControlCatalog.reportHit(app, "mine_shop")
                }
            }
            if (host.on("mine_game")) {
                readViewField(frag, "gameEntranceLayout")?.let {
                    host.hide(it, "mine_game")
                    ControlCatalog.reportHit(app, "mine_game")
                }
            }
            if (host.on("hide_earn")) {
                for (f in MINE_EARN_FIELDS) readViewField(frag, f)?.let { host.hide(it, "hide_earn") }
            }
            if (host.on("hide_income") || host.on("hide_earn")) {
                val root = readViewField(frag, "rootView")
                if (root is ViewGroup) {
                    hideContainingStrip(root, "查看赚钱攻略", host, "hide_income", 14)
                    hideContainingStrip(root, "快乐攒钱", host, "hide_income", 14)
                    hideContainingStrip(root, "微信提现", host, "hide_income", 14)
                }
            }
            if (host.on("mine_creator")) {
                val root = readViewField(frag, "rootView")
                if (root is ViewGroup) hideByExactLabel(root, "创作中心", host, "mine_creator", 10)
            }
            // Collapse empty rounded card containers for BOTH grid adapter and treble row adapter.
            val root = readViewField(frag, "rootView")
            if (root is ViewGroup) {
                for (field in arrayOf("adapter", "trebleAdapter")) {
                    val ad = readObjectField(frag, field)
                    if (ad != null && getAdapterCount(ad) == 0) {
                        hideEmptyRecyclerCards(root, ad, host, 14)
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun hideByExactLabel(group: ViewGroup, label: String, host: Host, reason: String, depthLeft: Int) {
        if (depthLeft < 0) return
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i)
            if (c is TextView && c.text?.toString()?.trim() == label) {
                val p = c.parent as? ViewGroup
                val target = if (p != null && p.childCount <= 3 && p.height < dp(c.context, 72f).roundToInt()) p else c
                host.hide(target, reason)
                return
            }
            if (c is ViewGroup) hideByExactLabel(c, label, host, reason, depthLeft - 1)
        }
    }

    private fun hideContainingStrip(group: ViewGroup, needle: String, host: Host, reason: String, depthLeft: Int) {
        if (depthLeft < 0) return
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i)
            if (c is TextView && c.text?.toString()?.contains(needle) == true) {
                var target: View = c
                for (up in 0 until 3) {
                    val p = target.parent as? ViewGroup ?: break
                    if (p.height > dp(c.context, 130f).roundToInt()) break
                    target = p
                }
                host.hide(target, reason)
                continue
            }
            if (c is ViewGroup) hideContainingStrip(c, needle, host, reason, depthLeft - 1)
        }
    }

    private fun hideEmptyRecyclerCards(group: ViewGroup, targetAdapter: Any, host: Host, depthLeft: Int) {
        if (depthLeft < 0) return
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i)
            if (c.javaClass.name == "androidx.recyclerview.widget.RecyclerView") {
                try {
                    val a = c.javaClass.getMethod("getAdapter").invoke(c)
                    if (a === targetAdapter) {
                        val p = c.parent as? ViewGroup
                        val card = if (p != null && p.childCount <= 2 && p.height < dp(c.context, 120f).roundToInt()) p else c
                        host.hide(card, "hide_income")
                        return
                    }
                } catch (_: Throwable) {
                }
            }
            if (c is ViewGroup) hideEmptyRecyclerCards(c, targetAdapter, host, depthLeft - 1)
        }
    }

    private fun getAdapterCount(adapter: Any): Int = try {
        (adapter.javaClass.getMethod("getItemCount").invoke(adapter) as? Int) ?: -1
    } catch (_: Throwable) {
        -1
    }

    private fun findCommonSmallAncestor(a: View?, b: View?): View? {
        if (a == null || b == null) return null
        var p = a.parent as? View
        var i = 0
        while (i < 3 && p != null) {
            if (containsView(p, b) && p.height < dp(a.context, 220f).roundToInt()) return p
            p = p.parent as? View
            i++
        }
        return null
    }

    private fun containsAny(root: View, vararg targets: Any?): Boolean =
        targets.any { it is View && containsView(root, it) }

    private fun containsView(root: View, target: View): Boolean {
        if (root === target) return true
        if (root !is ViewGroup) return false
        for (i in 0 until root.childCount) {
            if (containsView(root.getChildAt(i), target)) return true
        }
        return false
    }

    private fun setIntField(obj: Any, fieldName: String, value: Int) {
        try {
            obj.javaClass.getField(fieldName).setInt(obj, value)
        } catch (_: Throwable) {
        }
    }

    private fun cachedNoArgMethod(cache: MutableMap<Class<*>, Method>, cls: Class<*>, name: String): Method {
        cache[cls]?.let { return it }
        val resolved = try {
            cls.getMethod(name)
        } catch (_: Throwable) {
            MISSING_METHOD
        }
        cache[cls] = resolved
        return resolved
    }

    private fun readObjectField(obj: Any, fieldName: String): Any? {
        val objClass = obj.javaClass
        val fields = synchronized(FIELD_CACHE) {
            FIELD_CACHE.getOrPut(objClass) { ConcurrentHashMap() }
        }
        var f = fields[fieldName]
        if (f == null) {
            var cls: Class<*>? = objClass
            var found: Field? = null
            while (cls != null && cls != Any::class.java) {
                try {
                    found = cls.getDeclaredField(fieldName).apply { isAccessible = true }
                    break
                } catch (_: NoSuchFieldException) {
                    cls = cls.superclass
                } catch (_: Throwable) {
                    break
                }
            }
            f = found ?: MISSING_FIELD
            fields[fieldName] = f
        }
        if (f === MISSING_FIELD) return null
        return try {
            f.get(obj)
        } catch (_: Throwable) {
            null
        }
    }

    private fun readViewField(obj: Any, fieldName: String): View? = readObjectField(obj, fieldName) as? View

    private fun readCharSeqField(obj: Any?, fieldName: String): CharSequence? = try {
        if (obj == null) null else obj.javaClass.getField(fieldName).get(obj) as? CharSequence
    } catch (_: Throwable) {
        null
    }

    private fun readStringField(obj: Any?, fieldName: String): String? = try {
        if (obj == null) null else obj.javaClass.getField(fieldName).get(obj) as? String
    } catch (_: Throwable) {
        null
    }

    private fun dp(ctx: Context, dp: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, ctx.resources.displayMetrics)
}
