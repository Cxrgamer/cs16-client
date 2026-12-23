#!/usr/bin/env bash
# Host x86_64 Linux: exercise the real stage2 VM code, not a model of it.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
upstream="$root/3rdparty/amxmodx"
mm="$root/3rdparty/metamod-r-fwgs/metamod"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp -a "$upstream/amxmodx" "$upstream/public" "$upstream/third_party" "$tmp/"
git -C "$tmp" init -q
git -C "$tmp" apply "$root/cmake/amxx110/android-stage2.patch"
g++ -std=gnu++17 -O2 -ffunction-sections -fdata-sections -fno-strict-aliasing \
  -Wno-register -D_LINUX -DLINUX -DPOSIX -DHAVE_STDINT_H -DHAVE_I64 \
  -DAMX_NOPROPLIST -DPAWN_CELL_SIZE=32 -DCS16_PORTABLE_VM -D_vsnprintf=vsnprintf \
  -I"$tmp/amxmodx" -I"$tmp/public" -I"$tmp/public/sdk" -I"$tmp/public/amtl" \
  -I"$tmp/public/amtl/amtl" -I"$tmp/third_party/hashing" -I"$tmp/third_party/utf8rewind" \
  -I"$mm/src" -I"$mm/include/common" -I"$mm/include/engine" -I"$mm/include/dlls" \
  -I"$mm/include/game_shared" -I"$mm/include/pm_shared" -I"$mm/include/public" \
  -I"$root/3rdparty/metamod-r-fwgs/public" \
  "$tmp/amxmodx/amx.cpp" "$root/cmake/amxx110/vm-smoke.cpp" -Wl,--gc-sections -o "$tmp/vm"
"$tmp/vm"
