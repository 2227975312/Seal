"""Verify Seal's ABI and 16 KiB ELF alignment requirements without an NDK."""

import argparse
import io
import struct
from pathlib import Path
from zipfile import ZipFile


def check_elf(data, abi):
    if data[:6] != b"\x7fELF\x02\x01":
        return "expected little-endian ELF64"
    machine = struct.unpack_from("<H", data, 18)[0]
    if machine != {"arm64-v8a": 183, "x86_64": 62}[abi]:
        return f"unexpected machine {machine}"
    start = struct.unpack_from("<Q", data, 32)[0]
    size, count = struct.unpack_from("<HH", data, 54)
    loads = 0
    for i in range(count):
        kind, _, offset, addr, _, _, _, align = struct.unpack_from(
            "<IIQQQQQQ", data, start + size * i
        )
        if kind == 1:
            loads += 1
            if align < 16384 or (offset - addr) % 16384:
                return f"PT_LOAD not 16 KiB aligned (align={align})"
    if not loads:
        return "no PT_LOAD segment"


def check_apk(path, variant):
    expected = {"arm64-v8a"}
    if variant == "debug":
        expected.add("x86_64")
    archives = {"libaria2c.zip.so", "libffmpeg.zip.so", "libpython.zip.so"}
    required = archives | {
        "libaria2c.so", "libffmpeg.so", "libffprobe.so", "libpython.so", "libmmkv.so", "libqjs.so",
    }
    errors = []
    with ZipFile(path) as apk:
        libs = [n for n in apk.namelist() if n.startswith("lib/") and n.endswith(".so")]
        actual = {n.split("/")[1] for n in libs}
        if actual != expected:
            errors.append(f"ABIs {sorted(actual)}, expected {sorted(expected)}")
        for abi in sorted(expected):
            files = {Path(n).name for n in libs if n.startswith(f"lib/{abi}/")}
            if required - files:
                errors.append(f"{abi} missing {sorted(required - files)}")
            for name in sorted(files):
                data = apk.read(f"lib/{abi}/{name}")
                # youtubedl-android also packages data archives with a .so suffix.
                if name in archives:
                    with ZipFile(io.BytesIO(data)) as payload:
                        for entry in payload.infolist():
                            with payload.open(entry) as member:
                                if member.read(4) != b"\x7fELF":
                                    continue
                                error = check_elf(b"\x7fELF" + member.read(), abi)
                                if error:
                                    errors.append(f"{abi}/{name}/{entry.filename}: {error}")
                    continue
                error = check_elf(data, abi)
                if error:
                    errors.append(f"{abi}/{name}: {error}")
            print(f"{abi}: {len(files)} native entries")
    if errors:
        raise SystemExit("\n".join(errors))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("variant", choices=["release", "debug"])
    parser.add_argument("apk", type=Path)
    args = parser.parse_args()
    check_apk(args.apk, args.variant)
