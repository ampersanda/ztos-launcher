// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import java.util.Arrays;
import java.util.Random;

/** Run with tests/run.sh. */
public class GridCheck {
    public static void main(String[] a) {
        int[] row = new int[7], col = new int[7];
        // the phone's own Start: medium, wide, then four mediums
        int rows = Grid.place(new int[] {1, 2, 1, 1, 1, 1}, 6, row, col);
        check(rows == 6 && Arrays.equals(row, new int[] {0, 0, 2, 2, 2, 4, 0})
            && Arrays.equals(col, new int[] {0, 2, 0, 2, 4, 0, 0}), "phone layout");
        // small tiles stand four to a block
        Grid.place(new int[] {0, 0, 0, 0, 0}, 6, row, col);
        check(row[2] == 1 && col[2] == 0 && row[4] == 0 && col[4] == 2, "small block");
        Random random = new Random(1);
        for (int run = 0; run < 5000; run++) {
            int n = random.nextInt(65), units = 4 + 2 * random.nextInt(3);
            int[] size = new int[n], r = new int[n], c = new int[n];
            for (int i = 0; i < n; i++) size[i] = random.nextInt(4);
            int used = Grid.place(size, units, r, c);
            boolean[][] seen = new boolean[used][units];
            for (int i = 0; i < n; i++) for (int y = 0; y < Grid.down(size[i]); y++) for (int x = 0; x < Grid.across(size[i]); x++) {
                check(!seen[r[i] + y][c[i] + x], "two tiles in one place");
                seen[r[i] + y][c[i] + x] = true;
            }
        }
        // the app list's pinned letter: rows 0, 3 and 5 are letters, 55 high, the first 17 down
        int[] letters = {0, 3, 5};
        check(Grid.pin(letters, 0, 17, 55) == null && Grid.pin(letters, -30, 17, 55) == null, "no letter pinned at the top");
        check(Arrays.equals(Grid.pin(letters, 1, 17, 55), new int[] {0, 17}), "first letter pinned");
        check(Arrays.equals(Grid.pin(letters, 110, 17, 55), new int[] {0, 17}), "pinned until the next letter touches it");
        check(Arrays.equals(Grid.pin(letters, 140, 17, 55), new int[] {0, -13}), "pushed up by the next letter");
        check(Arrays.equals(Grid.pin(letters, 165, 17, 55), new int[] {3, 17}), "next letter takes its place");
        check(Arrays.equals(Grid.pin(letters, 9000, 17, 55), new int[] {5, 17}), "last letter stays when pulled past the end");
        // a photo covers its tile from the start of its drift to the end, whatever its shape
        for (int run = 0; run < 5000; run++) {
            int bw = 1 + random.nextInt(4000), bh = 1 + random.nextInt(4000), w = 1 + random.nextInt(1200), h = 1 + random.nextInt(1200);
            for (float drift = 0; drift <= 1; drift += 0.5f) {
                float[] f = Grid.cover(bw, bh, w, h, drift);
                check(f[1] <= 0.01f && f[2] <= 0.01f && f[1] + bw * f[0] >= w - 0.01f && f[2] + bh * f[0] >= h - 0.01f, "photo leaves a gap");
            }
        }
        // a thrown list runs a little past its end, the way it was going, and is back within half a second
        check(Grid.past(1, 0) == 0 && Grid.past(1, 60) > 20 && Grid.past(-1, 60) < -20 && Grid.past(1, 500) < 0.5f, "past");
        check(Grid.past(9, 60) == Grid.past(1.4f, 60) && Grid.past(9, 60) < 35, "past at most");
        // a pulled list follows at a third and does not go through its end to the other side
        check(Math.abs(Grid.pull(0, 100) - 35) < 0.01f && Math.abs(Grid.pull(0, -100) + 35) < 0.01f, "pull");
        check(Grid.pull(35, -200) == 0 && Grid.pull(-35, 200) == 0 && Grid.pull(35, -50) > 0, "pull back");
        // a keypad key goes through its letters that have apps, from the first and round again
        check(Grid.dial(2, "#abcz", 'z') == 'a' && Grid.dial(2, "#abcz", 'a') == 'b' && Grid.dial(2, "#abcz", 'c') == 'a', "keypad letters");
        check(Grid.dial(2, "c", (char) 0) == 'c' && Grid.dial(2, "c", 'c') == 'c' && Grid.dial(3, "c", 'c') == 0, "keypad letters without apps");
        // keys pressed in the search find names by their letters, from the start of any word
        check(Grid.spells("calculator", "225") && Grid.spells("calculator", "2") && Grid.spells("play store", "78") && Grid.spells("play store", "7529078"), "keypad search");
        check(!Grid.spells("calculator", "52") && !Grid.spells("calculator", "2259") && !Grid.spells("calculator", "") && !Grid.spells("calculator", "ca"), "keypad search finds too much");
        check(Grid.spells("mp3 player", "673") && Grid.spells("2 fast", "2"), "figures in a name");
        System.out.println("grid ok");
    }

    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
}
