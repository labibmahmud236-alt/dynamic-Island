#!/bin/sh
# Minimal POSIX Gradle wrapper launcher (requires gradle/wrapper/gradle-wrapper.jar
# or system 'gradle' installation; Android Studio downloads wrapper automatically on sync).
APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
if [ -f "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" ]; then
    exec java -Xmx2048m -jar "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" "$@"
elif command -v gradle >/dev/null 2>&1; then
    exec gradle "$@"
else
    echo "gradle-wrapper.jar not found. Open project in Android Studio or run 'gradle wrapper'." >&2
    exit 1
fi
