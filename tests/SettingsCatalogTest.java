package io.github.mianxyz.fanqiecustomizer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.*;

/** Compare the actual Kotlin catalog with the values exported by the Java module. */
public final class SettingsCatalogTest {
    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static List<String> list(String source, String object, String property) {
        Matcher m = Pattern.compile("object " + object + " \\{([^}]*)}").matcher(source);
        require(m.find(), object);
        Matcher values = Pattern.compile("val " + property + "\\s*=\\s*listOf\\(([^)]*)\\)").matcher(m.group(1));
        require(values.find(), property);
        return Pattern.compile("\"([^\"]+)\"").matcher(values.group(1)).results().map(r -> r.group(1)).toList();
    }

    private static void checkBridge() throws Exception {
        String bridge = Files.readString(Path.of("app/src/main/kotlin/io/github/mianxyz/fanqiecustomizer/ConfigBridge.kt"))
                .replaceAll("(?s)/\\*.*?\\*/|//[^\\n]*", "");
        require(bridge.contains("getSharedPreferences(Rules.PREFS, Context.MODE_PRIVATE)")
                && "settings".equals(Rules.PREFS), "private settings store");
        Matcher startup = Pattern.compile("val STARTUP_KEYS\\s*=\\s*listOf\\(([^)]*)\\)").matcher(bridge);
        require(startup.find() && Pattern.compile("\"(\\w+)\"").matcher(startup.group(1)).results()
                .map(r -> r.group(1)).toList().equals(List.of(StartupTabRules.KEYS)), "bridge startup choices");
        require(bridge.contains("fun setInt(key: String, value: Int): Boolean = setInts(mapOf(key to value))"),
                "individual sliders must use the same batch path");
        for (String method : List.of("set", "setInts", "setStartupTab", "resetAll")) {
            Matcher body = Pattern.compile("(?s)fun " + method + "\\(.*?\\{(.*?)\\n    }").matcher(bridge);
            require(body.find(), "missing " + method);
            String code = body.group(1);
            int commit = code.indexOf(".commit()");
            require(commit >= 0 && code.indexOf("if (ok)") > commit &&
                    code.indexOf("Snapshot.withMutableSnapshot") > commit, method + " publish only after commit");
            if (method.equals("set")) require(code.contains("PrivacyRules.settingKey(key)"), "toggle filter");
            if (method.equals("setInts")) require(code.contains("PrivacyRules.isIntKey(key)")
                    && code.contains("Rules.clampInt(key, value)") && code.contains("if (changes.isEmpty()) return true")
                    && code.indexOf(".commit()") == code.lastIndexOf(".commit()")
                    && code.indexOf("settingsApp?.sync()") > commit, "filtered single-commit slider batch");
            if (method.equals("setStartupTab")) require(code.contains("for (k in STARTUP_KEYS) editor.remove(k)"),
                    "clear previous startup choice");
        }
        String hook = Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer/ModuleHook.kt"));
        String provider = Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer/SettingsProvider.kt"));
        String responder = Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer/SettingsResponder.kt"));
        require(provider.contains("if (!callerAllowed()) return null")
                && provider.contains("if (!callerAllowed()) throw FileNotFoundException")
                && provider.contains("Binder.getCallingUid() == Process.myUid()")
                && provider.contains("caller != null && (caller == Rules.PACKAGE || Rules.isTargetPackage(caller))")
                && provider.contains("target.parentFile != dir"),
                "SettingsProvider caller and canonical path guards");
        require(responder.contains("!isOrderedBroadcast")
                && responder.contains("sentFromPackage")
                && responder.contains("Rules.isTargetPackage(caller)")
                && hook.contains("setShareIdentityEnabled(true)"),
                "SettingsResponder sender identity guard");
        int last = -1;
        for (String step : List.of("getRemotePreferences(Rules.PREFS)", "SettingsKeys.migrate(remote)",
                "flags.putAll(remote)", "callProvider(context)", "requestByBroadcast(context)", "EmbeddedPrefs.read(ints)")) {
            int next = hook.indexOf(step, last + 1);
            require(next > last, "missing or out of order: " + step);
            last = next;
        }
    }

    public static void main(String[] args) throws Exception {
        checkBridge();
        String spec = Files.readString(Path.of("app/src/main/kotlin/io/github/mianxyz/fanqiecustomizer/ui/settings/Spec.kt"));
        String doc = Files.readString(Path.of("README.md"));
        require(list(spec, "StartupEntry", "KEYS").equals(List.of(StartupTabRules.KEYS)), "startup keys");
        require(list(spec, "TabletEntry", "KEYS").equals(List.of(TabletRules.KEYS)), "tablet keys");
        require(list(spec, "TabletEntry", "LABELS").equals(List.of(TabletRules.LABELS)), "tablet labels");

        Set<String> toggles = new TreeSet<>(), sliders = new TreeSet<>();
        for (String[] group : List.of(Rules.TAB_KEYS, Rules.CHANNEL_KEYS, Rules.MINE_KEYS,
                StartupTabRules.KEYS, TabletRules.KEYS)) {
            for (String key : group) require(toggles.add(key), "duplicate grouped key " + key);
        }
        Matcher toggle = Pattern.compile("ToggleSpec\\(\\s*\"(\\w+)\"").matcher(spec);
        while (toggle.find()) require(toggles.add(toggle.group(1)), "duplicate toggle " + toggle.group(1));
        Matcher slider = Pattern.compile("SliderSpec\\(\\s*key\\s*=\\s*\"(\\w+)\"[^)]*?"
                + "\\bmin\\s*=\\s*(\\d+),\\s*max\\s*=\\s*(\\d+),\\s*default\\s*=\\s*(\\d+)").matcher(spec);
        while (slider.find()) {
            String key = slider.group(1);
            require(sliders.add(key) && Rules.isIntKey(key), "slider " + key);
            int min = Integer.parseInt(slider.group(2)), max = Integer.parseInt(slider.group(3));
            require(min == Rules.clampInt(key, Integer.MIN_VALUE) && max == Rules.clampInt(key, Integer.MAX_VALUE),
                    "slider bounds " + key);
            require(Integer.parseInt(slider.group(4)) == Rules.intDefault(key), "slider default " + key);
            for (int v = min; v <= max; v++) require(Rules.clampInt(key, v) == v, "slider value " + key);
        }
        Matcher color = Pattern.compile("ColorSpec\\(\\s*\"(\\w+)\"").matcher(spec);
        while (color.find()) {
            String key = color.group(1);
            require(sliders.add(key) && Rules.isIntKey(key) && HostThemeRules.isColorKey(key), "color " + key);
            require(Rules.intDefault(key) == HostThemeRules.COLOR_UNSET, "color default " + key);
            require(Rules.clampInt(key, Integer.MIN_VALUE) == HostThemeRules.COLOR_UNSET, "color min " + key);
            require(Rules.clampInt(key, Integer.MAX_VALUE) == HostThemeRules.COLOR_MAX, "color max " + key);
        }
        require(sliders.equals(Set.of(Rules.INT_KEYS)), "missing slider");
        Set<String> hiddenLegacy = Set.of("glass_bottom_bar_docked", "glass_global_store_liquid", "glass_global_mine_liquid");
        Set<String> all = new TreeSet<>(toggles);
        all.addAll(sliders);
        Set<String> synced = new TreeSet<>(all);
        synced.addAll(hiddenLegacy);
        require(Collections.disjoint(toggles, sliders) && Collections.disjoint(all, hiddenLegacy)
                && synced.equals(Set.of(Rules.allSettingKeys())),
                "Kotlin and Java inventories differ");
        for (String key : synced) {
            require(PrivacyRules.settingKey(new String(key.toCharArray())), "unrecognized " + key);
            require(!PrivacyRules.settingKey(key + " ") && !PrivacyRules.settingKey("x_" + key), "partial " + key);
        }
        int features = toggles.size() - StartupTabRules.KEYS.length - 3; // master, debug and trace_ab
        require(doc.contains(all.size() + " 项独立可调设置") && doc.contains(toggles.size() + " 个布尔开关 + "
                + sliders.size() + " 个整型参数") && doc.contains("中的 " + features + " 个开关")
                && doc.contains("隐藏 " + Rules.CHANNEL_KEYS.length + " 个书城频道"), "README setting counts");
        System.out.printf("SettingsCatalogTest passed (%d visible toggles, %d sliders, %d dashboard, %d legacy)%n",
                toggles.size(), sliders.size(), features, hiddenLegacy.size());
    }
}
