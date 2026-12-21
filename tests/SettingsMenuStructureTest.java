package io.github.mianxyz.fanqiecustomizer;

import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

public final class SettingsMenuStructureTest {
    static Set<String> keys(String text) {
        Set<String> keys = new TreeSet<>();
        Matcher m = Pattern.compile("(?:ToggleSpec\\s*\\(\\s*|key\\s*=\\s*)\"([^\"]+)\"").matcher(text);
        while (m.find()) keys.add(m.group(1));
        return keys;
    }
    public static void main(String[] args) throws Exception {
        String current = Files.readString(Path.of("app/src/main/kotlin/io/github/mianxyz/fanqiecustomizer/ui/settings/Spec.kt")).replace("\r\n", "\n");
        String old = Files.readString(Path.of("tests/fixtures/Spec-5.3.51.kt.txt"));
        Set<String> added = Set.of("glass_global_enabled", "glass_global_card_text", "glass_global_panels", "glass_global_rank_cover", "rank_equal_columns", "glass_rank_edge_feather");
        Set<String> newInts = Set.of(
            "glass_rank_style", "glass_rank_radius", "glass_rank_mist", "glass_rank_blur",
            "glass_rank_saturation", "glass_rank_rim", "glass_rank_sheen",
            "glass_global_material", "glass_global_mist", "glass_global_blur"
        );
        Set<String> previous = keys(old), next = keys(current);
        previous.remove("hide_rank_recommend");
        previous.remove("glass_bottom_bar_docked");
        previous.remove("glass_global_store_liquid");
        previous.remove("glass_global_mine_liquid");
        check(!current.contains("固定使用贴底玻璃"), "conflicting legacy docked toggle removed from UI");
        check(previous.size() >= 35, "inventory parser coverage: " + previous.size());
        check(next.containsAll(added), "all six global/rank keys declared");
        check(next.containsAll(newInts), "all ten global/rank tuning ints declared");
        for (String key : added) {
            Matcher occurrences = Pattern.compile("ToggleSpec\\s*\\(\\s*\"" + Pattern.quote(key) + "\"").matcher(current);
            int count = 0;
            while (occurrences.find()) count++;
            check(count == 1, "global key declared exactly once: " + key);
        }
        for (String key : next) check(PrivacyRules.settingKey(key), "undeclared UI key: " + key);
        check(next.remove("book_download"), "offline download switch");
        check(next.remove("glass_bar_legacy_icons") && !Rules.defaultOn("glass_bar_legacy_icons"), "legacy tab icons switch");
        check(next.remove("glass_bar_icons_only") && !Rules.defaultOn("glass_bar_icons_only"), "icons-only switch");
        next.remove("glass_bar_style");
        next.remove("glass_bar_width");
        next.remove("glass_bar_bounce");
        next.remove("glass_bar_icon_size");
        check(next.remove("reader_custom_layout") && !Rules.defaultOn("reader_custom_layout"), "reader custom layout toggle");
        next.remove("reader_margin_horizontal");
        next.remove("reader_margin_vertical");
        next.remove("reader_line_space");
        next.remove("reader_para_space");
        check(next.remove("host_theme_enabled") && !Rules.defaultOn("host_theme_enabled"), "host theme toggle");
        check(next.remove("local_book_online_tts") && !Rules.defaultOn("local_book_online_tts"), "local book online tts toggle");
        int widthStart = current.indexOf("key = \"glass_bar_width\"");
        check(widthStart >= 0 && current.indexOf("key = \"glass_bar_width\"", widthStart + 1) < 0, "width slider declared once");
        String width = current.substring(widthStart, current.indexOf("\n            ),", widthStart));
        check(width.contains("title = \"悬浮底栏长度\""), "width title");
        check(width.contains("调节悬浮底栏占屏幕宽度的比例（默认 100%）。磨砂悬浮、液态玻璃与经典胶囊均生效。"), "width description");
        check(width.contains("min = 50, max = 100, default = 100, unit = \"%\""), "width slider range/default/unit");
        check(width.contains("visibleWhen = \"glass_bottom_bar_floating\""), "floating-only width visibility");
        String bar = current.substring(current.indexOf("private val catGlassNav"), current.indexOf("private val catTopVisual"));
        check(keys(bar).contains("glass_bar_width") && !keys(bar).contains("glass_bottom_bar_docked") && bar.contains("enabledWhen = \"glass_bar_enabled\""), "bottom bar controls remain grouped and gated");
        String mall = current.substring(current.indexOf("private val catMallLayout"), current.indexOf("private val catShelf"));
        check(keys(mall).equals(Set.of("hide_search_bar", "refresh_confirm")), "store controls");
        String prompts = current.substring(current.indexOf("private val catPrompts"), current.indexOf("private val catFloatEntries"));
        check(keys(prompts).equals(Set.of("hide_widget_prompt","hide_push_prompt","hide_coupon_popup","hide_update_popup")), "prompt controls");
        for (String prompt : Set.of("hide_push_prompt", "hide_coupon_popup"))
            check(next.remove(prompt) && !Rules.defaultOn(prompt), "independent opt-in prompt: " + prompt);
        next.removeAll(added);
        next.removeAll(newInts);
        check(previous.equals(next), "settings key inventory changed: " + previous + " / " + next);
        for (String id : new String[]{"glass_nav", "top_visual", "mall_layout", "prompts", "floating", "global_glass", "rank", "book_id", "book_data", "listen"}) {
            check(current.contains("\"" + id + "\""), "missing route " + id);
        }
        Matcher category = Pattern.compile("private val catGlobalGlass\\s*=\\s*CategorySpec\\(([\\s\\S]*?)\\n    \\)").matcher(current);
        check(category.find(), "global glass category declaration");
        String rank = current.substring(current.indexOf("private val catRank"), current.indexOf("val featureCards:"));
        Set<String> rankAll = new TreeSet<>(Set.of("glass_global_rank_cover", "glass_rank_edge_feather", "rank_equal_columns",
            "glass_rank_style", "glass_rank_radius", "glass_rank_mist", "glass_rank_blur",
            "glass_rank_saturation", "glass_rank_rim", "glass_rank_sheen"));
        check(keys(rank).equals(rankAll), "ranking under appearance: " + keys(rank));
        String global = category.group(1) + rank;
        Set<String> globalAll = new TreeSet<>(added);
        globalAll.addAll(newInts);
        check(keys(global).equals(globalAll), "global glass + rank own exact keys: " + keys(global));
        check(global.indexOf("rank_equal_columns") > global.indexOf("glass_global_rank_cover"), "rank columns follows rank cover");
        check(global.contains("启用推荐榜玻璃背景") && global.contains("极光/书封取色/晶透"), "rank cover precise copy");
        check(global.contains("组件材质") && global.contains("options = listOf(\"磨砂\", \"液态\")"), "unified material selector");
        check(!global.contains("glass_global_store_liquid") && !global.contains("glass_global_mine_liquid"), "duplicate liquid toggles removed from UI");
        check(!global.contains("封面生成推荐榜") && !global.contains("封面拼贴"), "rank copy describes glass style cleanly");
        check(!Rules.defaultOn("glass_global_store_liquid") && !Rules.defaultOn("glass_global_mine_liquid"), "legacy liquid defaults off");
        check(!Rules.defaultOn("glass_global_rank_cover"), "rank cover defaults off");
        check(global.contains("id = \"global_glass\""), "global glass route belongs to category");
        Matcher toggles = Pattern.compile("ToggleSpec\\s*\\(\\s*\"([^\"]+)\"([\\s\\S]*?)\\)").matcher(global);
        Map<String, String> dependencies = new TreeMap<>();
        int declarations = 0;
        while (toggles.find()) {
            declarations++;
            Matcher dependency = Pattern.compile("enabledWhen\\s*=\\s*\"([^\"]+)\"").matcher(toggles.group(2));
            String when = dependency.find() ? dependency.group(1) : "";
            check(dependencies.put(toggles.group(1), when) == null, "duplicate global toggle");
        }
        check(declarations == 6, "exactly six global/rank toggle declarations");
        check(dependencies.equals(Map.of("glass_rank_edge_feather", "glass_global_enabled", "rank_equal_columns", "", "glass_global_enabled", "", "glass_global_card_text", "glass_global_enabled", "glass_global_panels", "glass_global_enabled", "glass_global_rank_cover", "glass_global_enabled")), "precise master/child dependencies: " + dependencies);
        check(current.contains("CardSpec(\"番茄外观\", listOf(catGlobalGlass, catGlassNav, catTopVisual, catRank))"), "global glass reachable from appearance card");
        check(Pattern.compile("fun defaultOn\\(key: String\\): Boolean = Rules\\.defaultOn\\(key\\)").matcher(current).find(), "Catalog defaults delegate to Rules");
        check(!Rules.defaultOn("glass_global_enabled"), "master defaults off");
        check(Rules.defaultOn("glass_global_card_text") && Rules.defaultOn("glass_global_panels"), "children default on");
        int[] defaults = {55, 1, 24, 12, 16};
        String[] names = {"glass_bar_alpha", "glass_bar_blur", "glass_bar_corner", "glass_bar_margin", "glass_bar_bottom"};
        for (int i = 0; i < names.length; i++) check(Rules.intDefault(names[i]) == defaults[i], "old default changed: " + names[i]);
        check(Rules.intDefault("glass_bar_style") == 0, "style default remains floating");
        int[] styleInputs = {Integer.MIN_VALUE, -1, 0, 1, 2, 3, 4, Integer.MAX_VALUE};
        int[] styleExpected = {0, 0, 0, 1, 2, 3, 3, 3};
        for (int i = 0; i < styleInputs.length; i++) {
            check(Rules.clampInt("glass_bar_style", styleInputs[i]) == styleExpected[i], "style clamp: " + styleInputs[i]);
        }
        check(current.contains("SliderSpec(key = \"glass_bar_style\", title = \"底栏样式\", min = 0, max = 3, default = 0, options = listOf(\"磨砂悬浮\", \"贴底玻璃\", \"液态玻璃\", \"经典胶囊\"))"), "four style options and unchanged default");
        String pages = Files.readString(Path.of("app/src/main/kotlin/io/github/mianxyz/fanqiecustomizer/ui/settings/Pages.kt"));
        check(pages.contains("val style = value(\"glass_bar_style\")") && pages.contains("val floatingStyle = style != 1")
            && pages.contains("draft?.get(key)") && pages.contains("if (key == \"glass_bar_style\" && legacyDocked) 1 else bridge.getInt(key)"),
            "draft style takes precedence, otherwise respect legacy docked mode");
        check(pages.contains("else glassEnabled && (s.visibleWhen != \"glass_bottom_bar_floating\" || floatingStyle)")
            && pages.contains("if (s.key == \"glass_bar_icon_size\") legacyIcons"), "floating slider gate and icon size gate remain connected");
        System.out.println("SettingsMenuStructureTest passed (old inventory/defaults, global page/dependencies/defaults)");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
