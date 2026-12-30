#!/usr/bin/env bash
# Build the bridge and pair a plugin with its public Android signing certificate.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:?Set ANDROID_JAR to API 35 android.jar}"
: "${BUILD_TOOLS:?Set BUILD_TOOLS to the Android Build Tools directory}"
: "${ECJ:?Set ECJ to ecj-3.39.0.jar}"
: "${R8_JAR:?Set R8_JAR to the R8 jar containing D8}"
: "${CMF_KEYSTORE:?Set CMF_KEYSTORE to an absolute path outside this repository}"
: "${CMF_STOREPASS:?Export CMF_STOREPASS}"
version=4.0.0
output="../dist/CmfGram-$version.apk"
test -f "../dist/CmfGram-$version.template" || { echo "Run bash build-watch.sh first."; exit 1; }
for item in assets/{model.int8.onnx,tokens.txt,ru.zip,mic.bin,stock.bin,tiny-ru-en.pack,tiny-vad.pack} out/native/lib/arm64-v8a/{libonnxruntime,libjnidispatch,libvosk,libsherpa-onnx-jni,libtinyasr}.so; do
    test -s "$item" || { echo "Missing $item. Run scripts/import-runtime.py."; exit 1; }
done
mkdir -p out
temp=$(mktemp -d "$PWD/out/build.XXXXXXXX")
trap 'rm -rf "$temp"' EXIT
mkdir -p "$temp"/{classes,dex,assets}
cp -R assets/{LICENSE,licenses,model.int8.onnx,tokens.txt,ru.zip,mic.bin,stock.bin,tiny-ru-en.pack,tiny-vad.pack} "$temp/assets/"
cp "../dist/CmfGram-$version.template" "$temp/assets/watch.bin"
"$BUILD_TOOLS/aapt" package -f -M AndroidManifest.xml -S res -A "$temp/assets" -I "$ANDROID_JAR" -F "$temp/unsigned.apk"
jars=(../third_party/java/*.jar)
cpj=$(IFS=:; echo "${jars[*]}")
find src -name '*.java' -print > "$temp/sources.txt"
java -jar "$ECJ" -1.8 -proc:none -nowarn -bootclasspath "$ANDROID_JAR:$BUILD_TOOLS/core-lambda-stubs.jar" -classpath "$cpj" -d "$temp/classes" @"$temp/sources.txt"
(cd "$temp/classes" && zip -qr "$temp/bridge.jar" .)
java -cp "$R8_JAR" com.android.tools.r8.D8 --lib "$ANDROID_JAR" --min-api 31 --output "$temp/dex" "${jars[@]}" "$temp/bridge.jar"
(cd out/native && zip -q "$temp/unsigned.apk" lib/arm64-v8a/{libonnxruntime,libjnidispatch,libvosk,libsherpa-onnx-jni,libtinyasr}.so)
(cd "$temp/dex" && zip -q "$temp/unsigned.apk" classes*.dex)
if [[ "${CMF_COMPRESS:-1}" != 0 ]]; then python3 ../scripts/compress-apk.py "$temp/unsigned.apk"; fi
"$BUILD_TOOLS/zipalign" -f 4 "$temp/unsigned.apk" "$temp/aligned.apk"
"$BUILD_TOOLS/apksigner" sign --ks "$CMF_KEYSTORE" --ks-pass env:CMF_STOREPASS --key-pass env:CMF_STOREPASS --out "$temp/release.apk" "$temp/aligned.apk"
"$BUILD_TOOLS/apksigner" verify --print-certs "$temp/release.apk" > "$temp/certs.txt"
cert=$(awk '/certificate SHA-256 digest:/ {print $NF; exit}' "$temp/certs.txt")
[[ "$cert" =~ ^[0-9a-f]{64}$ ]] || { echo "Missing SHA-256 certificate fingerprint"; exit 1; }
sed "s/^CERT = .*/CERT = \"$cert\"/" ../plugin/CmfGram.plugin > "$temp/CmfGram.plugin"
grep -qF "$cert" "$temp/CmfGram.plugin"
mv "$temp/release.apk" "$output"
mv "$temp/CmfGram.plugin" ../dist/
printf 'Verified %s and generated dist/CmfGram.plugin\n' "$output"
