package io.github.mianxyz.fanqiecustomizer

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Restores Fanqie's classic 6.0.x official bottom-bar icons on newer builds
 * without redistributing any host PNG/WebP assets inside Pulp.
 *
 * Primary path resolves the host APK's own built-in `v571`/`series_mall`
 * drawables by name via [Resources.getIdentifier]. If a specific host build strips
 * a drawable, a crisp geometric fallback matching the same silhouette is rendered.
 */
object LegacyTabIcons {
    const val KEY = "glass_bar_legacy_icons"
    const val ICONS_ONLY_KEY = "glass_bar_icons_only"
    const val ICON_SIZE_KEY = "glass_bar_icon_size"
    const val DEFAULT_ICON_SIZE_DP = 22
    private const val ICON_TAG = 0x506C7031
    private const val STATE_TAG = 0x506C7032
    private const val ORIG_TEXT_SP_TAG = 0x506C7033
    private const val ORIG_ICON_VIS_TAG = 0x506C7034
    private const val CENTER_LISTENER_TAG = 0x506C7035
    private const val ORIG_TEXT_VIS_TAG = 0x506C7036
    private const val ALIGN_SPEC_TAG = 0x506C7037
    private const val ORIG_LABEL_VIEW_TAG = 0x506C7038

    private val ICON_METHOD_CACHE: MutableMap<Class<*>, WeakReference<Method>?> = Collections.synchronizedMap(WeakHashMap())
    private val TEXT_METHOD_CACHE: MutableMap<Class<*>, WeakReference<Method>?> = Collections.synchronizedMap(WeakHashMap())
    private val CUSTOM_GET_TEXT: MutableMap<Class<*>, WeakReference<Method>?> = Collections.synchronizedMap(WeakHashMap())
    private val CUSTOM_GET_SIZE_PX: MutableMap<Class<*>, WeakReference<Method>?> = Collections.synchronizedMap(WeakHashMap())
    private val CUSTOM_SET_SIZE_SP: MutableMap<Class<*>, WeakReference<Method>?> = Collections.synchronizedMap(WeakHashMap())
    private val CUSTOM_GET_COLOR: MutableMap<Class<*>, WeakReference<Method>?> = Collections.synchronizedMap(WeakHashMap())
    private val BADGE_SETTER_CACHE: MutableMap<Class<*>, WeakReference<Method>?> = Collections.synchronizedMap(WeakHashMap())
    private val BADGE_HOOKED_CLASSES: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val MAINBAR_CMD_HOOKED: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val LABEL_VIS_HOOKED_CLASSES: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val PURE_TEXT_HOOKED_CLASSES: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val BADGE_TEXT_CACHE: MutableMap<Class<*>, WeakReference<Method>?> = Collections.synchronizedMap(WeakHashMap())
    private val BADGE_CLEARED: MutableSet<Any> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val COMPOSE_CLASS_CACHE: MutableMap<Class<*>, Boolean> =
        Collections.synchronizedMap(WeakHashMap())
    private val CUSTOM_LABEL_CLASS_CACHE: MutableMap<Class<*>, Boolean> =
        Collections.synchronizedMap(WeakHashMap())
    @Volatile private var lastBadgeHookedClass: Class<*>? = null
    private const val ALIGN_RUNNABLE_TAG = 0x506C7039
    private const val CACHED_ICON_TAG = 0x506C703A
    private const val CACHED_LABEL_TAG = 0x506C703B
    private const val ALIGN_CACHE_TAG = 0x506C703C
    private const val BADGE_CLEARED_TAG = 0x506C703D
    private const val LABEL_CACHE_TAG = 0x506C703E
    private class LabelScanCache(
        val labels: ArrayList<WeakReference<View>>,
        var childSig: Int,
        var lastScanMs: Long
    )
    private val DRAWABLE_ID_CACHE: MutableMap<Resources, MutableMap<String, Int>> =
        Collections.synchronizedMap(WeakHashMap())
    private val DRAWABLE_STATE_CACHE: MutableMap<Resources, MutableMap<Int, Drawable.ConstantState?>> =
        Collections.synchronizedMap(WeakHashMap())

    class IconSpec(
        @JvmField val names: Array<String>,
        @JvmField val tintable: Boolean
    )

    /** Exact host drawable lookup order verified against 6.0.8.32, 7.3.9.32, 7.4.7.32, and 7.4.9.32 APKs. */
    @JvmStatic
    fun specFor(tabType: String?, checked: Boolean, dark: Boolean): IconSpec? {
        if (tabType == null) return null
        val st = if (checked) "checked" else "unchecked"
        val theme = if (dark) "dark" else "light"
        return when (tabType) {
            "BookStore" -> IconSpec(
                arrayOf(
                    "fqbase_icon_book_mall_${st}_120_v571_$theme",
                    "icon_book_mall_${st}_120_v571_$theme",
                    "icon_book_mall_${st}_$theme"
                ), false
            )
            "Category" -> IconSpec(
                arrayOf("icon_category_${st}_120_v571_$theme"), false
            )
            "VideoSeriesFeedTab" -> IconSpec(
                arrayOf(
                    "icon_series_mall_${st}_dark",
                    "ic_video_mall_${st}_dark",
                    "icon_video_unchecked_v609_$theme"
                ), true
            )
            "LuckyBenefit" -> IconSpec(
                arrayOf(
                    "icon_polaris_${st}_120_v571_$theme",
                    "icon_polaris_${st}_120_$theme"
                ), false
            )
            "Bookshelf", "BookShelf" -> IconSpec(
                arrayOf("icon_bookshelf_${st}_120_v571_$theme"), false
            )
            "MyProfile" -> IconSpec(
                arrayOf("icon_mine_${st}_120_v571_$theme"), false
            )
            else -> null
        }
    }

    @JvmStatic
    fun shouldTint(tabType: String?): Boolean = tabType == "VideoSeriesFeedTab"

    @JvmStatic
    fun iconTintColor(checked: Boolean, dark: Boolean): Int {
        if (dark) return if (checked) 0xFFFFFFFF.toInt() else 0xA6FFFFFF.toInt()
        return if (checked) 0xFF141822.toInt() else 0xFF9AA0AA.toInt()
    }

    /**
     * Exact tint for host `icon_series_mall_*_dark` WebPs, which already bake alpha into pixels:
     * unchecked maxA=77 (matches v571_light maxA=76 black when tinted #000000, and v571_dark maxA=51
     * white when tinted 0xA6FFFFFF); checked maxA=204 (boosted 1.25x to #000000@255 in light mode,
     * matches v571_dark maxA=204 white in dark mode).
     */
    @JvmStatic
    fun seriesHostTintColor(checked: Boolean, dark: Boolean): Int {
        if (dark) return if (checked) 0xFFFFFFFF.toInt() else 0xA6FFFFFF.toInt()
        return 0xFF000000.toInt()
    }

    private val SERIES_LIGHT_UNCHECKED_FILTER by lazy {
        PorterDuffColorFilter(0xFF000000.toInt(), PorterDuff.Mode.SRC_IN)
    }
    private val SERIES_LIGHT_CHECKED_FILTER by lazy {
        ColorMatrixColorFilter(
            floatArrayOf(
                0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 1.25f, 0f
            )
        )
    }
    private val SERIES_DARK_UNCHECKED_FILTER by lazy {
        PorterDuffColorFilter(0xA6FFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
    }
    private val SERIES_DARK_CHECKED_FILTER by lazy {
        PorterDuffColorFilter(0xFFFFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
    }

    private fun seriesHostTintFilter(checked: Boolean, dark: Boolean): ColorFilter =
        if (dark) {
            if (checked) SERIES_DARK_CHECKED_FILTER else SERIES_DARK_UNCHECKED_FILTER
        } else {
            if (checked) SERIES_LIGHT_CHECKED_FILTER else SERIES_LIGHT_UNCHECKED_FILTER
        }

    /** Ensure a comfortable vertical height when rendering icon + label stacked tabs. */
    @JvmStatic
    fun ensureBarHeight(bar: View?, minDp: Int) {
        if (bar == null) return
        val density = bar.resources.displayMetrics.density
        val minPx = (minDp * density).roundToInt()
        if (bar.minimumHeight < minPx) bar.minimumHeight = minPx
        val lp = bar.layoutParams
        if (lp != null && lp.height > 0 && lp.height < minPx) {
            lp.height = minPx
            bar.layoutParams = lp
        }
    }

    /**
     * Apply official 6.0.x icon to a single host tab button without altering
     * `BottomTabBarLayout`'s direct child list or click indices.
     */
    @JvmStatic
    fun minBarHeightDp(iconsOnly: Boolean, iconSizeDp: Int): Int {
        val clamped = Rules.clampInt(ICON_SIZE_KEY, iconSizeDp)
        return if (iconsOnly) maxOf(52, clamped + 24) else maxOf(60, clamped + 36)
    }

    @JvmStatic
    fun shouldSuppressBadgeText(iconsOnly: Boolean, text: String?): Boolean =
        iconsOnly && !text.isNullOrEmpty()

    @JvmStatic
    fun shouldSuppressMainbarCommand(iconsOnly: Boolean, commandClassName: String?): Boolean =
        iconsOnly && commandClassName == "com.dragon.read.kmp.mainbar.y0\$e"

    @JvmStatic
    fun coercedTabLabelVisibility(iconsOnly: Boolean, requestedVisibility: Int): Int =
        if (iconsOnly) View.GONE else requestedVisibility

    @JvmStatic
    fun installEarlyBadgeHooks(
        module: XposedModule?,
        loader: ClassLoader?,
        buttonInterface: Class<*>?,
        iconsOnly: Boolean
    ) {
        if (!iconsOnly || module == null || loader == null || buttonInterface == null) return
        val pkg = buttonInterface.name.substringBeforeLast('.', "")
        if (pkg.isEmpty()) return
        for (suffix in arrayOf(".t", ".j")) {
            val candidate = try {
                Class.forName(pkg + suffix, false, loader)
            } catch (_: Throwable) {
                null
            } ?: continue
            if (buttonInterface.isAssignableFrom(candidate)) {
                hookBadgeSetterClass(module, candidate)
                if (PURE_TEXT_HOOKED_CLASSES.add(candidate)) {
                    try {
                        val pureText = candidate.getDeclaredMethod("turn2PureTextStyle")
                        if (pureText.returnType == Void.TYPE) {
                            pureText.isAccessible = true
                            module.hook(pureText).intercept { null }
                        }
                    } catch (_: Throwable) {
                        PURE_TEXT_HOOKED_CLASSES.remove(candidate)
                    }
                }
            }
        }
        try {
            val labelCls = Class.forName("$pkg.l", false, loader)
            if (LABEL_VIS_HOOKED_CLASSES.add(labelCls)) {
                try {
                    val setVis = labelCls.getDeclaredMethod("setVisibility", Int::class.javaPrimitiveType!!)
                    val getText = labelCls.methods.firstOrNull {
                        it.name == "getText" && it.parameterTypes.isEmpty() && it.returnType == String::class.java
                    }
                    val setSize = labelCls.methods.firstOrNull {
                        it.name == "setTextSizeSp" && it.parameterTypes.size == 1 &&
                            it.parameterTypes[0] == Float::class.javaPrimitiveType
                    }
                    if (setVis.returnType == Void.TYPE && getText != null && setSize != null) {
                        setVis.isAccessible = true
                        module.hook(setVis).intercept { chain ->
                            val requested = chain.getArg(0) as? Int ?: View.GONE
                            val coerced = coercedTabLabelVisibility(true, requested)
                            if (requested != coerced) {
                                chain.proceed(arrayOf(coerced))
                            } else {
                                chain.proceed()
                            }
                        }
                        val getReqVis = labelCls.methods.firstOrNull {
                            it.name.startsWith("getRequestedVisibility") &&
                                it.parameterTypes.isEmpty() &&
                                it.returnType == Int::class.javaPrimitiveType
                        }
                        if (getReqVis != null) {
                            getReqVis.isAccessible = true
                            module.hook(getReqVis).intercept { View.GONE }
                        }
                    }
                } catch (_: Throwable) {
                    LABEL_VIS_HOOKED_CLASSES.remove(labelCls)
                }
            }
        } catch (_: Throwable) {
            // Older non-KMP builds (7.3.9.32 / 7.4.7.32) do not ship SharedMainTabRenderer's custom label view.
        }
        try {
            val cmdBase = Class.forName("com.dragon.read.kmp.mainbar.y0", false, loader)
            val showCls = Class.forName("com.dragon.read.kmp.mainbar.y0\$e", false, loader)
            val hideCls = Class.forName("com.dragon.read.kmp.mainbar.y0\$b", false, loader)
            val hideInstance = hideCls.declaredFields.firstOrNull {
                java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == hideCls
            }?.apply { isAccessible = true }?.get(null) ?: return
            val renderer = Class.forName("$pkg.a0", false, loader)
            var found: Method? = null
            for (m in renderer.declaredMethods) {
                val p = m.parameterTypes
                if (m.returnType == Void.TYPE && p.size == 1 && p[0] == cmdBase) {
                    if (found != null) {
                        found = null
                        break
                    }
                    found = m
                }
            }
            val dispatch = found ?: return
            dispatch.isAccessible = true
            if (MAINBAR_CMD_HOOKED.add(renderer)) {
                try {
                    module.hook(dispatch).intercept { chain ->
                        val cmd = chain.getArg(0)
                        if (cmd != null && (cmd.javaClass === showCls || shouldSuppressMainbarCommand(true, cmd.javaClass.name))) {
                            chain.proceed(arrayOf(hideInstance))
                        } else {
                            chain.proceed()
                        }
                    }
                } catch (_: Throwable) {
                    MAINBAR_CMD_HOOKED.remove(renderer)
                }
            }
        } catch (_: Throwable) {
            // Older non-KMP builds (7.3.9.32 / 7.4.7.32) do not ship mainbar.y0 / SharedMainTabRenderer.
        }
    }

    private fun hookBadgeSetterClass(module: XposedModule, cls: Class<*>): Method? {
        val setter = findBadgeSetter(cls) ?: return null
        if (lastBadgeHookedClass !== cls && BADGE_HOOKED_CLASSES.add(cls)) {
            try {
                module.hook(setter).intercept { chain ->
                    val raw = chain.getArg(1) as? String
                    if (shouldSuppressBadgeText(true, raw)) {
                        chain.proceed(arrayOf(chain.getArg(0), ""))
                    } else {
                        chain.proceed()
                    }
                }
                lastBadgeHookedClass = cls
            } catch (_: Throwable) {
                BADGE_HOOKED_CLASSES.remove(cls)
            }
        } else if (lastBadgeHookedClass !== cls) {
            lastBadgeHookedClass = cls
        }
        return setter
    }

    @JvmStatic
    fun shouldRescanLabels(
        hasCache: Boolean,
        prevSig: Int,
        curSig: Int,
        lastScanMs: Long,
        nowMs: Long,
        busy: Boolean
    ): Boolean {
        if (!hasCache || prevSig != curSig) return true
        if (busy) return false
        return nowMs - lastScanMs >= 1000L
    }

    @JvmStatic
    fun suppressBadge(module: XposedModule?, button: Any?, iconsOnly: Boolean) {
        suppressBadge(module, button, null, iconsOnly)
    }

    @JvmStatic
    fun suppressBadge(module: XposedModule?, button: Any?, buttonView: View?, iconsOnly: Boolean) {
        if (!iconsOnly || module == null || button == null) return
        val cls = button.javaClass
        val hookedFast = lastBadgeHookedClass === cls
        if (hookedFast && buttonView?.getTag(BADGE_CLEARED_TAG) == true) return
        val setter = hookBadgeSetterClass(module, cls) ?: return
        val needClear = if (buttonView != null) {
            if (buttonView.getTag(BADGE_CLEARED_TAG) == true) false
            else {
                buttonView.setTag(BADGE_CLEARED_TAG, true)
                true
            }
        } else {
            BADGE_CLEARED.add(button)
        }
        if (needClear) {
            try {
                val getter = cachedMethod(BADGE_TEXT_CACHE, cls, "getBubbleText")
                val existing = getter?.invoke(button) as? String
                if (!existing.isNullOrEmpty()) {
                    setter.invoke(button, 0, "")
                }
            } catch (_: Throwable) {
            }
        }
    }

    @JvmStatic
    fun hasVisibleLabel(buttonView: View?): Boolean {
        if (buttonView == null) return false
        val labels = cachedLabels(buttonView)
        for (i in 0 until labels.size) {
            val view = labels[i].get() ?: continue
            if (view.visibility != View.GONE && isVisibleInContainer(buttonView, view)) return true
        }
        return false
    }

    private fun buttonChildSig(root: View): Int {
        if (root !is ViewGroup) return 0
        val count = root.childCount
        var sig = count
        for (i in 0 until count) {
            val child = root.getChildAt(i)
            sig = 31 * sig + System.identityHashCode(child)
            if (child is ViewGroup) sig = 31 * sig + child.childCount
        }
        return sig
    }

    private fun isVisibleInContainer(root: View, target: View): Boolean {
        var cur: View? = target
        var depth = 0
        while (depth < 6 && cur != null) {
            if (cur.visibility == View.GONE) return false
            if (cur === root) return true
            val parent = cur.parent
            if (parent !is View) return false
            cur = parent
            depth++
        }
        return false
    }

    private fun cachedLabels(buttonView: View): ArrayList<WeakReference<View>> {
        val cache = buttonView.getTag(LABEL_CACHE_TAG) as? LabelScanCache
        val sig = buttonChildSig(buttonView)
        val now = android.os.SystemClock.uptimeMillis()
        val busy = cache != null && ScrollWorkGate.busy(buttonView)
        if (!shouldRescanLabels(cache != null, cache?.childSig ?: 0, sig, cache?.lastScanMs ?: 0L, now, busy)) {
            return cache!!.labels
        }
        val target = cache ?: LabelScanCache(ArrayList(2), sig, now).also {
            buttonView.setTag(LABEL_CACHE_TAG, it)
        }
        target.labels.clear()
        scanLabelNodes(buttonView, target.labels, 0)
        target.childSig = sig
        target.lastScanMs = now
        return target.labels
    }

    private fun isComposeClass(cls: Class<*>): Boolean {
        synchronized(COMPOSE_CLASS_CACHE) {
            COMPOSE_CLASS_CACHE[cls]?.let { return it }
        }
        val name = cls.name
        val result = name.contains("ComposeView") || name.contains("AndroidComposeView")
        synchronized(COMPOSE_CLASS_CACHE) {
            COMPOSE_CLASS_CACHE[cls] = result
        }
        return result
    }

    private fun scanLabelNodes(view: View, out: ArrayList<WeakReference<View>>, depth: Int) {
        if (depth > 5 || view.tag == ICON_TAG || isComposeClass(view.javaClass)) return
        if (view is TextView || isCustomLabelView(view)) {
            out.add(WeakReference(view))
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                scanLabelNodes(view.getChildAt(i), out, depth + 1)
            }
        }
    }

    private fun isCustomLabelView(view: View): Boolean {
        if (view is ViewGroup || view is TextView) return false
        val cls = view.javaClass
        synchronized(CUSTOM_LABEL_CLASS_CACHE) {
            CUSTOM_LABEL_CLASS_CACHE[cls]?.let { return it }
        }
        val result = try {
            cachedMethod(CUSTOM_GET_TEXT, cls, "getText") != null &&
                cachedMethod(CUSTOM_SET_SIZE_SP, cls, "setTextSizeSp", Float::class.javaPrimitiveType!!) != null
        } catch (_: Throwable) {
            false
        }
        synchronized(CUSTOM_LABEL_CLASS_CACHE) {
            CUSTOM_LABEL_CLASS_CACHE[cls] = result
        }
        return result
    }

    private fun findBadgeSetter(cls: Class<*>): Method? {
        synchronized(BADGE_SETTER_CACHE) {
            if (BADGE_SETTER_CACHE.containsKey(cls)) {
                return BADGE_SETTER_CACHE[cls]?.get()
            }
        }
        var found: Method? = null
        for (m in cls.declaredMethods) {
            val p = m.parameterTypes
            if (m.returnType == Void.TYPE && p.size == 2 && p[0] == Int::class.javaPrimitiveType && p[1] == String::class.java) {
                if (found != null) {
                    found = null
                    break
                }
                found = m
            }
        }
        found?.isAccessible = true
        synchronized(BADGE_SETTER_CACHE) {
            BADGE_SETTER_CACHE[cls] = found?.let { WeakReference(it) }
        }
        return found
    }

    private fun hideAllLabels(buttonView: View, iconView: ImageView): Boolean {
        val labels = cachedLabels(buttonView)
        var changed = false
        for (i in 0 until labels.size) {
            val view = labels[i].get() ?: continue
            if (view === iconView) continue
            if (view.getTag(ORIG_TEXT_VIS_TAG) == null) {
                view.setTag(ORIG_TEXT_VIS_TAG, view.visibility)
            }
            if (view.visibility != View.GONE) {
                view.visibility = View.GONE
                changed = true
            }
        }
        return changed
    }

    private fun restoreHiddenLabels(view: View, iconView: ImageView, primary: View?, depth: Int) {
        if (depth > 5 || view === iconView) return
        val name = view.javaClass.name
        if (name.contains("ComposeView") || name.contains("AndroidComposeView")) return
        if (view !== primary && (view is TextView || isCustomLabelView(view))) {
            val origVis = view.getTag(ORIG_TEXT_VIS_TAG)
            if (origVis is Int && view.visibility != origVis) {
                view.visibility = origVis
            }
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                restoreHiddenLabels(view.getChildAt(i), iconView, primary, depth + 1)
            }
        }
    }

    @JvmStatic
    @JvmOverloads
    fun applyToButton(
        button: Any?,
        buttonView: View?,
        tabType: String?,
        checked: Boolean,
        dark: Boolean,
        iconsOnly: Boolean = false,
        iconSizeDp: Int = DEFAULT_ICON_SIZE_DP
    ): Boolean {
        if (buttonView == null || tabType == null) return false
        val spec = specFor(tabType, checked, dark) ?: return false
        val ctx = buttonView.context ?: return false
        val clampedDp = Rules.clampInt(ICON_SIZE_KEY, iconSizeDp)

        var iconView = cachedView(buttonView, CACHED_ICON_TAG) as? ImageView
        if (iconView == null || iconView.visibility == View.GONE && iconView.tag != ICON_TAG) {
            iconView = findImageView(button, buttonView)
            if (iconView == null) {
                iconView = buttonView.findViewWithTag(ICON_TAG)
            }
            if (iconView != null) buttonView.setTag(CACHED_ICON_TAG, WeakReference(iconView))
        }
        var labelView = cachedView(buttonView, CACHED_LABEL_TAG)
        if (labelView == null || !isDescendant(buttonView, labelView)) {
            labelView = findLabelView(button, buttonView, iconsOnly)
            if (labelView != null) buttonView.setTag(CACHED_LABEL_TAG, WeakReference(labelView))
        }
        var created = false
        if (iconView == null && buttonView is ViewGroup && labelView != null) {
            iconView = injectIconView(ctx, buttonView, labelView, iconsOnly, clampedDp)
            buttonView.setTag(CACHED_ICON_TAG, WeakReference(iconView))
            created = iconView != null
        }
        if (iconView == null) return false

        val effectiveChecked = checked || (labelView != null && labelView.isSelected)
        val prevState = iconView.getTag(STATE_TAG) as? Int
        val baseKey = packStateKey(tabType, effectiveChecked, dark, iconsOnly, clampedDp)
        if (!created && prevState != null && (prevState and 0x7FFFFFFF) == (baseKey and 0x7FFFFFFF) &&
            iconView.visibility == View.VISIBLE
        ) {
            val hidExtra = iconsOnly && hideAllLabels(buttonView, iconView)
            alignTabContent(buttonView, iconView, labelView, iconsOnly)
            return hidExtra
        }
        val effectiveDark = dark || (effectiveChecked && isLightCustomLabel(labelView))
        val stateKey = packStateKey(tabType, effectiveChecked, effectiveDark, iconsOnly, clampedDp)
        if (!created && prevState == stateKey && iconView.visibility == View.VISIBLE) {
            val hidExtra = iconsOnly && hideAllLabels(buttonView, iconView)
            alignTabContent(buttonView, iconView, labelView, iconsOnly)
            return hidExtra
        }

        val drawable = resolveDrawable(ctx, spec, tabType, effectiveChecked, effectiveDark)
        if (iconView.getTag(ORIG_ICON_VIS_TAG) == null && iconView.tag == null) {
            iconView.setTag(ORIG_ICON_VIS_TAG, iconView.visibility)
        }
        iconView.setImageDrawable(drawable)
        iconView.scaleType = ImageView.ScaleType.FIT_CENTER
        if (spec.tintable && drawable !is SilhouetteDrawable) {
            iconView.colorFilter = seriesHostTintFilter(effectiveChecked, effectiveDark)
        } else {
            iconView.clearColorFilter()
        }
        val sizePx = dp(ctx, clampedDp.toFloat()).roundToInt()
        val ilp = iconView.layoutParams
        if (ilp != null && (ilp.width != sizePx || ilp.height != sizePx)) {
            ilp.width = sizePx
            ilp.height = sizePx
            iconView.layoutParams = ilp
        }
        iconView.visibility = View.VISIBLE
        iconView.setTag(STATE_TAG, stateKey)

        if (iconsOnly) {
            // Hide main label as well as secondary Earn/bubble/overlay labels (e.g. gd9 "赚钱", KMP Lnz7/l).
            hideAllLabels(buttonView, iconView)
        } else {
            restoreHiddenLabels(buttonView, iconView, labelView, 0)
            if (labelView != null) {
                if (labelView.getTag(ORIG_TEXT_VIS_TAG) == null) {
                    labelView.setTag(ORIG_TEXT_VIS_TAG, labelView.visibility)
                }
                val origVis = labelView.getTag(ORIG_TEXT_VIS_TAG)
                val targetVis = if (origVis is Int) origVis else View.VISIBLE
                if (labelView.visibility != targetVis) labelView.visibility = targetVis
                compactLabel(ctx, labelView)
            }
        }
        alignTabContent(buttonView, iconView, labelView, iconsOnly)
        return true
    }

    /** Exact vertical centering inside any host button container (ConstraintLayout/FrameLayout/LinearLayout). */
    @JvmStatic
    fun centerIconVertically(buttonView: View?, iconView: ImageView?) {
        alignTabContent(buttonView, iconView, null as View?, true)
    }

    @JvmStatic
    fun alignTabContent(buttonView: View?, iconView: ImageView?, textView: TextView?, iconsOnly: Boolean) {
        alignTabContent(buttonView, iconView, textView as View?, iconsOnly)
    }

    private fun cachedView(owner: View, tagId: Int): View? {
        val ref = owner.getTag(tagId) as? WeakReference<*> ?: return null
        val view = ref.get() as? View ?: return null
        return if (view.isAttachedToWindow || isDescendant(owner, view)) view else null
    }

    private class AlignSnapshot(
        var bw: Int = -1,
        var bh: Int = -1,
        var iw: Int = -1,
        var ih: Int = -1,
        var iconVis: Int = -1,
        var labelVis: Int = -1,
        var lh: Int = -1,
        var only: Boolean = false,
        var labelRef: WeakReference<View>? = null
    )

    private fun alignTabContent(buttonView: View?, iconView: ImageView?, labelView: View?, iconsOnly: Boolean) {
        if (buttonView == null || iconView == null) return
        val bw = buttonView.width
        val bh = buttonView.height
        val iw = iconView.width
        val ih = iconView.height
        val iv = iconView.visibility
        val lv = labelView?.visibility ?: View.GONE
        val lh = labelView?.height ?: 0
        val snap = iconView.getTag(ALIGN_CACHE_TAG) as? AlignSnapshot
        if (snap != null && snap.bw == bw && snap.bh == bh && snap.iw == iw && snap.ih == ih &&
            snap.iconVis == iv && snap.labelVis == lv && snap.lh == lh && snap.only == iconsOnly &&
            snap.labelRef?.get() === labelView
        ) return
        iconView.setTag(ALIGN_SPEC_TAG, if (iconsOnly) "only" else "stack")
        if (labelView != null) iconView.setTag(ORIG_LABEL_VIEW_TAG, labelView)
        var align = iconView.getTag(ALIGN_RUNNABLE_TAG) as? Runnable
        if (align == null) {
            val buttonRef = WeakReference(buttonView)
            val iconRef = WeakReference(iconView)
            align = Runnable {
                val btn = buttonRef.get() ?: return@Runnable
                val icon = iconRef.get() ?: return@Runnable
                if (icon.visibility != View.VISIBLE) return@Runnable
                val bwNow = btn.width
                val bhNow = btn.height
                val iwNow = icon.width
                val ihNow = icon.height
                if (bhNow <= 0 || ihNow <= 0) return@Runnable
                if (bwNow > 0 && iwNow > 0 && icon.parent === btn &&
                    btn.javaClass.name.endsWith("ConstraintLayout")
                ) {
                    val ixDelta = (bwNow - iwNow) * 0.5f - icon.left
                    if (abs(icon.translationX - ixDelta) > 0.5f) {
                        icon.translationX = ixDelta
                    }
                }
                val iconTop = topInContainer(btn, icon)
                if (!iconTop.isFinite()) return@Runnable
                val only = icon.getTag(ALIGN_SPEC_TAG) == "only"
                val label = icon.getTag(ORIG_LABEL_VIEW_TAG) as? View
                if (only || label == null || label.visibility != View.VISIBLE || label.height <= 0) {
                    val delta = (bhNow - ihNow) * 0.5f - iconTop
                    if (abs(icon.translationY - delta) > 0.5f) {
                        icon.translationY = delta
                    }
                    return@Runnable
                }
                val textTop = topInContainer(btn, label)
                if (!textTop.isFinite()) return@Runnable
                val th = label.height
                // TextView/custom label already includes slight vertical font padding, so 1dp layout gap renders crisp.
                val gapPx = dp(btn.context, 1f).roundToInt()
                val desiredIconTop = (bhNow - (ihNow + gapPx + th)) * 0.5f
                val desiredTextTop = desiredIconTop + ihNow + gapPx
                val iconDelta = desiredIconTop - iconTop
                val textDelta = desiredTextTop - textTop
                if (abs(icon.translationY - iconDelta) > 0.5f) {
                    icon.translationY = iconDelta
                }
                if (abs(label.translationY - textDelta) > 0.5f) {
                    label.translationY = textDelta
                }
            }
            iconView.setTag(ALIGN_RUNNABLE_TAG, align)
        }
        align.run()
        val updated = snap ?: AlignSnapshot().also { iconView.setTag(ALIGN_CACHE_TAG, it) }
        updated.bw = bw
        updated.bh = bh
        updated.iw = iw
        updated.ih = ih
        updated.iconVis = iv
        updated.labelVis = lv
        updated.lh = lh
        updated.only = iconsOnly
        if (updated.labelRef?.get() !== labelView) {
            updated.labelRef = labelView?.let { WeakReference(it) }
        }
        if (iw <= 0 || ih <= 0 || bh <= 0) {
            iconView.removeCallbacks(align)
            iconView.post(align)
        }
        if (java.lang.Boolean.TRUE != iconView.getTag(CENTER_LISTENER_TAG)) {
            iconView.setTag(CENTER_LISTENER_TAG, java.lang.Boolean.TRUE)
            val listenerAlign = align
            buttonView.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or_, ob ->
                if (l != ol || t != ot || r != or_ || b != ob) {
                    (iconView.getTag(ALIGN_CACHE_TAG) as? AlignSnapshot)?.bw = -1
                    if (iconView.getTag(ALIGN_SPEC_TAG) != null) {
                        iconView.removeCallbacks(listenerAlign)
                        iconView.post(listenerAlign)
                    }
                }
            }
        }
    }

    private fun packStateKey(tabType: String, checked: Boolean, dark: Boolean, iconsOnly: Boolean, clampedDp: Int): Int {
        val kind = when (tabType) {
            "BookStore" -> 1
            "VideoSeriesFeedTab" -> 2
            "Category" -> 3
            "LuckyBenefit" -> 4
            "Bookshelf", "BookShelf" -> 5
            "MyProfile" -> 6
            else -> (tabType.hashCode() and 0xFFFF) shl 16
        }
        return kind or
            (if (checked) 1 shl 8 else 0) or
            (if (dark) 1 shl 9 else 0) or
            (if (iconsOnly) 1 shl 10 else 0) or
            ((clampedDp and 0xFF) shl 11)
    }

    private fun topInContainer(container: View, child: View): Float {
        var y = 0f
        var cur: View? = child
        var depth = 0
        while (depth < 6 && cur != null && cur !== container) {
            y += cur.top
            val parent = cur.parent
            if (parent !is View) return Float.NaN
            cur = parent
            depth++
        }
        return if (cur === container) y else Float.NaN
    }

    private fun injectIconView(ctx: Context, root: ViewGroup, textView: View, iconsOnly: Boolean, iconSizeDp: Int): ImageView {
        val sizePx = dp(ctx, iconSizeDp.toFloat()).roundToInt()
        val gapPx = dp(ctx, 2f).roundToInt()
        val iv = ImageView(ctx).apply {
            tag = ICON_TAG
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        if (root is LinearLayout && root.orientation == LinearLayout.VERTICAL) {
            val lp = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = if (iconsOnly) 0 else gapPx
            }
            val idx = maxOf(0, root.indexOfChild(textView))
            root.gravity = Gravity.CENTER
            root.addView(iv, idx, lp)
            return iv
        }
        // Shift label gently downward and place icon centered above it without reparenting host views.
        if (root is FrameLayout || root.javaClass.name.endsWith("ConstraintLayout")) {
            val ivLp: ViewGroup.LayoutParams = if (root is FrameLayout) {
                FrameLayout.LayoutParams(
                    sizePx, sizePx, if (iconsOnly) Gravity.CENTER else Gravity.CENTER_HORIZONTAL or Gravity.TOP
                ).apply {
                    if (!iconsOnly) topMargin = dp(ctx, 8f).roundToInt()
                }
            } else {
                ViewGroup.MarginLayoutParams(sizePx, sizePx)
            }
            root.addView(iv, ivLp)
            if (!iconsOnly) {
                val tlp = textView.layoutParams
                if (tlp is FrameLayout.LayoutParams) {
                    tlp.gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                    tlp.bottomMargin = dp(ctx, 6f).roundToInt()
                    textView.layoutParams = tlp
                } else {
                    textView.translationY = dp(ctx, 10f)
                }
            }
            return iv
        }
        // Generic container fallback: wrap visually inside a top-aligned overlay slot.
        val lp = LinearLayout.LayoutParams(sizePx, sizePx).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }
        root.addView(iv, 0, lp)
        if (!iconsOnly) textView.translationY = dp(ctx, 10f)
        return iv
    }

    private fun compactLabel(ctx: Context, label: View) {
        if (label is TextView) {
            if (label.getTag(ORIG_TEXT_SP_TAG) == null) {
                label.setTag(ORIG_TEXT_SP_TAG, label.textSize)
            }
            val maxPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, ctx.resources.displayMetrics)
            if (label.textSize > maxPx) {
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            }
            label.isSingleLine = true
            return
        }
        // Support Fanqie 7.4.9+/7.5.x custom Canvas-drawn tab label Views exposing getTextSizePx/setTextSizeSp.
        try {
            val cls = label.javaClass
            val getPx = cachedMethod(CUSTOM_GET_SIZE_PX, cls, "getTextSizePx")
            val setSp = cachedMethod(CUSTOM_SET_SIZE_SP, cls, "setTextSizeSp", Float::class.javaPrimitiveType!!)
            if (getPx != null && setSp != null) {
                val maxPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, ctx.resources.displayMetrics)
                val cur = getPx.invoke(label)
                if (cur is Number) {
                    if (label.getTag(ORIG_TEXT_SP_TAG) == null) label.setTag(ORIG_TEXT_SP_TAG, cur.toFloat())
                    if (cur.toFloat() > maxPx) setSp.invoke(label, 10.5f)
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun isLightCustomLabel(label: View?): Boolean {
        if (label == null || label is TextView) return false
        try {
            val m = cachedMethod(CUSTOM_GET_COLOR, label.javaClass, "getTextColor")
            val res = m?.invoke(label)
            if (res is Int) {
                val lum = (0.2126 * Color.red(res) + 0.7152 * Color.green(res) + 0.0722 * Color.blue(res)) / 255.0
                return lum > 0.65
            }
        } catch (_: Throwable) {
        }
        return false
    }

    private fun findImageView(button: Any?, view: View): ImageView? {
        if (button != null) {
            val m = lookupZeroArgReturn(ICON_METHOD_CACHE, button.javaClass, ImageView::class.java)
            if (m != null) {
                try {
                    val res = m.invoke(button)
                    if (res is ImageView && isDescendant(view, res) && !isInsideCompose(res)) return res
                } catch (_: Throwable) {
                }
            }
        }
        val hit = findFirst(view, ImageView::class.java, 4)
        return if (hit != null && isDescendant(view, hit) && !isInsideCompose(hit)) hit else null
    }

    /** 7.5.1.17 hosts a 0x0 ImageView inside ComposeView/ViewFactoryHolder; never paint into it. */
    private fun isInsideCompose(v: View): Boolean {
        var cur: View? = v
        var depth = 0
        while (depth < 7 && cur != null) {
            val name = cur.javaClass.name
            if (name.contains("ViewFactoryHolder") || name.contains("AndroidComposeView") || name.contains("ComposeView")) {
                return true
            }
            val parent = cur.parent
            if (parent !is View) break
            cur = parent
            depth++
        }
        return false
    }

    private fun findLabelView(button: Any?, view: View, allowGone: Boolean): View? {
        val tv = findTextView(button, view)
        if (tv != null && isDescendant(view, tv)) return tv
        val custom = findCustomLabelView(view, 3, allowGone)
        if (custom != null) return custom
        return tv
    }

    private fun isDescendant(root: View?, target: View?): Boolean {
        if (root == null || target == null) return false
        var cur: View? = target
        var depth = 0
        while (depth < 6 && cur != null) {
            if (cur === root) return true
            val parent = cur.parent
            if (parent !is View) break
            cur = parent
            depth++
        }
        return false
    }

    private fun findCustomLabelView(root: View?, depth: Int, allowGone: Boolean): View? {
        if (root == null || depth < 0) return null
        val name = root.javaClass.name
        if (name.contains("ComposeView") || name.contains("AndroidComposeView")) return null
        if (root !is ViewGroup && root !is TextView && (allowGone || root.visibility != View.GONE)) {
            try {
                val cls = root.javaClass
                val getText = cachedMethod(CUSTOM_GET_TEXT, cls, "getText")
                val setSp = cachedMethod(CUSTOM_SET_SIZE_SP, cls, "setTextSizeSp", Float::class.javaPrimitiveType!!)
                if (getText != null && setSp != null) {
                    val txt = getText.invoke(root)
                    if (txt is CharSequence && txt.isNotEmpty()) return root
                }
            } catch (_: Throwable) {
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val hit = findCustomLabelView(root.getChildAt(i), depth - 1, allowGone)
                if (hit != null) return hit
            }
        }
        return null
    }

    private fun cachedMethod(
        cache: MutableMap<Class<*>, WeakReference<Method>?>,
        cls: Class<*>,
        name: String,
        vararg params: Class<*>
    ): Method? {
        synchronized(cache) {
            if (cache.containsKey(cls)) {
                val ref = cache[cls] ?: return null
                ref.get()?.let { return it }
            }
            val found = try {
                cls.getMethod(name, *params)
            } catch (_: NoSuchMethodException) {
                null
            }
            cache[cls] = found?.let { WeakReference(it) }
            return found
        }
    }

    private fun findTextView(button: Any?, view: View): TextView? {
        if (button != null) {
            val m = lookupZeroArgReturn(TEXT_METHOD_CACHE, button.javaClass, TextView::class.java)
            if (m != null) {
                try {
                    val res = m.invoke(button)
                    if (res is TextView) return res
                } catch (_: Throwable) {
                }
            }
        }
        return findFirst(view, TextView::class.java, 4)
    }

    private fun lookupZeroArgReturn(
        cache: MutableMap<Class<*>, WeakReference<Method>?>,
        cls: Class<*>,
        ret: Class<*>
    ): Method? {
        synchronized(cache) {
            if (cache.containsKey(cls)) {
                val ref = cache[cls] ?: return null
                ref.get()?.let { return it }
            }
        }
        var found: Method? = null
        for (m in cls.methods) {
            if (m.parameterCount == 0 && ret.isAssignableFrom(m.returnType)) {
                found = m
                break
            }
        }
        synchronized(cache) {
            cache[cls] = found?.let { WeakReference(it) }
        }
        return found
    }

    private fun <T : View> findFirst(root: View?, type: Class<T>, depth: Int): T? {
        if (root == null || depth < 0) return null
        if (type.isInstance(root)) return type.cast(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val hit = findFirst(root.getChildAt(i), type, depth - 1)
                if (hit != null) return hit
            }
        }
        return null
    }

    @SuppressLint("DiscouragedApi")
    private fun resolveDrawable(ctx: Context, spec: IconSpec, tabType: String, checked: Boolean, dark: Boolean): Drawable {
        val res = ctx.resources
        val pkg = ctx.packageName
        val cache = synchronized(DRAWABLE_ID_CACHE) {
            DRAWABLE_ID_CACHE.computeIfAbsent(res) { HashMap() }
        }
        for (name in spec.names) {
            val key = "$pkg:$name"
            val id = synchronized(cache) {
                cache[key] ?: res.getIdentifier(name, "drawable", pkg).also {
                    if (cache.size < 256) cache[key] = it
                }
            }
            if (id != 0) {
                try {
                    val stateCache = synchronized(DRAWABLE_STATE_CACHE) {
                        DRAWABLE_STATE_CACHE.computeIfAbsent(res) { HashMap() }
                    }
                    val cachedState = synchronized(stateCache) { stateCache[id] }
                    if (cachedState != null) {
                        return cachedState.newDrawable(res).mutate()
                    }
                    val d = res.getDrawable(id, ctx.theme)
                    if (d != null) {
                        val cs = d.constantState
                        if (cs != null) {
                            synchronized(stateCache) {
                                if (stateCache.size < 128) stateCache[id] = cs
                            }
                        }
                        return d.mutate()
                    }
                } catch (_: Throwable) {
                }
            }
        }
        return SilhouetteDrawable(tabType, iconTintColor(checked, dark))
    }

    /** Crisp fallback matching Fanqie 6.0.x official icon silhouettes when a host strips drawables. */
    private class SilhouetteDrawable(
        private val tabType: String,
        color: Int
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        private val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.WHITE
            style = Paint.Style.FILL
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        private val path = Path()
        private val rect = RectF()

        override fun draw(canvas: Canvas) {
            val b = bounds
            val s = minOf(b.width(), b.height()).toFloat()
            if (s <= 0f) return
            val needsCutout = tabType == "BookStore" || tabType == "VideoSeriesFeedTab" || tabType == "LuckyBenefit"
            val layer = if (needsCutout) {
                canvas.saveLayer(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), null)
            } else {
                canvas.save()
            }
            try {
                canvas.translate(b.left + (b.width() - s) / 2f, b.top + (b.height() - s) / 2f)
                val u = s / 24f
                when (tabType) {
                    "BookStore" -> {
                        canvas.drawCircle(12f * u, 12f * u, 9.5f * u, paint)
                        path.reset()
                        path.moveTo(15.6f * u, 8.4f * u)
                        path.lineTo(13.2f * u, 13.2f * u)
                        path.lineTo(8.4f * u, 15.6f * u)
                        path.lineTo(10.8f * u, 10.8f * u)
                        path.close()
                        canvas.drawPath(path, hole)
                    }
                    "VideoSeriesFeedTab" -> {
                        rect.set(2.5f * u, 4.5f * u, 21.5f * u, 19.5f * u)
                        canvas.drawRoundRect(rect, 4.5f * u, 4.5f * u, paint)
                        path.reset()
                        path.moveTo(10f * u, 8.4f * u)
                        path.lineTo(16.2f * u, 12f * u)
                        path.lineTo(10f * u, 15.6f * u)
                        path.close()
                        canvas.drawPath(path, hole)
                    }
                    "Category" -> {
                        val r = 3.8f * u
                        canvas.drawCircle(7.5f * u, 16.5f * u, r, paint)
                        canvas.drawCircle(16.5f * u, 16.5f * u, r, paint)
                        canvas.drawCircle(16.5f * u, 7.5f * u, r, paint)
                        rect.set(3.7f * u, 3.7f * u, 11.3f * u, 11.3f * u)
                        canvas.drawRoundRect(rect, 1.5f * u, 1.5f * u, paint)
                    }
                    "LuckyBenefit" -> {
                        canvas.drawCircle(12f * u, 12f * u, 9.5f * u, paint)
                        path.reset()
                        path.moveTo(12f * u, 7.4f * u)
                        path.quadTo(12.8f * u, 11.2f * u, 16.6f * u, 12f * u)
                        path.quadTo(12.8f * u, 12.8f * u, 12f * u, 16.6f * u)
                        path.quadTo(11.2f * u, 12.8f * u, 7.4f * u, 12f * u)
                        path.quadTo(11.2f * u, 11.2f * u, 12f * u, 7.4f * u)
                        path.close()
                        canvas.drawPath(path, hole)
                    }
                    "Bookshelf", "BookShelf" -> {
                        path.reset()
                        path.moveTo(3.2f * u, 5.6f * u)
                        path.quadTo(3.2f * u, 4.1f * u, 4.7f * u, 4.1f * u)
                        path.lineTo(9.8f * u, 4.1f * u)
                        path.quadTo(11.4f * u, 4.1f * u, 11.4f * u, 5.7f * u)
                        path.lineTo(11.4f * u, 19.8f * u)
                        path.quadTo(10.0f * u, 18.6f * u, 4.7f * u, 18.6f * u)
                        path.quadTo(3.2f * u, 18.6f * u, 3.2f * u, 17.1f * u)
                        path.close()
                        path.moveTo(20.8f * u, 5.6f * u)
                        path.quadTo(20.8f * u, 4.1f * u, 19.3f * u, 4.1f * u)
                        path.lineTo(14.2f * u, 4.1f * u)
                        path.quadTo(12.6f * u, 4.1f * u, 12.6f * u, 5.7f * u)
                        path.lineTo(12.6f * u, 19.8f * u)
                        path.quadTo(14.0f * u, 18.6f * u, 19.3f * u, 18.6f * u)
                        path.quadTo(20.8f * u, 18.6f * u, 20.8f * u, 17.1f * u)
                        path.close()
                        canvas.drawPath(path, paint)
                    }
                    else -> {
                        canvas.drawCircle(12f * u, 8.2f * u, 4.2f * u, paint)
                        rect.set(4.5f * u, 14f * u, 19.5f * u, 21f * u)
                        canvas.drawRoundRect(rect, 4.2f * u, 4.2f * u, paint)
                    }
                }
            } finally {
                canvas.restoreToCount(layer)
            }
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(cf: ColorFilter?) {
            paint.colorFilter = cf
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        override fun getAlpha(): Int = paint.alpha

        override fun getIntrinsicWidth(): Int = 24

        override fun getIntrinsicHeight(): Int = 24
    }

    private fun dp(ctx: Context, value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, ctx.resources.displayMetrics)
}
