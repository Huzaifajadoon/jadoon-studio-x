#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT"

if [[ -x "$ROOT/gradlew" ]]; then
  GRADLE="$ROOT/gradlew"
elif command -v gradle >/dev/null 2>&1; then
  GRADLE="$(command -v gradle)"
else
  # Android Studio/Gradle may already have cached a distribution even when
  # the `gradle` executable is not on PATH.
  CACHED_GRADLE="$(find "$HOME/.gradle/wrapper/dists" -type f -path '*/bin/gradle' -perm -u+x 2>/dev/null | sort -V | tail -n 1 || true)"
  if [[ -n "$CACHED_GRADLE" ]]; then
    GRADLE="$CACHED_GRADLE"
  else
    echo "Gradle was not found. Open this folder in Android Studio and complete Gradle sync, or install Gradle/add a Gradle wrapper." >&2
    exit 127
  fi
fi

"$GRADLE" --no-daemon clean testDebugUnitTest assembleDebug
printf '\nBuild complete. APK: app/build/outputs/apk/debug/app-debug.apk\n'
