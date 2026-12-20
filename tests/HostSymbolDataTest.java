package io.github.mianxyz.fanqiecustomizer;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Five 16b61aa fingerprints plus the GP channel patch and the three newest CN inventories. Map order is unspecified, validation row order is significant. */
public final class HostSymbolDataTest {
    private static final String CN = "com.dragon.read", GP = "com.dragon.read.oversea.gp";
    private record Version(String pkg, long code, String sha256) {}
    private static final Version[] VERSIONS = {
        new Version(CN, 73932, "54a3fded5d23f2b8739bea33801506b6f1d375ce2b1f2692d1a43171b8da4922"), new Version(CN, 74132, "0c6701c8c2ab0c8c68004b4ff540dfaf7c0fedc36466a4ba87efd831dfcfecb9"),
        new Version(CN, 74332, "01741359001d31c73d297685ba2e5146d22fbb083b6b2758ca1c8e3829520ec8"), new Version(CN, 74532, "9ff09afe60b599aa95b674d37a0b3baad6ba6e82f80dd21999d17a1defa8d685"),
        new Version(GP, 73932, "8f63e8b0295a24d411ae7f77a6e34f01cbb6215aea402fecc0e6af706f65377b"), new Version(GP, 74133, "dbca1a7ebcd7c696f9d2c06f5f83cfce412fc1cc6424f1f30795f9ba2e6ac42d"),
        new Version(CN, 74732, "4defd7b639b574ed2d6f38303752279be37a264e6717e905a9b195e7822b25ab"),
        new Version(CN, 74932, "330e867a8a32db27b7cb8cef627b061f9c1fe7bc784aaa0dbeb03e6b6fb37dd0"),
        new Version(GP, 74332, "c9ee230b1bac70f707a302737efa1aa2ce7835b34130f52f276b3fd47e8cbad1"),
        new Version(CN, 75117, "56babd56c7bb773e133ab3d4a4970d7cfa51f093ea6ebabd6c78f4336fd68476")
    };

    @SuppressWarnings("unchecked")
    private static Map<String, ?> read(Class<?> owner, Object target, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return (Map<String, ?>) field.get(target);
    }

    private static void hash(MessageDigest digest, String value) {
        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
    }

    private static void verify(Version version) throws Exception {
        if (!Rules.supportedPackage(version.pkg, version.code)) throw new AssertionError("unrecognized " + version);
        String id = version.pkg + "#" + version.code;
        Object profile = read(HostSymbols.class, null, "PROFILES").get(id);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        hash(digest, id);
        int entries = 0;
        for (String key : List.of("classes", "methods", "fields", "resources")) {
            var values = new TreeMap<>(read(profile.getClass(), profile, key));
            hash(digest, key);
            hash(digest, String.valueOf(values.size()));
            entries += values.size();
            values.forEach((name, value) -> { hash(digest, name); hash(digest, (String) value); });
        }
        String[][] rows = HostSymbolData.validation(version.pkg, version.code);
        var shapes = (Map<?, ?>) read(HostSymbols.class, null, "CLASS_SPECS").get(id);
        var statics = (Map<?, ?>) read(HostSymbols.class, null, "STATIC_SPECS").get(id);
        if (shapes.size() + statics.size() != rows.length) throw new AssertionError("shape size " + id);
        Set<List<String>> distinct = new HashSet<>();
        if (rows.length == 0) throw new AssertionError("empty " + id);
        for (String[] row : rows) {
            if (row.length < 5 || !distinct.add(List.of(row))) throw new AssertionError(Arrays.toString(row));
            if (row[0].equals("C")) {
                if (!Arrays.equals((String[]) shapes.get(row[1]), row)) throw new AssertionError(row[1]);
            } else {
                String key = row[1] + "#" + row[2] + (row[0].equals("F") ? ":" : "") + row[3];
                if (!Boolean.valueOf(row[7]).equals(statics.get(key))) throw new AssertionError(key);
            }
            hash(digest, String.valueOf(row.length));
            for (String item : row) hash(digest, item);
        }
        String fingerprint = HexFormat.of().formatHex(digest.digest());
        System.out.println(id + " entries=" + entries + " rows=" + rows.length + " sha256=" + fingerprint);
        if (!version.sha256.equals(fingerprint)) throw new AssertionError("profile changed " + id);
    }

    // Both image sources are required before CardGlassHooks can attach, even in day mode.
    private static void checkCardCover(Version version) {
        HostSymbols.initialize(version.pkg, version.code, null, null);
        String model = HostSymbols.name("aq6.g0");
        String source = "L" + HostSymbols.name("aq6.i1").replace('.', '/') + ";";
        String[][] rows = HostSymbolData.validation(version.pkg, version.code);
        for (String name : List.of("d", "e")) {
            String[] field = {"F", "aq6.g0", name, "Laq6/i1;", model, name, source, "false"};
            if (!name.equals(HostSymbols.fieldName(model, name))
                    || Arrays.stream(rows).noneMatch(row -> Arrays.equals(row, field))) {
                throw new AssertionError(version.pkg + "#" + version.code + " missing cover field " + model + "." + name);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        HostSymbols.resetForTest();
        HostSymbolData.registerCurrent(CN, -1);
        if (!read(HostSymbols.class, null, "PROFILES").isEmpty()
                || HostSymbolData.validation(GP, 74532).length != 0) throw new AssertionError("unknown profile");
        HostSymbolData.registerAll();
        HostSymbolData.registerAll();
        for (Version v : VERSIONS) verify(v);
        for (Version v : VERSIONS) {
            HostSymbols.resetForTest();
            HostSymbolData.registerCurrent(v.pkg, v.code);
            if (read(HostSymbols.class, null, "PROFILES").size() != 1) throw new AssertionError("eager load");
            verify(v);
            checkCardCover(v);
        }
        HostSymbols.resetForTest();
        System.out.println("HostSymbolDataTest passed (ten profiles, single and bulk load)");
    }
}
