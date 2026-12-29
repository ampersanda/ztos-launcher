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

    /**
     * How far past its end a thrown list is, `ms` after it got there at `v` points a millisecond, as scroll_step() in
     * ztMETRO: it carries no more than 1.4 of that over, and a spring draws it back without a bounce.
     */
    static float past(float v, float ms) { return Math.max(-1.4f, Math.min(1.4f, v)) * ms * (float) Math.exp(-0.016f * ms); }

    /** A list pulled `over` past its end, the finger going on by `by`: it follows at a third, and back at the end it stays there. */
    static float pull(float over, float by) {
        float next = over + by * 0.35f;
        return over != 0 && next > 0 != over > 0 ? 0 : next;
    }

    /**
     * The letter kept at the top of the app list while its rows pass, as list_pinned() in ztMETRO: which row it is
     * and how far down the list's view its top is. The next letter pushes it up. Null at the very top of the list.
     * letters: the rows that are letters, in order. Every row is `row` high and the first is `top` down.
     */
    static int[] pin(int[] letters, int scroll, int top, int row) {
        if (scroll <= 0) return null;
        int head = -1, y = scroll + top;
        for (int at : letters) {
            if (top + at * row > scroll + top) {
                y = Math.min(y, top + (at - 1) * row);
                break;
            }
            head = at;
        }
        return head < 0 ? null : new int[] {head, y - scroll};
    }

    /** What the keys of a phone's keypad stand for in the app list, 0 to 9. */
    static final String[] DIAL = {"\u25cb", "#", "abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"};

    /** Which letter a key goes to: the first of its letters that has apps, or the next one after `now`. 0: none has. */
    static char dial(int key, String has, char now) {
        String on = DIAL[key];
        for (int i = 1, at = on.indexOf(now); i <= on.length(); i++) {
            char c = on.charAt((at + i) % on.length());
            if (has.indexOf(c) >= 0) return c;
        }
        return 0;
    }

    /** Whether a word in `name` begins with what the keys pressed can spell: 225 finds Calculator. 0 is a space. name is in small letters without accents. */
    static boolean spells(String name, String keys) {
        if (!keys.matches("[0-9]+")) return false;
        StringBuilder as = new StringBuilder(" ");
        for (char c : name.toCharArray()) {
            int key = c >= '0' && c <= '9' ? c - '0' : 9;
            while (key > 1 && !(c >= '0' && c <= '9') && DIAL[key].indexOf(c) < 0) key--;
            as.append(key > 1 || c == '0' || c == '1' ? (char) ('0' + key) : ' ');
        }
        return as.indexOf(" " + keys.replace('0', ' ')) >= 0;
    }

    private static boolean free(boolean[][] taken, int r, int c, int w, int h) {
        for (int y = r; y < r + h; y++) for (int x = c; x < c + w; x++) if (taken[y][x]) return false;
        return true;
    }
}
