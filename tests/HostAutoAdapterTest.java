package io.github.mianxyz.fanqiecustomizer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Tests automatic fallback adaptation for unlisted older and nearby host versions. */
public final class HostAutoAdapterTest {
    public interface SampleContract {}
    public static class SampleBase {}
    public static class SampleTarget extends SampleBase implements SampleContract {
        public int value;
        public static long tag;
        public String compute(int n) { return Integer.toString(n); }
        public static void helper(boolean flag) {}
    }
    public static class WrongParent implements SampleContract {
        public int value;
    }
    public static class NoInitProbe {
        static { System.setProperty("HostAutoAdapterTest.inited", "yes"); }
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    public static void main(String[] args) throws Exception {
        ClassLoader loader = HostAutoAdapterTest.class.getClassLoader();
        List<String> logs = new ArrayList<>();

        // 1. Candidate ordering: older CN prefers CN 73932 first; older GP prefers GP 73932 first.
        List<HostAutoAdapter.Candidate> oldCn = HostAutoAdapter.candidatesFor(Rules.TARGET, 72032);
        check(oldCn.size() == 10, "all 10 reference profiles returned");
        check("com.dragon.read#73932".equals(oldCn.get(0).id()), "older CN prefers 73932 baseline: " + oldCn.get(0).id());
        check("com.dragon.read#74132".equals(oldCn.get(1).id()), "older CN second is 74132: " + oldCn.get(1).id());

        List<HostAutoAdapter.Candidate> midCn = HostAutoAdapter.candidatesFor(Rules.TARGET, 74432);
        check("com.dragon.read#74332".equals(midCn.get(0).id()), "tie prefers older profile: " + midCn.get(0).id());
        check("com.dragon.read#74532".equals(midCn.get(1).id()), "tie second is newer: " + midCn.get(1).id());

        List<HostAutoAdapter.Candidate> oldGp = HostAutoAdapter.candidatesFor(Rules.TARGET_PLAY, 73532);
        check("com.dragon.read.oversea.gp#73932".equals(oldGp.get(0).id()), "older GP prefers GP 73932: " + oldGp.get(0).id());
        check("com.dragon.read.oversea.gp#74133".equals(oldGp.get(1).id()), "older GP second is GP 74133: " + oldGp.get(1).id());

        List<HostAutoAdapter.Candidate> extremeCn = HostAutoAdapter.candidatesFor(Rules.TARGET, Long.MIN_VALUE);
        check(extremeCn.size() == 10 && extremeCn.get(0).packageName.equals(Rules.TARGET), "extreme target code avoids overflow");

        // 2. Fast-path skip for known reviewed profiles and non-target packages.
        HostSymbols.resetForTest();
        HostAutoAdapter.resetForTest();
        check(!HostAutoAdapter.registerFallback(Rules.TARGET, 75117, loader, n -> true, logs::add).activated, "reviewed CN 75117 skipped");
        check(!HostAutoAdapter.registerFallback(Rules.TARGET, 74932, loader, n -> true, logs::add).activated, "reviewed CN skipped");
        check(!HostAutoAdapter.registerFallback(Rules.TARGET, 73932, loader, n -> true, logs::add).activated, "baseline CN skipped");
        check(!HostAutoAdapter.registerFallback(Rules.TARGET_PLAY, 74332, loader, n -> true, logs::add).activated, "reviewed GP skipped");
        check(!HostAutoAdapter.registerFallback("com.example.other", 70000, loader, n -> true, logs::add).activated, "non-target skipped");

        // 3. Synthetic older APK runtime shape verification + no-init guard + rejection cases.
        String targetName = SampleTarget.class.getName();
        String baseName = SampleBase.class.getName();
        String ifaceName = SampleContract.class.getName();
        String wrongName = WrongParent.class.getName();
        String noInitName = NoInitProbe.class.getName();
        System.clearProperty("HostAutoAdapterTest.inited");

        String[][] rows1 = {
            {"C", "canon.Target", targetName, baseName, ifaceName},
            {"C", "canon.DupTarget", targetName, baseName, ifaceName}, // reverse collision must be rejected
            {"C", "canon.BadShape", wrongName, baseName, ifaceName},   // wrong superclass must be rejected
            {"C", "canon.NoInit", noInitName, "java.lang.Object", ""}, // must load without static init
            {"M", "canon.Target", "mOk", "(I)Ljava/lang/String;", targetName, "compute", "(I)Ljava/lang/String;", "false"},
            {"M", "canon.Target", "mBadRet", "(I)V", targetName, "compute", "(I)V", "false"},
            {"M", "canon.Target", "mBadStatic", "(Z)V", targetName, "helper", "(Z)V", "false"},
            {"M", "canon.Target", "mStaticOk", "(Z)V", targetName, "helper", "(Z)V", "true"},
            {"F", "canon.Target", "fOk", "I", targetName, "value", "I", "false"},
            {"F", "canon.Target", "fBadType", "Ljava/lang/String;", targetName, "value", "Ljava/lang/String;", "false"},
            {"F", "canon.Target", "fStaticOk", "J", targetName, "tag", "J", "true"},
        };
        Map<String, String> res1 = new LinkedHashMap<>();
        res1.put("old_bar", "actual_bar");
        res1.put("missing_res", "nope");
        res1.put("dup_res", "actual_bar");
        List<HostAutoAdapter.Candidate> synth = List.of(
            new HostAutoAdapter.Candidate(Rules.TARGET, 73932, rows1, res1)
        );
        HostSymbols.resetForTest();
        HostAutoAdapter.resetForTest();
        HostAutoAdapter.Report report = HostAutoAdapter.registerFromCandidates(
                Rules.TARGET, 71032, loader, "actual_bar"::equals, synth, logs::add);
        check(report.activated, "fallback activated");
        check(System.getProperty("HostAutoAdapterTest.inited") == null, "Class.forName must not initialize target class");
        check(report.matchedClasses == 2, "matched classes (Target + NoInit): " + report.matchedClasses);
        check(report.matchedMethods == 2, "matched methods (compute + helper): " + report.matchedMethods);
        check(report.matchedFields == 2, "matched fields (value + tag): " + report.matchedFields);
        check(report.matchedResources == 1, "matched resources (actual_bar only): " + report.matchedResources);
        check(report.rejectedClasses == 2, "rejected classes (collision + bad shape): " + report.rejectedClasses);
        check(report.rejectedMembers == 3, "rejected members (bad ret + bad static + bad field): " + report.rejectedMembers);
        check(report.rejectedResources == 2, "rejected resources (missing + reverse dup): " + report.rejectedResources);

        HostSymbols.initialize(Rules.TARGET, 71032, loader, logs::add);
        check(HostSymbols.name("canon.Target").equals(targetName), "resolved class");
        check(HostSymbols.methodName("canon.Target", "mOk").equals("compute"), "resolved method");
        check(HostSymbols.methodName("canon.Target", "mStaticOk").equals("helper"), "resolved static method");
        check(HostSymbols.fieldName("canon.Target", "fOk").equals("value"), "resolved field");
        check(HostSymbols.fieldName("canon.Target", "fStaticOk").equals("tag"), "resolved static field");
        check(HostSymbols.resourceName("old_bar").equals("actual_bar"), "resolved resource");
        check(HostSymbols.requireCapability("auto",
                new String[]{"canon.Target"},
                new String[]{"canon.Target#mOk(I)Ljava/lang/String;"},
                new String[]{"canon.Target#fOk:I"},
                new String[]{"old_bar"}), "verified capability passes");
        check(!HostSymbols.requireCapability("rejected",
                new String[]{"canon.BadShape"},
                new String[0], new String[0], new String[0]), "rejected class stays blocked");
        HostSymbols.resetForTest();
        HostAutoAdapter.resetForTest();
        System.out.println("HostAutoAdapterTest passed (" + report.summary() + ")");
    }
}
