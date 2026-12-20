package io.github.mianxyz.fanqiecustomizer;

import java.nio.file.Files;
import java.nio.file.Path;

/** Unit tests for FanqieHook-adapted passive ad-position rules and attribution safety. */
public final class FanqieAdPositionRulesTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) throws Exception {
        check(FanqieAdPositionRules.PASSIVE_POSITIONS.size() == 25, "22 upstream + 3 new 7.5.1.17 passive slots");
        check(FanqieAdPositionRules.PRESERVED_POSITIONS.size() == 24, "24 user-initiated reward slots preserved");

        // Passive and preserved sets must never overlap.
        for (String p : FanqieAdPositionRules.PRESERVED_POSITIONS) {
            check(!FanqieAdPositionRules.PASSIVE_POSITIONS.contains(p), "overlap: " + p);
            check("reward".equals(FanqieAdPositionRules.classify(p)), "classify reward: " + p);
            check(!FanqieAdPositionRules.shouldBlock(true, true, true, p), "reward always allowed: " + p);
        }

        // Splash follows hideSplashAd only.
        check("splash".equals(FanqieAdPositionRules.classify("splash_ad")), "splash class");
        check(FanqieAdPositionRules.shouldBlock(true, false, true, "splash_ad"), "splash blocked when hide_splash_ad");
        check(!FanqieAdPositionRules.shouldBlock(true, true, false, "splash_ad"), "splash allowed when hide_splash_ad off");
        check(!FanqieAdPositionRules.shouldBlock(false, true, true, "splash_ad"), "splash respects master switch");

        // Other passive positions + future unnamed slots follow hideReaderAds.
        for (String p : FanqieAdPositionRules.PASSIVE_POSITIONS) {
            if ("splash_ad".equals(p)) continue;
            check("passive".equals(FanqieAdPositionRules.classify(p)), "classify passive: " + p);
            check(FanqieAdPositionRules.shouldBlock(true, true, false, p), "passive blocked: " + p);
            check(!FanqieAdPositionRules.shouldBlock(true, false, true, p), "passive allowed when reader off: " + p);
            check(!FanqieAdPositionRules.shouldBlock(false, true, true, p), "passive respects master: " + p);
        }
        check("unnamed".equals(FanqieAdPositionRules.classify("future_passive_slot")), "future slot class");
        check(FanqieAdPositionRules.shouldBlock(true, true, false, "future_passive_slot"), "future passive blocked");
        check(!FanqieAdPositionRules.shouldBlock(true, false, true, "future_passive_slot"), "future passive respects reader switch");

        // Verified per-build mappings.
        check("eg3.a".equals(FanqieAdPositionRules.adConfigImpl(Rules.TARGET, 73932)), "73932 impl");
        check("tj3.a".equals(FanqieAdPositionRules.adConfigImpl(Rules.TARGET, 74732)), "74732 impl");
        check("ck3.a".equals(FanqieAdPositionRules.adConfigImpl(Rules.TARGET, 74932)), "74932 impl");
        check("vk3.a".equals(FanqieAdPositionRules.adConfigImpl(Rules.TARGET, 75117)), "75117 impl");
        long truncated = (1L << 32) | 75117L;
        check(FanqieAdPositionRules.adConfigImpl(Rules.TARGET, truncated) == null, "64-bit versionCode must not truncate");
        check(FanqieAdPositionRules.seriesFlowMethod(Rules.TARGET, truncated) == null, "seriesFlow 64-bit must not truncate");
        check(FanqieAdPositionRules.landscapeInsertMethod(Rules.TARGET, truncated) == null, "landscape 64-bit must not truncate");
        check(FanqieAdPositionRules.adConfigImpl(Rules.TARGET_PLAY, 73932) == null, "unverified play skipped");
        check("s0".equals(FanqieAdPositionRules.landscapeInsertMethod(Rules.TARGET, 73932)), "73932 landscape");
        check("y0".equals(FanqieAdPositionRules.landscapeInsertMethod(Rules.TARGET, 74732)), "74732 landscape");
        check("z0".equals(FanqieAdPositionRules.landscapeInsertMethod(Rules.TARGET, 74932)), "74932 landscape");
        check("E0".equals(FanqieAdPositionRules.landscapeInsertMethod(Rules.TARGET, 75117)), "75117 landscape");
        check("p".equals(FanqieAdPositionRules.seriesFlowMethod(Rules.TARGET, 73932)), "73932 flow");
        check("q".equals(FanqieAdPositionRules.seriesFlowMethod(Rules.TARGET, 75117)), "75117 flow");

        // Guard: attribution bypass, anti-detect, fake rewards, and Hongguo-only hooks must stay excluded.
        String hookSrc = Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer/FanqieAdHooks.kt"));
        check(!hookSrc.contains("hasHitAttribution"), "must not bypass install attribution");
        check(!hookSrc.contains("AntiDetect"), "must not include anti-detect hooks");
        check(!hookSrc.contains("Hongguo"), "must not include Hongguo-only hooks");
        check(!hookSrc.contains("evaluateBookDownloadPrivilege"), "must not spoof reward/download privileges");

        // MIT license file and attribution must exist.
        check(Files.isRegularFile(Path.of("docs/licenses/LICENSE-MIT-FANQIEHOOK.txt")), "MIT license text present");
        String notices = Files.readString(Path.of("docs/THIRD_PARTY_NOTICES.md"));
        check(notices.contains("afwfv/FanqieHook") && notices.contains("MIT License")
                && notices.contains("9f964049ede7e8f10c93f23e2802b9db4502e470"), "THIRD_PARTY_NOTICES cites FanqieHook MIT");

        System.out.println("FanqieAdPositionRulesTest passed (25 passive, 24 preserved rewards, 4 verified builds, MIT notice verified)");
    }
}
