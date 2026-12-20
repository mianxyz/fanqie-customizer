package io.github.mianxyz.fanqiecustomizer;

import java.nio.file.Files;
import java.nio.file.Path;

/** Verify the live renderer uses full-width docked padding while retaining vertical insets. */
public final class DockedNavigationGeometryTest {
    public static void main(String[] args) throws Exception {
        String source = Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer/GlassSurfaces.java"));
        int method = source.indexOf("private void updateBarStyleGeometry(");
        int docked = source.indexOf("if(docked){", method);
        int floating = source.indexOf("}else{", docked);
        if (method < 0 || docked < 0 || floating < 0) throw new AssertionError("docked style block missing");
        String block = source.substring(docked, floating);
        check(block.contains("BottomNavigationRules.dockedPadding(saved.padTop,saved.padBottom,inset)"),
                "docked renderer uses tested full-width padding");
        check(block.contains("bar.setPadding(padding[0],padding[1],padding[2],padding[3])"),
                "computed padding is applied to host bar");
        check(block.contains("saved.padTop,saved.padBottom,inset") && block.contains("getSystemWindowInsetBottom()"),
                "vertical and system-bottom padding stay in place");
        System.out.println("DockedNavigationGeometryTest passed");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
