"""Validate the two Metamod-R (FWGS) ELF files before testing an APK on a device."""
import pathlib
import re
import subprocess
import sys

EXPORTS = {
    "GiveFnptrsToDll", "GetEntityAPI", "GetEntityAPI2",
    "GetNewDLLFunctions", "Server_GetPhysicsInterface",
    "Server_GetBlendingInterface",
}
ALLOWED_NEEDED = {"libc.so", "libdl.so", "libm.so"}


def verify(readelf, library, klass, machine, filename):
    path = pathlib.Path(library)
    if path.name != filename:
        raise SystemExit(f"Unexpected library name: {path}")
    data = subprocess.check_output(
        [readelf, "-h", "-l", "-d", "-n", "--dyn-syms", "--wide", str(path)],
        text=True,
    )
    assert re.search(r"Class:\s+" + klass + r"\b", data), path
    assert re.search(r"Machine:\s+" + machine + r"\b", data), path
    # Android .note.android.ident begins with the little-endian API level.
    assert re.search(r"description data: 15 00 00 00\b", data), path
    needed = set(re.findall(r"Shared library: \[(.*?)\]", data))
    assert needed <= ALLOWED_NEEDED, (path, needed)
    for name in EXPORTS:
        assert re.search(r"\bGLOBAL\s+DEFAULT\s+\d+\s+" + name + r"\s*$", data, re.M), (path, name)
    loads = [line for line in data.splitlines() if line.strip().startswith("LOAD ")]
    assert loads and all(int(line.split()[-1], 16) >= 16384 for line in loads), path
    print(f"PASS: {path.name}: {machine}, API 21, 16 KiB alignment, {len(EXPORTS)} exports")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit("Usage: verify-android.py <llvm-readelf> <arm64 .so> <armv7 .so>")
    verify(sys.argv[1], sys.argv[2], "ELF64", "AArch64", "libmetamod_android_arm64.so")
    verify(sys.argv[1], sys.argv[3], "ELF32", "ARM", "libmetamod_android_armv7l.so")
