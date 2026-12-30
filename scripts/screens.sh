#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ROBO_DIR:?Set ROBO_DIR to the absolute folder with Robolectric and JUnit jars}"
: "${ECJ:?Set ECJ}"
: "${BUILD_TOOLS:?Set BUILD_TOOLS}"
: "${ANDROID_JAR:?Set ANDROID_JAR}"
d="$PWD/android"
r=$(mktemp -d)
trap 'rm -rf "$r"' EXIT
mkdir -p "$r"/{build/com/android/tools,appclasses} tests/out
cat > "$r/build/com/android/tools/test_config.properties" <<EOF
android_resource_apk=$r/app.apk
android_merged_manifest=$d/AndroidManifest.xml
android_custom_package=ru.wristgram.bridge.beta
EOF
"$BUILD_TOOLS/aapt" package -f -M "$d/AndroidManifest.xml" -S "$d/res" -I "$ANDROID_JAR" -F "$r/app.apk"
jars=(third_party/java/*.jar)
cpj=$(IFS=:; echo "${jars[*]}")
java -jar "$ECJ" -1.8 -proc:none -nowarn -bootclasspath "$ANDROID_JAR:$BUILD_TOOLS/core-lambda-stubs.jar" -classpath "$cpj" -d "$r/appclasses" $(find android/src -name '*.java' -print)
cp tests/ScreenTest.android "$r/ScreenTest.java"
jars=("$r/appclasses" third_party/java/*.jar "$ROBO_DIR"/sdks/*.jar "$ROBO_DIR"/*.jar)
cpj=$(IFS=:; echo "${jars[*]}")
java -jar "$ECJ" -1.8 -proc:none -nowarn -cp "$cpj" -d "$r/build" "$r/ScreenTest.java"
java -Xmx1900m -Drobolectric.usePreinstrumentedJars=false -Drobolectric.dependency.dir="$ROBO_DIR/sdks" -cp "$r/build:$cpj" org.junit.runner.JUnitCore ru.wristgram.bridge.ScreenTest
