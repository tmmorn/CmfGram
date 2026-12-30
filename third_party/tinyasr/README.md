# TinyASR for CmfGram

Upstream [dkaraush/tinyasr](https://github.com/dkaraush/tinyasr/tree/c2e03f26442ab2e4b9e14c3919a85eede2f86d84), Apache 2.0. This directory contains the Rust library, C header and a local Android linking script. The APK includes the Russian/English/Ukrainian language pack and VAD from [TelegramMessenger/TinyASR](https://huggingface.co/TelegramMessenger/TinyASR). CmfGram selects either Russian or English for each recording.

Build on Linux x86_64 with Rust and Android NDK r27c. Set ANDROID_NDK_HOME to the extracted NDK. From this directory run

    rustup target add aarch64-linux-android
    cargo build --release --locked --features c-api --target aarch64-linux-android
    bash link.sh
    cp libtinyasr.so ../../android/out/native/lib/arm64-v8a/

The APK recovery script copies the following gzip payloads without modifications. SHA-256 digests

    5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53  tiny-ru-en.pack
    4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13  tiny-vad.pack

The Android loader expands the files in private cache on first use. Neither model contains user recordings.
