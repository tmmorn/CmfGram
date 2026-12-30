"""Recover the fixed, large runtime assets from the 4.0.0 build 24, 25 or 26 release."""
import hashlib
import shutil
import sys
import zipfile
from pathlib import Path

BUILD26 = "0ff237d9a61f3c840575e031a52c75bc6da6693d1ffc1b3f3e740683dacfdae2"
BUILD25 = "02181b1ecb7e3b3b1ac0921cae11fec84a3aed9f831f24232272d0573b5ae4df"
BUILD24 = "0ec69b3a7155a35a046f8e3b6259a29bb7cfe4fede5bff3282c73ebc92880538"
ASSETS = ("tiny-ru-en.pack", "tiny-vad.pack", "mic.bin", "stock.bin", "model.int8.onnx", "tokens.txt", "ru.zip")
LIBS = ("libtinyasr.so", "libonnxruntime.so", "libjnidispatch.so", "libvosk.so", "libsherpa-onnx-jni.so")
root = Path(__file__).resolve().parents[1] / "android"

def recover(path):
    digest = hashlib.sha256()
    with path.open("rb") as apk:
        for chunk in iter(lambda: apk.read(1024 * 1024), b""):
            digest.update(chunk)
        if digest.hexdigest() not in (BUILD24, BUILD25, BUILD26):
            raise SystemExit("Expected a signed CmfGram 4.0.0 build 24, 25 or 26 APK. SHA-256 mismatch.")
        with zipfile.ZipFile(apk) as archive:
            for folder, files, dest in [("assets", ASSETS, root),
                                        ("lib/arm64-v8a", LIBS, root / "out/native")]:
                for item in files:
                    name = folder + "/" + item
                    output = dest / name
                    output.parent.mkdir(parents=True, exist_ok=True)
                    with archive.open(name) as src, output.open("wb") as target:
                        shutil.copyfileobj(src, target)
                    print(name)

if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Usage: python3 scripts/import-runtime.py path/to/CmfGram-4.0.0.apk")
    recover(Path(sys.argv[1]))
