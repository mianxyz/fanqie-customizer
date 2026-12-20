package io.github.mianxyz.fanqiecustomizer;

import android.view.View;
import java.util.*;
import static io.github.mianxyz.fanqiecustomizer.NativeUiHooksTest.*;

/** Exercise the production filter with the packaged field names, without loading Android. */
public final class ChannelCompatibilityTest {
    private static final String FRAGMENT = "com.dragon.read.component.biz.impl.NewBookMallFragment";
    private static final String MALL = "com.dragon.read.model.BookMallDefaultTabData";
    private static final String TAB = "com.dragon.read.feed.bookmall.subtab.model.BookMallTabData";
    private static final String RAW = "com.dragon.read.rpc.model.TabDataList";

    private static void run(String pkg, long code, String entry) throws Throwable {
        HostSymbols.resetForTest();
        HostSymbolData.registerCurrent(pkg, code);
        HostSymbols.initialize(pkg, code, null, null);
        if (!HostSymbols.methodName(FRAGMENT, "Jh").equals(entry)
                || !HostSymbols.hasMethodMapping(FRAGMENT, "Jh", "(Lcom/dragon/read/model/BookMallDefaultTabData;)V")
                || !HostSymbols.methodName("y14.b", "a").equals("a")) throw new AssertionError("channel entry " + code);
        Map<String, String> fields = new HashMap<>();
        for (String[] group : new String[][] {
            {MALL,"selectIndex","bookMallTabDataList","originalDataList","defaultTabType","defaultTabClientTemplate","defaultTabDataList"},
            {TAB,"tabName","tabType","originalTabData","clientTemplate"}, {RAW,"tabItem","tabIndex"}
        }) {
            for (int i = 1; i < group.length; i++)
                fields.put(group[0] + "#" + group[i], HostSymbols.fieldName(group[0], group[i]));
        }
        HostSymbols.resetForTest();
        HostSymbols.register(pkg, code, Map.of(MALL, Mall.class.getName(), TAB, Tab.class.getName(),
                RAW, RawTabs.class.getName()), Map.of(), fields, Map.of());
        HostSymbols.initialize(pkg, code, null, null);
        Set<String> flags = new HashSet<>();
        NativeUiHooks hooks = new NativeUiHooks(null, new NativeUiHooks.Host() {
            public boolean on(String key) { return flags.contains(key); }
            public void log(String message) {}
            public void forceHide(View view, String why) {}
            public void dataChanged() {}
            public void mineRoot(View view) {}
        }, ChannelCompatibilityTest.class.getClassLoader());
        Mall mall = new Mall();
        mall.bookMallTabDataList = new ArrayList<>();
        mall.originalDataList = new RawTabs();
        mall.originalDataList.tabItem = new ArrayList<>();
        int[] types = {2,25,5,8,11,13,4,7,9,3,15};
        for (int i = 0; i < types.length; i++) {
            Tab tab = new Tab(Rules.CHANNEL_LABELS[i], types[i]);
            mall.bookMallTabDataList.add(tab);
            mall.originalDataList.tabItem.add(tab.originalTabData);
        }
        for (int mask = 0; mask < (1 << types.length); mask++) {
            flags.clear();
            List<Tab> expected = new ArrayList<>();
            for (int i = 0; i < types.length; i++) {
                if ((mask & (1 << i)) == 0) expected.add(mall.bookMallTabDataList.get(i));
                else flags.add(Rules.CHANNEL_KEYS[i]);
            }
            if (expected.isEmpty()) expected.add(mall.bookMallTabDataList.get(0));
            mall.selectIndex = mask % types.length;
            mall.originalDataList.tabIndex = mall.selectIndex;
            Tab chosen = mall.bookMallTabDataList.get(mall.selectIndex);
            mall.defaultTabType = chosen.tabType;
            mall.defaultTabClientTemplate = chosen.clientTemplate;
            mall.defaultTabDataList = List.of(new Object());
            Mall actual = (Mall) hooks.filterBookmall(mall);
            if (!actual.bookMallTabDataList.equals(expected) || actual.selectIndex != Math.max(0, expected.indexOf(chosen))
                    || actual.defaultTabType != expected.get(actual.selectIndex).tabType
                    || actual.originalDataList.tabIndex != actual.selectIndex
                    || !actual.originalDataList.tabItem.equals(expected.stream().map(x -> x.originalTabData).toList())
                    || mall.bookMallTabDataList.size() != types.length || mall.originalDataList.tabItem.size() != types.length)
                throw new AssertionError(code + " mask=" + mask);
        }
        System.out.println(pkg + "/" + code + " channel masks=2048");
    }

    public static void main(String[] args) throws Throwable {
        if (Rules.supportedPackage(Rules.TARGET_PLAY, 74732) || Rules.supportedPackage(Rules.TARGET, 74133)
                || Rules.supportedPackage(Rules.TARGET, 70100)) throw new AssertionError("edition or version mismatch");
        run(Rules.TARGET_PLAY, 74133, "yg");
        run(Rules.TARGET_PLAY, 74332, "eh");
        run(Rules.TARGET, 74732, "zi");
        run(Rules.TARGET, 74932, "Ii");
        run(Rules.TARGET, 75117, "Vi");
        HostSymbols.resetForTest();
        System.out.println("ChannelCompatibilityTest passed (10240 combinations; device UI pending)");
    }
}
