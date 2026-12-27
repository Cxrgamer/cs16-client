"""Verify API level, architecture, native dependencies and Metamod exports."""
import pathlib
import re
import subprocess
import sys

def verify(readelf, path, klass, machine, suffix):
    path = pathlib.Path(path)
    stem = path.name.removesuffix(f"_android_{suffix}.so")
    assert path.name == f"{stem}_android_{suffix}.so" and stem in {
        "libamxmodx", "libamxx_cstrike", "libamxx_engine", "libamxx_fakemeta", "libamxx_fun",
        "libamxx_hamsandwich", "libamxx_nvault", "libamxx_csx",
        "libamxx_json", "libamxx_sockets", "libamxx_geoip", "libamxx_sqlite", "libamxx_regex"
    }, path
    data = subprocess.check_output([readelf, "-h", "-l", "-d", "-n", "--dyn-syms", "--wide", str(path)], text=True)
    assert re.search(r"Class:\s+" + klass + r"\b", data)
    assert re.search(r"Machine:\s+" + machine + r"\b", data)
    assert re.search(r"description data: 15 00 00 00\b", data), "API != 21"
    needed = set(re.findall(r"Shared library: \[(.*?)\]", data))
    assert needed <= {"libc.so", "libdl.so", "libm.so", "libz.so"}, needed
    exports = []
    if stem in {"libamxmodx", "libamxx_cstrike", "libamxx_engine", "libamxx_fakemeta", "libamxx_fun",
                "libamxx_hamsandwich", "libamxx_csx",
                "libamxx_sqlite", "libamxx_geoip"}:
        exports += ["Meta_Query", "Meta_Attach", "Meta_Detach", "GiveFnptrsToDll"]
    if stem != "libamxmodx":
        exports += ["AMXX_Query", "AMXX_Attach", "AMXX_Detach"]
    for name in exports:
        assert re.search(r"\bGLOBAL\s+DEFAULT\s+\d+\s+"+name+r"\s*$", data, re.M), name
    loads = [line for line in data.splitlines() if line.strip().startswith("LOAD ")]
    assert loads and all(int(line.split()[-1], 16) >= 16384 for line in loads)
    print(f"PASS: {path.name}, {machine}, API 21, 16 KiB alignment, required exports")

if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit("Usage: verify-android.py <llvm-readelf> <arm64 .so> <armv7 .so>")
    verify(sys.argv[1], sys.argv[2], "ELF64", "AArch64", "arm64")
    verify(sys.argv[1], sys.argv[3], "ELF32", "ARM", "armv7l")
