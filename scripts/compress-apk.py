"""Optimize DEFLATE before zipalign and signing. Verify all extracted bytes."""
import ctypes as c
import ctypes.util
import hashlib
import os
import sys
import zipfile
from pathlib import Path

class Deflater:
    # zipfile writes an entry in a single call to compress(), followed by flush().
    def __init__(self, library):
        self.library = library
    def compress(self, data):
        if not data:
            return b""
        ctx = self.library.libdeflate_alloc_compressor(12)
        if not ctx:
            raise MemoryError("libdeflate compressor")
        try:
            buf = c.create_string_buffer(len(data))
            n = self.library.libdeflate_deflate_compress(ctx, data, len(data), buf, len(data))
            if not n:
                raise RuntimeError("incompressible entry")
            return buf[:n]
        finally:
            self.library.libdeflate_free_compressor(ctx)
    def flush(self):
        return b""

def digest(z, name):
    with z.open(name) as f:
        h = hashlib.sha256()
        for b in iter(lambda: f.read(1024*1024), b''):
            h.update(b)
        return h.digest()

def run(apk):
    name = ctypes.util.find_library("deflate")
    if not name:
        print("libdeflate unavailable, keeping aapt compression")
        return
    lib = c.CDLL(name)
    lib.libdeflate_alloc_compressor.restype = c.c_void_p
    lib.libdeflate_deflate_compress.argtypes = [c.c_void_p, c.c_char_p, c.c_size_t, c.c_void_p, c.c_size_t]
    lib.libdeflate_deflate_compress.restype = c.c_size_t
    lib.libdeflate_free_compressor.argtypes = [c.c_void_p]
    lib.libdeflate_free_compressor.restype = None
    tmp = apk.with_suffix(".repacked")
    with zipfile.ZipFile(apk) as orig, zipfile.ZipFile(tmp, "w") as out:
        for item in orig.infolist():
            payload = orig.read(item)
            with out.open(item, "w") as stream:
                if item.compress_type==zipfile.ZIP_DEFLATED and len(payload)>262144:
                    stream._compressor = Deflater(lib)
                stream.write(payload)
            del payload
    with zipfile.ZipFile(apk) as orig, zipfile.ZipFile(tmp) as test:
        if orig.namelist()!=test.namelist() or any(digest(orig,k)!=digest(test,k) for k in orig.namelist()):
            raise ValueError("changed APK data")
    saved=apk.stat().st_size-tmp.stat().st_size
    if saved>0:
        os.replace(tmp,apk)
        print("Verified lossless APK compression, saved",saved,"bytes")
    else:
        tmp.unlink()
if __name__=="__main__":
    run(Path(sys.argv[1]))
