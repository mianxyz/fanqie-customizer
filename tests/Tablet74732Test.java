package io.github.mianxyz.fanqiecustomizer;

import java.util.*;

/** Guard fields accessed on nested menu cells and the exact search submission, not overloads. */
public final class Tablet74732Test {
    private static void check(int code, String searchMethod) {
        HostSymbols.resetForTest();
        HostSymbolData.registerCurrent(Rules.TARGET, code);
        HostSymbols.initialize(Rules.TARGET, code, null, null);
        String model="com.dragon.read.rpc.model.MyTabCellData";
        Set<String> fields=new HashSet<>(List.of("myTabCellName", "myTabCellType", "myTabSubCell", "myTabSubCellData"));
        for (String[] r : HostSymbolData.validation(Rules.TARGET, code)) {
            if (r[0].equals("F") && r[1].equals(model) && r[4].equals(model) && r[2].equals(r[5])
                    && r[7].equals("false") && r[5].equals(HostSymbols.fieldName(model,r[2]))) fields.remove(r[2]);
        }
        if (!fields.isEmpty()) throw new AssertionError(fields.toString());
        String search="com.dragon.read.component.biz.impl.FanqieSearchActivity";
        if (!HostSymbols.hasMethodMapping(search,"A2","(Lwh4/b;)V")
                || !HostSymbols.methodName(search,"A2").equals(searchMethod) || !HostSymbols.fieldName("wh4.b","a").equals("a"))
            throw new AssertionError("missing search entry or query field");
        for (String extra : List.of("", "ZZ")) {
            String sig="(Ljava/lang/String;Ljava/lang/Object;"+extra+")Ljava/lang/Object;";
            if (!HostSymbols.hasMethodMapping("com.dragon.read.base.ssconfig.SsConfigMgr","getABValue",sig))
                throw new AssertionError("missing config method: "+sig);
        }
        for (String config : List.of("NewPostBookstoreEntranceConfig","ReaderHidenAudioBtn")) {
            String owner = "com.dragon.read.base.ssconfig.template." + config;
            if (!"enable".equals(HostSymbols.fieldName(owner,"enable"))
                    || !Arrays.stream(HostSymbolData.validation(Rules.TARGET,code)).anyMatch(row ->
                            Arrays.equals(row,new String[]{"F",owner,"enable","Z",owner,"enable","Z","false"})))
                throw new AssertionError("missing boolean switch: " + config);
        }
        String update="com.dragon.read.component.biz.impl.update.UpdateManager";
        for (String[] caller : new String[][] {
                {"$a","b","()V"}, {"$c","a","()V"},
                {"$c$a","subscribe","(Lio/reactivex/SingleEmitter;)V"}, {"$c$a$a","c","(I)V"}}) {
            if (!HostSymbols.hasMethodMapping(update+caller[0],caller[1],caller[2]))
                throw new AssertionError("missing automatic update caller: "+caller[0]);
        }
        if (!"mine_shop".equals(Rules.mineKey(null,"AD_ORDER"))
                || Rules.mineKey(null,"MyOrder") != null
                || !"channel_shop".equals(Rules.channelKey("商城",15)))
            throw new AssertionError("native mall, RPC order and bookstore channel must be distinct");
        for (String type : List.of("MyOrder","AD_ORDER")) {
            if (Rules.mineKey("其他商城服务",type)!=null || !"mine_shop".equals(Rules.mineKey(" 商城 ",type))
                    || !"mine_order".equals(Rules.mineKey(" 我的订单 ",type))
                    || !"mine_message".equals(Rules.mineKey("我的消息",type)))
                throw new AssertionError("shared mall/order slot: " + type);
        }
    }
    public static void main(String[] args) {
        check(74732, "x2");
        check(74932, "G2");
        check(75117, "J2");
        HostSymbols.resetForTest();
        HostSymbolData.registerCurrent(Rules.TARGET,74532);
        HostSymbols.initialize(Rules.TARGET,74532,null,null);
        if (!"mine_order".equals(Rules.mineKey(null,"AD_ORDER"))) throw new AssertionError("legacy order entry");
        HostSymbols.resetForTest();
        System.out.println("Tablet74732Test passed (nested menu, order label, search, config and update dispatch)");
    }
}
