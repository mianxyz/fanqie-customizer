package io.github.mianxyz.fanqiecustomizer

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure JVM-testable rules for Fanqie host theme color customization.
 *
 * Stored color ints use:
 * - [COLOR_UNSET] (`-1`): keep Fanqie's original color.
 * - `0x000000..0xFFFFFF`: opaque 24-bit RGB hex (alpha is preserved from original when tinting).
 */
object HostThemeRules {
    const val ENABLED_KEY = "host_theme_enabled"
    const val COLOR_UNSET = -1
    const val COLOR_MAX = 0xFFFFFF

    const val DAY_PRIMARY = "host_theme_day_primary"
    const val DAY_ACCENT = "host_theme_day_accent"
    const val DAY_BG = "host_theme_day_bg"
    const val DAY_BAR = "host_theme_day_bar"

    const val NIGHT_PRIMARY = "host_theme_night_primary"
    const val NIGHT_ACCENT = "host_theme_night_accent"
    const val NIGHT_BG = "host_theme_night_bg"
    const val NIGHT_BAR = "host_theme_night_bar"

    const val DAY_SQUARE_ACCENT = "host_theme_day_square_accent"
    const val DAY_SQUARE_BG = "host_theme_day_square_bg"
    const val NIGHT_SQUARE_ACCENT = "host_theme_night_square_accent"
    const val NIGHT_SQUARE_BG = "host_theme_night_square_bg"

    @JvmField
    val COLOR_KEYS = arrayOf(
        DAY_PRIMARY, DAY_ACCENT, DAY_BG, DAY_BAR,
        NIGHT_PRIMARY, NIGHT_ACCENT, NIGHT_BG, NIGHT_BAR,
        DAY_SQUARE_ACCENT, DAY_SQUARE_BG,
        NIGHT_SQUARE_ACCENT, NIGHT_SQUARE_BG,
    )

    const val ROLE_NONE = 0
    const val ROLE_ACCENT = 1
    const val ROLE_BG = 2
    const val ROLE_SURFACE = 3
    const val ROLE_PRIMARY = 4

    /** Canonical Fanqie brand orange (64 + 30 color resources in CN 7.5.1.17). */
    private const val FANQIE_ORANGE_LIGHT = 0xFA6725
    private const val FANQIE_ORANGE_DARK = 0xCC561F

    @JvmStatic
    fun isColorKey(key: String?): Boolean {
        if (key == null) return false
        for (k in COLOR_KEYS) if (k == key) return true
        return false
    }

    @JvmStatic
    fun clampColor(value: Int): Int = value.coerceIn(COLOR_UNSET, COLOR_MAX)

    @JvmStatic
    fun toOpaqueArgb(rgb: Int): Int = (0xFF shl 24) or (rgb and COLOR_MAX)

    @JvmStatic
    fun replaceRgbKeepAlpha(originalArgb: Int, newRgb: Int): Int =
        (originalArgb and (0xFF shl 24)) or (newRgb and COLOR_MAX)

    @JvmStatic
    fun isLightColor(color: Int): Boolean {
        val r = (color ushr 16) and 0xFF
        val g = (color ushr 8) and 0xFF
        val b = color and 0xFF
        return (0.2126 * r + 0.7152 * g + 0.0722 * b) >= 145.0
    }

    @JvmStatic
    fun blendRgb(baseRgb: Int, overlayRgb: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val br = (baseRgb ushr 16) and 0xFF
        val bg = (baseRgb ushr 8) and 0xFF
        val bb = baseRgb and 0xFF
        val or = (overlayRgb ushr 16) and 0xFF
        val og = (overlayRgb ushr 8) and 0xFF
        val ob = overlayRgb and 0xFF
        val r = (br + (or - br) * t).roundToInt().coerceIn(0, 255)
        val g = (bg + (og - bg) * t).roundToInt().coerceIn(0, 255)
        val b = (bb + (ob - bb) * t).roundToInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    /** Slightly shift surface/card colors away from page bg so cards keep visual depth. */
    @JvmStatic
    fun deriveSurface(bgRgb: Int, isNight: Boolean): Int {
        val clean = bgRgb and COLOR_MAX
        return if (isNight) {
            blendRgb(clean, 0xFFFFFF, 0.07f)
        } else {
            val lum = 0.2126 * ((clean ushr 16) and 0xFF) +
                0.7152 * ((clean ushr 8) and 0xFF) +
                0.0722 * (clean and 0xFF)
            if (lum >= 245.0) blendRgb(clean, 0x000000, 0.03f)
            else blendRgb(clean, 0xFFFFFF, 0.35f)
        }
    }

    /** Classify a Fanqie color resource strictly by semantic name or canonical brand orange RGB. */
    @JvmStatic
    fun classifyResource(entryName: String?, resolvedArgb: Int): Int {
        val rgb = resolvedArgb and COLOR_MAX
        if (rgb == FANQIE_ORANGE_LIGHT || rgb == FANQIE_ORANGE_DARK) {
            return ROLE_ACCENT
        }
        if (entryName.isNullOrEmpty()) return ROLE_NONE
        return when {
            entryName.startsWith("skin_color_orange_brand") ||
                entryName.startsWith("bg_chosen_") ||
                entryName.startsWith("btn_widget_guide_confirm_") ||
                entryName.startsWith("fqreader_color_orange_badge_") ||
                entryName.startsWith("hot_word_tag_type_orange_") ||
                entryName.startsWith("polaris_push_view_btn_text_") ||
                entryName.startsWith("skin_color_topic_detail_tag_") ||
                entryName == "skin_tint_color_CC561F" ||
                entryName.startsWith("skin_color_1AFA6725_") -> ROLE_ACCENT

            entryName == "skin_color_bg_ff_light" ||
                entryName == "skin_color_bg_ff_dark" ||
                entryName == "color_background_light" ||
                entryName == "color_background_dark" ||
                entryName == "skin_bg_color_0E0E0E" ||
                entryName == "skin_color_08000000_2_dark" ||
                entryName.startsWith("skin_ai_bot_color_bg_") ||
                entryName == "back_to_aweme_bg_dark" -> ROLE_BG

            entryName == "skin_color_bg_fa_light" ||
                entryName == "skin_color_bg_fa_dark" ||
                entryName.startsWith("skin_color_FAFAFA_") ||
                entryName.startsWith("skin_color_bg_dialog_ff_") ||
                entryName.startsWith("skin_color_bg_dialog_f6_") ||
                entryName.startsWith("skin_color_dialog_bg_FFFFFF_") ||
                entryName.startsWith("skin_color_book_detail_catalog_bg_") ||
                entryName == "skin_tint_color_1C1C1C" ||
                entryName == "dialog_login_delay_remind_bg_dark" ||
                entryName == "push_guide_content_bg_dark" -> ROLE_SURFACE

            entryName == "colorPrimary" ||
                entryName == "colorPrimaryDark" ||
                entryName.startsWith("skin_color_title_bar") ||
                entryName.startsWith("skin_color_top_bar") -> ROLE_PRIMARY

            else -> ROLE_NONE
        }
    }

    /** Matches exact brand orange or Fanqie's warm coral-orange button/banner gradient stops. */
    @JvmStatic
    fun isBrandOrange(argb: Int): Boolean {
        val alpha = argb ushr 24
        if (alpha == 0) return false
        val rgb = argb and COLOR_MAX
        if (rgb == FANQIE_ORANGE_LIGHT || rgb == FANQIE_ORANGE_DARK) return true
        val r = (rgb ushr 16) and 0xFF
        val g = (rgb ushr 8) and 0xFF
        val b = rgb and 0xFF
        // Covers #FB6F2E..#FE8849..#FF6D1C..#FF5B63 without touching error red (#F43207, G=50) or gold coins (G>=170).
        return r >= 225 && g in 78..155 && b <= 105 && (r - b) >= 145
    }

    /** Remaps a brand orange color/gradient stop to targetRgb while preserving alpha and relative brightness. */
    @JvmStatic
    fun remapBrandOrange(originalArgb: Int, targetRgb: Int): Int {
        val alpha = originalArgb and (0xFF shl 24)
        val rgb = originalArgb and COLOR_MAX
        if (rgb == FANQIE_ORANGE_LIGHT || rgb == FANQIE_ORANGE_DARK) {
            return alpha or (targetRgb and COLOR_MAX)
        }
        val origHsv = rgbToHsv(rgb)
        val baseHsv = rgbToHsv(FANQIE_ORANGE_LIGHT)
        val targetHsv = rgbToHsv(targetRgb and COLOR_MAX)
        val dv = origHsv[2] - baseHsv[2]
        val ds = (origHsv[1] - baseHsv[1]) * 0.6f
        val newS = (targetHsv[1] + ds).coerceIn(0f, 1f)
        val newV = (targetHsv[2] + dv).coerceIn(0.1f, 1f)
        return alpha or hsvToRgb(targetHsv[0], newS, newV)
    }

    /** Matches neutral KMP/Lynx page & surface tones (excluding pure text colors). */
    @JvmStatic
    fun classifyKmpOrLynxColor(argb: Int, isNight: Boolean, allowWhiteBg: Boolean): Int {
        val alpha = argb ushr 24
        if (alpha == 0) return ROLE_NONE
        if (isBrandOrange(argb)) return ROLE_ACCENT
        if (alpha < 0xF0) return ROLE_NONE
        val rgb = argb and COLOR_MAX
        return when (rgb) {
            0xF6F6F6, 0xF5F5F5, 0xF7F7F7, 0xF8F8F8 -> if (!isNight) ROLE_BG else ROLE_NONE
            0xFAFAFA, 0xF2F2F2 -> if (!isNight) ROLE_SURFACE else ROLE_NONE
            0xFFFFFF -> if (!isNight && allowWhiteBg) ROLE_BG else ROLE_NONE
            0x0E0E0E, 0x121212, 0x15161B -> if (isNight) ROLE_BG else ROLE_NONE
            0x1C1C1C, 0x222222, 0x282828, 0x1A1A1A -> if (isNight) ROLE_SURFACE else ROLE_NONE
            else -> ROLE_NONE
        }
    }

    @JvmStatic
    fun isSquareUrl(url: String?): Boolean {
        if (url.isNullOrEmpty()) return false
        val lower = url.lowercase()
        return lower.contains("shuhuang") ||
            lower.contains("book_square") ||
            lower.contains("booksquare") ||
            lower.contains("forum_square") ||
            lower.contains("community_square") ||
            lower.contains("topic_square") ||
            lower.contains("/square") ||
            lower.contains("square_") ||
            lower.contains("community/forum") ||
            lower.contains("book_list_square")
    }

    /** True for Compose packed sRGB Color inline value longs (`argb << 32`). */
    @JvmStatic
    fun isPackedSrgbColor(packed: Long): Boolean = (packed and 0xFFFFFFFFL) == 0L

    @JvmStatic
    fun unpackComposeColor(packed: Long): Int = (packed ushr 32).toInt()

    @JvmStatic
    fun packComposeColor(argb: Int): Long = (argb.toLong() and 0xFFFFFFFFL) shl 32

    /** Matches neutral page roots (pure white / near-white in day, near-black in night). */
    @JvmStatic
    fun isNeutralPageColor(argb: Int, isNight: Boolean): Boolean {
        if ((argb ushr 24) < 0xF0) return false
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val spread = maxOf(r, g, b) - minOf(r, g, b)
        if (spread > 14) return false
        val lum = (r + g + b) / 3
        return if (isNight) lum <= 36 else lum >= 238
    }

    @JvmStatic
    fun formatHex(rgb: Int): String =
        if (rgb < 0 || rgb > COLOR_MAX) "跟随默认"
        else String.format("#%06X", rgb and COLOR_MAX)

    /** Parse `#RRGGBB`, `RRGGBB`, or `#RGB` into `0x000000..0xFFFFFF`; returns null on invalid input. */
    @JvmStatic
    fun parseHex(raw: String?): Int? {
        if (raw == null) return null
        val cleaned = raw.trim().removePrefix("#")
        return when (cleaned.length) {
            3 -> {
                val r = cleaned[0].digitToIntOrNull(16) ?: return null
                val g = cleaned[1].digitToIntOrNull(16) ?: return null
                val b = cleaned[2].digitToIntOrNull(16) ?: return null
                ((r * 17) shl 16) or ((g * 17) shl 8) or (b * 17)
            }
            6 -> cleaned.toIntOrNull(16)?.coerceIn(0, COLOR_MAX)
            else -> null
        }
    }

    @JvmStatic
    fun hsvToRgb(hue: Float, sat: Float, value: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = sat.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    @JvmStatic
    fun rgbToHsv(rgb: Int): FloatArray {
        val r = ((rgb ushr 16) and 0xFF) / 255f
        val g = ((rgb ushr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val d = max - min
        val h = when {
            d == 0f -> 0f
            max == r -> 60f * (((g - b) / d) % 6f)
            max == g -> 60f * (((b - r) / d) + 2f)
            else -> 60f * (((r - g) / d) + 4f)
        }.let { if (it < 0f) it + 360f else it }
        val s = if (max == 0f) 0f else d / max
        return floatArrayOf(h, s, max)
    }

    class ThemePreset(
        val name: String,
        val primary: Int,
        val accent: Int,
        val bg: Int,
        val bar: Int,
    )

    @JvmField
    val DAY_PRESETS = arrayOf(
        ThemePreset("原版默认", COLOR_UNSET, COLOR_UNSET, COLOR_UNSET, COLOR_UNSET),
        ThemePreset("护眼青竹", COLOR_UNSET, 0x2F7D5B, 0xF2F7F3, 0xE8F1EA),
        ThemePreset("暖茶纸感", COLOR_UNSET, 0x9C5A34, 0xF7F1E6, 0xEFE6D8),
        ThemePreset("海盐雾蓝", COLOR_UNSET, 0x2D6EB5, 0xF3F6FA, 0xE8EFF7),
        ThemePreset("樱粉柔光", COLOR_UNSET, 0xD24F7A, 0xFCF4F7, 0xF8EBF0),
        ThemePreset("极简素灰", COLOR_UNSET, 0x3D4450, 0xF5F6F7, 0xECEEEF),
    )

    @JvmField
    val NIGHT_PRESETS = arrayOf(
        ThemePreset("原版默认", COLOR_UNSET, COLOR_UNSET, COLOR_UNSET, COLOR_UNSET),
        ThemePreset("深邃墨青", COLOR_UNSET, 0x4EA9B8, 0x10181D, 0x162229),
        ThemePreset("OLED 纯黑", COLOR_UNSET, 0xE67E45, 0x000000, 0x080808),
        ThemePreset("暖炭琥珀", COLOR_UNSET, 0xDF9A52, 0x161310, 0x221E1A),
        ThemePreset("绛紫夜幕", COLOR_UNSET, 0xB47EE8, 0x15111C, 0x211A2B),
    )
}
