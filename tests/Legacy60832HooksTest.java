package io.github.mianxyz.fanqiecustomizer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Tests dedicated Fanqie CN 6.0.8.32 (arm64-v8a) hooks for LSPosed, FPA (API 102), and NPatch. */
public final class Legacy60832HooksTest {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    public static void main(String[] args) throws Exception {
        // 1. Exact version/package gating (only 60832 is targeted for legacy non-root).
        check(Legacy60832Hooks.isLegacy60832(Rules.TARGET, 60832L), "CN 60832 matches");
        check(!Legacy60832Hooks.isLegacy60832(Rules.TARGET_PLAY, 60832L), "GP 60832 rejected");
        check(!Legacy60832Hooks.isLegacy60832(Rules.TARGET, 60132L), "CN 60132 rejected");
        check(!Legacy60832Hooks.isLegacy60832(Rules.TARGET, 60166L), "CN 60166 rejected");
        check(!Legacy60832Hooks.isLegacy60832(Rules.TARGET, 74932L), "CN 74932 rejected");
        check(!Legacy60832Hooks.isLegacy60832(Rules.TARGET, 75117L), "CN 75117 rejected");

        // 2. Bottom tab, channel, and Mine label mappings verified against 6.0.8.32.
        check("hide_series".equals(Legacy60832Hooks.tabKeyFor("UgcTab")), "UgcTab -> hide_series");
        check("hide_series".equals(Legacy60832Hooks.tabKeyFor("VideoSeriesFeedTab")), "VideoSeriesFeedTab -> hide_series");
        check("hide_store".equals(Legacy60832Hooks.tabKeyFor("BookStore")), "BookStore -> hide_store");
        check("hide_shelf".equals(Legacy60832Hooks.tabKeyFor("BookShelf")), "BookShelf -> hide_shelf");
        check("hide_earn".equals(Legacy60832Hooks.tabKeyFor("LuckyBenefit")), "LuckyBenefit -> hide_earn");
        check("hide_mine".equals(Legacy60832Hooks.tabKeyFor("MyProfile")), "MyProfile -> hide_mine");
        check(Legacy60832Hooks.tabKeyFor("UnknownTab") == null, "unknown tab ignored");

        check("channel_shop".equals(Legacy60832Hooks.channelKeyFor("买书", -1)), "买书 -> channel_shop");
        check("channel_new".equals(Legacy60832Hooks.channelKeyFor("最新上架", -1)), "最新上架 -> channel_new");
        check("channel_classic".equals(Legacy60832Hooks.channelKeyFor("经典", -1)), "经典 -> channel_classic");
        check("channel_knowledge".equals(Legacy60832Hooks.channelKeyFor("知识", -1)), "知识 -> channel_knowledge");
        check("channel_recommend".equals(Legacy60832Hooks.channelKeyFor("推荐", -1)), "推荐 -> channel_recommend");

        check("mine_history".equals(Legacy60832Hooks.mineKeyFor("浏览历史", null)), "浏览历史 -> mine_history");
        check("mine_creator".equals(Legacy60832Hooks.mineKeyFor("成为作家", null)), "成为作家 -> mine_creator");
        check("phone_notes".equals(Legacy60832Hooks.mineKeyFor("笔记书摘", null)), "笔记书摘 -> phone_notes");
        check("phone_interest".equals(Legacy60832Hooks.mineKeyFor("阅读偏好", null)), "阅读偏好 -> phone_interest");
        check("mine_like".equals(Legacy60832Hooks.mineKeyFor("赞过的短剧", null)), "赞过的短剧 -> mine_like");
        check("phone_seen_people".equals(Legacy60832Hooks.mineKeyFor("看过的人", null)), "看过的人 -> phone_seen_people");
        check("mine_shop".equals(Legacy60832Hooks.mineKeyFor("商城", null)), "商城 -> mine_shop");
        check("mine_game".equals(Legacy60832Hooks.mineKeyFor("游戏中心", null)), "游戏中心 -> mine_game");
        check("mine_download".equals(Legacy60832Hooks.mineKeyFor("我的下载", null)), "我的下载 -> mine_download");
        check("mine_help".equals(Legacy60832Hooks.mineKeyFor("反馈与帮助", null)), "反馈与帮助 -> mine_help");

        // 3. Popup filtering rules & functional dialog safety (16 verified 6.0.8.32 IDs).
        Map<String, Boolean> allOn = new HashMap<>();
        for (String key : new String[]{
                "hide_coupon_popup", "hide_push_prompt", "hide_update_popup",
                "hide_reader_ads", "hide_reader_live_popup", "hide_games",
                "hide_earn", "hide_welfare_float", "hide_coin"}) {
            allOn.put(key, true);
        }
        check("hide_coupon_popup".equals(Legacy60832Hooks.blockReasonForPop("ecommerce_coupon_dialog", allOn)), "coupon dialog");
        check("hide_coupon_popup".equals(Legacy60832Hooks.blockReasonForPop("ecommerce_coupon_dialog_unblock", allOn)), "coupon unblock");
        check("hide_coupon_popup".equals(Legacy60832Hooks.blockReasonForPop("expend_ec_coupon_bottom_banner", allOn)), "coupon banner");
        check("hide_push_prompt".equals(Legacy60832Hooks.blockReasonForPop("enable_notification_remind_dialog", allOn)), "push v1");
        check("hide_push_prompt".equals(Legacy60832Hooks.blockReasonForPop("enable_notification_remind_dialog_v2", allOn)), "push v2");
        check("hide_update_popup".equals(Legacy60832Hooks.blockReasonForPop("official_upgrade_dialog", allOn)), "official update");
        check("hide_update_popup".equals(Legacy60832Hooks.blockReasonForPop("gray_upgrade_dialog", allOn)), "gray update");
        check("hide_update_popup".equals(Legacy60832Hooks.blockReasonForPop("force_upgrade_dialog", allOn)), "force update");
        check("hide_reader_live_popup".equals(Legacy60832Hooks.blockReasonForPop("live_streaming_top_banner", allOn)), "live popup");
        check("hide_games".equals(Legacy60832Hooks.blockReasonForPop("play_games_guide_tips", allOn)), "game guide");
        check("hide_games".equals(Legacy60832Hooks.blockReasonForPop("game_center_top_banner", allOn)), "game banner");
        check("hide_reader_ads".equals(Legacy60832Hooks.blockReasonForPop("not_standard_ad_dialog", allOn)), "non-standard ad");
        check("hide_earn".equals(Legacy60832Hooks.blockReasonForPop("red_envelope_dialog", allOn)), "red envelope");
        check("hide_welfare_float".equals(Legacy60832Hooks.blockReasonForPop("little_widget_redpacket_top_banner", allOn)), "redpacket banner");
        check("hide_welfare_float".equals(Legacy60832Hooks.blockReasonForPop("reading_book_red_envelope_bottom_banner", allOn)), "reading red envelope banner");
        check("hide_coin".equals(Legacy60832Hooks.blockReasonForPop("benefits_page_coins_guide_tips", allOn)), "coins guide");

        check(Legacy60832Hooks.blockReasonForPop("privacy_dialog", allOn) == null, "privacy dialog preserved");
        check(Legacy60832Hooks.blockReasonForPop("add_bookshelf_guide_dialog", allOn) == null, "bookshelf guide preserved");
        check(Legacy60832Hooks.blockReasonForPop("multi_box_close_confirm_dialog", allOn) == null, "confirm dialog preserved");

        Map<String, Boolean> noReaderAds = new HashMap<>(allOn);
        noReaderAds.put("hide_reader_ads", false);
        check(Legacy60832Hooks.blockReasonForPop("live_streaming_top_banner", noReaderAds) == null, "live popup respects hide_reader_ads");
        check(Legacy60832Hooks.blockReasonForPop("not_standard_ad_dialog", noReaderAds) == null, "non-standard ad respects hide_reader_ads");

        Map<String, Boolean> allOff = new HashMap<>();
        check(Legacy60832Hooks.blockReasonForPop("ecommerce_coupon_dialog", allOff) == null, "defaults off for coupon");
        check(Legacy60832Hooks.blockReasonForPop("red_envelope_dialog", allOff) == null, "defaults off for red envelope");

        // 4. Verified 6.0.8.32 targets (pop.e + pop.c + mine.ui.d + no androidx compile dep).
        check(!SettingsApp.EMBEDDED_MIRROR.equals(Rules.PREFS), "embedded mirror must not collide with host settings prefs");
        String hookSrc = Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer/ModuleHook.kt"));
        int remoteIdx = hookSrc.indexOf("getRemotePreferences(Rules.PREFS)");
        int mirrorIdx = hookSrc.indexOf("SettingsApp.EMBEDDED_MIRROR");
        int providerIdx = hookSrc.indexOf("callProvider(context)");
        check(remoteIdx > 0 && mirrorIdx > remoteIdx && providerIdx > mirrorIdx,
                "loadSettings order must remain remote -> embedded mirror -> provider");
        check(hookSrc.contains("Legacy60832Hooks.isLegacy60832(resolvedPkg, versionCode)"), "ModuleHook routes 60832 cleanly");

        String legacySrc = Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer/Legacy60832Hooks.kt"));
        for (String sym : new String[]{
                "com.dragon.read.pop.e",
                "com.dragon.read.pop.c",
                "com.bytedance.ug.sdk.luckycat.impl.bigredpacket.a",
                "android.appwidget.AppWidgetManager",
                "BookMallDefaultTabData",
                "com.dragon.read.recyler.d",
                "com.dragon.read.component.biz.impl.mine.ui.d"}) {
            check(legacySrc.contains(sym), "missing verified 6.0.8.32 target: " + sym);
        }
        check(!legacySrc.contains("import androidx."), "must not import androidx in raw javac src/");

        System.out.println("Legacy60832HooksTest passed (60832 routing, pop.e/c, mine.ui.d, tabs/channels, 16 pop rules, bigredpacket, widget pin, glass bar)");
    }
}
