#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ECJ:?Set ECJ}"
: "${JSON_JAR:?Set JSON_JAR to json-20240303.jar}"
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
java -jar "$ECJ" -17 -nowarn -proc:none -cp "$JSON_JAR" -d "$dir" android/src/ru/wristgram/bridge/ReleaseInfo.java tests/ReleaseChecks.java
java -cp "$dir:$JSON_JAR" ru.wristgram.bridge.ReleaseChecks "$@"
