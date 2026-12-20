package io.github.mianxyz.fanqiecustomizer;

import java.lang.reflect.Method;

public final class KmpMineOrderHooksTest {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    @SuppressWarnings("unused")
    static final class FakeState {
        final Object a, b;
        final String c;
        final Object d;
        final String e, f;
        final Object g;
        final boolean h;
        final String i, j;

        FakeState(Object a, Object b, String c, Object d, String e, String f,
                  Object g, boolean h, String i, String j) {
            this.a = a; this.b = b; this.c = c; this.d = d; this.e = e;
            this.f = f; this.g = g; this.h = h; this.i = i; this.j = j;
        }

        static FakeState a(FakeState self, Object a, Object b, String c, Object d,
                           String e, String f, Object g, boolean h, String i, int mask) {
            return new FakeState(
                    (mask & 1) != 0 ? self.a : a,
                    (mask & 2) != 0 ? self.b : b,
                    (mask & 4) != 0 ? self.c : c,
                    (mask & 8) != 0 ? self.d : d,
                    (mask & 16) != 0 ? self.e : e,
                    (mask & 32) != 0 ? self.f : f,
                    (mask & 64) != 0 ? self.g : g,
                    (mask & 128) != 0 ? self.h : h,
                    (mask & 256) != 0 ? self.i : i,
                    self.j);
        }
    }

    public static void main(String[] args) throws Exception {
        check("mine_shop".equals(KmpMineOrderHooks.targetKey("商城")), "mall exact label");
        check("mine_shop".equals(KmpMineOrderHooks.targetKey(" 商城\u00a0")), "mall trimmed nbsp");
        check("mine_order".equals(KmpMineOrderHooks.targetKey("我的订单")), "order exact label");
        check(KmpMineOrderHooks.targetKey("订单管理") == null, "seller order left alone");
        check(KmpMineOrderHooks.targetKey("其他商城") == null, "unrelated mall label left alone");
        check(KmpMineOrderHooks.targetKey(null) == null, "null safe");

        check(!KmpMineOrderHooks.shouldShow("商城", true, false), "hide mall only hides mall");
        check(KmpMineOrderHooks.shouldShow("我的订单", true, false), "hide mall preserves order");
        check(KmpMineOrderHooks.shouldShow("商城", false, true), "hide order preserves mall");
        check(!KmpMineOrderHooks.shouldShow("我的订单", false, true), "hide order hides order");
        check(KmpMineOrderHooks.shouldShow("订单管理", true, true), "seller label stays visible");
        check(KmpMineOrderHooks.shouldShow("商城", false, false), "both off shows mall");

        Method copy = KmpMineOrderHooks.findCopyMethod(FakeState.class);
        check(copy != null, "copy method discovered by 11-param shape");
        FakeState original = new FakeState("A", "B", "商城", "D", "E", "F", "G", true, "I", "J");
        FakeState hidden = (FakeState) copy.invoke(null, original, null, null, null, null, null, null, null, false, null, 0x37f);
        check(!hidden.h && "商城".equals(hidden.c) && "A".equals(hidden.a) && "I".equals(hidden.i) && "J".equals(hidden.j),
                "mask 0x37f flips only visible flag h");
        FakeState restored = (FakeState) copy.invoke(null, hidden, null, null, null, null, null, null, null, true, null, 0x37f);
        check(restored.h && "商城".equals(restored.c) && "J".equals(restored.j), "restoring visible flag h works");

        System.out.println("KmpMineOrderHooksTest passed");
    }
}
