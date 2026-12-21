package io.github.mianxyz.fanqiecustomizer;

public final class HostThemeRulesTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        // Key contract
        check(HostThemeRules.COLOR_KEYS.length == 12, "12 color keys");
        for (String key : HostThemeRules.COLOR_KEYS) {
            check(HostThemeRules.isColorKey(key), "isColorKey: " + key);
            check(Rules.isIntKey(key), "in INT_KEYS: " + key);
            check(Rules.intDefault(key) == HostThemeRules.COLOR_UNSET, "default unset: " + key);
            check(Rules.clampInt(key, -999) == -1, "clamp below: " + key);
            check(Rules.clampInt(key, 0x1000000) == 0xFFFFFF, "clamp above: " + key);
            check(Rules.clampInt(key, 0x000000) == 0x000000, "pure black allowed: " + key);
            check(Rules.clampInt(key, 0x795548) == 0x795548, "interior rgb allowed: " + key);
        }
        check(!Rules.defaultOn(HostThemeRules.ENABLED_KEY), "opt-in master switch");

        // Alpha preservation & luminance
        check(HostThemeRules.replaceRgbKeepAlpha(0x1AFA6725, 0x2F7D5B) == 0x1A2F7D5B, "keeps translucent alpha");
        check(HostThemeRules.toOpaqueArgb(0x2F7D5B) == 0xFF2F7D5B, "toOpaqueArgb");
        check(HostThemeRules.isLightColor(0xFFFFFFFF) && !HostThemeRules.isLightColor(0xFF0E0E0E), "luminance contrast");
        check(!HostThemeRules.isLightColor(0xFF795548) && HostThemeRules.isLightColor(0xFFEFE6D8), "brown dark, cream light");

        // Semantic resource classification
        check(HostThemeRules.classifyResource("a6", 0xFFFA6725) == HostThemeRules.ROLE_ACCENT, "obfuscated brand orange");
        check(HostThemeRules.classifyResource("skin_color_orange_brand_dark", 0xFFCC561F) == HostThemeRules.ROLE_ACCENT, "dark brand orange");
        check(HostThemeRules.classifyResource("skin_color_orange_brand_10_light", 0x1AFA6725) == HostThemeRules.ROLE_ACCENT, "soft brand orange");
        check(HostThemeRules.classifyResource("skin_color_bg_ff_light", 0xFFFFFFFF) == HostThemeRules.ROLE_BG, "light page bg");
        check(HostThemeRules.classifyResource("skin_color_bg_ff_dark", 0xFF0E0E0E) == HostThemeRules.ROLE_BG, "dark page bg");
        check(HostThemeRules.classifyResource("skin_color_bg_fa_light", 0xFFFAFAFA) == HostThemeRules.ROLE_SURFACE, "light surface");
        check(HostThemeRules.classifyResource("skin_color_bg_dialog_ff_dark", 0xFF282828) == HostThemeRules.ROLE_SURFACE, "dark dialog surface");
        // Never misclassify generic white text or error red!
        check(HostThemeRules.classifyResource("white", 0xFFFFFFFF) == HostThemeRules.ROLE_NONE, "generic white untouched");
        check(HostThemeRules.classifyResource("skin_color_red_delete_light", 0xFFF43207) == HostThemeRules.ROLE_NONE, "delete red untouched");

        // Surface derivation keeps contrast vs page bg
        int darkSurf = HostThemeRules.deriveSurface(0x000000, true);
        check(darkSurf > 0x000000, "dark surface slightly lighter than OLED black");
        int lightSurf = HostThemeRules.deriveSurface(0xFFFFFF, false);
        check(lightSurf < 0xFFFFFF, "light surface slightly darker than pure white");

        // Hex parsing & formatting
        check(HostThemeRules.parseHex("#795548") == 0x795548, "parse #RRGGBB");
        check(HostThemeRules.parseHex("2f7d5b") == 0x2F7D5B, "parse lowercase RRGGBB");
        check(HostThemeRules.parseHex("#0f0") == 0x00FF00, "parse shorthand #RGB");
        check(HostThemeRules.parseHex("#ZZZZZZ") == null && HostThemeRules.parseHex("") == null, "reject invalid hex");
        check("跟随默认".equals(HostThemeRules.formatHex(-1)) && "#795548".equals(HostThemeRules.formatHex(0x795548)), "formatHex");

        // HSV round-trip
        int[] samples = {0xFA6725, 0x2F7D5B, 0x2D6EB5, 0xD24F7A, 0x000000, 0xFFFFFF, 0x795548};
        for (int rgb : samples) {
            float[] hsv = HostThemeRules.rgbToHsv(rgb);
            int back = HostThemeRules.hsvToRgb(hsv[0], hsv[1], hsv[2]);
            int dr = Math.abs(((rgb >> 16) & 0xFF) - ((back >> 16) & 0xFF));
            int dg = Math.abs(((rgb >> 8) & 0xFF) - ((back >> 8) & 0xFF));
            int db = Math.abs((rgb & 0xFF) - (back & 0xFF));
            check(dr <= 1 && dg <= 1 && db <= 1, "HSV round-trip: " + Integer.toHexString(rgb));
        }

        // Neutral page color detector
        check(HostThemeRules.isNeutralPageColor(0xFFFFFFFF, false), "day white");
        check(!HostThemeRules.isNeutralPageColor(0xFFFF0000, false), "reject saturated red");
        check(HostThemeRules.isNeutralPageColor(0xFF0E0E0E, true), "night dark");
        check(!HostThemeRules.isNeutralPageColor(0x00FFFFFF, false), "reject transparent");

        // Presets count & transparent status bar default across all presets
        check(HostThemeRules.DAY_PRESETS.length >= 4 && HostThemeRules.NIGHT_PRESETS.length >= 4, "curated presets");
        for (HostThemeRules.ThemePreset p : HostThemeRules.DAY_PRESETS) {
            check(p.getPrimary() == HostThemeRules.COLOR_UNSET, "day preset uses transparent status bar: " + p.getName());
        }
        for (HostThemeRules.ThemePreset p : HostThemeRules.NIGHT_PRESETS) {
            check(p.getPrimary() == HostThemeRules.COLOR_UNSET, "night preset uses transparent status bar: " + p.getName());
        }

        // Brand orange & Lynx gradient stop remapping
        check(HostThemeRules.isBrandOrange(0xFFFA6725), "canonical orange");
        check(HostThemeRules.isBrandOrange(0xFFFB702F), "button gradient start");
        check(HostThemeRules.isBrandOrange(0xFFFE8647), "button gradient end");
        check(!HostThemeRules.isBrandOrange(0xFFF43207), "delete red excluded");
        check(!HostThemeRules.isBrandOrange(0xFFFFB800), "coin yellow excluded");
        check(!HostThemeRules.isBrandOrange(0x00FA6725), "transparent excluded");
        int mappedStart = HostThemeRules.remapBrandOrange(0xFFFB702F, 0x2F7D5B);
        int mappedEnd = HostThemeRules.remapBrandOrange(0xFFFE8647, 0x2F7D5B);
        check((mappedStart >>> 24) == 0xFF && (mappedEnd >>> 24) == 0xFF && mappedStart != mappedEnd, "gradient preserves shading");
        check(HostThemeRules.remapBrandOrange(0x1AFA6725, 0x2F7D5B) == 0x1A2F7D5B, "exact orange keeps alpha");

        // KMP/Lynx classification & white text safety
        check(HostThemeRules.classifyKmpOrLynxColor(0xFFF6F6F6, false, false) == HostThemeRules.ROLE_BG, "KMP light bg");
        check(HostThemeRules.classifyKmpOrLynxColor(0xFFFFFFFF, false, false) == HostThemeRules.ROLE_NONE, "KMP white text untouched");
        check(HostThemeRules.classifyKmpOrLynxColor(0xFFFFFFFF, false, true) == HostThemeRules.ROLE_BG, "Lynx white bg allowed");
        check(HostThemeRules.classifyKmpOrLynxColor(0xFF0E0E0E, true, false) == HostThemeRules.ROLE_BG, "KMP dark bg");
        check(HostThemeRules.classifyKmpOrLynxColor(0xFF1C1C1C, true, false) == HostThemeRules.ROLE_SURFACE, "KMP dark surface");

        // Book Square URL matching & Compose sRGB long packing
        check(HostThemeRules.isSquareUrl("sslocal://lynxview/?surl=https://example.com/forum_square/index.js"), "forum square url");
        check(HostThemeRules.isSquareUrl("https://novel.snssdk.com/shuhuang/main"), "shuhuang url");
        check(!HostThemeRules.isSquareUrl("https://novel.snssdk.com/polaris/task"), "earn url excluded from square");
        long packed = HostThemeRules.packComposeColor(0xFFFA6725);
        check(HostThemeRules.isPackedSrgbColor(packed) && HostThemeRules.unpackComposeColor(packed) == 0xFFFA6725, "Compose sRGB pack/unpack");
        check(!HostThemeRules.isPackedSrgbColor(packed | 1L), "non-sRGB color space excluded");

        System.out.println("HostThemeRulesTest passed (keys, alpha, resources, surface, hex, HSV, presets, KMP, Lynx, Square)");
    }
}
