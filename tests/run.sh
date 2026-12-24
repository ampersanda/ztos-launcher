#!/bin/sh
# Checks the tile layout and the icon shapes without a phone.
set -e
cd "$(dirname "$0")/.."
out=$(mktemp -d); trap 'rm -rf "$out"' EXIT
javac -d "$out" app/src/main/java/dev/ampersanda/ztlauncher/Grid.java app/src/main/java/dev/ampersanda/ztlauncher/Glyph.java tests/*.java
java -cp "$out" dev.ampersanda.ztlauncher.GridCheck
java -cp "$out" dev.ampersanda.ztlauncher.GlyphCheck
