#!/usr/bin/env bash
# Linux x86_64, with CMake 3.22+, Ninja, g++ and Git.
set -euo pipefail
[[ $(uname -m) == x86_64 && $(uname -s) == Linux ]]
root=$(cd "$(dirname "$0")/../.." && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
ln -s "$root/3rdparty" "$tmp/3rdparty"
ln -s "$root/public" "$tmp/public"
cat >"$tmp/CMakeLists.txt" <<CMAKE
cmake_minimum_required(VERSION 3.22)
project(metamod-r-host-smoke C CXX)
include("$root/cmake/LibraryNaming.cmake")
set(BUILD_AMXX110_STAGE2 ON)
add_subdirectory("$root/cmake/metamod-r" metamod)
CMAKE
cmake -S "$tmp" -B "$tmp/build" -G Ninja -DCMAKE_BUILD_TYPE=Release
cmake --build "$tmp/build" -j4
base="$tmp/build/metamod/ported/metamod"
inc=(-I"$base/include/engine" -I"$base/include/common" -I"$base/include/dlls"
     -I"$base/include/pm_shared" -I"$base/include/public" -I"$base/include/game_shared"
     -I"$base/src")
src="$root/cmake/metamod-r/host-smoke.cpp"
mkdir -p "$tmp/libs/missing"
g++ -std=gnu++17 -D_LINUX -DCS16_TEST_GAME -fPIC -shared "${inc[@]}" "$src" -o "$tmp/libs/libcs_amd64.so"
g++ -std=gnu++17 -D_LINUX -DCS16_TEST_PLUGIN -fPIC -shared "${inc[@]}" "$src" -o "$tmp/libs/stage1_plugin.so"
g++ -std=gnu++17 -D_LINUX "${inc[@]}" "$src" -ldl -o "$tmp/smoke"
"$tmp/smoke" "$tmp/build/metamod/metamod_amd64.so" "$tmp/libs" | tee "$tmp/test.log"
if grep -q 'ERROR:' "$tmp/test.log"; then exit 1; fi
# The dummy plugin tests startup attach ordering, not AMXX itself.
cp "$tmp/libs/stage1_plugin.so" "$tmp/libs/libamxmodx_amd64.so"
"$tmp/smoke" "$tmp/build/metamod/metamod_amd64.so" "$tmp/libs" amxx | tee "$tmp/auto.log"
grep -q 'PASS: opt-in bundled startup plugin callback chain' "$tmp/auto.log"
if grep -q 'ERROR:' "$tmp/auto.log"; then exit 1; fi
"$tmp/smoke" "$tmp/build/metamod/metamod_amd64.so" "$tmp/libs/missing" fail
