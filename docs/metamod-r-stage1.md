# Native Android Metamod-R (FWGS port), stage 1

This experiment starts from cs16-client main 72097a399946a6671218d1e28c1394832436a74f,
not the previous experimental Metamod-P branch. No changes to Xash master
(3e063c8d958c78ddca744d532b3169796658c8cc) are required. The engine already
resolves `-dll @metamod` and its APK-native library naming scheme.

## Choice of upstream

* [REHLDS Metamod-R](https://github.com/rehlds/metamod-r/tree/56590c5c70fa95775051888b7fe0a4e285856ebb)
  uses x86 JIT code in callback_jit.cpp and jitasm.h. Direct recompilation on ARM
  is not a portable implementation.
* [FWGS Metamod-FWGS](https://github.com/FWGS/metamod-fwgs/tree/7cb9a6cc94c1b0248080691137a6adfb55a468c2)
  is a genuine Metamod-R-derived port with portable C++ API dispatch,
  Xash physics interface, library suffixes and extended cvar support.
  Pin it with its library-suffix dependency. The embedded version identifies
  itself as **Metamod-FWGS**, interface 5:13, rather than falsely claiming
  to be an unmodified PC Metamod-R release.
* [Nexora](https://github.com/Cxrgamer/nexora/tree/6d55dc293849579e456b019b1ae9a7114c6e9b3e):
  the current android/ci/build-amxx.sh and cs16-client-launcher.patch use
  the FWGS-derived runtime and `-dll @metamod`; the script targets API 24
  and repacks the APK. This experiment preserves API 21, builds in the
  existing client CMake/Gradle pipeline, and does not repack.
* [cs16-amxx-android](https://github.com/Cxrgamer/cs16-amxx-android/tree/5fe513299cc7b30d1dc9f3692395728583ff449e):
  reference for Android dynamic loading, native library paths, entity-spawn
  fallback and static C++ runtime. Its Metamod-P/AMXX 1.8.3 sources are not
  included. **AMXX 1.10 is not built or enabled at this gate.**

## Port details

* CMake compiles the pinned upstream in an isolated build directory, applying
  android-stage1.patch. The existing client, menu, ReGameDLL and YaPB targets
  are unchanged. The new library is included only for Android ARM64/ARMv7.
* Copies the Xash-compatible engine function table, uses pointer-width
  FunctionFromName/NameForFunction, and includes the current physics v6
  voice callback. Negotiates real physics API at the correct time and
  falls back to class exports for entity spawning. Forwards studio blending.
* Uses bionic-compatible dlopen flags, pointer-safe module bounds,
  bounded paths, and rejects missing ReGameDLL instead of intentionally
  crashing. GameDLL remains mapped until Metamod unload (Xash unlinks
  game cvars after GameShutdown). Fixes forced unload leaving stale
  RUNNING plugin callbacks, found by the host smoke test.
* Loads the bundled, ABI-matched `libcs_android_*.so` via
  `XASH3D_GAMELIBDIR`; the previous game's submodule pins and binaries are
  not replaced. No automatic plugin/config loading (plugins list /dev/null).
  Condition Zero ignores the new opt-in alias.
* YaPB retains its existing independent launch path `-dll @yapb`.
  YaPB-as-Metamod-plugin remains a separate future test, not enabled here.
* No change to workflows, minimum SDK, client controls, recoil, networking,
  protocol 48/49, cache or menus.

## Validation

Native CMake with NDK 28.2.13676358, CMake 3.22.6 and Android API 21 compiled
the five targets (metamod, regamedll, yapb, client, menu) for both ARM64 and
ARMv7. Verify the Metamod ELF notes/architecture/exports/dependencies/16 KiB
alignment using `python3 cmake/metamod-r/verify-android.py <llvm-readelf> <arm64.so> <armv7.so>`.
The x86_64 Linux smoke test compiles an original tiny fake engine, fake game
and test-only plugin; it verifies 64-bit function lookup, entity-spawn
fallback, plugin API 5:13 pre/post override, shutdown, and rejection of a
missing game DLL. Run `bash cmake/metamod-r/run-host-smoke.sh` (Linux x86_64,
CMake, Ninja, g++). The test plugin is not packaged.

The Android APK pipeline uses the existing workflow. Verify that it contains
libs `lib/arm64-v8a/libmetamod_android_arm64.so` and
`lib/armeabi-v7a/libmetamod_android_armv7l.so` alongside the existing libraries.
Native ELF and host smoke tests do not establish Android runtime stability.

## Device acceptance before AMXX

1. Install the branch client APK with the existing Xash master, disable YaPB
   in the launcher, replace any prior -dll parameter with
   `-dev 2 -log -dll @metamod`.
2. Create local de_dust2; inspect log for Metamod-FWGS, bundled ReGameDLL,
   'stage 1 ready', and physics API v6. Check `meta version`, `meta list`,
   `meta game`. The list must be empty. Verify map entities, game rules,
   shooting/bots, respawn, map changes, disconnect/relaunch.
3. Test without alias and separately with `-dll @yapb`; compare recoil,
   input, protocols 48/49, server cache and menus. Repeat on both ABIs.
   Android cross-package linker namespace and full game behavior are not
   certified by the host test. Save/restore callback-name resolution is
   a separate test, particularly for ARM64.
4. Only after the above, begin AMX Mod X 1.10: assess 32-bit Pawn cells with
   a pointer-safe interpreter on ARM64, plugin/module ABI, native module
   loading, Ham/Fakemeta vtable and private data offsets, and ReGameDLL
   compatibility. Nexora's 64-bit-cell approach does not guarantee
   compatibility with traditional compiled 32-bit-cell plugins.

Do not merge or advance to AMXX on the strength of compilation alone.
