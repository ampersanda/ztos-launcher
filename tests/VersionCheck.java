// SPDX-License-Identifier: GPL-3.0-or-later
package dev.ampersanda.ztlauncher;

final class VersionCheck {
    public static void main(String[] a) {
        String[][] newer = {{"v0.2", "0.1"}, {"v0.10", "0.9"}, {"1.0", "0.9.9"}, {"v0.1.1", "0.1"}};
        for (String[] v : newer) {
            GridCheck.check(Version.newer(v[0], v[1]), v[0] + " is newer than " + v[1]);
            GridCheck.check(!Version.newer(v[1], v[0]), v[1] + " is not newer than " + v[0]);
        }
        for (String s : new String[] {"0.1", "v0.1", "v0.1.0", "", "beta", "v1.0-beta", "v99999999999"})
            GridCheck.check(!Version.newer(s, "0.1"), s + " is not newer than 0.1");
        System.out.println("version ok");
    }
}
