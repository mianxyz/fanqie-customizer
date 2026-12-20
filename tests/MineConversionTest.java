package io.github.mianxyz.fanqiecustomizer;

/** All editions must filter both the initial card and the list rebuilt from cached data. */
public final class MineConversionTest {
    private static final String LIST = "(Lsw3/d;Landroidx/fragment/app/FragmentActivity;Lzx6/c;Lkotlin/jvm/functions/Function1;)Ljava/util/List;";

    public static void main(String[] args) {
        for (long code : Rules.SUPPORTED_VERSION_CODES) check(Rules.TARGET, code);
        for (long code : new long[]{73932,74133,74332}) check(Rules.TARGET_PLAY, code);
        HostSymbols.resetForTest();
        System.out.println("MineConversionTest passed");
    }

    private static void check(String pkg, long code) {
        HostSymbols.resetForTest();
        HostSymbolData.registerCurrent(pkg, code);
        HostSymbols.initialize(pkg,code,null,null);
        String converter = code < 74332 ? "b" : "a";
        if (!HostSymbols.hasMethodMapping("sd4.h","b",LIST) ||
                !converter.equals(HostSymbols.methodName("sd4.h","b")) ||
                !HostSymbols.hasMethodMapping("sd4.c","g","(Lsw3/d;)Lsd4/i;"))
            throw new AssertionError(pkg+" "+code);
        for (boolean tablet : new boolean[]{true,false}) {
            for (String[] pair : new String[][]{
                    {"VIDEO_BOOKING","mine_reservation"}, {"MINE_LIKE","mine_like"},
                    {"BOOK_DOWNLOAD","mine_download"}, {"FEEDBACK_AND_HELP","mine_help"},
                    {"MY_URGE_UPDATE",tablet ? "pad_urge_update" : "mine_urge_update"}})
                if (!pair[1].equals(Rules.menuKey(tablet,null,pair[0]))) throw new AssertionError(pair[0]);
        }
    }
}
