package io.github.mianxyz.fanqiecustomizer;

/** System dark mode must never override an explicit Fanqie light/dark skin value. */
public final class HostThemeTest {
    public static void main(String[] args) {
        check(!HostTheme.resolve(Boolean.FALSE, true), "explicit host light overrides system dark");
        check(!HostTheme.resolve(Boolean.FALSE, false), "explicit host light stays light");
        check(HostTheme.resolve(Boolean.TRUE, false), "explicit host dark overrides system light");
        check(HostTheme.resolve(Boolean.TRUE, true), "explicit host dark stays dark");
        check(HostTheme.resolve(null, true), "missing host skin falls back to system dark");
        check(!HostTheme.resolve(null, false), "missing host skin falls back to system light");
        System.out.println("HostThemeTest passed");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
