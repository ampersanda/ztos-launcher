// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

import java.util.ArrayList;
import java.util.List;

/** Where each key of the keyboard goes. Ported from osk_layout() in ztMETRO. */
final class Keys {
    static final int CHAR = 0, SHIFT = 1, PAGE = 2, EMOJI = 3, BACK = 4, ENTER = 5, SPACE = 6;
    static final int LETTERS = 0, SYMBOLS = 1, EMOJIS = 2;
    /** Between keys, in points: the gap is the border. */
    static final float GAP = 3;
    /** How high a key is, in points, when nothing else was chosen; and the least and most that can be. */
    static final int HIGH = 56, LEAST = 42, MOST = 72;
    static final String[] FACES = {
        "😀", "😂", "😍", "😊", "😭", "😎", "🤔", "😅", "👍", "👎", "🙏", "👏",
        "❤️", "🔥", "🎉", "✨", "😡", "😢", "😴", "😘", "😁", "💯", "✅", "👋" };

    static final class Key {
        /** What is drawn and typed. Null: the key has an icon. */
        final String label;
        final int act;
        /** How wide, in letter keys. */
        final float weight;
        /** A letter, a figure or a sign: a lighter key with larger writing, shown again over the finger. */
        boolean single;
        float x, y, w, h;

        Key(String label, int act, float weight) {
            this.label = label;
            this.act = act;
            this.weight = weight;
        }
    }

    private Keys() {}

    /** The keys of a page for a keyboard this wide, each row `high`, with `gap` between keys. Its height is gap + 4 * high. */
    static List<Key> layout(int page, float width, float high, float gap) {
        List<Key> all = new ArrayList<>();
        if (page == EMOJIS) {
            for (int r = 0; r < 3; r++) {
                Key[] row = new Key[8];
                for (int i = 0; i < 8; i++) row[i] = new Key(FACES[r * 8 + i], CHAR, 1);
                row(all, row, gap + r * high, high, width, gap);
            }
            row(all, new Key[] {new Key("abc", EMOJI, 1.5f), new Key("space", SPACE, 4), new Key(null, BACK, 1.5f), new Key(null, ENTER, 1.5f)},
                gap + 3 * high, high, width, gap);
            return all;
        }
        Key[] bottom = {new Key(page == LETTERS ? "&123" : "abc", PAGE, 1), new Key(null, EMOJI, 1), new Key(",", CHAR, 1),
            new Key("space", SPACE, 4), new Key(".", CHAR, 1), new Key(null, ENTER, 1)};
        if (page == SYMBOLS) {
            row(all, chars("1234567890"), gap, high, width, gap);
            row(all, chars("@#$%&*-+()"), gap + high, high, width, gap);
            row(all, with(null, chars("!\"':;/?_="), new Key(null, BACK, 1.5f)), gap + 2 * high, high, width, gap);
        } else {
            row(all, chars("qwertyuiop"), gap, high, width, gap);
            grid(all, chars("asdfghjkl"), gap + high, high, width, gap);
            grid(all, with(new Key(null, SHIFT, 1), chars("zxcvbnm"), new Key(null, BACK, 1)), gap + 2 * high, high, width, gap);
        }
        grid(all, bottom, gap + 3 * high, high, width, gap);
        for (Key k : all) k.single = k.act == CHAR && k.label.length() == 1;
        return all;
    }

    private static Key[] chars(String s) {
        Key[] row = new Key[s.length()];
        for (int i = 0; i < row.length; i++) row[i] = new Key(s.substring(i, i + 1), CHAR, 1);
        return row;
    }

    private static Key[] with(Key first, Key[] row, Key last) {
        List<Key> all = new ArrayList<>();
        if (first != null) all.add(first);
        all.addAll(java.util.Arrays.asList(row));
        all.add(last);
        return all.toArray(new Key[0]);
    }

    /** A row that fills the width, each key as wide as its weight. */
    private static void row(List<Key> all, Key[] row, float y, float high, float width, float gap) {
        float total = 0, x = gap;
        for (Key k : row) total += k.weight;
        float room = width - (row.length + 1) * gap;
        for (Key k : row) {
            k.x = x;
            k.y = y;
            k.w = room * k.weight / total;
            k.h = high - gap;
            x += k.w + gap;
            all.add(k);
        }
    }

    /** A row of keys as wide as those of the top row, in the middle. Shift, the page key, backspace and enter reach the sides. */
    private static void grid(List<Key> all, Key[] row, float y, float high, float width, float gap) {
        float unit = (width - 11 * gap) / 10, columns = 0;
        for (Key k : row) columns += k.weight;
        float x = gap + (10 - columns) * (unit + gap) / 2;
        for (Key k : row) {
            k.x = x;
            k.y = y;
            k.w = unit * k.weight + gap * (k.weight - 1);
            k.h = high - gap;
            x += k.w + gap;
            all.add(k);
        }
        Key first = row[0], last = row[row.length - 1];
        if (first.act == SHIFT || first.act == PAGE) {
            first.w += first.x - gap;
            first.x = gap;
        }
        if (last.act == BACK || last.act == ENTER) last.w = width - gap - last.x;
    }

    static int high(int chosen) { return Math.max(LEAST, Math.min(MOST, chosen)); }

    /** The trackpad's dot: where shift, z, the page key and the faces key meet. As osk_dot_x() and osk_dot_y() in ztMETRO. */
    static float dotX(float width, float gap) { return 1.5f * (width - gap) / 10 + gap / 2; }

    static float dotY(float high, float gap) { return gap + 3 * high - gap / 2; }

    /** How many steps the cursor goes for a finger moved this far, one for each `per`, at most `most` at once. */
    static int steps(float moved, float per, int most) { return Math.max(-most, Math.min(most, (int) (moved / per))); }

    /** The key at a point, or the nearest one: the gaps between keys are theirs too. */
    static Key at(List<Key> keys, float x, float y) {
        Key best = null;
        float least = Float.MAX_VALUE;
        for (Key k : keys) {
            float dx = Math.max(0, Math.max(k.x - x, x - k.x - k.w)), dy = Math.max(0, Math.max(k.y - y, y - k.y - k.h)), d = dx * dx + dy * dy;
            if (d < least) {
                least = d;
                best = k;
            }
        }
        return best;
    }
}
