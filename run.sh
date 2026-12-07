#!/bin/sh
set -eu
MAZE_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
cd "$MAZE_DIR"

# Homebrew JDKs may not be registered with macOS java_home. Never change global settings.
if [ -z "${JAVA_HOME:-}" ] && [ "$(uname -s)" = "Darwin" ]; then
    MAZE_JDK=$(/usr/libexec/java_home -F -v 21 2>/dev/null || true)
    if [ -z "$MAZE_JDK" ]; then
        for MAZE_JDK_CANDIDATE in /opt/homebrew/opt/openjdk@21 /usr/local/opt/openjdk@21; do
            if [ -x "$MAZE_JDK_CANDIDATE/bin/javac" ]; then
                MAZE_JDK=$MAZE_JDK_CANDIDATE
                break
            fi
        done
    fi
    if [ -n "$MAZE_JDK" ]; then
        JAVA_HOME=$MAZE_JDK
        export JAVA_HOME
    fi
fi

./mvnw -q package
if [ -n "${JAVA_HOME:-}" ]; then
    exec "$JAVA_HOME/bin/java" -jar target/maze-visualizer.jar
else
    exec java -jar target/maze-visualizer.jar
fi
