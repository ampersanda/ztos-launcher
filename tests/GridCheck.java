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
        System.out.println("grid ok");
    }

    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
}
