package io.github.mianxyz.fanqiecustomizer

import android.content.Context
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Custom reading page margins (DefaultRectProvider) and line/paragraph spacing
 * (TTEpubLayoutManager$Config.UpdateConfig).
 *
 * Letter spacing is not exposed by Fanqie's native TTEpubLayoutConfig engine.
 */
internal class ReaderLayoutHooks(
    private val module: XposedModule,
    private val host: NativeUiHooks.Host,
    private val loader: ClassLoader?,
    private val context: Context,
) {
    private val hookedProviders = ConcurrentHashMap<Class<*>, Boolean>()
    private val hookedRectMethods = ConcurrentHashMap<Method, Boolean>()
    private val loggedRect = AtomicBoolean(false)
    private val loggedSpacing = AtomicBoolean(false)

    private class RectAccess(
        val ctor: Constructor<*>,
        val left: Field,
        val top: Field,
        val right: Field,
        val bottom: Field,
    )

    fun install() {
        var count = 0
        count += hookRectDiscovery()
        count += hookEpubConfig()
        host.log(
            "ReaderLayoutHooks registered: $count " +
                "(mx=${host.intValue("reader_margin_horizontal")}dp " +
                "my=${host.intValue("reader_margin_vertical")}dp " +
                "line=${host.intValue("reader_line_space")}% " +
                "para=${host.intValue("reader_para_space")}%)"
        )
    }

    private fun dpToPx(dp: Int): Int {
        if (dp <= 0) return 0
        val density = context.resources.displayMetrics.density
        return if (density > 0f && density.isFinite()) (dp * density + 0.5f).toInt() else dp
    }

    private fun hookRectDiscovery(): Int {
        val clientCls = try {
            Class.forName(READER_CLIENT, false, loader)
        } catch (error: Throwable) {
            host.log("ReaderLayoutHooks ReaderClient unavailable: ${PrivacyRules.errorType(error)}")
            return 0
        }
        var installed = 0
        val getRect = clientCls.declaredMethods.firstOrNull {
            !Modifier.isStatic(it.modifiers) &&
                it.name == "getRectProvider" &&
                it.parameterCount == 0
        }
        if (getRect != null) {
            try {
                module.hook(getRect).intercept { chain ->
                    val provider = chain.proceed()
                    if (provider != null) {
                        ensureProviderHooked(provider.javaClass)
                    }
                    provider
                }
                installed++
            } catch (error: Throwable) {
                host.log("ReaderLayoutHooks getRectProvider hook error: ${PrivacyRules.errorType(error)}")
            }
        }
        return installed
    }

    private fun ensureProviderHooked(providerCls: Class<*>) {
        if (hookedProviders.putIfAbsent(providerCls, true) != null) return
        val candidate = findRectMethod(providerCls)
        if (candidate == null) {
            host.log("ReaderLayoutHooks rect method missing on ${providerCls.name}")
            return
        }
        if (hookedRectMethods.putIfAbsent(candidate, true) != null) return
        val access = resolveRectAccess(candidate.returnType)
        if (access == null) {
            host.log("ReaderLayoutHooks rect model fields missing on ${candidate.returnType.name}")
            return
        }
        try {
            module.hook(candidate).intercept { chain ->
                val result = chain.proceed() ?: return@intercept null
                if (!host.on("enabled") || !host.on("reader_custom_layout")) return@intercept result
                val extraX = dpToPx(host.intValue("reader_margin_horizontal"))
                val extraY = dpToPx(host.intValue("reader_margin_vertical"))
                if (extraX <= 0 && extraY <= 0) return@intercept result
                val pageW = (chain.getArg(0) as? Int) ?: 0
                val pageH = (chain.getArg(1) as? Int) ?: 0
                val left = access.left.getInt(result)
                val top = access.top.getInt(result)
                val right = access.right.getInt(result)
                val bottom = access.bottom.getInt(result)
                val minW = if (pageW > 0) minOf(dpToPx(120), (pageW * 0.4f).toInt().coerceAtLeast(1)) else dpToPx(120)
                val minH = if (pageH > 0) minOf(dpToPx(160), (pageH * 0.4f).toInt().coerceAtLeast(1)) else dpToPx(160)
                val out = adjustRect(left, top, right, bottom, pageW, pageH, extraX, extraY, minW, minH)
                if (out[0] == left && out[1] == top && out[2] == right && out[3] == bottom) {
                    return@intercept result
                }
                if (loggedRect.compareAndSet(false, true)) {
                    host.log(
                        "ReaderLayoutHooks margin applied: " +
                            "[$left,$top-$right,$bottom] -> [${out[0]},${out[1]}-${out[2]},${out[3]}] " +
                            "(page=${pageW}x$pageH extra=${extraX},${extraY}px)"
                    )
                }
                access.ctor.newInstance(out[0], out[1], out[2], out[3])
            }
            host.log("ReaderLayoutHooks hooked rect provider: ${candidate.declaringClass.name}#${candidate.name} (via ${providerCls.name})")
        } catch (error: Throwable) {
            host.log("ReaderLayoutHooks rect provider hook error: ${PrivacyRules.errorType(error)}")
        }
    }

    private fun findRectMethod(startCls: Class<*>): Method? {
        var cur: Class<*>? = startCls
        while (cur != null && cur != Any::class.java) {
            val found = cur.declaredMethods.firstOrNull { m ->
                if (Modifier.isStatic(m.modifiers) || Modifier.isAbstract(m.modifiers)) return@firstOrNull false
                val p = m.parameterTypes
                p.size == 5 &&
                    p[0] == Int::class.javaPrimitiveType &&
                    p[1] == Int::class.javaPrimitiveType &&
                    p[2] == Int::class.javaPrimitiveType &&
                    p[3] == p[4] &&
                    m.returnType == p[3] &&
                    !p[3].isPrimitive
            }
            if (found != null) return found
            cur = cur.superclass
        }
        return null
    }

    private fun resolveRectAccess(rectCls: Class<*>): RectAccess? {
        return try {
            val ctor = rectCls.getDeclaredConstructor(
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
            val a = rectCls.getDeclaredField("a").apply { isAccessible = true }
            val b = rectCls.getDeclaredField("b").apply { isAccessible = true }
            val c = rectCls.getDeclaredField("c").apply { isAccessible = true }
            val d = rectCls.getDeclaredField("d").apply { isAccessible = true }
            if (a.type != Int::class.javaPrimitiveType || b.type != Int::class.javaPrimitiveType ||
                c.type != Int::class.javaPrimitiveType || d.type != Int::class.javaPrimitiveType
            ) {
                return null
            }
            RectAccess(ctor, a, b, c, d)
        } catch (_: Throwable) {
            null
        }
    }

    private fun hookEpubConfig(): Int {
        return try {
            val configOwner = Class.forName(EPUB_CONFIG_CLASS, false, loader)
            val layoutConfig = Class.forName(EPUB_LAYOUT_CONFIG, false, loader)
            val lineField = layoutConfig.getDeclaredField("lineSpace").apply { isAccessible = true }
            val paraField = layoutConfig.getDeclaredField("paragraphSpace").apply { isAccessible = true }
            val titleLineField = try {
                layoutConfig.getDeclaredField("titleLineSpace").apply { isAccessible = true }
            } catch (_: Throwable) {
                null
            }
            val update = configOwner.declaredMethods.firstOrNull {
                !Modifier.isStatic(it.modifiers) &&
                    it.name == "UpdateConfig" &&
                    it.parameterCount == 2 &&
                    it.parameterTypes[0] == layoutConfig
            } ?: run {
                host.log("ReaderLayoutHooks UpdateConfig not found")
                return 0
            }
            module.hook(update).intercept { chain ->
                if (!host.on("enabled") || !host.on("reader_custom_layout")) return@intercept chain.proceed()
                val cfg = chain.getArg(0) ?: return@intercept chain.proceed()
                val linePct = host.intValue("reader_line_space")
                val paraPct = host.intValue("reader_para_space")
                if (linePct == 100 && paraPct == 100) return@intercept chain.proceed()
                val origLine = lineField.getFloat(cfg)
                val origPara = paraField.getFloat(cfg)
                val origTitleLine = titleLineField?.getFloat(cfg) ?: 0f
                val newLine = scaleSpacing(origLine, linePct)
                val newPara = scaleSpacing(origPara, paraPct)
                val newTitleLine = if (titleLineField != null) scaleSpacing(origTitleLine, linePct) else origTitleLine
                try {
                    if (newLine != origLine) lineField.setFloat(cfg, newLine)
                    if (newPara != origPara) paraField.setFloat(cfg, newPara)
                    if (titleLineField != null && newTitleLine != origTitleLine) {
                        titleLineField.setFloat(cfg, newTitleLine)
                    }
                    if (loggedSpacing.compareAndSet(false, true)) {
                        host.log(
                            "ReaderLayoutHooks spacing applied: " +
                                "line=$origLine->$newLine (${linePct}%) " +
                                "para=$origPara->$newPara (${paraPct}%)"
                        )
                    }
                    chain.proceed()
                } finally {
                    // Guard against compound scaling when TTEpubLayoutConfig is reused across chapters.
                    if (newLine != origLine) lineField.setFloat(cfg, origLine)
                    if (newPara != origPara) paraField.setFloat(cfg, origPara)
                    if (titleLineField != null && newTitleLine != origTitleLine) {
                        titleLineField.setFloat(cfg, origTitleLine)
                    }
                }
            }
            1
        } catch (error: Throwable) {
            host.log("ReaderLayoutHooks UpdateConfig hook error: ${PrivacyRules.errorType(error)}")
            0
        }
    }

    companion object {
        private const val READER_CLIENT = "com.dragon.reader.lib.ReaderClient"
        private const val EPUB_CONFIG_CLASS = "com.ttreader.tthtmlparser.TTEpubLayoutManager\$Config"
        private const val EPUB_LAYOUT_CONFIG = "com.ttreader.tthtmlparser.TTEpubLayoutConfig"

        @JvmStatic
        fun adjustRect(
            left: Int,
            top: Int,
            right: Int,
            bottom: Int,
            pageWidth: Int,
            pageHeight: Int,
            extraX: Int,
            extraY: Int,
            minW: Int,
            minH: Int,
        ): IntArray {
            if (right <= left || bottom <= top) return intArrayOf(left, top, right, bottom)
            val safeMinW = minW.coerceAtLeast(1)
            val safeMinH = minH.coerceAtLeast(1)
            val maxAddX = ((right - left - safeMinW) / 2).coerceAtLeast(0)
            val addX = extraX.coerceAtLeast(0).coerceAtMost(maxAddX)
            val scrollMode = top == 0 && pageHeight > 0 && bottom == pageHeight
            val addY = if (scrollMode) {
                0
            } else {
                val maxAddY = ((bottom - top - safeMinH) / 2).coerceAtLeast(0)
                extraY.coerceAtLeast(0).coerceAtMost(maxAddY)
            }
            return intArrayOf(left + addX, top + addY, right - addX, bottom - addY)
        }

        @JvmStatic
        fun scaleSpacing(original: Float, percent: Int): Float {
            if (!original.isFinite() || original <= 0f || percent == 100) return original
            val clamped = percent.coerceAtLeast(0)
            return original * (clamped / 100f)
        }
    }
}
