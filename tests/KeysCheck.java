// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import java.util.List;

/** Run with tests/run.sh. */
public class KeysCheck {
    public static void main(String[] a) {
        for (float width : new float[] {320, 360, 411.4f, 1080, 2340}) for (int page = 0; page < 3; page++) {
            float gap = 3, high = 56;
            List<Keys.Key> keys = Keys.layout(page, width, high, gap);
            check(keys.size() == (page == Keys.LETTERS ? 34 : page == Keys.SYMBOLS ? 36 : 28), "how many keys");
            for (Keys.Key k : keys) {
                check(k.x >= gap - 0.01f && k.x + k.w <= width - gap + 0.01f && k.w > 0 && k.y >= gap && k.y + k.h <= gap + 4 * high, "a key off the keyboard");
                check(Keys.at(keys, k.x + k.w / 2, k.y + k.h / 2) == k, "a key's middle is another key's");
                for (Keys.Key o : keys) check(o == k || o.y != k.y || o.x >= k.x + k.w + gap - 0.01f || k.x >= o.x + o.w + gap - 0.01f, "two keys in one place");
            }
            if (page != Keys.LETTERS) continue;
            // every letter as wide as q; shift and backspace out to the sides; the faces, comma and dot under z, x and m
            for (Keys.Key k : keys) check(!k.single || Math.abs(k.w - keys.get(0).w) < 0.01f, "letters of two widths");
            Keys.Key shift = keys.get(19), back = keys.get(27), z = keys.get(20), x = keys.get(21), m = keys.get(26);
            check(shift.act == Keys.SHIFT && shift.x == gap && back.act == Keys.BACK && Math.abs(back.x + back.w - (width - gap)) < 0.01f, "shift and backspace");
            check(same(keys.get(29), z) && same(keys.get(30), x) && same(keys.get(32), m), "bottom row under the letters");
            // the dot in the gap where shift, z, the page key and the faces key meet
            float dx = Keys.dotX(width, gap), dy = Keys.dotY(high, gap);
            check(Math.abs(dx - (shift.x + shift.w + gap / 2)) < 0.01f && Math.abs(dx - (keys.get(29).x - gap / 2)) < 0.01f, "the dot is not between the keys");
            check(Math.abs(dy - (shift.y + shift.h + gap / 2)) < 0.01f, "the dot is not between the rows");
            check(keys.get(33).act == Keys.ENTER && Keys.at(keys, width, 4 * high) == keys.get(33) && Keys.at(keys, -5, -5) == keys.get(0), "corners");
        }
        check(Keys.steps(25, 10, 32) == 2 && Keys.steps(-25, 10, 32) == -2 && Keys.steps(9, 10, 32) == 0 && Keys.steps(999, 10, 32) == 32, "cursor steps");
        check(Keys.high(10) == 42 && Keys.high(56) == 56 && Keys.high(100) == 72, "key height");
        System.out.println("keys ok");
    }

    private static boolean same(Keys.Key a, Keys.Key b) { return Math.abs(a.x - b.x) < 0.01f && Math.abs(a.w - b.w) < 0.01f; }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
