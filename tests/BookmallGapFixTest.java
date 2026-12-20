package io.github.mianxyz.fanqiecustomizer;

public final class BookmallGapFixTest {
    public static void main(String[] args) {
        assertTrue(
            BookmallGapFix.shouldEnableGapHandling(
                true,
                0,
                "com.dragon.read.component.biz.impl.bookmall.holder.staggeredinfinite.g"
            ),
            "bookmall staggeredinfinite holder should rewrite GAP_HANDLING_NONE"
        );
        assertFalse(
            BookmallGapFix.shouldEnableGapHandling(
                false,
                0,
                "com.dragon.read.component.biz.impl.bookmall.holder.staggeredinfinite.g"
            ),
            "disabled module must preserve host gap strategy"
        );
        assertFalse(
            BookmallGapFix.shouldEnableGapHandling(
                true,
                2,
                "com.dragon.read.component.biz.impl.bookmall.holder.staggeredinfinite.g"
            ),
            "already-enabled gap handling needs no rewrite"
        );
        assertFalse(
            BookmallGapFix.shouldEnableGapHandling(
                true,
                0,
                "com.dragon.read.component.biz.impl.video.VideoFeedHolder"
            ),
            "unrelated feeds must keep their own gap strategy"
        );
        assertFalse(
            BookmallGapFix.shouldEnableGapHandling(true, 0, null),
            "missing caller must not rewrite gap strategy"
        );
        System.out.println("BookmallGapFixTest: 5/5 passed");
    }

    private static void assertTrue(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void assertFalse(boolean value, String message) {
        if (value) throw new AssertionError(message);
    }
}
