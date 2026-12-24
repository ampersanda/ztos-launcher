// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

/** One flat white shape out of an app's own icon. Ported from glyph_make() in ztOS's ztapps. */
final class Glyph {
    private Glyph() {}

    /** px: n x n pixels, ARGB. Returns white pixels with the shape as their cover, or null if there is no shape in it. */
    static int[] make(int[] px, int n) {
        int x0 = n, y0 = n, x1 = -1, y1 = -1, solid = 0;
        int[] hist = new int[256];
        double[] sum = new double[3], squares = new double[3];
        for (int i = 0; i < px.length; i++) {
            int a = px[i] >>> 24, x = i % n, y = i / n;
            if (a > 40) {
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                y0 = Math.min(y0, y);
                y1 = Math.max(y1, y);
            }
            if (a <= 128) continue;
            solid++;
            hist[light(px[i])]++;
            for (int c = 0; c < 3; c++) {
                int v = part(px[i], c);
                sum[c] += v;
                squares[c] += v * v;
            }
        }
        if (x1 < 0 || solid < 30) return null;
        double spread = 0;
        for (int c = 0; c < 3; c++) spread += Math.sqrt(Math.max(0, squares[c] / solid - sum[c] / solid * (sum[c] / solid)));
        int bw = x1 - x0 + 1, bh = y1 - y0 + 1;
        int[] mask = null;
        if (spread < 36) {
            // one colour: the shape is the icon
            mask = new int[px.length];
            for (int i = 0; i < px.length; i++) mask[i] = px[i] >>> 24;
        } else if (solid > 0.68 * bw * bh && bw > n / 2 && bh > n / 2) {
            mask = onPlate(px, n, y0, y1, bw, bh, solid);
        }
        if (mask == null) mask = outline(px, hist, solid);
        long cover = 0;
        for (int i = 0; i < mask.length; i++) {
            cover += mask[i];
            mask[i] = mask[i] << 24 | 0xffffff;
        }
        // a shape that fills the whole square says nothing
        return cover == 0 || cover > 255L * n * n * 9 / 10 ? null : mask;
    }

    private static int part(int p, int c) { return p >> (16 - 8 * c) & 255; }

    private static int light(int p) { return (part(p, 0) * 54 + part(p, 1) * 183 + part(p, 2) * 19) >> 8; }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    /** What is on a plate is whatever is not the plate's colour. Null if that is next to nothing or nearly all. */
    private static int[] onPlate(int[] px, int n, int y0, int y1, int bw, int bh, int solid) {
        int inset = clamp(bw / 14, 3, 16), goods = 0;
        int[] top = new int[n], bottom = new int[n], left = new int[n], right = new int[n];
        java.util.Arrays.fill(top, n);
        java.util.Arrays.fill(bottom, -1);
        java.util.Arrays.fill(left, -1);
        for (int i = 0; i < px.length; i++) {
            if (px[i] >>> 24 <= 200) continue;
            int x = i % n, y = i / n;
            top[x] = Math.min(top[x], y);
            bottom[x] = y;
            if (left[y] < 0) left[y] = x;
            right[y] = x;
        }
        // the plate's colour in each row where the row's two ends agree
        int[][] row = new int[n][];
        for (int y = y0; y <= y1; y++) {
            if (left[y] < 0 || right[y] - left[y] < Math.max(bw / 3, 2 * inset)) continue;
            int a = px[y * n + left[y] + inset], b = px[y * n + right[y] - inset], apart = 0;
            for (int c = 0; c < 3; c++) apart += Math.abs(part(a, c) - part(b, c));
            if (apart >= 60) continue;
            row[y] = new int[] {(part(a, 0) + part(b, 0)) / 2, (part(a, 1) + part(b, 1)) / 2, (part(a, 2) + part(b, 2)) / 2};
            goods++;
        }
        if (goods <= bh / 2) return null;
        int[] mask = new int[px.length];
        double cover = 0;
        for (int y = y0; y <= y1; y++) {
            if (left[y] < 0) continue;
            // the middle one of the nine good rows nearest, so that a row whose ends fall on the picture does not streak
            int[][] near = new int[3][9];
            int count = 0;
            for (int d = 0; d < n && count < 9; d++) for (int side = -1; side <= 1 && count < 9; side += 2) {
                int yy = y + side * d;
                if (yy < y0 || yy > y1 || row[yy] == null || d == 0 && side == 1) continue;
                for (int c = 0; c < 3; c++) near[c][count] = row[yy][c];
                count++;
            }
            int[] plate = new int[3];
            for (int c = 0; c < 3; c++) {
                java.util.Arrays.sort(near[c], 0, count);
                plate[c] = near[c][count / 2];
            }
            for (int x = left[y] + inset; x <= right[y] - inset; x++) {
                if (y - top[x] < inset || bottom[x] - y < inset) continue;
                int p = px[y * n + x], far = 0;
                for (int c = 0; c < 3; c++) far = Math.max(far, Math.abs(part(p, c) - plate[c]));
                int g = clamp((far - 30) * 255 / 45, 0, 255) * (p >>> 24) / 255;
                mask[y * n + x] = g;
                cover += g / 255.0;
            }
        }
        return cover > 0.025 * solid && cover < 0.5 * solid ? mask : null;
    }

    /** The icon's outline, with the light parts of it the most solid. */
    private static int[] outline(int[] px, int[] hist, int solid) {
        int lo = 0, hi = 255, below = 0;
        for (int i = 0; i < 256; i++) {
            below += hist[i];
            if (below < solid / 10) lo = i;
            if (below < solid * 9L / 10) hi = i;
        }
        int[] mask = new int[px.length];
        for (int i = 0; i < px.length; i++) {
            double tone = hi - lo < 40 ? 1 : 0.5 + 0.5 * Math.min(1, Math.max(0, (double) (light(px[i]) - lo) / (hi - lo)));
            mask[i] = (int) ((px[i] >>> 24) * tone);
        }
        return mask;
    }
}
