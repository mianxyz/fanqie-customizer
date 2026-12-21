package io.github.mianxyz.fanqiecustomizer;

import java.nio.file.*;
import java.util.*;

/** Independent fixed 5.3.58 inventory and defaults, including every old integer. */
public final class SettingsDefaultsContractTest {
    public static void main(String[] args) throws Exception {
        Map<String, String[]> frozen = new LinkedHashMap<>();
        for (String line : Files.readAllLines(Path.of("tests/fixtures/SettingsDefaults-5.3.58.tsv"))) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] fields = line.split("\t", -1);
            check(fields.length == 3, "bad baseline row: " + line);
            check(frozen.put(fields[0], fields) == null, "duplicate baseline key: " + fields[0]);
        }
        check(frozen.size() == 82, "complete old inventory: " + frozen.size());
        Set<String> expected = new TreeSet<>(frozen.keySet());
        expected.add("glass_global_rank_cover");
        expected.add("rank_equal_columns");
        expected.add("glass_bar_width");
        expected.add("glass_bar_bounce");
        expected.add("mine_vip");
        expected.add("mine_shop");
        expected.add("mine_urge_update");
        expected.addAll(List.of("phone_video_creation","phone_interest","phone_notes","phone_seen_people","phone_guide","phone_wallet","phone_activity","phone_public_welfare"));
        expected.add("book_download");
        expected.add("hide_push_prompt");
        expected.add("hide_coupon_popup");
        expected.add("pad_urge_update");
        expected.add("glass_rank_edge_feather");
        expected.add("glass_global_store_liquid");
        expected.add("glass_global_mine_liquid");
        expected.add("glass_bar_legacy_icons");
        expected.add("glass_bar_icons_only");
        expected.add("glass_bar_icon_size");
        expected.add("reader_custom_layout");
        expected.addAll(List.of("reader_margin_horizontal", "reader_margin_vertical", "reader_line_space", "reader_para_space"));
        expected.add("host_theme_enabled");
        expected.add("local_book_online_tts");
        expected.addAll(List.of(HostThemeRules.COLOR_KEYS));
        expected.addAll(List.of(
            "glass_rank_style", "glass_rank_radius", "glass_rank_mist", "glass_rank_blur",
            "glass_rank_saturation", "glass_rank_rim", "glass_rank_sheen",
            "glass_global_material", "glass_global_mist", "glass_global_blur"
        ));
        expected.remove("hide_rank_recommend");
        String[] current = Rules.allSettingKeys();
        check(current.length == 135, "exact old+new inventory length");
        check(new TreeSet<>(Arrays.asList(current)).equals(expected), "exact old+new inventory");
        for (String[] fields : frozen.values()) {
            String key = fields[0];
            if (key.equals("hide_rank_recommend")) continue;
            check(PrivacyRules.settingKey(key), "old key synchronizes: " + key);
            if (fields[1].equals("int")) {
                check(Rules.isIntKey(key), "old int type: " + key);
                check(Rules.intDefault(key) == Integer.parseInt(fields[2]), "old int default: " + key);
                check(!Rules.defaultOn(key), "old int not a boolean default: " + key);
            } else {
                check(fields[1].equals("bool"), "baseline type: " + key);
                check(fields[2].equals("true") || fields[2].equals("false"), "baseline boolean: " + key);
                check(!Rules.isIntKey(key), "old bool type: " + key);
                check(Rules.defaultOn(key) == Boolean.parseBoolean(fields[2]), "old boolean default: " + key);
            }
        }
        check(!Rules.defaultOn("glass_global_rank_cover") && !Rules.isIntKey("glass_global_rank_cover"), "rank cover is opt-in boolean");
        check(Rules.isIntKey("glass_bar_width") && Rules.intDefault("glass_bar_width") == 100, "new width integer defaults to 100");
        check(!Rules.defaultOn("glass_global_enabled"), "global master defaults off");
        check(Rules.defaultOn("glass_global_card_text"), "card text defaults on");
        check(Rules.defaultOn("glass_global_panels"), "panels default on");
        for (String key : List.of("glass_global_store_liquid", "glass_global_mine_liquid")) {
            check(PrivacyRules.settingKey(key) && !Rules.isIntKey(key) && !Rules.defaultOn(key), "new liquid option synchronizes as opt-in boolean: " + key);
        }
        check(!Rules.defaultOn("rank_equal_columns") && !Rules.isIntKey("rank_equal_columns"), "rank columns opt-in boolean");
        check(!Rules.defaultOn("pad_urge_update")&&!Rules.isIntKey("pad_urge_update")&&PrivacyRules.settingKey("pad_urge_update"), "urge opt-in synchronized boolean");
        check(!Rules.defaultOn(null) && !Rules.defaultOn("unknown_setting"), "unknown defaults off");
        check(!Rules.defaultOn("glass_bar_legacy_icons") && !Rules.isIntKey("glass_bar_legacy_icons") && PrivacyRules.settingKey("glass_bar_legacy_icons"), "legacy icons opt-in synchronized boolean");
        check(!Rules.defaultOn("glass_bar_icons_only") && !Rules.isIntKey("glass_bar_icons_only") && PrivacyRules.settingKey("glass_bar_icons_only"), "icons only opt-in synchronized boolean");
        check(Rules.isIntKey("glass_bar_icon_size") && Rules.intDefault("glass_bar_icon_size") == 22 && PrivacyRules.settingKey("glass_bar_icon_size"), "icon size int key");
        check(!Rules.defaultOn("reader_custom_layout") && !Rules.isIntKey("reader_custom_layout") && PrivacyRules.settingKey("reader_custom_layout"), "reader custom layout opt-in boolean");
        check(Rules.isIntKey("reader_margin_horizontal") && Rules.intDefault("reader_margin_horizontal") == 0, "reader horizontal margin default");
        check(Rules.isIntKey("reader_margin_vertical") && Rules.intDefault("reader_margin_vertical") == 0, "reader vertical margin default");
        check(Rules.isIntKey("reader_line_space") && Rules.intDefault("reader_line_space") == 100, "reader line space default");
        check(Rules.isIntKey("reader_para_space") && Rules.intDefault("reader_para_space") == 100, "reader para space default");
        check(!Rules.defaultOn("host_theme_enabled") && !Rules.isIntKey("host_theme_enabled") && PrivacyRules.settingKey("host_theme_enabled"), "host theme opt-in boolean");
        for (String ck : HostThemeRules.COLOR_KEYS) {
            check(Rules.isIntKey(ck) && Rules.intDefault(ck) == -1 && PrivacyRules.settingKey(ck), "host theme color key: " + ck);
        }
        check(Rules.isIntKey("glass_rank_style") && Rules.intDefault("glass_rank_style") == 1, "rank style int default");
        check(Rules.isIntKey("glass_rank_radius") && Rules.intDefault("glass_rank_radius") == 16, "rank radius int default");
        check(Rules.isIntKey("glass_rank_mist") && Rules.intDefault("glass_rank_mist") == 55, "rank mist int default");
        check(Rules.isIntKey("glass_rank_blur") && Rules.intDefault("glass_rank_blur") == 40, "rank blur int default");
        check(Rules.isIntKey("glass_rank_saturation") && Rules.intDefault("glass_rank_saturation") == 160, "rank sat int default");
        check(Rules.isIntKey("glass_rank_rim") && Rules.intDefault("glass_rank_rim") == 65, "rank rim int default");
        check(Rules.isIntKey("glass_rank_sheen") && Rules.intDefault("glass_rank_sheen") == 60, "rank sheen int default");
        check(Rules.isIntKey("glass_global_material") && Rules.intDefault("glass_global_material") == 0, "global material int default");
        check(Rules.isIntKey("glass_global_mist") && Rules.intDefault("glass_global_mist") == 55, "global mist int default");
        check(Rules.isIntKey("glass_global_blur") && Rules.intDefault("glass_global_blur") == 1, "global blur int default");
        check(!Rules.defaultOn("local_book_online_tts") && !Rules.isIntKey("local_book_online_tts") && PrivacyRules.settingKey("local_book_online_tts"), "local book online tts opt-in boolean");
        System.out.println("SettingsDefaultsContractTest passed (135 keys, historical defaults unchanged)");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
