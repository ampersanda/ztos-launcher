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

    /** ztMETRO's common words, and as many for Indonesian. In other languages no letter is taken to be likely. */
    static String[] words(String language) {
        return (language.equals("en") ? "the this that there thanks thank they then think hello hey how have happy here help home you your yes yeah"
            + " what where when why with will would want was were good great going got get and are all about also can could come call"
            + " please people phone play okay only one our out not now need nice no love like let later see soon sorry some sure send something really"
            + " right remember tomorrow today time take tell talk from for fine friend but back because before message music more morning my me meet make"
            + " just know keep is it in if im its dont"
            : language.equals("in") || language.equals("id") ? "yang dan di ini itu dengan untuk tidak dari dalam akan pada juga saya ke karena ada bisa"
            + " aku kamu kita kami mereka dia sudah belum sedang lagi masih mau tapi atau kalau jadi seperti saja sama lebih banyak semua"
            + " apa siapa kapan dimana mana kenapa bagaimana berapa iya nggak gak jangan harus boleh perlu terima kasih tolong maaf selamat pagi siang sore malam"
            + " hari besok kemarin nanti sekarang rumah kantor jalan makan minum kerja pulang pergi datang tunggu bentar sampai kirim pesan telepon"
            + " teman orang anak ibu bapak kakak adik baik bagus benar baru besar kecil lama cepat sini sana" : "").split(" ");
    }

    /** How likely it is, 0 to 1, that `next` follows what is typed of a word. As next_key_weight() in ztMETRO. */
    static float likely(String[] words, String typed, char next) {
        if (typed.isEmpty()) return 0;
        int all = 0, these = 0;
        for (String w : words) if (w.length() > typed.length() && w.startsWith(typed)) {
            all++;
            if (w.charAt(typed.length()) == next) these++;
        }
        return all == 0 ? 0 : these / (float) all;
    }

    /**
     * The key at a point, where likely letters take in up to an eighth of half a key around them. The middle of a key is always its own.
     * ztMETRO's distance is round and gives the corners of a key to the rows next to it; here a key without a likely one beside it is all its own.
     */
    static Key at(List<Key> keys, float x, float y, float gap, String[] words, String typed) {
        Key best = at(keys, x, y);
        if (typed.isEmpty() || best == null || far(best, x, y, gap) > 1) return best;
        float least = far(best, x, y, gap) - lean(best, words, typed);
        for (Key k : keys) {
            float d = far(k, x, y, gap) - lean(k, words, typed);
            if (d >= least) continue;
            least = d;
            best = k;
        }
        return best;
    }

    private static float lean(Key k, String[] words, String typed) { return k.single ? likely(words, typed, k.label.charAt(0)) / 4 : 0; }

    /** 0 in the middle of a key, 1 halfway to the next one. */
    private static float far(Key k, float x, float y, float gap) {
        return Math.max(Math.abs(x - k.x - k.w / 2) / (k.w / 2 + gap / 2), Math.abs(y - k.y - k.h / 2) / (k.h / 2 + gap / 2));
    }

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
