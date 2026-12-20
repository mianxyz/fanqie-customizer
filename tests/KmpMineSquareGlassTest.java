package io.github.mianxyz.fanqiecustomizer;

import java.util.List;

public final class KmpMineSquareGlassTest {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    static final class Node {
        final int b;
        final Object c;
        final List<Node> e;
        final Object f;
        Node(int b, Object c, Object f, Node... children) {
            this.b = b; this.c = c; this.f = f; this.e = List.of(children);
        }
    }

    private static Node row() {
        return new Node(100, null, null,
                new Node(1, null, new Object()),
                new Node(100, null, null, new Node(2, null, null), new Node(2, null, null)));
    }

    public static void main(String[] args) {
        Node button = new Node(100, new Object(), null, new Node(2, null, null), new Node(1, null, new Object()));
        Node square = new Node(100, null, null, row(), row(), row(), button);
        check(KmpMineSquareGlass.squareNodeShape(square), "verified 7.5.1.17 mine square DSL shape");

        Node withRootBg = new Node(100, new Object(), null, row(), row(), row(), button);
        check(!KmpMineSquareGlass.squareNodeShape(withRootBg), "root with background rejected");

        Node twoRows = new Node(100, null, null, row(), row(), button);
        check(!KmpMineSquareGlass.squareNodeShape(twoRows), "non-3-row card rejected");

        Node ordinaryBook = new Node(100, new Object(), null, new Node(101, null, null), new Node(100, null, null));
        check(!KmpMineSquareGlass.squareNodeShape(ordinaryBook), "ordinary book card rejected");

        Node buttonNoBg = new Node(100, null, null, row(), row(), row(),
                new Node(100, null, null, new Node(2, null, null), new Node(1, null, new Object())));
        check(!KmpMineSquareGlass.squareNodeShape(buttonNoBg), "pill button without bg rejected");

        check(!KmpMineSquareGlass.squareNodeShape(null), "null safe");
        System.out.println("KmpMineSquareGlassTest passed");
    }
}
