package io.github.mianxyz.fanqiecustomizer;

import java.nio.file.Files;
import java.nio.file.Path;

/** Unit tests for auto-read, listen/TTS, and ad-free privilege decision rules and safety guards. */
public final class PrivilegeRulesTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    public static void main(String[] args) throws Exception {
        check("6836977122288866051".equals(PrivilegeRules.AUTO_PAGE_PRIVILEGE_ID), "auto-page privilege ID");
        check(PrivilegeRules.FOREVER_SECONDS > 0 && PrivilegeRules.FOREVER_SECONDS < Long.MAX_VALUE / 1000L,
                "forever seconds must not overflow millis conversion");
        check(PrivilegeRules.expireTimeSeconds(1_700_000_000_000L) == 1_700_000_000L + PrivilegeRules.FOREVER_SECONDS,
                "expireTimeSeconds adds forever duration");
        check(PrivilegeRules.expireTimeSeconds(-5000L) == PrivilegeRules.FOREVER_SECONDS,
                "negative timestamp clamps to 0 before adding forever duration");

        // Zero-arg method classification.
        check(PrivilegeRules.AUTO_READ_METHODS.size() == 1, "auto-read zero-arg count");
        check(PrivilegeRules.LISTEN_METHODS.size() == 4, "listen zero-arg count");
        check(PrivilegeRules.NO_AD_METHODS.size() == 5, "no-ad zero-arg count");
        check(!PrivilegeRules.isManagedZeroArgMethod("isVip"), "isVip must stay unmanaged");
        check(!PrivilegeRules.isManagedZeroArgMethod("isAnyVip"), "isAnyVip must stay unmanaged");
        check(!PrivilegeRules.isManagedZeroArgMethod("adVipAvailable"), "adVipAvailable must stay unmanaged");
        check(!PrivilegeRules.isManagedZeroArgMethod("hasBookDownloadPrivilege"), "download privilege unmanaged");
        check(!PrivilegeRules.isManagedZeroArgMethod("hasOfflineReadingPrivilege"), "offline privilege unmanaged");
        check(!PrivilegeRules.isManagedZeroArgMethod(null), "null method unmanaged");

        // Master switch always gates every rule.
        for (String name : PrivilegeRules.AUTO_READ_METHODS) {
            check(PrivilegeRules.decideZeroArg(name, false, true, true, true) == PrivilegeRules.BoolDecision.PASS,
                    "master off auto-read: " + name);
            check(PrivilegeRules.decideZeroArg(name, true, true, false, false) == PrivilegeRules.BoolDecision.RETURN_TRUE,
                    "auto-read on: " + name);
            check(PrivilegeRules.decideZeroArg(name, true, false, true, true) == PrivilegeRules.BoolDecision.PASS,
                    "auto-read off: " + name);
        }
        for (String name : PrivilegeRules.LISTEN_METHODS) {
            check(PrivilegeRules.decideZeroArg(name, false, true, true, true) == PrivilegeRules.BoolDecision.PASS,
                    "master off listen: " + name);
            check(PrivilegeRules.decideZeroArg(name, true, false, true, false) == PrivilegeRules.BoolDecision.RETURN_TRUE,
                    "listen on: " + name);
            check(PrivilegeRules.decideZeroArg(name, true, true, false, true) == PrivilegeRules.BoolDecision.PASS,
                    "listen off: " + name);
        }
        for (String name : PrivilegeRules.NO_AD_METHODS) {
            check(PrivilegeRules.decideZeroArg(name, false, true, true, true) == PrivilegeRules.BoolDecision.PASS,
                    "master off no-ad: " + name);
            check(PrivilegeRules.decideZeroArg(name, true, false, false, false) == PrivilegeRules.BoolDecision.PASS,
                    "all off no-ad: " + name);
            check(PrivilegeRules.decideZeroArg(name, true, true, false, false) == PrivilegeRules.BoolDecision.RETURN_TRUE,
                    "auto-read enables no-ad: " + name);
            check(PrivilegeRules.decideZeroArg(name, true, false, true, false) == PrivilegeRules.BoolDecision.RETURN_TRUE,
                    "listen enables no-ad: " + name);
            check(PrivilegeRules.decideZeroArg(name, true, false, false, true) == PrivilegeRules.BoolDecision.RETURN_TRUE,
                    "reader-ads enables no-ad: " + name);
        }

        // Direct privilege ID checks must stay strictly scoped to auto-page privilege ID.
        check(PrivilegeRules.shouldSpoofPrivilegeId(PrivilegeRules.AUTO_PAGE_PRIVILEGE_ID, true, true),
                "spoof auto-page ID when enabled");
        check(!PrivilegeRules.shouldSpoofPrivilegeId(PrivilegeRules.AUTO_PAGE_PRIVILEGE_ID, false, true),
                "master off blocks auto-page ID spoof");
        check(!PrivilegeRules.shouldSpoofPrivilegeId(PrivilegeRules.AUTO_PAGE_PRIVILEGE_ID, true, false),
                "auto-read off blocks auto-page ID spoof");
        check(!PrivilegeRules.shouldSpoofPrivilegeId("6825868665112494095", true, true),
                "VIP privilege ID must never be spoofed");
        check(!PrivilegeRules.shouldSpoofPrivilegeId("6766572795204735752", true, true),
                "book download privilege ID must never be spoofed");
        check(!PrivilegeRules.shouldSpoofPrivilegeId(null, true, true), "null ID never spoofed");

        // Auto-read ad suppression helpers.
        check(PrivilegeRules.shouldDisableAutoReadAds(true, true), "auto-read disables auto-read ads");
        check(!PrivilegeRules.shouldDisableAutoReadAds(false, true), "master off keeps auto-read ads");
        check(!PrivilegeRules.shouldDisableAutoReadAds(true, false), "auto-read off keeps auto-read ads");
        check(PrivilegeRules.shouldForceNoAd(true, true, false, false), "auto-read forces no-ad");
        check(PrivilegeRules.shouldForceNoAd(true, false, true, false), "listen forces no-ad");
        check(PrivilegeRules.shouldForceNoAd(true, false, false, true), "hide_reader_ads forces no-ad");
        check(!PrivilegeRules.shouldForceNoAd(true, false, false, false), "all off does not force no-ad");
        check(!PrivilegeRules.shouldForceNoAd(false, true, true, true), "master off does not force no-ad");

        // Static guards on PrivilegeCompatHooks.kt (strip comments so doc notes stay readable).
        String rawSrc = Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer/PrivilegeCompatHooks.kt"));
        String src = rawSrc.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
        check(!src.contains("HostSymbols.matches"), "must not regress to unmapped HostSymbols.matches");
        check(src.contains("installIntMethod(method, \"PrivilegeManager.isBookAdFree\", 1)"),
                "isBookAdFree must return int 1 rather than boolean");
        for (String banned : new String[]{
            "\"isVip\"", "\"isAnyVip\"", "\"adVipAvailable\"",
            "getAllVipInfo", "updateVipInfo", "updatePrivileges",
            "evaluateBookDownloadPrivilege", "hasBookDownloadPrivilege",
            "hasOfflineReadingPrivilege", "hasInspireBookPrivilege", "hasReadPaidBookPrivilege"
        }) {
            check(!src.contains(banned), "must not hook banned privilege/VIP member: " + banned);
        }

        // ModuleHook must route to PrivilegeCompatHooks while keeping baseline PrivilegeHooks.java intact.
        String moduleHook = Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer/ModuleHook.kt"));
        check(moduleHook.contains("PrivilegeCompatHooks(this, host, context.classLoader).install()"),
                "ModuleHook must install PrivilegeCompatHooks");
        check(!moduleHook.contains("PrivilegeHooks(this, host, context.classLoader).install()"),
                "ModuleHook must not also install broken PrivilegeHooks");

        System.out.println("PrivilegeRulesTest passed (auto-read, listen, no-ad, ID scope, int isBookAdFree, safety guards)");
    }
}
