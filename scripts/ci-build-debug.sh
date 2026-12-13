#!/usr/bin/env bash
# Ava CI entry point: regression and Stage 7 performance-profile tests must pass before APK assembly.
set -euo pipefail

if [[ -x "./gradlew" ]]; then
  GRADLE=(./gradlew)
elif command -v gradle >/dev/null 2>&1; then
  GRADLE=(gradle)
else
  echo "ERROR: Gradle is unavailable. Provide ./gradlew or install Gradle in the CI image." >&2
  exit 127
fi

"${GRADLE[@]}" --no-daemon :app:testDebugUnitTest
"${GRADLE[@]}" --no-daemon :app:assembleDebug
