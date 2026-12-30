set -eu
bin=$(realpath "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/linux-x86_64/bin)
"$bin/aarch64-linux-android31-clang" -shared -o libtinyasr.so -Wl,-soname,libtinyasr.so -Wl,-z,max-page-size=16384 -Wl,--no-undefined -Wl,--gc-sections -Wl,--version-script=exports.map -Wl,--whole-archive target/aarch64-linux-android/release/libtinyasr.a -Wl,--no-whole-archive -lm -ldl -llog -lunwind
"$bin/llvm-strip" libtinyasr.so
readelf -d libtinyasr.so |grep NEEDED
