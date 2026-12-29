// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

/** Version numbers as the releases have them: v0.1, 0.2.3. */
final class Version {
    private Version() {}

    /** Whether the release `tag` is newer than `now`. A tag that is no version number is not. */
    static boolean newer(String tag, String now) {
        int[] a = parts(tag), b = parts(now);
        if (a == null || b == null) return false;
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0, y = i < b.length ? b[i] : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static int[] parts(String s) {
        if (!s.matches("v?\\d{1,9}(\\.\\d{1,9}){0,3}")) return null;
        return java.util.Arrays.stream(s.replace("v", "").split("\\.")).mapToInt(Integer::parseInt).toArray();
    }
}
