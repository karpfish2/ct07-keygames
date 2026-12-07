#!/bin/bash
# Тесты правил 2048 на обычной JVM, без Android SDK.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
: "${JAVA_HOME:=/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
OUT="$ROOT/build/test"
mkdir -p "$OUT"
javac -nowarn -Xlint:-options -source 8 -target 8 -encoding UTF-8 -d "$OUT" \
    "$ROOT/src/io/github/key2048/Game.java" \
    "$ROOT/src/io/github/keygames/DinoGame.java" \
    "$ROOT/src/io/github/keygames/FlappyGame.java" \
    "$ROOT/tests/io/github/key2048/GameTest.java" \
    "$ROOT/tests/io/github/keygames/ArcadeGameTest.java"
java -ea -cp "$OUT" io.github.key2048.GameTest
java -ea -cp "$OUT" io.github.keygames.ArcadeGameTest
