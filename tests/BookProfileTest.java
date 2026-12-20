package io.github.mianxyz.fanqiecustomizer;

import java.util.HashSet;
import java.util.Set;

public final class BookProfileTest {
    public static void main(String[] args) {
        Set<String> requests = new HashSet<>();
        for (String pkg : Rules.TARGET_PACKAGES) {
            for (long version : new long[]{73932, 74132, 74133, 74332, 74532, 74732, 74932, 74933, 75117, 0x1000124B4L}) {
                HostSymbols.resetForTest();
                HostSymbolData.registerCurrent(pkg, version);
                HostSymbols.initialize(pkg, version, null, null);
                BookProfile profile = HostSymbols.books();
                String key = pkg + "#" + version;
                if ((profile != null) != Rules.supportedPackage(pkg, version)) throw new AssertionError(key);
                if (profile == null) continue;
                if (!requests.add(profile.requestType())) throw new AssertionError(key);
                if (pkg.equals(Rules.TARGET_PLAY) != profile.menu().equals("more_button_layout"))
                    throw new AssertionError(key);
                boolean compact = !HostSymbols.isBaseline() && HostSymbols.hasMethodMapping(
                        "androidx.compose.runtime.SnapshotStateKt", "mutableStateOf",
                        "(Ljava/lang/Object;)Landroidx/compose/runtime/MutableState;");
                if (compact != (version == 74932 || version == 75117)) throw new AssertionError(key);
            }
        }
        if (requests.size() != 10 || BookProfile.find("unknown#75117") != null) throw new AssertionError();
        HostSymbols.resetForTest();
        if (HostSymbols.books() != null) throw new AssertionError();
        System.out.println("BookProfileTest passed (10 package and version pairs)");
    }
}
