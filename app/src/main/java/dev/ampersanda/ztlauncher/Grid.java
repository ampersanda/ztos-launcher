// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

/** Where each tile goes on Start. Ported from place_tiles() in ztMETRO. */
final class Grid {
    static final int SMALL = 0, MEDIUM = 1, WIDE = 2, LARGE = 3;

    private Grid() {}

    static int across(int size) { return size == SMALL ? 1 : size == MEDIUM ? 2 : 4; }

    static int down(int size) { return size == SMALL ? 1 : size == LARGE ? 4 : 2; }

    /** Fills row and col for every tile, first fit. Returns how many rows of small tiles are used. */
    static int place(int[] size, int units, int[] row, int[] col) {
        boolean[][] taken = new boolean[size.length * 4 + 4][units];
        int rows = 0;
        for (int i = 0; i < size.length; i++) {
            int w = across(size[i]), h = down(size[i]);
            if (size[i] == SMALL) {
                // four to a medium tile's place, so that small tiles stand as a block
                for (int block = 0; ; block++) {
                    int r = block / (units / 2) * 2, c = block % (units / 2) * 2, k = 0;
                    while (k < 4 && taken[r + k / 2][c + k % 2]) k++;
                    if (k == 4) continue;
                    row[i] = r + k / 2;
                    col[i] = c + k % 2;
                    break;
                }
            } else {
                for (int cell = 0; ; cell += 2) {
                    int r = cell / units * 2, c = cell % units;
                    if (c + w > units || !free(taken, r, c, w, h)) continue;
                    row[i] = r;
                    col[i] = c;
                    break;
                }
            }
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) taken[row[i] + y][col[i] + x] = true;
            rows = Math.max(rows, row[i] + h);
        }
        return rows;
    }

    /** A picture bw by bh filling a tile w by h, with a little over to drift up through as drift goes from 0 to 1: scale, left, top. */
    static float[] cover(int bw, int bh, int w, int h, float drift) {
        float room = h * 0.08f, k = Math.max(w / (float) bw, (h + room) / bh);
        return new float[] {k, (w - bw * k) / 2, (h - bh * k) / 2 + room * (0.5f - drift)};
    }

    /** A list pulled `over` past its end, the finger going on by `by`: it follows at a third, and back at the end it stays there. */
    static float pull(float over, float by) {
        float next = over + by * 0.35f;
        return over != 0 && next > 0 != over > 0 ? 0 : next;
    }

    private static boolean free(boolean[][] taken, int r, int c, int w, int h) {
        for (int y = r; y < r + h; y++) for (int x = c; x < c + w; x++) if (taken[y][x]) return false;
        return true;
    }
}
