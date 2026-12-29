#!/bin/sh
# Checks the tile layout, the icon shapes and the keyboard layout without a phone.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
javac -d "$out" app/src/main/java/dev/ampersanda/ztlauncher/Grid.java app/src/main/java/dev/ampersanda/ztlauncher/Glyph.java app/src/main/java/dev/ampersanda/ztlauncher/Keys.java app/src/main/java/dev/ampersanda/ztlauncher/Version.java tests/*.java
java -cp "$out" dev.ampersanda.ztlauncher.GridCheck
java -cp "$out" dev.ampersanda.ztlauncher.GlyphCheck
java -cp "$out" dev.ampersanda.ztlauncher.KeysCheck
java -cp "$out" dev.ampersanda.ztlauncher.VersionCheck
