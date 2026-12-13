"""Rebuild WebP for 16 KiB Android devices (youtubedl-android issue 365)."""

import hashlib
import io
import subprocess
import sys
import tarfile
from pathlib import Path
from urllib.request import urlopen
from zipfile import ZIP_DEFLATED, ZipFile

from check_apk import check_elf

VERSION = "1.6.0"
SHA256 = "e4ab7009bf0629fd11982d4c2aa83964cf244cffba7347ecd39019a9e38c4564"
ABIS = ("arm64-v8a", "x86_64")
LIBS = ("sharpyuv", "webp", "webpdecoder", "webpdemux", "webpmux")


def build(ndk, work):
    archive = work / "libwebp.tar.gz"
    if not archive.exists():
        url = f"https://storage.googleapis.com/downloads.webmproject.org/releases/webp/libwebp-{VERSION}.tar.gz"
        with urlopen(url, timeout=90) as response:
            archive.write_bytes(response.read())
    if hashlib.sha256(archive.read_bytes()).hexdigest() != SHA256:
        raise ValueError(f"Invalid libwebp archive: {archive}")
    source = work / f"libwebp-{VERSION}"
    with tarfile.open(archive) as tar:
        tar.extractall(work, filter="data")
    for abi in ABIS:
        out = work / abi
        subprocess.run([
            "cmake", "-S", source, "-B", out, "-G", "Ninja",
            f"-DCMAKE_TOOLCHAIN_FILE={ndk}/build/cmake/android.toolchain.cmake",
            f"-DANDROID_ABI={abi}", "-DANDROID_PLATFORM=android-24",
            "-DCMAKE_POLICY_VERSION_MINIMUM=3.5", "-DCMAKE_BUILD_TYPE=Release",
            "-DBUILD_SHARED_LIBS=ON", "-DWEBP_BUILD_EXTRAS=OFF",
            "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-s,-z,max-page-size=16384",
        ], check=True)
        subprocess.run([
            "cmake", "--build", out, "--parallel", "3", "--target",
            "webp", "webpdecoder", "webpdemux", "libwebpmux",
        ], check=True)


def replace_webp(data, folder):
    replacements = {f"usr/lib/lib{x}.so": folder / f"lib{x}.so" for x in LIBS}
    result = io.BytesIO()
    with ZipFile(io.BytesIO(data)) as src, ZipFile(result, "w") as dst:
        for entry in src.infolist():
            replacement = replacements.pop(entry.filename, None)
            if replacement:
                content = replacement.read_bytes()
                error = check_elf(content, folder.name)
                if error:
                    raise ValueError(f"{replacement}: {error}")
            else:
                content = src.read(entry)
            dst.writestr(entry, content)
    if replacements:
        raise ValueError(f"Unexpected FFmpeg archive layout: {list(replacements)}")
    return result.getvalue()


def patch(ndk, work, original, output):
    work.mkdir(parents=True, exist_ok=True)
    build(ndk, work)
    output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(original) as src, ZipFile(output, "w") as dst:
        for entry in src.infolist():
            name = entry.filename
            if name.startswith("jni/") and name.split("/")[1] not in ABIS:
                continue
            data = src.read(entry)
            if name.endswith("/libffmpeg.zip.so"):
                data = replace_webp(data, work / name.split("/")[1])
            dst.writestr(entry, data)
        for doc in ("COPYING", "PATENTS"):
            data = (work / f"libwebp-{VERSION}" / doc).read_bytes()
            dst.writestr(f"assets/licenses/libwebp/{doc}", data, ZIP_DEFLATED)


if __name__ == "__main__":
    patch(*map(Path, sys.argv[1:]))
