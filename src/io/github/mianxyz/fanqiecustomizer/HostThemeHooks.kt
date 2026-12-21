package io.github.mianxyz.fanqiecustomizer

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Applies user-selected Day/Night theme colors to Fanqie across all 3 rendering layers:
 * 1. Android Native / Resources / Window / BottomTabBarLayout
 * 2. KMP Compose palette (Mine V2, Store Compose cards, KmpCommunitySquareFragment)
 * 3. Lynx UI nodes & gradients (Earn/LuckyBenefit tab, standalone Book Square BulletActivity)
 *
 * Hot-path design: snapshots all settings into primitive fields, avoids reflection on
 * getColor/getColorStateList/getDrawable/KMP reads, caches remapped Compose colors, and
 * skips global View.setBackgroundDrawable when glass bottom bar is active or bar color unset.
 */
internal class HostThemeHooks(
    private val module: XposedModule,
    private val host: NativeUiHooks.Host,
    private val loader: ClassLoader?,
) {
    private val roleCache = ConcurrentHashMap<Int, Int>()
    // Direct-mapped primitive negative cache: zero boxing / zero HashMap / zero ThreadLocal on non-theme resources.
    private val noneCache = IntArray(4096)
    private val cslCache = ConcurrentHashMap<Long, ColorStateList>()
    private val kmpProxies = ConcurrentHashMap<String, Any>()
    private val orangeCache = ConcurrentHashMap<Long, Int>()
    private val inLookup = ThreadLocal.withInitial { false }
    private val barViews = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private val resumedActivities = Collections.newSetFromMap(WeakHashMap<Activity, Boolean>())

    @Volatile private var skinNightMethod: Method? = null
    @Volatile private var skinResolved = false
    @Volatile private var cslStateSpecsField: Field? = null
    @Volatile private var cslColorsField: Field? = null
    @Volatile private var cslFieldsResolved = false
    @Volatile private var glassBarActive = false
    @Volatile private var topIsSquare = false
    @Volatile private var lastNight = false
    @Volatile private var lynxContextField: Field? = null
    @Volatile private var lynxGetUrlMethod: Method? = null
    @Volatile private var lynxUrlResolved = false
    @Volatile private var gradientColorsField: Field? = null

    // Snapshot of theme config (avoids HashMap lookups on every resource/color read).
    @Volatile private var themeEnabled = false
    @Volatile private var dayPrimary = HostThemeRules.COLOR_UNSET
    @Volatile private var dayAccent = HostThemeRules.COLOR_UNSET
    @Volatile private var dayBg = HostThemeRules.COLOR_UNSET
    @Volatile private var dayBar = HostThemeRules.COLOR_UNSET
    @Volatile private var daySqAccent = HostThemeRules.COLOR_UNSET
    @Volatile private var daySqBg = HostThemeRules.COLOR_UNSET
    @Volatile private var nightPrimary = HostThemeRules.COLOR_UNSET
    @Volatile private var nightAccent = HostThemeRules.COLOR_UNSET
    @Volatile private var nightBg = HostThemeRules.COLOR_UNSET
    @Volatile private var nightBar = HostThemeRules.COLOR_UNSET
    @Volatile private var nightSqAccent = HostThemeRules.COLOR_UNSET
    @Volatile private var nightSqBg = HostThemeRules.COLOR_UNSET
    @Volatile private var hasDay = false
    @Volatile private var hasNight = false

    private fun refreshConfigSnapshot() {
        themeEnabled = host.on("enabled") && host.on(HostThemeRules.ENABLED_KEY)
        dayPrimary = host.intValue(HostThemeRules.DAY_PRIMARY)
        dayAccent = host.intValue(HostThemeRules.DAY_ACCENT)
        dayBg = host.intValue(HostThemeRules.DAY_BG)
        dayBar = host.intValue(HostThemeRules.DAY_BAR)
        daySqAccent = host.intValue(HostThemeRules.DAY_SQUARE_ACCENT)
        daySqBg = host.intValue(HostThemeRules.DAY_SQUARE_BG)
        nightPrimary = host.intValue(HostThemeRules.NIGHT_PRIMARY)
        nightAccent = host.intValue(HostThemeRules.NIGHT_ACCENT)
        nightBg = host.intValue(HostThemeRules.NIGHT_BG)
        nightBar = host.intValue(HostThemeRules.NIGHT_BAR)
        nightSqAccent = host.intValue(HostThemeRules.NIGHT_SQUARE_ACCENT)
        nightSqBg = host.intValue(HostThemeRules.NIGHT_SQUARE_BG)
        hasDay = dayPrimary >= 0 || dayAccent >= 0 || dayBg >= 0 || dayBar >= 0 || daySqAccent >= 0 || daySqBg >= 0
        hasNight = nightPrimary >= 0 || nightAccent >= 0 || nightBg >= 0 || nightBar >= 0 || nightSqAccent >= 0 || nightSqBg >= 0
    }

    fun install(app: Application) {
        glassBarActive = host.on("glass_bottom_bar_floating") || host.on("glass_bottom_bar_docked")
        refreshConfigSnapshot()
        refreshNightState(app.resources)
        if (!themeEnabled || (!hasDay && !hasNight)) {
            host.log("HostThemeHooks skipped: no active custom colors")
            return
        }
        var count = 0
        count += hookResources()
        count += hookSkinManager()
        count += hookBottomTabBar()
        count += hookKmpComposeTheme()
        count += hookLynxColors()
        observeActivities(app)
        host.log(
            "HostThemeHooks registered: $count " +
                "(glassBar=$glassBarActive " +
                "day=${HostThemeRules.formatHex(dayPrimary)}/${HostThemeRules.formatHex(dayAccent)}/" +
                "${HostThemeRules.formatHex(dayBg)}/${HostThemeRules.formatHex(dayBar)} " +
                "daySq=${HostThemeRules.formatHex(daySqAccent)}/${HostThemeRules.formatHex(daySqBg)} " +
                "night=${HostThemeRules.formatHex(nightPrimary)}/${HostThemeRules.formatHex(nightAccent)}/" +
                "${HostThemeRules.formatHex(nightBg)}/${HostThemeRules.formatHex(nightBar)} " +
                "nightSq=${HostThemeRules.formatHex(nightSqAccent)}/${HostThemeRules.formatHex(nightSqBg)})"
        )
    }

    private fun refreshNightState(res: Resources?): Boolean {
        if (!skinResolved) {
            skinResolved = true
            skinNightMethod = try {
                Class.forName(SKIN_MANAGER, false, loader).getDeclaredMethod("isNightMode")
            } catch (_: Throwable) {
                null
            }
        }
        val m = skinNightMethod
        if (m != null) {
            try {
                val r = m.invoke(null)
                if (r is Boolean) {
                    lastNight = r
                    return r
                }
            } catch (_: Throwable) {
            }
        }
        val cfg = res?.configuration ?: return lastNight
        val night = (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        lastNight = night
        return night
    }

    private fun activeAccent(night: Boolean, square: Boolean): Int {
        if (square) {
            val sq = if (night) nightSqAccent else daySqAccent
            if (sq >= 0) return sq
        }
        return if (night) nightAccent else dayAccent
    }

    private fun activeBg(night: Boolean, square: Boolean): Int {
        if (square) {
            val sq = if (night) nightSqBg else daySqBg
            if (sq >= 0) return sq
        }
        return if (night) nightBg else dayBg
    }

    private fun activeColorForRole(role: Int, night: Boolean, square: Boolean = false): Int = when (role) {
        HostThemeRules.ROLE_PRIMARY -> if (night) nightPrimary else dayPrimary
        HostThemeRules.ROLE_ACCENT -> activeAccent(night, square)
        HostThemeRules.ROLE_BG -> activeBg(night, square)
        HostThemeRules.ROLE_SURFACE -> {
            val bg = activeBg(night, square)
            if (bg >= 0) HostThemeRules.deriveSurface(bg, night) else HostThemeRules.COLOR_UNSET
        }
        else -> HostThemeRules.COLOR_UNSET
    }

    private fun remapOrangeCached(origArgb: Int, targetRgb: Int): Int {
        val key = (origArgb.toLong() shl 32) or (targetRgb.toLong() and 0xFFFFFFL)
        orangeCache[key]?.let { return it }
        val next = HostThemeRules.remapBrandOrange(origArgb, targetRgb)
        if (orangeCache.size < 256) orangeCache[key] = next
        return next
    }

    private fun isKnownNone(id: Int): Boolean =
        id ushr 24 != 0x7F || noneCache[(id xor (id ushr 12)) and 4095] == id

    private fun markNone(id: Int) {
        if (id ushr 24 == 0x7F) {
            noneCache[(id xor (id ushr 12)) and 4095] = id
        }
    }

    private fun remap(res: Resources, id: Int, orig: Int): Int {
        if (isKnownNone(id)) return orig
        val night = lastNight
        if (if (night) !hasNight else !hasDay) return orig
        val cachedRole = roleCache[id]
        if (cachedRole == HostThemeRules.ROLE_NONE) {
            markNone(id)
            return orig
        }
        val role = cachedRole ?: run {
            if (inLookup.get() == true) return orig
            inLookup.set(true)
            val entryName = try {
                res.getResourceEntryName(id)
            } catch (_: Throwable) {
                null
            } finally {
                inLookup.set(false)
            }
            val computed = HostThemeRules.classifyResource(entryName, orig)
            if (computed == HostThemeRules.ROLE_NONE) {
                markNone(id)
            } else if (roleCache.size < 4096) {
                roleCache[id] = computed
            }
            computed
        }
        if (role == HostThemeRules.ROLE_NONE) return orig
        val targetRgb = activeColorForRole(role, night, square = topIsSquare)
        if (targetRgb < 0) return orig
        return if (role == HostThemeRules.ROLE_ACCENT) {
            remapOrangeCached(orig, targetRgb)
        } else {
            HostThemeRules.replaceRgbKeepAlpha(orig, targetRgb)
        }
    }

    private fun remapArgbToken(orig: Int, night: Boolean, square: Boolean, allowWhiteBg: Boolean): Int {
        if (!themeEnabled || (if (night) !hasNight else !hasDay)) return orig
        val role = HostThemeRules.classifyKmpOrLynxColor(orig, night, allowWhiteBg)
        if (role == HostThemeRules.ROLE_NONE) return orig
        val targetRgb = activeColorForRole(role, night, square)
        if (targetRgb < 0) return orig
        return if (role == HostThemeRules.ROLE_ACCENT) {
            remapOrangeCached(orig, targetRgb)
        } else {
            HostThemeRules.replaceRgbKeepAlpha(orig, targetRgb)
        }
    }

    private fun remapColorStateList(res: Resources, id: Int, orig: ColorStateList): ColorStateList {
        if (isKnownNone(id)) return orig
        val night = lastNight
        if (if (night) !hasNight else !hasDay) return orig
        val sqBit = if (topIsSquare) 2L else 0L
        val cacheKey = (((if (night) 1L else 0L) or sqBit) shl 32) or (id.toLong() and 0xFFFFFFFFL)
        cslCache[cacheKey]?.let { return it }
        if (!cslFieldsResolved) {
            cslFieldsResolved = true
            try {
                cslStateSpecsField = ColorStateList::class.java.getDeclaredField("mStateSpecs").apply { isAccessible = true }
                cslColorsField = ColorStateList::class.java.getDeclaredField("mColors").apply { isAccessible = true }
            } catch (_: Throwable) {
                cslStateSpecsField = null
                cslColorsField = null
            }
        }
        val specsField = cslStateSpecsField ?: return orig
        val colorsField = cslColorsField ?: return orig
        return try {
            @Suppress("UNCHECKED_CAST")
            val specs = specsField.get(orig) as? Array<IntArray> ?: return orig
            val colors = colorsField.get(orig) as? IntArray ?: return orig
            if (specs.size != colors.size || colors.isEmpty()) return orig
            var changed = false
            val updated = IntArray(colors.size)
            for (i in colors.indices) {
                val c = colors[i]
                val next = remap(res, id, c)
                updated[i] = next
                if (next != c) changed = true
            }
            if (!changed) return orig
            val cloned = ColorStateList(specs, updated)
            if (cslCache.size < 512) cslCache[cacheKey] = cloned
            cloned
        } catch (_: Throwable) {
            orig
        }
    }

    private fun hookResources(): Int {
        var installed = 0
        try {
            val getColor = Resources::class.java.getDeclaredMethod(
                "getColor",
                Int::class.javaPrimitiveType,
                Resources.Theme::class.java,
            )
            module.hook(getColor).intercept { chain ->
                val result = chain.proceed() ?: return@intercept null
                if (!themeEnabled) return@intercept result
                val id = (chain.getArg(0) as? Int) ?: return@intercept result
                if (isKnownNone(id)) return@intercept result
                val res = chain.thisObject as? Resources ?: return@intercept result
                val orig = (result as? Int) ?: return@intercept result
                remap(res, id, orig)
            }
            installed++
        } catch (error: Throwable) {
            host.log("HostThemeHooks getColor hook error: ${PrivacyRules.errorType(error)}")
        }

        try {
            val getCsl = Resources::class.java.getDeclaredMethod(
                "getColorStateList",
                Int::class.javaPrimitiveType,
                Resources.Theme::class.java,
            )
            module.hook(getCsl).intercept { chain ->
                val result = chain.proceed() ?: return@intercept null
                if (!themeEnabled) return@intercept result
                val id = (chain.getArg(0) as? Int) ?: return@intercept result
                if (isKnownNone(id)) return@intercept result
                val res = chain.thisObject as? Resources ?: return@intercept result
                val orig = (result as? ColorStateList) ?: return@intercept result
                remapColorStateList(res, id, orig)
            }
            installed++
        } catch (error: Throwable) {
            host.log("HostThemeHooks getColorStateList hook error: ${PrivacyRules.errorType(error)}")
        }

        try {
            val getDrawable = Resources::class.java.getDeclaredMethod(
                "getDrawable",
                Int::class.javaPrimitiveType,
                Resources.Theme::class.java,
            )
            module.hook(getDrawable).intercept { chain ->
                val result = chain.proceed() ?: return@intercept null
                if (!themeEnabled || result !is ColorDrawable) return@intercept result
                val id = (chain.getArg(0) as? Int) ?: return@intercept result
                if (isKnownNone(id)) return@intercept result
                val res = chain.thisObject as? Resources ?: return@intercept result
                val orig = result.color
                val next = remap(res, id, orig)
                if (next != orig) ColorDrawable(next) else result
            }
            installed++
        } catch (error: Throwable) {
            host.log("HostThemeHooks getDrawable hook error: ${PrivacyRules.errorType(error)}")
        }
        return installed
    }

    /**
     * Wraps Fanqie's KMP Compose color palette (`z56.l` / `lu5.k` / `bt5.k` / ...) and color SPI
     * (`a66.a` static field `b`, or older `ct5.a`/`p46.a`/... singleton `b` -> instance field `a`)
     * with a memoized Proxy so repeated reads do zero reflection and zero boxing allocations.
     */
    private fun hookKmpComposeTheme(): Int {
        var installed = 0
        val themeCls = try {
            Class.forName(KMP_THEME_ENUM, false, loader)
        } catch (_: Throwable) {
            return 0
        }
        val paletteHolders = arrayOf(
            // CN 7.5.1.17
            "z56.c" to "a", "z56.c" to "b", "x56.b" to "h",
            // CN 7.4.9.32
            "o46.c" to "a", "o46.c" to "b", "m46.b" to "g",
            // CN 7.4.7.32
            "z26.c" to "a", "z26.c" to "b", "x26.b" to "g",
            // CN 7.4.5.32
            "m06.c" to "a", "m06.c" to "b", "k06.b" to "g",
            // CN 7.4.3.32
            "px5.c" to "a", "nx5.b" to "g",
            // CN 7.4.1.32
            "xu5.c" to "a", "vu5.b" to "g",
            // CN 7.3.9.32
            "lu5.c" to "a", "ju5.b" to "g",
            // GP 7.4.3.32
            "bt5.c" to "a", "zs5.b" to "g",
            // GP 7.4.1.33
            "ar5.c" to "a", "yq5.b" to "g",
            // GP 7.3.9.32
            "nq5.c" to "a", "lq5.b" to "g",
        )
        for ((clsName, methodName) in paletteHolders) {
            try {
                val cls = Class.forName(clsName, false, loader)
                val target = cls.declaredMethods.firstOrNull { m ->
                    m.name == methodName && m.parameterCount == 1 &&
                        (m.parameterTypes[0] == themeCls || m.parameterTypes[0] == Boolean::class.javaPrimitiveType) &&
                        m.returnType.isInterface &&
                        isColorPaletteInterface(m.returnType)
                } ?: continue
                val iface = target.returnType
                module.hook(target).intercept { chain ->
                    val orig = chain.proceed() ?: return@intercept null
                    val arg = chain.getArg(0)
                    val isDarkArg = when (arg) {
                        is Boolean -> arg
                        else -> arg?.toString()?.equals("DARK", ignoreCase = true) == true
                    }
                    wrapColorInterface("kmp:$clsName#$methodName:$isDarkArg", orig, iface, isDarkArg, dynamicNight = false)
                }
                installed++
            } catch (_: Throwable) {
            }
        }
        // Color SPI wrapper:
        // - CN 7.5.1.17 (`a66.a`): static field `b` holds the color interface, `u()` returns it.
        // - CN 7.4.1-7.4.9 / GP 7.4.1-7.4.3 (`p46.a`, `a36.a`, `n06.a`, `qx5.a`, `yu5.a`, `ct5.a`, `br5.a`):
        //   static field `b` holds the singleton, instance field `a` holds the delegated color interface.
        val spiCandidates = arrayOf("a66.a", "p46.a", "a36.a", "n06.a", "qx5.a", "yu5.a", "ct5.a", "br5.a")
        for (spiName in spiCandidates) {
            if (installColorSpiProxy(spiName)) {
                installed++
                break
            }
        }
        if (installed > 0) host.log("HostThemeHooks KMP Compose theme hooks: $installed")
        return installed
    }

    private fun isColorPaletteInterface(iface: Class<*>): Boolean {
        if (!iface.isInterface) return false
        var longGetters = 0
        for (m in iface.declaredMethods) {
            if (m.parameterCount == 0 && m.returnType == Long::class.javaPrimitiveType) {
                longGetters++
                if (longGetters >= 50) return true
            }
        }
        return false
    }

    private fun installColorSpiProxy(spiName: String): Boolean {
        return try {
            val spiCls = Class.forName(spiName, false, loader)
            val fieldB = spiCls.getDeclaredField("b").apply { isAccessible = true }
            if (!java.lang.reflect.Modifier.isStatic(fieldB.modifiers)) return false
            // Shape 1 (CN 7.5.1.17): static field b is the color interface, static u() initializes/returns it.
            val methodU = runCatching { spiCls.getDeclaredMethod("u") }.getOrNull()
            if (methodU != null && methodU.parameterCount == 0 && isColorPaletteInterface(methodU.returnType)) {
                val real = fieldB.get(null) ?: methodU.invoke(null) ?: return false
                if (!Proxy.isProxyClass(real.javaClass)) {
                    val proxy = wrapColorInterface("spi:$spiName", real, methodU.returnType, lastNight, dynamicNight = true)
                    fieldB.set(null, proxy)
                    return true
                }
                return false
            }
            // Shape 2 (CN 7.4.1-7.4.9, GP 7.4.1-7.4.3): static b is singleton, instance a is the color interface.
            if (fieldB.type != spiCls) return false
            val fieldA = spiCls.getDeclaredField("a").apply { isAccessible = true }
            if (java.lang.reflect.Modifier.isStatic(fieldA.modifiers) || !isColorPaletteInterface(fieldA.type)) return false
            val singleton = fieldB.get(null) ?: return false
            val real = fieldA.get(singleton) ?: return false
            if (Proxy.isProxyClass(real.javaClass)) return false
            val proxy = wrapColorInterface("spi:$spiName", real, fieldA.type, lastNight, dynamicNight = true)
            fieldA.set(singleton, proxy)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun wrapColorInterface(
        cacheKey: String,
        delegate: Any,
        iface: Class<*>,
        nightHint: Boolean,
        dynamicNight: Boolean,
    ): Any {
        if (Proxy.isProxyClass(delegate.javaClass)) return delegate
        val key = if (topIsSquare) "$cacheKey:sq" else cacheKey
        kmpProxies[key]?.let { return it }
        // Per-method memoized Long values (cleared on theme/square change -> zero reflection on repeated reads).
        val colorMemo = ConcurrentHashMap<Method, Long>()
        var memoModeKey = (if (lastNight) 1 else 0) or (if (topIsSquare) 2 else 0)
        val proxy = try {
            Proxy.newProxyInstance(iface.classLoader, arrayOf(iface)) { _, method, args ->
                if (args == null && method.returnType == Long::class.javaPrimitiveType) {
                    if (dynamicNight) {
                        val curMode = (if (lastNight) 1 else 0) or (if (topIsSquare) 2 else 0)
                        if (curMode != memoModeKey) {
                            memoModeKey = curMode
                            colorMemo.clear()
                        }
                    }
                    colorMemo[method]?.let { return@newProxyInstance it }
                    val raw = method.invoke(delegate) as Long
                    val out = if (HostThemeRules.isPackedSrgbColor(raw)) {
                        val night = if (dynamicNight) lastNight else nightHint
                        val origArgb = HostThemeRules.unpackComposeColor(raw)
                        val nextArgb = remapArgbToken(origArgb, night, topIsSquare, allowWhiteBg = false)
                        if (nextArgb != origArgb) HostThemeRules.packComposeColor(nextArgb) else raw
                    } else {
                        raw
                    }
                    if (colorMemo.size < 1024) colorMemo[method] = out
                    out
                } else {
                    if (args == null) method.invoke(delegate) else method.invoke(delegate, *args)
                }
            }
        } catch (_: Throwable) {
            return delegate
        }
        kmpProxies[key] = proxy
        return proxy
    }

    /**
     * Hooks ByteDance Lynx UI setters (node creation/update only — zero per-frame Canvas/Paint hooks).
     */
    private fun hookLynxColors(): Int {
        var installed = 0
        try {
            val baseUi = Class.forName(LYNX_BASE_UI, false, loader)
            val setBg = baseUi.getDeclaredMethod("setBackgroundColor", Int::class.javaPrimitiveType)
            module.hook(setBg).intercept { chain ->
                if (!themeEnabled) return@intercept chain.proceed()
                val orig = (chain.getArg(0) as? Int) ?: return@intercept chain.proceed()
                val sq = isLynxSquare(chain.thisObject)
                val next = remapArgbToken(orig, lastNight, sq, allowWhiteBg = true)
                if (next != orig) chain.proceed(arrayOf(next)) else chain.proceed()
            }
            installed++
        } catch (_: Throwable) {
        }
        try {
            val bgDrawable = Class.forName(LYNX_BG_DRAWABLE, false, loader)
            val setColor = bgDrawable.getDeclaredMethod("setColor", Int::class.javaPrimitiveType)
            module.hook(setColor).intercept { chain ->
                if (!themeEnabled) return@intercept chain.proceed()
                val orig = (chain.getArg(0) as? Int) ?: return@intercept chain.proceed()
                val next = remapArgbToken(orig, lastNight, topIsSquare, allowWhiteBg = true)
                if (next != orig) chain.proceed(arrayOf(next)) else chain.proceed()
            }
            installed++
        } catch (_: Throwable) {
        }
        try {
            val gradLayer = Class.forName(LYNX_GRADIENT_LAYER, false, loader)
            gradientColorsField = gradLayer.getDeclaredField("mColors").apply { isAccessible = true }
            val setStops = gradLayer.declaredMethods.firstOrNull {
                it.name == "setColorAndStop" && it.parameterCount == 2
            }
            if (setStops != null) {
                module.hook(setStops).intercept { chain ->
                    val res = chain.proceed()
                    if (!themeEnabled) return@intercept res
                    val target = chain.thisObject ?: return@intercept res
                    val colors = gradientColorsField?.get(target) as? IntArray ?: return@intercept res
                    val accentRgb = activeAccent(lastNight, topIsSquare)
                    if (accentRgb < 0) return@intercept res
                    for (i in colors.indices) {
                        val c = colors[i]
                        if (HostThemeRules.isBrandOrange(c)) {
                            colors[i] = remapOrangeCached(c, accentRgb)
                        }
                    }
                    res
                }
                installed++
            }
        } catch (_: Throwable) {
        }
        for (textClsName in arrayOf(LYNX_UI_TEXT, LYNX_FLATTEN_TEXT)) {
            try {
                val textCls = Class.forName(textClsName, false, loader)
                val setColor = textCls.getDeclaredMethod("setColor", Int::class.javaPrimitiveType)
                module.hook(setColor).intercept { chain ->
                    if (!themeEnabled) return@intercept chain.proceed()
                    val orig = (chain.getArg(0) as? Int) ?: return@intercept chain.proceed()
                    if (!HostThemeRules.isBrandOrange(orig)) return@intercept chain.proceed()
                    val sq = isLynxSquare(chain.thisObject)
                    val targetRgb = activeAccent(lastNight, sq)
                    if (targetRgb < 0) return@intercept chain.proceed()
                    val next = remapOrangeCached(orig, targetRgb)
                    if (next != orig) chain.proceed(arrayOf(next)) else chain.proceed()
                }
                installed++
            } catch (_: Throwable) {
            }
        }
        if (installed > 0) host.log("HostThemeHooks Lynx hooks: $installed")
        return installed
    }

    private fun isLynxSquare(ui: Any?): Boolean {
        if (topIsSquare) return true
        if (ui == null) return false
        if (!lynxUrlResolved) {
            lynxUrlResolved = true
            try {
                val baseUi = Class.forName(LYNX_BASE_UI, false, loader)
                lynxContextField = baseUi.getDeclaredField("mContext").apply { isAccessible = true }
                val ctxCls = Class.forName(LYNX_CONTEXT, false, loader)
                lynxGetUrlMethod = ctxCls.getDeclaredMethod("getTemplateUrl")
            } catch (_: Throwable) {
            }
        }
        val f = lynxContextField ?: return false
        val m = lynxGetUrlMethod ?: return false
        return try {
            val ctx = f.get(ui) ?: return false
            val url = m.invoke(ctx) as? String ?: return false
            HostThemeRules.isSquareUrl(url)
        } catch (_: Throwable) {
            false
        }
    }

    private fun isSquareActivity(a: Activity): Boolean {
        val name = a.javaClass.name
        if (name.contains("CommunitySquare") || name.contains("ForumSquare") || name.contains("BookSquare")) {
            return true
        }
        if (!name.contains("BulletActivity")) return false
        val intent: Intent = a.intent ?: return false
        if (HostThemeRules.isSquareUrl(intent.dataString)) return true
        val extras = intent.extras ?: return false
        return try {
            for (k in extras.keySet()) {
                @Suppress("DEPRECATION")
                val v = extras.get(k)
                if (v is String && HostThemeRules.isSquareUrl(v)) return true
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    private fun hookSkinManager(): Int {
        return try {
            val cls = Class.forName(SKIN_MANAGER, false, loader)
            var count = 0
            for (m in cls.declaredMethods) {
                if (m.name == "changeSkinType" && m.parameterCount <= 1) {
                    module.hook(m).intercept { chain ->
                        val res = chain.proceed()
                        refreshNightState(null)
                        cslCache.clear()
                        kmpProxies.clear()
                        orangeCache.clear()
                        reapplyAllActivities()
                        res
                    }
                    count++
                }
            }
            count
        } catch (_: Throwable) {
            0
        }
    }

    private fun hookBottomTabBar(): Int {
        // Never hook global View.setBackgroundDrawable when glass bottom bar is on or no bar color is set!
        if (glassBarActive || (dayBar < 0 && nightBar < 0)) return 0
        return try {
            val barCls = Class.forName(BOTTOM_TAB_BAR, false, loader)
            var installed = 0
            barCls.declaredMethods.firstOrNull { it.name == "onAttachedToWindow" && it.parameterCount == 0 }
                ?.let { m ->
                    module.hook(m).intercept { chain ->
                        val res = chain.proceed()
                        val view = chain.thisObject as? View
                        if (view != null) {
                            barViews.add(view)
                            applyBarColor(view)
                        }
                        res
                    }
                    installed++
                }
            val setBg = try {
                View::class.java.getDeclaredMethod("setBackgroundDrawable", Drawable::class.java)
            } catch (_: Throwable) {
                null
            }
            if (setBg != null) {
                module.hook(setBg).intercept { chain ->
                    val view = chain.thisObject as? View
                    if (view != null && themeEnabled && !glassBarActive && barCls.isInstance(view)) {
                        barViews.add(view)
                        val barRgb = if (lastNight) nightBar else dayBar
                        if (barRgb >= 0) {
                            return@intercept chain.proceed(arrayOf(ColorDrawable(HostThemeRules.toOpaqueArgb(barRgb))))
                        }
                    }
                    chain.proceed()
                }
                installed++
            }
            installed
        } catch (_: Throwable) {
            0
        }
    }

    private fun applyBarColor(view: View) {
        if (glassBarActive || !themeEnabled) return
        val barRgb = if (lastNight) nightBar else dayBar
        if (barRgb < 0) return
        val argb = HostThemeRules.toOpaqueArgb(barRgb)
        val cur = view.background
        if (cur is ColorDrawable && cur.color == argb) return
        view.setBackgroundColor(argb)
    }

    private fun observeActivities(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) {
                refreshNightState(a.resources)
                topIsSquare = isSquareActivity(a)
                resumedActivities.add(a)
                applyToActivity(a)
                val weak = WeakReference(a)
                a.window?.decorView?.post {
                    weak.get()?.let { if (!it.isDestroyed) applyToActivity(it) }
                }
            }

            override fun onActivityPaused(a: Activity) {
                resumedActivities.remove(a)
                if (resumedActivities.isEmpty()) topIsSquare = false
            }

            override fun onActivityDestroyed(a: Activity) {
                resumedActivities.remove(a)
            }

            override fun onActivityCreated(a: Activity, b: Bundle?) {
                refreshNightState(a.resources)
                if (isSquareActivity(a)) topIsSquare = true
                applyToActivity(a)
            }

            override fun onActivityStarted(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
        })
    }

    private fun reapplyAllActivities() {
        for (a in ArrayList(resumedActivities)) {
            if (!a.isDestroyed) applyToActivity(a)
        }
        for (v in ArrayList(barViews)) {
            if (v.isAttachedToWindow) applyBarColor(v)
        }
    }

    private fun applyToActivity(a: Activity) {
        if (!themeEnabled) return
        if (BookRules.isReaderPage(a.javaClass.name)) return
        val window = a.window ?: return
        val night = lastNight
        val square = isSquareActivity(a)
        val primaryRgb = if (night) nightPrimary else dayPrimary
        val bgRgb = activeBg(night, square)
        val barRgb = if (night) nightBar else dayBar
        val navRgb = if (square && bgRgb >= 0) bgRgb else if (barRgb >= 0) barRgb else bgRgb

        if (bgRgb >= 0) {
            val bgArgb = HostThemeRules.toOpaqueArgb(bgRgb)
            val decorBg = window.decorView.background
            // Avoid adding a redundant full-screen overdraw layer on translucent windows.
            if (decorBg is ColorDrawable && Color.alpha(decorBg.color) > 0 && decorBg.color != bgArgb) {
                window.setBackgroundDrawable(ColorDrawable(bgArgb))
            } else if (square && decorBg == null) {
                window.setBackgroundDrawable(ColorDrawable(bgArgb))
            }
            val content = a.findViewById<View>(android.R.id.content)
            if (content != null) {
                tintRootContainers(content, bgArgb, night, 0)
            }
        }
        if (primaryRgb >= 0 && !square) {
            val argb = HostThemeRules.toOpaqueArgb(primaryRgb)
            @Suppress("DEPRECATION")
            if (window.statusBarColor != argb) window.statusBarColor = argb
            setLightBars(window.decorView, HostThemeRules.isLightColor(argb), isStatus = true)
        } else {
            @Suppress("DEPRECATION")
            if (window.statusBarColor != Color.TRANSPARENT) window.statusBarColor = Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                if (window.isStatusBarContrastEnforced) window.isStatusBarContrastEnforced = false
            }
            val contrastBg = if (bgRgb >= 0) bgRgb else if (night) 0x0E0E0E else 0xFFFFFF
            setLightBars(window.decorView, HostThemeRules.isLightColor(contrastBg), isStatus = true)
        }
        if (navRgb >= 0) {
            val argb = HostThemeRules.toOpaqueArgb(navRgb)
            @Suppress("DEPRECATION")
            if (window.navigationBarColor != argb) window.navigationBarColor = argb
            setLightBars(window.decorView, HostThemeRules.isLightColor(argb), isStatus = false)
        }
        if (barRgb >= 0 && !glassBarActive && !square) {
            val root = window.decorView
            if (root is ViewGroup) {
                findAndTintBottomBar(root, 0)
            }
        }
    }

    private fun tintRootContainers(v: View, bgArgb: Int, night: Boolean, depth: Int) {
        if (depth > 5) return
        val bg = v.background
        if (bg is ColorDrawable && HostThemeRules.isNeutralPageColor(bg.color, night)) {
            if (bg.color != bgArgb) v.setBackgroundColor(bgArgb)
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                tintRootContainers(v.getChildAt(i), bgArgb, night, depth + 1)
            }
        }
    }

    private fun findAndTintBottomBar(v: View, depth: Int) {
        if (depth > 14) return
        if (v.javaClass.name == BOTTOM_TAB_BAR) {
            barViews.add(v)
            applyBarColor(v)
            return
        }
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                findAndTintBottomBar(v.getChildAt(i), depth + 1)
            }
        }
    }

    private fun setLightBars(decor: View, light: Boolean, isStatus: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = decor.windowInsetsController ?: return
            val bit = if (isStatus) {
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            } else {
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            }
            controller.setSystemBarsAppearance(if (light) bit else 0, bit)
        } else {
            @Suppress("DEPRECATION")
            var flags = decor.systemUiVisibility
            @Suppress("DEPRECATION")
            val bit = if (isStatus) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            flags = if (light) flags or bit else flags and bit.inv()
            @Suppress("DEPRECATION")
            decor.systemUiVisibility = flags
        }
    }

    companion object {
        private const val SKIN_MANAGER = "com.dragon.read.base.skin.SkinManager"
        private const val BOTTOM_TAB_BAR = "com.dragon.read.widget.BottomTabBarLayout"
        private const val KMP_THEME_ENUM = "com.dragon.read.kmp.compose.common.uicontext.color.Theme"
        private const val LYNX_BASE_UI = "com.lynx.tasm.behavior.ui.LynxBaseUI"
        private const val LYNX_CONTEXT = "com.lynx.tasm.behavior.LynxContext"
        private const val LYNX_BG_DRAWABLE = "com.lynx.tasm.behavior.ui.utils.BackgroundDrawable"
        private const val LYNX_GRADIENT_LAYER = "com.lynx.tasm.behavior.ui.background.BackgroundGradientLayer"
        private const val LYNX_UI_TEXT = "com.lynx.tasm.behavior.ui.text.UIText"
        private const val LYNX_FLATTEN_TEXT = "com.lynx.tasm.behavior.ui.text.FlattenUIText"
    }
}
