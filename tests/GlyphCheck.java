// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

/** Run with tests/run.sh. */
public class GlyphCheck {
    public static void main(String[] a) {
        int n = 100;
        int[] px = new int[n * n];
        // a white disc on an orange plate: the disc is the glyph and the plate is not
        for (int i = 0; i < px.length; i++) px[i] = Math.hypot(i % n - 50, i / n - 50) < 20 ? 0xffffffff : 0xffff6600;
        int[] g = Glyph.make(px, n);
        GridCheck.check(g != null && g[50 * n + 50] == 0xffffffff && g[20 * n + 20] >>> 24 == 0, "picture on a plate");
        // one colour on nothing: its own shape
        for (int i = 0; i < px.length; i++) px[i] = Math.hypot(i % n - 50, i / n - 50) < 20 ? 0xff123456 : 0;
        g = Glyph.make(px, n);
        GridCheck.check(g != null && g[50 * n + 50] >>> 24 == 255 && g[0] >>> 24 == 0, "one colour");
        // an empty icon and a full square have no shape
        GridCheck.check(Glyph.make(new int[n * n], n) == null, "empty");
        java.util.Arrays.fill(px, 0xff123456);
        GridCheck.check(Glyph.make(px, n) == null, "full square");
        System.out.println("glyph ok");
    }
}
