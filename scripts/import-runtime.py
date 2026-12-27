"""Recover the fixed, large runtime assets from the 0.3.8 base release."""
import hashlib
import shutil
import sys
import zipfile
from pathlib import Path

BASE = "43ff7330c34cfa3c29ebc878d0722864f411ad1ddb6fd98691de2bc867b62eed"
ASSETS = ("mic.bin", "stock.bin", "model.int8.onnx", "tokens.txt", "ru.zip")
LIBS = ("libonnxruntime.so", "libjnidispatch.so", "libvosk.so", "libsherpa-onnx-jni.so")
root = Path(__file__).resolve().parents[1] / "android"

def recover(path):
    digest = hashlib.sha256()
    with path.open("rb") as apk:
        for chunk in iter(lambda: apk.read(1024 * 1024), b""):
            digest.update(chunk)
        if digest.hexdigest() != BASE:
            raise SystemExit("Expected the original signed CmfGram-0.3.8.apk. SHA-256 mismatch.")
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
        raise SystemExit("Usage: python3 scripts/import-runtime.py path/to/CmfGram-0.3.8.apk")
    recover(Path(sys.argv[1]))
