package io.github.mianxyz.fanqiecustomizer;

import java.util.Arrays;

public final class ReaderLayoutRulesTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        // Zero margins leave the original rect untouched.
        int[] zero = ReaderLayoutHooks.adjustRect(40, 80, 1040, 2280, 1080, 2400, 0, 0, 300, 400);
        check(Arrays.equals(zero, new int[]{40, 80, 1040, 2280}), "zero margins no-op");

        // Paginated mode shrinks both horizontally and vertically symmetrically.
        int[] paged = ReaderLayoutHooks.adjustRect(40, 80, 1040, 2280, 1080, 2400, 30, 25, 300, 400);
        check(Arrays.equals(paged, new int[]{70, 105, 1010, 2255}), "paginated symmetric margins");

        // Vertical scroll mode (top=0 && bottom=pageHeight) only applies horizontal margins.
        int[] scroll = ReaderLayoutHooks.adjustRect(40, 0, 1040, 2400, 1080, 2400, 30, 50, 300, 400);
        check(Arrays.equals(scroll, new int[]{70, 0, 1010, 2400}), "scroll mode skips vertical inset");

        // Tablet dual-page right half (offsetX=1000) shifts symmetrically around its own edges.
        int[] rightPage = ReaderLayoutHooks.adjustRect(1040, 100, 1960, 1500, 1000, 1600, 40, 20, 300, 400);
        check(Arrays.equals(rightPage, new int[]{1080, 120, 1920, 1480}), "dual-page right half symmetric");

        // Excessive margins clamp so minimum content width/height are always preserved.
        int[] clamped = ReaderLayoutHooks.adjustRect(100, 100, 500, 700, 600, 800, 500, 500, 240, 360);
        check(Arrays.equals(clamped, new int[]{180, 220, 420, 580}), "excessive margin clamping");
        check(clamped[2] - clamped[0] == 240 && clamped[3] - clamped[1] == 360, "minimum size preserved");

        // Negative margins and degenerate rects never expand or crash.
        int[] neg = ReaderLayoutHooks.adjustRect(10, 20, 510, 620, 520, 640, -15, -30, 100, 100);
        check(Arrays.equals(neg, new int[]{10, 20, 510, 620}), "negative margins ignored");
        int[] empty = ReaderLayoutHooks.adjustRect(200, 300, 200, 600, 400, 800, 20, 20, 100, 100);
        check(Arrays.equals(empty, new int[]{200, 300, 200, 600}), "empty rect untouched");

        // Spacing scaling bounds and non-finite guards.
        check(ReaderLayoutHooks.scaleSpacing(20f, 100) == 20f, "100% no-op");
        check(Math.abs(ReaderLayoutHooks.scaleSpacing(20f, 150) - 30f) < 1e-4f, "150% scale");
        check(Math.abs(ReaderLayoutHooks.scaleSpacing(20f, 70) - 14f) < 1e-4f, "70% scale");
        check(ReaderLayoutHooks.scaleSpacing(20f, 0) == 0f, "0% collapses paragraph space");
        check(ReaderLayoutHooks.scaleSpacing(20f, -10) == 0f, "negative percent clamped to 0");
        check(ReaderLayoutHooks.scaleSpacing(0f, 180) == 0f, "zero base stays zero");
        check(Float.isNaN(ReaderLayoutHooks.scaleSpacing(Float.NaN, 150)), "NaN passthrough");
        check(ReaderLayoutHooks.scaleSpacing(-5f, 150) == -5f, "negative base passthrough");

        // Settings contract checks for the 5 new opt-in keys.
        check(Rules.clampInt("reader_margin_horizontal", -5) == 0 && Rules.clampInt("reader_margin_horizontal", 99) == 48, "marginX range 0..48");
        check(Rules.clampInt("reader_margin_vertical", -5) == 0 && Rules.clampInt("reader_margin_vertical", 99) == 48, "marginY range 0..48");
        check(Rules.clampInt("reader_line_space", 10) == 70 && Rules.clampInt("reader_line_space", 999) == 220, "line space range 70..220");
        check(Rules.clampInt("reader_para_space", -10) == 0 && Rules.clampInt("reader_para_space", 999) == 300, "para space range 0..300");

        // Guard against missing inherited DefaultRectProvider.c(...) on subclasses (e.g. wy6.g -> g48.c1).
        try {
            String src = java.nio.file.Files.readString(java.nio.file.Path.of("src/io/github/mianxyz/fanqiecustomizer/ReaderLayoutHooks.kt"));
            check(src.contains("cur = cur.superclass") && src.contains("hookedRectMethods"), "walks superclass and dedupes rect method");
        } catch (Exception e) {
            throw new AssertionError(e);
        }

        System.out.println("ReaderLayoutRulesTest passed (margins, scroll guard, dual-page, clamping, spacing)");
    }
}
