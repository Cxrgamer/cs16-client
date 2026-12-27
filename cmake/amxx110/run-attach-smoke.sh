#!/usr/bin/env bash
# Linux x86_64; requires CMake 3.22+, Ninja, g++ and zlib development headers.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
ln -s "$root/3rdparty" "$tmp/3rdparty"
ln -s "$root/public" "$tmp/public"
cat >"$tmp/CMakeLists.txt" <<CMAKE
cmake_minimum_required(VERSION 3.22)
project(amxx-attach-smoke)
set(CMAKE_MODULE_PATH "$root/cmake/")
include("$root/cmake/LibraryNaming.cmake")
set(BUILD_AMXX110_STAGE2 ON)
# The CStrike module takes its field offsets from the game target.
set(XASH_COMPAT ON CACHE BOOL "" FORCE)
add_subdirectory("$root/3rdparty/ReGameDLL_CS" regamedll)
add_subdirectory("$root/cmake/metamod-r" metamod-r)
add_subdirectory("$root/cmake/amxx110" amxx110)
CMAKE
cmake -S "$tmp" -B "$tmp/build" -G Ninja -DCMAKE_BUILD_TYPE=Release
cmake --build "$tmp/build" -j4
base="$tmp/build/metamod-r/ported/metamod"
inc=(-I"$base/include/engine" -I"$base/include/common" -I"$base/include/dlls"
     -I"$base/include/pm_shared" -I"$base/include/public" -I"$base/include/game_shared" -I"$base/src")
mkdir -p "$tmp/libs" "$tmp/cstrike/addons/amxmodx/configs"
printf "fun\nengine\nfakemeta\ncstrike\ncsx\nhamsandwich\nnvault\njson\nsockets\ngeoip\nsqlite\nregex\n" > "$tmp/cstrike/addons/amxmodx/configs/modules.ini"
g++ -std=gnu++17 -D_LINUX -DCS16_TEST_GAME -fPIC -shared "${inc[@]}" \
    "$root/cmake/metamod-r/host-smoke.cpp" -o "$tmp/libs/libcs_amd64.so"
g++ -std=gnu++17 -D_LINUX "${inc[@]}" "$root/cmake/amxx110/attach-smoke.cpp" -ldl -o "$tmp/attach"
cp "$tmp/build/amxx110/amxmodx_amd64.so" "$tmp/libs/libamxmodx_amd64.so"
for module in fun engine fakemeta cstrike csx hamsandwich nvault json sockets geoip sqlite regex; do
    cp "$tmp/build/amxx110/amxx_${module}_amd64.so" "$tmp/libs/libamxx_${module}_amd64.so"
done
(cd "$tmp" && ./attach "$tmp/build/metamod-r/metamod_amd64.so" "$tmp/libs") | tee "$tmp/attach.log"
grep -E '12 modules, 12 correct' "$tmp/attach.log"
test -f "$tmp/cstrike/addons/amxmodx/configs/plugins.ini"
test -f "$tmp/cstrike/addons/amxmodx/configs/modules.ini"
echo "PASS: configuration layout created"
