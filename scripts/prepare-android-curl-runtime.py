"""Prepare the pinned ARM64 Python/curl runtime; no global Python installation changes."""
import hashlib
import io
import posixpath
from pathlib import Path
import stat
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
REVISION = "76ed1bf9eb6ed2e6858ed88a4ccfbb8a35f292d7"
BASE = f"https://raw.githubusercontent.com/yausername/youtubedl-android/{REVISION}/library/src/main/jniLibs/arm64-v8a"
HASHES = {
    "libpython.so": "4f8d78ede7fc26e96e99342dd83ce42d32c9b4d0806bc9a99ff7151396269b25",
    "libpython.zip.so": "ba25042d4e66969ce9c14dae6fbca1f4f694fa190330d09b1eb0ef3108d40482",
}


def prepare():
    cache = ROOT / "third_party/android-curl-runtime" / REVISION
    output = ROOT / "android/app/src/main/jniLibs/arm64-v8a"
    cache.mkdir(parents=True, exist_ok=True)
    output.mkdir(parents=True, exist_ok=True)
    for name, expected in HASHES.items():
        path = cache / name
        if not path.exists():
            with urllib.request.urlopen(f"{BASE}/{name}", timeout=60) as response:
                data = response.read()
            if hashlib.sha256(data).hexdigest() != expected:
                raise ValueError(f"Upstream checksum mismatch: {name}")
            path.write_bytes(data)
        if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
            raise ValueError(f"Cached checksum mismatch: {name}")

    # Preserve the existing ABI-stable crypto extension used by encrypted HLS.
    stock_hash = "579b5fb480892b1abc2b218c2089699d52759cc8d7ba256bf876453f0365faef"
    stock = cache / "library-0.18.1.aar"
    if not stock.exists():
        gradle_cache = Path.home() / ".gradle/caches/modules-2/files-2.1/io.github.junkfood02.youtubedl-android/library/0.18.1"
        candidates = list(gradle_cache.glob("*/library-0.18.1.aar"))
        if candidates:
            data = candidates[0].read_bytes()
        else:
            url = "https://repo.maven.apache.org/maven2/io/github/junkfood02/youtubedl-android/library/0.18.1/library-0.18.1.aar"
            with urllib.request.urlopen(url, timeout=60) as response:
                data = response.read()
        if hashlib.sha256(data).hexdigest() != stock_hash:
            raise ValueError("Stock runtime checksum mismatch")
        stock.write_bytes(data)
    if hashlib.sha256(stock.read_bytes()).hexdigest() != stock_hash:
        raise ValueError("Cached stock runtime checksum mismatch")

    with zipfile.ZipFile(cache / "libpython.zip.so") as source:
        def read_file(name, visited=()):
            if name in visited or name.startswith("/") or ".." in name.split("/"):
                raise ValueError(f"Unsafe archive link: {name}")
            entry = source.getinfo(name)
            data = source.read(entry)
            if stat.S_ISLNK(entry.external_attr >> 16):
                target = posixpath.normpath(posixpath.join(posixpath.dirname(name), data.decode()))
                return read_file(target, (*visited, name))
            return data

        # The existing AAR unzipper does not preserve symlinks. Materialize library
        # aliases, and retain the certificate location expected by its Java bridge.
        temporary = output / "libpython.zip.so.new"
        with zipfile.ZipFile(temporary, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as dest:
            for entry in sorted(source.infolist(), key=lambda item: item.filename):
                name = entry.filename
                if entry.is_dir() or "__pycache__" in name or name.endswith((".pyc", ".pyo")):
                    continue
                # Avoid shadowing Android's liblzma; terminfo is a directory alias.
                if name in ("usr/lib/liblzma.so", "usr/lib/terminfo", "usr/etc/tls/cert.pem"):
                    continue
                info = zipfile.ZipInfo(name, (2026, 9, 16, 0, 0, 0))
                info.external_attr = (stat.S_IFREG | 0o644) << 16
                info.compress_type = zipfile.ZIP_DEFLATED
                dest.writestr(info, read_file(name))
            with zipfile.ZipFile(stock) as aar:
                with zipfile.ZipFile(io.BytesIO(aar.read("jni/arm64-v8a/libpython.zip.so"))) as old:
                    for entry in sorted(old.infolist(), key=lambda item: item.filename):
                        if "/site-packages/Cryptodome/" not in entry.filename or entry.is_dir():
                            continue
                        if "__pycache__" in entry.filename or entry.filename.endswith((".pyc", ".pyo")):
                            continue
                        name = entry.filename.replace("python3.12/", "python3.14/")
                        info = zipfile.ZipInfo(name, (2026, 9, 16, 0, 0, 0))
                        info.external_attr = (stat.S_IFREG | 0o644) << 16
                        info.compress_type = zipfile.ZIP_DEFLATED
                        dest.writestr(info, old.read(entry))
            cert = read_file("usr/lib/python3.14/site-packages/certifi/cacert.pem")
            info = zipfile.ZipInfo("usr/etc/tls/cert.pem", (2026, 9, 16, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            dest.writestr(info, cert)
        temporary.replace(output / "libpython.zip.so")
    (output / "libpython.so").write_bytes((cache / "libpython.so").read_bytes())
    for name in HASHES:
        path = output / name
        print(f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {path}")


if __name__ == "__main__":
    prepare()
