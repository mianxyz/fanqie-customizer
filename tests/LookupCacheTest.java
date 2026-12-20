package io.github.mianxyz.fanqiecustomizer;

import java.util.*;
import java.util.concurrent.*;

public final class LookupCacheTest {
    public static class Widget {
        public int first, second;
        public void first() {}
        public void second() {}
        public void first(int i) {}
    }
    public static class Other { public int second; public void second() {} }

    public static void main(String[] args) throws Exception {
        for (String name : List.of("first", "second")) {
            String field = name.equals("first") ? "second" : "first";
            HostSymbols.resetForTest();
            HostSymbols.register("ui", 1, Map.of("A", Widget.class.getName(), "B", Other.class.getName()),
                    Map.of("A#getView()V", name, "B#getView()V", "second",
                            "A#ambiguous()V","second", "A#ambiguous(I)V","first"),
                    Map.of("A#getView:I", field, "B#getView:I", "second"), Map.of());
            HostSymbols.initialize("ui", 1, LookupCacheTest.class.getClassLoader(), null);
            if (!name.equals(HostSymbols.publicMethodName(Widget.class, "getView"))
                    || !HostSymbols.publicMethodName(Widget.class, "getView", int.class).contains("__missing_host_symbol__")
                    || !HostSymbols.publicMethodName(Other.class, "getView").equals("second")
                    || !HostSymbols.publicMethodName(Widget.class, "ambiguous", int.class).equals("first")
                    || !HostSymbols.publicMethodName(Widget.class, "ambiguous").contains("__missing_host_symbol__"))
                throw new AssertionError("typed, ambiguous, class or profile leakage");
            for (int i=0; i<3; i++) {
                if (!field.equals(HostSymbols.publicFieldName(Widget.class, "getView"))
                        || !name.equals(HostSymbols.publicMethodName(Widget.class, "getView"))
                        || !"first".equals(HostSymbols.publicMethodName(Widget.class, "ambiguous", int.class))
                        || !"second".equals(HostSymbols.publicFieldName(Other.class, "getView"))
                        || !HostSymbols.publicFieldName(Widget.class,"missing").contains("__missing_host_symbol__"))
                    throw new AssertionError("field class, profile or method collision");
            }
            if (HostSymbols.type("A") != Widget.class || HostSymbols.type("A") != Widget.class)
                throw new AssertionError("cached type lookup");
            var logs = new ArrayList<String>();
            HostSymbols.resetForTest();
            HostSymbols.register("ui", 2, Map.of("A", Widget.class.getName()),
                    Map.of("A#target()V", name), Map.of(), Map.of());
            HostSymbols.initialize("ui", 2, LookupCacheTest.class.getClassLoader(), logs::add);
            String otherName = name.equals("first") ? "second" : "first";
            if (HostSymbols.matches(Widget.class.getDeclaredMethod(otherName), "target")
                    || HostSymbols.matches(Widget.class.getDeclaredMethod("first", int.class), "nonexistent")
                    || !logs.isEmpty())
                throw new AssertionError("matches fast-path leaked skip logs: " + logs);
            HostSymbols.resetForTest();
            HostSymbols.register("ui", 1, Map.of("A", Widget.class.getName(), "B", Other.class.getName()),
                    Map.of("A#getView()V", name, "B#getView()V", "second",
                            "A#ambiguous()V","second", "A#ambiguous(I)V","first"),
                    Map.of("A#getView:I", field, "B#getView:I", "second"), Map.of());
            HostSymbols.initialize("ui", 1, LookupCacheTest.class.getClassLoader(), null);
            HostSymbols.publicMethodName(Widget.class, "getView");
            HostSymbols.publicMethodName(Widget.class, "ambiguous", int.class);
            HostSymbols.publicFieldName(Widget.class, "getView");
            var pool = Executors.newFixedThreadPool(4);
            try {
                List<Callable<String>> calls = Collections.nCopies(1000, () -> HostSymbols.publicMethodName(Widget.class, "getView"));
                for (var task : pool.invokeAll(calls)) if (!name.equals(task.get())) throw new AssertionError("concurrent lookup");
                var typed = Collections.<Callable<String>>nCopies(1000, () -> HostSymbols.publicMethodName(Widget.class, "ambiguous", int.class));
                for (var task : pool.invokeAll(typed)) if (!"first".equals(task.get())) throw new AssertionError("concurrent typed lookup");
                var fields = Collections.<Callable<String>>nCopies(1000, () -> HostSymbols.publicFieldName(Widget.class,"getView"));
                for (var task : pool.invokeAll(fields)) if (!field.equals(task.get())) throw new AssertionError("concurrent field");
            } finally { pool.shutdownNow(); }
        }
        HostSymbols.resetForTest();
        System.out.println("LookupCacheTest passed (typed, overload, class, profile, type cache, silent fast-path, 6000 concurrent calls)");
    }
}
