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
        check(filtered.ints.size() == 35 && filtered.ints.get("glass_bar_style") == 0
            && filtered.ints.get("glass_rank_style") == 1
            && filtered.ints.get("glass_rank_radius") == 16
            && filtered.ints.get("glass_global_material") == 0
            && filtered.ints.get("glass_global_mist") == 55
            && filtered.ints.get("glass_global_blur") == 1
            && filtered.ints.get("host_theme_day_square_accent") == -1
            && filtered.ints.get("host_theme_night_square_bg") == -1
            && filtered.ints.get("glass_bar_width") == 50 && filtered.ints.get("glass_bar_alpha") == 90
            && filtered.ints.get("glass_bar_icon_size") == 22
            && filtered.ints.get("reader_margin_horizontal") == 0
            && filtered.ints.get("reader_margin_vertical") == 0
            && filtered.ints.get("reader_line_space") == 100
            && filtered.ints.get("reader_para_space") == 100
            && filtered.ints.get("host_theme_day_primary") == -1
            && filtered.ints.get("host_theme_night_bar") == -1,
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
