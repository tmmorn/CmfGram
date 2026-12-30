# Происхождение компонентов

CmfGram — независимый проект. Исходный код Telegram и exteraGram не включён в этот репозиторий.

| Компонент | Назначение и условия |
| --- | --- |
| [Noto Emoji](https://github.com/googlefonts/noto-emoji) | Цветные символы на часах. [Условия и уведомления](android/assets/licenses/NotoEmoji.txt). |
| [libdeflate](https://github.com/ebiggers/libdeflate) | Дополнительное сжатие при сборке. Библиотека не входит в APK. |
| [CMF Watch SDK](https://github.com/fmctools/cmf-watch-sdk/tree/e9f22df8b9e1960ab20500f0d25522140404bd39) | Rust SDK, компоновка и упаковка WP2A. Включено подмножество исходников, сокращён список членов Cargo workspace. [MIT](sdk/LICENSE). |
| [FMC Companion](https://github.com/fmctools/companion) | Адаптированный обмен с часами. [MIT](android/assets/licenses/fmc-companion-LICENSE.txt). |
| [RustCrypto](https://github.com/RustCrypto) | aes-gcm 0.10.3, sha2 0.10.9 и вспомогательные библиотеки. Версии приведены в [Cargo.lock](watch/Cargo.lock). |
| [Telegram TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) | Русский и английский языки. [Исходники и инструкции](third_party/tinyasr/README.md), [Apache 2.0](android/assets/licenses/TinyASR.txt). |
| [GigaAM v3](https://github.com/salute-developers/GigaAM) | Русская речь. [MIT](android/assets/licenses/GigaAM.txt). |
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) | Java и JNI 2.0.4, Apache 2.0. Файлы распознавания распространяются в составе APK. |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | Исполнение модели, [MIT](android/assets/licenses/ortlic). |
| [Vosk](https://alphacephei.com/vosk/models) | Vosk Android 0.3.75 и vosk-model-small-ru-0.22, Apache 2.0. |
| [JNA](https://github.com/java-native-access/jna) | Java Native Access 5.18.1, [условия](android/assets/licenses/JNA-LICENSE.txt), используется Apache 2.0. |
| [Kotlin](https://github.com/JetBrains/kotlin) | Kotlin stdlib 2.2.21, Apache 2.0. |

В каталоге [android/assets/licenses](android/assets/licenses) сохранены уведомления и тексты лицензий поставщиков, включая [Apache License 2.0](android/assets/licenses/Apache-2.0.txt). В [third_party/java](third_party/java) лежат classes.jar из соответствующих Android-библиотек и Kotlin stdlib. Лицензии используемых зависимостей Rust собраны в [third_party/rust](third_party/rust). Крупные двоичные зависимости и два образа загрузчика WP3 импортируются из базового выпуска по инструкции в [BUILD.md](docs/BUILD.md).

Метаданные пакета часов указывают MIT. Приведённые выше лицензии принадлежат соответствующим компонентам. Единая лицензия на весь проект в этом выпуске не задана.

watch/src/letters.bin — растровые символы из DejaVu Sans Mono Bold. Условия использования указаны в third_party/DejaVu-COPYRIGHT.txt.
