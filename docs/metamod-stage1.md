# Android native Metamod-P — experimental stage 1

This branch is deliberately opt-in at launch. It builds Metamod-P from its
pinned [Velaron source](https://github.com/Velaron/metamod-p/tree/43a86cb651285e77b4b5cf3457d8ae2fec3f1c32)
with a build-directory-only port derived from
[Cxrgamer/cs16-amxx-android](https://github.com/Cxrgamer/cs16-amxx-android).
The `-dll @metamod` approach follows Nexora, but does not use APK repacking
or substitute Metamod-R/FWGS for Metamod-P.

* Android ARM64 and ARMv7, existing minSdk 21, NDK r28c; x86 remains unchanged.
* Existing Xash master (`3e063c8d958c78ddca744d532b3169796658c8cc`) already
  supports the alias and native library lookup. No Xash patch required.
* ReGameDLL and YaPB retain the original submodule pins. Native Metamod
  loads the APK's matching `libcs_android_arm64.so` or
  `libcs_android_armv7l.so` from `XASH3D_GAMELIBDIR`, without guessing
  paths in writable storage. It uses `/dev/null` as its plugins list and
  skips old Metamod configuration, so no AMXX or other plugins autoload.
* Metamod and YaPB are separate launch modes in stage 1; do not combine
  `-dll @metamod` and `-dll @yapb`. Existing default and YaPB modes and
  Condition Zero are unaffected by the opt-in (CZero ignores the new alias).
* `BUILD_METAMOD_STAGE1=OFF` excludes the library at build time. No workflow
  changes or copying of a library into the installed APK are needed.

## Build/inspect

Initialize submodules recursively and use the existing Android Gradle build.
For a native build, configure CMake with the NDK toolchain, API 21 and
`ANDROID_ABI=arm64-v8a` or `armeabi-v7a`, then build target `metamod`.
Pass the generated files and the NDK's `llvm-readelf` to
`python3 cmake/metamod/verify-android.py`. It checks architecture, minimum API,
library dependencies, six required exported functions and 16 KiB alignment.

Before merging, also inspect the normal APK artifact: it must contain
`lib/arm64-v8a/libmetamod_android_arm64.so` and
`lib/armeabi-v7a/libmetamod_android_armv7l.so`, the existing ReGameDLL/YaPB
libraries, and the usual assets.

## Device acceptance (both ABIs)

1. Install branch client APK and existing Xash master. Launch with YaPB off,
   replacing any existing `-dll` argument with `-dll @metamod`:
   `-dev 2 -log -dll @metamod`.
2. Start a local map such as de_dust2. Check the log for
   `CS16 stage 1: using ...libcs_android_...`, Metamod-P version, zero plugins,
   and physics API v6. There must be no missing worldspawn/entity errors.
   Check `meta version`, `meta list`, `meta game`, map change, disconnect,
   reconnect, teams, buy/shoot, original bots, exit and relaunch.
3. Remove the alias; test the usual default ReGameDLL and `-dll @yapb`
   independently. Test CZero if installed and online servers of both protocols,
   server cache, input, recoil, interpolation, menus and loading cancellation.
4. Do not enable AMXX, Fakemeta, Ham Sandwich or YaPB as a Metamod plugin yet.

Native compilation/export checks are not a device test. In particular Android
cross-package loader namespace behavior, the real game callback chain,
map entity spawning, repeated loads and save/restore (legacy callback name
resolution/32-bit ReGameDLL save format) need runtime verification. Save/restore
is not certified by this stage. Keep the experimental branch unmerged until
device acceptance passes.
