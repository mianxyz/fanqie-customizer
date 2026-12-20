package io.github.mianxyz.fanqiecustomizer;

import java.util.List;

/** Unit tests for classic 6.0.x official bottom-bar icons and classic floating style (style=3). */
public final class LegacyTabIconsTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) {
        check(PrivacyRules.settingKey(LegacyTabIcons.KEY), "legacy icons key syncs");
        check(!Rules.defaultOn(LegacyTabIcons.KEY), "legacy icons defaults off");
        check(!Rules.isIntKey(LegacyTabIcons.KEY), "legacy icons is boolean");
        check(PrivacyRules.settingKey(LegacyTabIcons.ICONS_ONLY_KEY), "icons only key syncs");
        check(!Rules.defaultOn(LegacyTabIcons.ICONS_ONLY_KEY), "icons only defaults off");
        check(!Rules.isIntKey(LegacyTabIcons.ICONS_ONLY_KEY), "icons only is boolean");
        check(PrivacyRules.settingKey(LegacyTabIcons.ICON_SIZE_KEY) && Rules.isIntKey(LegacyTabIcons.ICON_SIZE_KEY), "icon size int key syncs");
        check(Rules.intDefault(LegacyTabIcons.ICON_SIZE_KEY) == 22, "icon size default 22dp");
        check(Rules.clampInt(LegacyTabIcons.ICON_SIZE_KEY, 8) == 16 && Rules.clampInt(LegacyTabIcons.ICON_SIZE_KEY, 40) == 32 && Rules.clampInt(LegacyTabIcons.ICON_SIZE_KEY, 26) == 26, "icon size bounds 16..32");
        check(LegacyTabIcons.minBarHeightDp(false, 22) == 60 && LegacyTabIcons.minBarHeightDp(false, 32) == 68, "stacked bar height grows smoothly");
        check(LegacyTabIcons.minBarHeightDp(true, 22) == 52 && LegacyTabIcons.minBarHeightDp(true, 32) == 56, "icons-only bar height grows smoothly");

        check(Rules.intDefault("glass_bar_style") == 0, "style default unchanged");
        check(Rules.clampInt("glass_bar_style", 3) == 3, "classic style accepted");
        check(Rules.clampInt("glass_bar_style", 99) == 3, "style upper clamp is 3");
        check(Rules.clampInt("glass_bar_style", -5) == 0, "style lower clamp is 0");

        for (String tab : List.of("BookStore", "Category", "VideoSeriesFeedTab", "LuckyBenefit", "Bookshelf", "BookShelf", "MyProfile")) {
            for (boolean checked : new boolean[]{false, true}) {
                for (boolean dark : new boolean[]{false, true}) {
                    LegacyTabIcons.IconSpec spec = LegacyTabIcons.specFor(tab, checked, dark);
                    check(spec != null && spec.names.length > 0, "spec present for " + tab);
                    boolean expectedTint = "VideoSeriesFeedTab".equals(tab);
                    check(spec.tintable == expectedTint, "tint flag for " + tab);
                }
            }
        }
        check(LegacyTabIcons.specFor("UnknownTab", true, false) == null, "unknown tab returns null");
        check(LegacyTabIcons.specFor("BookStore", true, false).names[0].equals("fqbase_icon_book_mall_checked_120_v571_light"), "7.4.x bookstore light checked");
        check(LegacyTabIcons.specFor("BookStore", false, true).names[1].equals("icon_book_mall_unchecked_120_v571_dark"), "6.0.8.32 bookstore dark fallback");
        check(LegacyTabIcons.specFor("LuckyBenefit", true, false).names[0].equals("icon_polaris_checked_120_v571_light"), "polaris light checked");
        check(LegacyTabIcons.specFor("Bookshelf", true, false).names[0].equals("icon_bookshelf_checked_120_v571_light"), "bookshelf light checked");
        check(LegacyTabIcons.specFor("MyProfile", false, true).names[0].equals("icon_mine_unchecked_120_v571_dark"), "mine dark unchecked");
        check(LegacyTabIcons.specFor("VideoSeriesFeedTab", true, false).names[0].equals("icon_series_mall_checked_dark"), "series checked icon");
        check(LegacyTabIcons.iconTintColor(true, false) != LegacyTabIcons.iconTintColor(false, false), "light checked/unchecked contrast");
        check(LegacyTabIcons.iconTintColor(true, true) != LegacyTabIcons.iconTintColor(false, true), "dark checked/unchecked contrast");
        check(LegacyTabIcons.seriesHostTintColor(false, false) == 0xFF000000, "series light unchecked uses pure black for pre-faded host asset");
        check(LegacyTabIcons.seriesHostTintColor(true, false) == 0xFF000000, "series light checked uses pure black");
        check(LegacyTabIcons.seriesHostTintColor(false, true) == 0xA6FFFFFF, "series dark unchecked matches v571_dark alpha");
        check(LegacyTabIcons.seriesHostTintColor(true, true) == 0xFFFFFFFF, "series dark checked stays pure white");
        check(LegacyTabIcons.shouldSuppressBadgeText(true, "赚钱"), "icons-only suppresses earn badge");
        check(LegacyTabIcons.shouldSuppressBadgeText(true, "开宝箱"), "icons-only suppresses box badge");
        check(!LegacyTabIcons.shouldSuppressBadgeText(true, ""), "empty badge passes through");
        check(!LegacyTabIcons.shouldSuppressBadgeText(true, null), "null badge passes through");
        check(!LegacyTabIcons.shouldSuppressBadgeText(false, "赚钱"), "stacked mode keeps earn badge");
        check(LegacyTabIcons.shouldSuppressMainbarCommand(true, "com.dragon.read.kmp.mainbar.y0$e"), "icons-only blocks KMP show-bubble command");
        check(!LegacyTabIcons.shouldSuppressMainbarCommand(true, "com.dragon.read.kmp.mainbar.y0$b"), "hide-bubble command passes through");
        check(!LegacyTabIcons.shouldSuppressMainbarCommand(true, "com.dragon.read.kmp.mainbar.y0$d"), "label command untouched");
        check(!LegacyTabIcons.shouldSuppressMainbarCommand(false, "com.dragon.read.kmp.mainbar.y0$e"), "stacked mode keeps KMP show-bubble command");
        check(LegacyTabIcons.coercedTabLabelVisibility(true, 0) == 8, "icons-only coerces VISIBLE tab label to GONE");
        check(LegacyTabIcons.coercedTabLabelVisibility(true, 4) == 8, "icons-only coerces INVISIBLE tab label to GONE");
        check(LegacyTabIcons.coercedTabLabelVisibility(true, 8) == 8, "icons-only keeps GONE tab label as GONE");
        check(LegacyTabIcons.coercedTabLabelVisibility(false, 0) == 0, "stacked mode preserves VISIBLE tab label");
        check(LegacyTabIcons.shouldRescanLabels(false, 1, 1, 100L, 200L, true), "missing cache always scans");
        check(LegacyTabIcons.shouldRescanLabels(true, 1, 2, 100L, 200L, true), "child signature change rescans even when busy");
        check(!LegacyTabIcons.shouldRescanLabels(true, 7, 7, 100L, 500L, false), "fresh matching cache skips rescan");
        check(!LegacyTabIcons.shouldRescanLabels(true, 7, 7, 100L, 2500L, true), "matching cache defers periodic rescan while scrolling");
        check(LegacyTabIcons.shouldRescanLabels(true, 7, 7, 100L, 1100L, false), "idle cache rescans after 1000ms");

        System.out.println("LegacyTabIconsTest passed (all 5 tabs + category, light/dark checked/unchecked, style=3 bounds, badge suppression, label cache)");
    }
}
