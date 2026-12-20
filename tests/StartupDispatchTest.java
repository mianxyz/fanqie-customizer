package io.github.mianxyz.fanqiecustomizer;

import java.lang.reflect.Method;
import java.util.Arrays;

/** Reproduce the 7.4.7.32 startup regression with the two dispatcher signatures. */
public final class StartupDispatchTest {
    static final class Tabs {
        void x2(Object tab, boolean click, boolean animate, String origin, boolean flag) {}
        void y2(Object tab, boolean click, boolean animate, String origin, boolean flag) {}
        void s2(Object tab, boolean click, boolean animate, String origin, boolean flag) {}
        void t2(Object tab, boolean click, boolean animate, String origin, boolean flag) {}
        void A2(Object tab, boolean click, boolean animate, String origin, boolean flag) {}
        void B2(Object tab, boolean click, boolean animate, String origin, boolean flag, boolean extra) {}
        void E2(Object tab, boolean click, boolean animate, String origin, boolean flag, boolean extra) {}
        void r2(Object tab, boolean click, boolean animate, String origin, boolean flag, boolean extra) {}
    }

    private static void check(String pkg, int code, String expected) throws Exception {
        HostSymbols.resetForTest();
        HostSymbolData.registerCurrent(pkg, code);
        HostSymbols.initialize(pkg, code, null, null);
        Method dispatch = StartupTabHooks.dispatchMethod(Tabs.class, Object.class);
        if (!dispatch.getName().equals(expected) || dispatch.getParameterCount() != (code == 74732 || code == 74932 || code == 75117 ? 6 : 5))
            throw new AssertionError(pkg + " dispatch " + code);
        String owner = "com.dragon.read.pages.main.m4";
        if (!"e".equals(HostSymbols.fieldName(owner, "e")) ||
                Arrays.stream(HostSymbolData.validation(pkg, code)).noneMatch(row ->
                        "F".equals(row[0]) && owner.equals(row[1]) && "e".equals(row[2]) &&
                        "Ljava/util/ArrayList;".equals(row[6]) && "true".equals(row[7])))
            throw new AssertionError(pkg + " missing active tabs " + code);
    }

    public static void main(String[] args) throws Exception {
        check(Rules.TARGET, 73932, "x2");
        check(Rules.TARGET, 74132, "y2");
        check(Rules.TARGET, 74332, "s2");
        check(Rules.TARGET, 74532, "t2");
        check(Rules.TARGET_PLAY, 73932, "y2");
        check(Rules.TARGET_PLAY, 74133, "A2");
        check(Rules.TARGET_PLAY, 74332, "t2");
        check(Rules.TARGET, 74732, "r2");
        check(Rules.TARGET, 74932, "B2");
        check(Rules.TARGET, 75117, "E2");
        HostSymbols.resetForTest();
        System.out.println("StartupDispatchTest passed (10 profiles)");
    }
}
