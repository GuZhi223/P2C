"""Small offline sanity check for a P2C Debug APK.

This script only reads the ZIP/APK and DEX names. It does not install or
execute the package.
"""
from __future__ import annotations

import hashlib
import sys
import zipfile
from pathlib import Path


def main() -> int:
    if len(sys.argv) != 2:
        print("usage: python scripts/check_apk.py path/to/app-debug.apk")
        return 2
    apk = Path(sys.argv[1]).resolve()
    if not apk.is_file():
        print(f"missing APK: {apk}")
        return 2
    with zipfile.ZipFile(apk) as archive:
        names = set(archive.namelist())
        entry = archive.read("assets/xposed_init").decode("utf-8").strip()
        if entry != "io.github.p2c.HostHook":
            raise SystemExit(f"unexpected xposed entry: {entry!r}")
        if not any(name.startswith("classes") and name.endswith(".dex") for name in names):
            raise SystemExit("APK contains no DEX file")
    print(f"OK {apk.name} {apk.stat().st_size} bytes")
    print(hashlib.sha256(apk.read_bytes()).hexdigest())
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
