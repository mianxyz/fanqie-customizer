package io.github.mianxyz.fanqiecustomizer;

import java.nio.file.Files;
import java.nio.file.Path;

public final class HostNetworkStateTest {
    public static void main(String[] args) throws Exception {
        check(HostNetworkState.decide(false, true, false) == HostNetworkState.State.PERMISSION_MISSING, "permission check takes priority");
        check(HostNetworkState.decide(true, false, false) == HostNetworkState.State.DISCONNECTED, "missing active network");
        check(HostNetworkState.decide(true, true, true) == HostNetworkState.State.METERED, "metered connection");
        check(HostNetworkState.decide(true, true, false) == HostNetworkState.State.UNMETERED, "unmetered connection");
        String source = Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer/HostNetworkState.kt"));
        check(source.contains("@SuppressLint(\"MissingPermission\")")
                && source.indexOf("checkSelfPermission") < source.indexOf("getActiveNetwork()")
                && source.indexOf("getActiveNetwork()") < source.indexOf("isActiveNetworkMetered()"), "host permission is checked before network APIs");
        String manifest = "app/src/main/AndroidManifest.xml";
        check(!Files.readString(Path.of(manifest)).contains("android.permission.ACCESS_NETWORK_STATE"), "Pulp does not request network-state permission");
        System.out.println("HostNetworkStateTest passed (permission, disconnected, metered, unmetered, manifest remains permission-free)");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
