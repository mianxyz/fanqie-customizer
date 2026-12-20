package io.github.mianxyz.fanqiecustomizer;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

public final class SettingsSnapshotTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        SettingsSnapshot empty = new SettingsSnapshot(Map.of());
        check(empty.flags.isEmpty(), "absent flags must not look configured");
        for (String key : Rules.INT_KEYS)
            check(empty.ints.get(key) == Rules.intDefault(key), "wrong default for " + key);
        Map<String,Object> source = new HashMap<>(Map.of(
            "enabled", true, "hide_earn", false, "debug", "untyped", "glass_bar_style", true,
            "glass_bar_width", -40, "glass_bar_alpha", 999, "glass_level", 1, "unmanaged", true));
        SettingsSnapshot filtered = new SettingsSnapshot(source);
        source.clear();
        check(filtered.flags.equals(Map.of("enabled", true, "hide_earn", false)), "type and privacy filters");
        check(filtered.ints.size() == 9 && filtered.ints.get("glass_bar_style") == 0
            && filtered.ints.get("glass_bar_width") == 50 && filtered.ints.get("glass_bar_alpha") == 90
            && filtered.ints.get("glass_bar_icon_size") == 22,
            "clamp, default, copy and reject unknown key");

        Random rng = new Random(74932L);
        for (int i = 0; i < 1000; i++) {
            Map<String, Boolean> flags = new HashMap<>();
            Map<String, Integer> ints = new HashMap<>();
            source.clear();
            for (String key : Rules.allSettingKeys()) {
                if (Rules.isIntKey(key)) {
                    int v = Rules.intDefault(key);
                    if (rng.nextBoolean()) {
                        v = rng.nextInt(200) - 40;
                        source.put(key, v);
                    }
                    ints.put(key, SettingsKeys.clamp(key, v));
                } else if (rng.nextBoolean()) {
                    boolean v = rng.nextBoolean();
                    source.put(key, v);
                    flags.put(key, v);
                }
            }
            SettingsSnapshot actual = new SettingsSnapshot(source);
            check(flags.equals(actual.flags) && ints.equals(actual.ints), "snapshot mismatch #" + i);
        }
        System.out.println("SettingsSnapshotTest passed (empty, corrupt, copied, 1000 valid configurations)");
    }
}
