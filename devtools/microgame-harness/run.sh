#!/usr/bin/env bash
# Super Steve dev harness. Run from anywhere:
#   devtools/microgame-harness/run.sh                  # menu pages preview (rules, countdown, results)
#   devtools/microgame-harness/run.sh preview Name     # compile + run previews/NamePreview.java
#                                                      #   PNGs go to out/Name/, classes to out/classes-Name/
# Needs a JDK (25+) on PATH or JAVA_HOME, and one Gradle build first (for the cached Minecraft jar).
set -euo pipefail

cd "$(dirname "$0")/../.."
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}"
TOOL=devtools/microgame-harness

# Relative paths on purpose: the JDK launchers on Windows can mangle non-ASCII absolute paths.
# -sourcepath compiles only what's used: the Minecraft-free microgame code plus the harness.
SRC="src/main/java;$TOOL"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) ;; *) SRC="src/main/java:$TOOL" ;; esac

if [ "${1:-}" = "preview" ]; then
    NAME="$2"
    CLASSES="$TOOL/out/classes-$NAME"
    mkdir -p "$CLASSES" "$TOOL/out/$NAME"
    "${JAVA_BIN}javac" -nowarn -d "$CLASSES" -sourcepath "$SRC" "$TOOL/previews/${NAME}Preview.java"
    "${JAVA_BIN}java" -cp "$CLASSES" "${NAME}Preview" . "$TOOL/out/$NAME"
else
    CLASSES="$TOOL/out/classes"
    mkdir -p "$CLASSES"
    "${JAVA_BIN}javac" -nowarn -d "$CLASSES" -sourcepath "$SRC" "$TOOL/Harness.java"
    "${JAVA_BIN}java" -cp "$CLASSES" Harness . "$TOOL/out"
fi
