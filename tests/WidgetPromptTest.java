package io.github.mianxyz.fanqiecustomizer;

public final class WidgetPromptTest {
    public static void main(String[] args) {
        int checks = 0;
        String[] names = { Rules.TARGET, Rules.TARGET_PLAY, "com.android.launcher", "other.app", null };
        for (boolean enabled : new boolean[]{false, true}) {
            for (String caller : names) for (String provider : names) {
                boolean expected = enabled && (Rules.TARGET.equals(caller) || Rules.TARGET_PLAY.equals(caller))
                        && caller.equals(provider);
                if (WidgetPromptHooks.suppressPin(enabled, caller, provider) != expected)
                    throw new AssertionError("pin filtering: " + caller + " / " + provider);
                checks++;
            }
        }
        if (Rules.defaultOn("hide_widget_prompt") || !PrivacyRules.settingKey("hide_widget_prompt"))
            throw new AssertionError("preserve the existing opt-in setting");
        System.out.println("WidgetPromptTest passed (" + checks + " package and switch combinations)");
    }
}
