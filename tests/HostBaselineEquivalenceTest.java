package io.github.mianxyz.fanqiecustomizer;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
/** Check the reviewed source, then restore original lines and validate independent historical SHA-256s. */
public final class HostBaselineEquivalenceTest {
    static byte[] originalBytes(String file) throws Exception {
        Path src = Path.of("src/io/github/mianxyz/fanqiecustomizer", file);
        byte[] current = Files.readString(src).replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8);
        Path patch = Path.of("tests/fixtures/baseline", file.replace(".java", ".tsv"));
        try (var reader = Files.newBufferedReader(patch)) {
            String[] header = reader.readLine().split("\t");
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(current);
            if (!HexFormat.of().formatHex(digest).equals(header[0]))
                throw new AssertionError("unreviewed source change: " + file);
            var out = new java.io.ByteArrayOutputStream(current.length);
            int pos = 0;
            for (String line; (line = reader.readLine()) != null;) {
                String[] fields = line.split("\t");
                int start = Integer.parseInt(fields[0]), end = Integer.parseInt(fields[1]);
                if (start < pos || end < start || end > current.length) throw new AssertionError(patch);
                out.write(current, pos, start - pos);
                if (!fields[2].equals("-")) out.write(Base64.getDecoder().decode(fields[2]));
                pos = end;
            }
            out.write(current, pos, current.length - pos);
            return switch (header[1]) {
                case "LF" -> out.toByteArray();
                case "CRLF" -> out.toString(StandardCharsets.UTF_8).replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8);
                default -> throw new AssertionError(patch);
            };
        }
    }
 static String originalHash(String file)throws Exception{return HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(originalBytes(file)));}
 public static void main(String[] args)throws Exception{
  Map<String,String> hashes=Map.of("GlassSurfaces.java","BE54D2CD2573D2AF88CB13CE5FEFCF8B33675D3C92C569A988A61EA5306C6914","NativeCoverGlass.java","9C4E040B615FA69354CCC71158021C3380DCEC3F4D8299D362DBCC92555252CF","RankLayoutFix.java","3A8173BCE383C1602ED8A8109E52047E8428AD40991F5A1BBFC44BBBFDBC501E");
  for(var e:hashes.entrySet())if(!originalHash(e.getKey()).equals(e.getValue()))throw new AssertionError("baseline render bytes changed: "+e.getKey());
  for(String row:Files.readAllLines(Path.of("tests/fixtures/HostSymbols-569-hashes.tsv"))){String[] p=row.split("\t");if(!originalHash(p[0]).equalsIgnoreCase(p[1]))throw new AssertionError("baseline changed: "+p[0]);}
  if(!HostSymbols.isBaseline())throw new AssertionError("uninitialized test resolver must preserve baseline identity");
  for(String n:List.of("dsv","gat","hlf","gi1","fue","hp"))if(!n.equals(HostSymbols.canonicalResource(n))||!n.equals(HostSymbols.resourceName(n)))throw new AssertionError(n);
  System.out.println("HostBaselineEquivalenceTest passed (reviewed patches and original renderer SHA identities)");
 }
}
