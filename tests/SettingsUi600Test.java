package io.github.mianxyz.fanqiecustomizer;

import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Source contracts; device navigation is verified separately. */
public final class SettingsUi600Test {
    static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    static String source(String name) throws Exception {
        return Files.readString(Path.of("app/src/main/kotlin/io/github/mianxyz/fanqiecustomizer/ui", name));
    }
    public static void main(String[] args) throws Exception {
        String spec = source("settings/Spec.kt"), icons = source("icons/AppIcons.kt");
        Map<String, String> bindings = new LinkedHashMap<>();
        Matcher declarations = Pattern.compile("private val (cat\\w+) = ([\\s\\S]*?)(?=\\n    (?:private val|val featureCards))").matcher(spec);
        while (declarations.find()) {
            Matcher icon = Pattern.compile("AppIcons\\.(\\w+)").matcher(declarations.group(2));
            check(icon.find(), "explicit category icon: " + declarations.group(1));
            bindings.put(declarations.group(1), icon.group(1));
        }
        String cards = spec.substring(spec.indexOf("val featureCards:"), spec.indexOf("/** 按 id 查分类"));
        Matcher refs = Pattern.compile("\\bcat\\w+\\b").matcher(cards);
        Set<String> names = new HashSet<>(), used = new HashSet<>();
        int count = 0;
        while (refs.find()) {
            String ref = refs.group(), name = bindings.get(ref);
            check(used.add(ref), "category appears once: " + ref);
            check(name != null && names.add(name), "unique reachable category icon: " + ref + " / " + name);
            check(icons.contains("val " + name + ": ImageVector"), "icon exists: " + name);
            count++;
        }
        check(count == 19, "all 19 reachable categories inspected: " + count);
        Matcher paths = Pattern.compile("categoryOutline\\(\"(\\w+)\", \"([^\"]+)\"\\)").matcher(icons);
        Set<String> shapes = new HashSet<>();
        int outlines = 0;
        while (paths.find()) {
            check(names.contains(paths.group(1)), "new outline reachable: " + paths.group(1));
            check(shapes.add(paths.group(2)), "unique path geometry: " + paths.group(1));
            outlines++;
        }
        check(outlines == 8, "eight duplicate categories redrawn");
        check(icons.contains("viewportWidth = 24f, viewportHeight = 24f") && icons.contains("strokeLineWidth = 1.5f")
            && icons.contains("strokeLineCap = StrokeCap.Round") && icons.contains("strokeLineJoin = StrokeJoin.Round")
            && icons.contains("fill = null"), "consistent unfilled rounded outline style");
        String shell = source("settings/SettingsScreen.kt"), pages = source("settings/Pages.kt");
        int owner = shell.indexOf("val tabListStates = listOf("), boundary = shell.indexOf("AnimatedContent(");
        check(owner >= 0 && owner < boundary, "overview states outside AnimatedContent");
        String states = shell.substring(owner, shell.indexOf("val bars", owner));
        check(states.split("rememberLazyListState\\(\\)", -1).length - 1 == 4, "independent saved state for four tabs");
        check(shell.contains("state = tabListStates[index]"), "each overview consumes the corresponding external state");
        String detail = pages.substring(pages.indexOf("fun FeatureDetailScreen("), pages.indexOf("private fun SliderRow("));
        check(detail.contains("LazyColumn(") && !detail.contains("tabListStates") && !detail.contains("state = listState"), "detail uses independent fresh default state");
        check(shell.contains("BackHandler(detailId != null, onBack = closeDetail)") && shell.contains("IconButton(onClick = closeDetail)"), "system and top back share detail close");
        String navigation = source("components/Navigation.kt");
        String ui = shell + pages + navigation + spec + source("theme/Theme.kt");
        for (String obsolete : List.of("模块毛玻璃", "模块外观", "GlassLevel", "dev.chrisbanes.haze"))
            check(!ui.contains(obsolete), "module blur removed: " + obsolete);
        check(navigation.contains("NavigationRailItem(") && navigation.contains("NavigationBarItem("), "both navigation layouts");
        check(shell.contains("useRail = maxWidth > maxHeight && maxHeight >= 600.dp") &&
            shell.contains("if (useRail) SideNavigation") && shell.contains("if (!useRail && category == null) BottomNavigation"),
            "only tablet landscape uses a rail");
        check(navigation.contains("expanded = false") && navigation.contains("minWidth = SideNavigationWidth") &&
            navigation.contains("SideNavigationWidth = 76.dp"), "compact rail with labels below icons");
        for (String symbol : List.of("ModuleIcon(", ".loadIcon(", "ic_launcher", "ic_module"))
            check(!(navigation + pages + shell).contains(symbol), "launcher artwork must stay outside settings: " + symbol);
        check(shell.contains("SideNavigation(") && shell.contains("BottomNavigation("), "both layouts reachable");
        check(source("theme/Theme.kt").contains("MiuixTheme(colors =") && source("components/AppreciationDialog.kt").contains("WindowDialog("), "Miuix theme and dialogs");
        for (String component : List.of("SwitchPreference", "ArrowPreference", "SliderPreference", "RadioButtonPreference", "TabRowWithContour"))
            check(pages.contains(component + "("), "missing Miuix control: " + component);
        check(!shell.contains("scrollToItem(") && !shell.contains("animateScrollToItem("), "no forced overview reset");
        System.out.println("SettingsUi600Test passed (19 unique icons, 8 unique outlines, retained overview/fresh detail source contracts)");
    }
}
