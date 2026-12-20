package io.github.mianxyz.fanqiecustomizer;

import java.util.*;

public final class SettingsBackupTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    private static void mustFail(String input, String msg) {
        try {
            SettingsBackup.decode(input);
            throw new AssertionError("Should have failed: " + msg);
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    public static void main(String[] args) {
        // 1. Round-trip valid booleans and ints.
        Map<String, Boolean> flags = new LinkedHashMap<>();
        flags.put("enabled", true);
        flags.put("hide_splash_ad", true);
        flags.put("hide_coupon_popup", false);
        flags.put("glass_bottom_bar_docked", true); // legacy flag migrates on encode!
        flags.put("unknown_evil_key", true);
        Map<String, Integer> ints = new LinkedHashMap<>();
        ints.put("glass_bar_alpha", 999); // clamped to 90 on encode!
        ints.put("glass_bar_width", 10);  // clamped to 50 on encode!
        ints.put("unknown_int", 7);

        String json = SettingsBackup.encode(flags, ints);
        check(!json.contains("unknown_evil_key") && !json.contains("unknown_int"), "encode strips unknown keys");
        check(!json.contains("glass_bottom_bar_docked"), "encode migrates legacy docked flag");

        SettingsBackup.Result res = SettingsBackup.decode(json);
        check(res.skipped == 0, "clean decode skipped=0");
        check(Boolean.TRUE.equals(res.flags.get("enabled")), "enabled kept");
        check(Boolean.TRUE.equals(res.flags.get("glass_bottom_bar_floating")), "legacy docked -> floating");
        check(Integer.valueOf(1).equals(res.ints.get("glass_bar_style")), "legacy docked -> style=1");
        check(Integer.valueOf(90).equals(res.ints.get("glass_bar_alpha")), "alpha clamped to 90");
        check(Integer.valueOf(50).equals(res.ints.get("glass_bar_width")), "width clamped to 50");

        // 2. Decode ignores unknown/wrong-type entries, clamps out-of-range ints, supports BOM and legacy docked.
        String dirty = "\uFEFF{\"format\":\"pulp-settings-v1\",\"flags\":{\"enabled\":true,\"bad\":true,\"hide_splash_ad\":\"yes\",\"glass_bottom_bar_docked\":true},\"ints\":{\"glass_bar_corner\":-5,\"glass_bar_blur\":\"1\",\"extra\":2}}";
        SettingsBackup.Result d = SettingsBackup.decode(dirty);
        check(d.skipped == 4, "expected 4 skipped, got " + d.skipped);
        check(Integer.valueOf(0).equals(d.ints.get("glass_bar_corner")), "corner clamped to 0");
        check(Boolean.TRUE.equals(d.flags.get("glass_bottom_bar_floating")), "dirty legacy docked migrated");
        check(Integer.valueOf(1).equals(d.ints.get("glass_bar_style")), "dirty legacy style=1");

        // 3. Reject invalid/corrupt/oversized/wrong-format/empty backups.
        mustFail(null, "null");
        mustFail("", "empty");
        mustFail("{\"format\":\"wrong\",\"flags\":{\"enabled\":true}}", "wrong format");
        mustFail("{\"format\":\"pulp-settings-v1\",\"flags\":{},\"ints\":{}}", "no valid settings");
        mustFail("{\"format\":\"pulp-settings-v1\",\"flags\":{\"enabled\":1.5}}", "float rejected");
        mustFail("{\"format\":\"pulp-settings-v1\" trailing", "malformed");
        mustFail("{\"format\":\"pulp-settings-v1\",\"pad\":\"" + "x".repeat(SettingsBackup.MAX_BYTES) + "\"}", "oversized");
        mustFail("{\"format\":\"pulp-settings-v1\",\"flags\":{\"a\":{\"b\":{\"c\":{\"d\":{\"e\":{\"f\":{\"g\":{\"h\":{}}}}}}}}}}", "deep nesting");
        mustFail("{\"format\":\"pulp-settings-v1\",\"flags\":{\"\\u+065nabled\":true}}", "signed unicode escape +");
        mustFail("{\"format\":\"pulp-settings-v1\",\"flags\":{\"\\u-001\":true}}", "signed unicode escape -");
        mustFail("{\"format\":\"pulp-settings-v1\",\"flags\":{\"en\u0007abled\":true}}", "raw control char");

        // 4. Diff preview accurately counts only real changes and caps sample lines at 8.
        Map<String, Boolean> curF = new HashMap<>(res.flags);
        curF.put("enabled", false);
        Map<String, Integer> curI = new HashMap<>(res.ints);
        curI.put("glass_bar_alpha", 55);
        SettingsBackup.Diff diff = SettingsBackup.diff(curF, curI, res);
        check(diff.flagChanges == 1 && diff.intChanges == 1 && diff.totalChanges() == 2,
                "diff expected 1 flag + 1 int, got " + diff.flagChanges + "/" + diff.intChanges);
        check(diff.previewKeys.size() == 2 && diff.previewKeys.get(0).contains("关 → 开"),
                "diff preview text: " + diff.previewKeys);

        System.out.println("SettingsBackupTest passed (round-trip, clamp, migration, filter, diff, rejection)");
    }
}
