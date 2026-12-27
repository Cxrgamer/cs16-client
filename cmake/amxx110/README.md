# AMX Mod X 1.10 — Android stage 2 (experimental core)

Base: `experimental/metamod-r-stage1`, commit
`cde5e3f7ed3090fbae79ca68c172f81ee7ef4f23`.
Pinned source: official AlliedModders AMXX 1.10.0
`b15db3841d5d2b68250a04f9e2d95eaa357765a7`, recursively including
AMTL `bee3fc51a95a6aab4143779316353ed64531fbf3`. Version is displayed
as `1.10.0-android-stage2`, not an upstream official release binary.

## Build and opt-in

The existing Android CMake build packages `libamxmodx_android_arm64.so`
and `libamxmodx_android_armv7l.so` alongside the existing libraries.
No repack, byte patch, workflow edit, or Xash change is required.
The native code requires API 21 and uses the existing ABI naming rules.
A recursive checkout is required. Set `BUILD_AMXX110_STAGE2=OFF` at
CMake configure time for a stage-1-only binary.

In the CS16Client launcher arguments, use:

    -dll @metamod -amxx -console -log

Then create a local server (e.g. `map de_dust2`), and run:

    meta list
    amxx version
    amxx modules
    amxx plugins

Expect AMX Mod X 1.10.0-android-stage2 under Metamod-FWGS 5:13. Native
modules Fun, Engine, CStrike, CSX, Fakemeta, Ham Sandwich and nVault are bundled, and plugins start with an empty list on
a clean installation. If there is a pre-existing AMXX config, it is not
overwritten. Back it up and temporarily comment out existing plugin entries
before the first trial, especially plugins using modules or private data.

`-dll @metamod` without `-amxx` retains the tested stage-1 loading
path. Removing both flags retains the usual original launcher path.
AMXX runs only on the local server, not on remote multiplayer servers.

## Configuration and sample plugin

The core creates missing directories and empty/comment-only configs in
the actual Metamod game directory:

* `cstrike/addons/amxmodx/configs/plugins.ini` — Pawn scripts only.
* `cstrike/addons/amxmodx/configs/modules.ini` — native modules: uncomment the modules you need (`fun`, `engine`, `fakemeta`, `cstrike`, `csx`, `hamsandwich`, `nvault`, `json`, `sockets`, `geoip`, `sqlite`, `regex`) for explicit startup loading. An existing file is never overwritten, so add new lines by hand (plugins that include them also load them automatically).
* `cstrike/addons/amxmodx/plugins/` — compiled 32-bit-cell `.amxx` files.
* `cstrike/addons/amxmodx/logs/` — plugin logs.

The Metamod plugin list remains disabled (`/dev/null`); a single bundled
AMXX core is loaded from the APK's native library directory at PT_STARTUP
only when requested. The native handle is retained until Metamod unloads
so the engine can remove registered cvars/commands first.
Compile `core-smoke.sma` with a conventional AMXX 1.10 compiler, put
`core-smoke.amxx` in plugins, add `core-smoke.amxx` to plugins.ini,
restart the local server, and execute `amxx_core_smoke`. Expect
plugin_init, task, sum=40 and float=20.0, and plugin_end on map change.
Do not enable the upstream default admin/statistics suite until dependencies
are ported. Missing default language files or common.games gamedata may
produce warnings; desktop gamedata signatures are not valid Android offsets.

## Engine module

Compile `engine-smoke.sma`, add `engine-smoke.amxx` to plugins.ini, start an
offline local server, join a team and run `amxx_engine_smoke` (it switches to
third person and removes your weapons on purpose). Then use the flashlight,
drop and pick up a weapon, shoot, and run `amxx_engine_report`, which restores
camera and lights. Repeat after a map change.

Differences from upstream in this port:

* `set_lights` watches the light style with a Metamod engine hook; upstream
  patches x86 machine code, which cannot work on ARM. Light changes made by
  other native modules directly through the engine are not observed.
* Literal class names use `ALLOC_STRING` instead of `MAKE_STRING`: a 32-bit
  `string_t` cannot reach a module literal that is more than 2 GiB from the
  string pool. This also applies to Fun `strip_user_weapons`.
* Camera and precache state are reset on every map change.

## CStrike module

Differences from upstream in this port:

* It only works with the bundled ReGameDLL: the ReGameDLL API hook chains
  replace upstream's x86 detours and memory signatures.
* Private field offsets are computed by the compiler from the game classes of
  the same build (`cstrike/cs16_offsets.cpp`), for both ARM ABIs. The i386
  offsets in gamedata are not used, so module and game must come from the same
  build. An unknown field is reported as an error instead of being guessed.
  A few `CHostage` offsets are 4 bytes lower than in the PC gamedata; the
  compiled layout is the one that counts.
* Upstream wrote a pointer into the `m_szAnimExtention` character array; the
  port copies the string.
* `cs_set_user_model` with `update_index` looks the model up with
  `MODEL_INDEX`, and Xash resends userinfo by itself.

CSX (statistics) is a separate module, described below.

To test it, compile `cstrike-smoke.sma`, add `cstrike-smoke.amxx` to
plugins.ini and start an offline server without bots on a hostage map
(`map cs_office`), so that hostage models are precached. Join a team and run
`amxx_cstrike_smoke` (it changes your money, weapons and model and respawns
you), buy armor or a weapon, then run `amxx_cstrike_report`. Every check should
say PASS; `info` lines only print raw values. It passes against the real
ReGameDLL with a simulated engine on x86_64, compiles for both ARM ABIs and
passed on an ARM64 device.

## Fakemeta module

Plugins see the same natives and forwards, with these differences:

* Everything upstream passed to a plugin as a raw address (trace results,
  `KeyValueData`, entity states, user commands, client data, info buffers,
  visibility sets) is now a typed 32-bit handle (`fakemeta/fm_handles.h`).
  Wrong, expired or made-up handles raise a native error. A handle received in
  a forward is only meant to be used during that forward.
* `free_tr2` and `free_kvd` only accept what `create_tr2` / `create_kvd` made.
* `get_pdata_*` / `set_pdata_*` keep taking PC offsets (including the Linux
  difference). `fakemeta/pdata_map.cpp` translates them to the fields of the
  ReGameDLL in the same APK; unknown offsets, or a number read of a pointer
  field, raise an error. Accesses never go past the field.
* `get_ent_data*` / `get_gamerules_*` are translated the same way by class and
  member name. Members that hold raw addresses (pointer, function, structure,
  class) are not available.
* `find_ent_data_info` and `find_gamerules_info` still return the PC offset,
  which is what `get_pdata_*` expects.
* The pdata table is generated: after moving the ReGameDLL or AMXX pins, run
  `fakemeta/gen_pdata_map.py` again (950 of 955 gamedata fields exist today).
* Ham Sandwich takes its trace and `KeyValueData` handles from the same table
  (`fakemeta/fm_share.h`), so `get_tr2` / `get_kvd` work inside Ham hooks.

To test it, compile `fakemeta-smoke.sma`, add `fakemeta-smoke.amxx` to
plugins.ini, join a team and run `amxx_fm_smoke` (it gives you an AK-47), fire
a few shots and run `amxx_fm_report`. It passes against the real ReGameDLL with
a simulated engine, compiles for both ARM ABIs and passed on an ARM64 device.

## Ham Sandwich module

Upstream writes x86 code at run time for every hook. Here (`hamsandwich/`)
each function has an ordinary C++ thunk, built with the ReGameDLL headers and
flags, and that thunk is written into the class's vtable slot. Slots and
signatures therefore always match the game library in the same APK; no
gamedata file is read. The 118 functions of AMXX's cstrike gamedata that are
virtual here land on the same slots as its Linux values.

Plugins see the same natives, with these differences:

* `Ham_StartSneaking` / `Ham_StopSneaking` are not available (not virtual in
  ReGameDLL), and functions of other mods report "not configured".
* A function is only accepted on the classes that have it (player, monster or
  weapon functions), instead of hooking an unrelated vtable slot.
* Hook and ItemInfo handles are numbers, not addresses. Trace and
  `KeyValueData` handles are Fakemeta's when it is loaded.
* `get_pdata_cbase` / `set_pdata_cbase` take PC offsets and are translated
  like Fakemeta's pdata natives.
* `GetHamReturnEntity` returns the entity (upstream returned garbage) and
  `SetHamParamTraceResult` replaces the trace (upstream corrupted it).
* As on PC, the last forward that runs (post ones included) decides whether a
  value set with `SetHamReturn*` is used.

To test it, compile `ham-smoke.sma`, add `ham-smoke.amxx` to plugins.ini, join
a team and run `amxx_ham_smoke`, attack with the knife and run
`amxx_ham_report` (it kills you). It passes against the real ReGameDLL with a
simulated engine, compiles for both ARM ABIs and passed on an ARM64 phone
(2026-12-26). Hooks for the game's own CZ bots (`specialbot`) are untested.

## Core features used by most mods

`core2-smoke.sma` checks these (console: `amxx_core_smoke`, then `yb add`,
`yb kick`, `amxx_core_report`).

* `register_native` style 1 and `param_convert`. The arrays and strings of the
  caller are copied into the handler's heap and only the cells the handler
  changed are written back. The size of the caller's array is unknown, so each
  parameter gets up to half of the remaining room (at most 1024 cells). Every
  plugin gets 8192 extra stack/heap cells (32 KB) for this.
* `hook_cvar_change`, `bind_pcvar_*` and cvar bounds. Xash has no hook for
  cvar writes, so values are compared once per frame, and right after AMXX cvar
  natives and `server_exec`. A console change is seen on the next frame, a value
  changed and restored within one frame is not seen, and bounds correct the
  value after the change instead of blocking it.
* `client_disconnected` and `client_remove` come from the game DLL's
  ClientDisconnect. The drop reason text is always empty.

## CSX module

Statistics natives and forwards (`client_death`, `client_damage`,
`grenade_throw`, `bomb_*`), used by `statsx`, `miscstats` and
`stats_logging`. Ranks are saved to `addons/amxmodx/data/csstats.dat` unless
`core.ini` sets `csstats`. As upstream, bots are ignored unless
`csstats_rankbots 1`.

To test it, add `csx-smoke.amxx` to plugins.ini, join a team, `yb add` a bot
of the other team, run `amxx_csx_smoke`, throw the grenade it gives you and run
`amxx_csx_report`. It passes against the real ReGameDLL with a simulated
engine, together with the three stock statistics plugins.

## JSON, sockets, GeoIP, SQLite and Regex modules

* **sqlite**: add `sqlite` to modules.ini. `sqlx.inc` asks for `mysql` by
  default, which is not ported, so without that line SQL plugins do not load.
  Databases are stored in `addons/amxmodx/data/sqlite3/`. Threaded queries work.
* **regex**: PCRE 8.45 (submodule `3rdparty/pcre1`), UTF-8 enabled, match frames
  on the heap because the game thread's stack is small.
* **geoip**: the database is not shipped. Copy MaxMind's `GeoLite2-Country.mmdb`
  (or `-City`) to `addons/amxmodx/data/`; without it lookups return nothing.
* **sockets**: natives only accept sockets opened by `socket_open`, which now
  returns -1 when a blocking connection fails. A blocking connect or receive
  freezes the game while it waits, as on a PC server.
* **json**: same behaviour as upstream.

To test them, put the five names in modules.ini, add `optional-smoke.amxx` to
plugins.ini and run `amxx_opt_smoke` with a map loaded; 3 seconds later it prints
`checks=N failures=0`. Against the real ReGameDLL with a simulated engine it
passes with 40 checks, including a UDP echo and MaxMind's test database; on a
phone without those two, the extra checks are skipped.

Not ported: **mysql** (needs the MySQL client library) and **orpheu** (third
party, patches x86 code).

## Port design

* `amx.cpp`: 32-bit cells on both ARM ABIs, numeric opcodes, code-relative
  jumps, native-pointer handles instead of truncated native addresses.
  JIT/ASM32 and direct pointer opcodes are not used.
* `CForward.cpp` / `amxmodx.cpp`: full-width C++ forward arguments,
  keeping Pawn numbers and floats 32-bit.
* `natives.cpp`: bounded table of 512 compiled C++ native thunks (styles 0 and 1),
  avoiding x86 codegen and writable/executable runtime trampolines.
* `file.cpp` / `cvars.cpp`: typed opaque handles. Raw pointers via
  ArrayGetStringHandle, GameConfGetAddress or debug trace natives are
  intentionally unavailable. Files use the system filesystem only; GoldSrc
  IFileSystem is not cast to Xash's incompatible VFS. Do not treat this as a
  complete AMXX 1.10 compatibility port.
* Existing ReGameDLL `29594522d2426af66cf18f9e5a0f4b3aee21bd95` and
  YaPB `ba0859654e4e5b35b07873f61373858a4bd28909` pins are unchanged.

## Native module and YaPB gates

Reference ports: Cxrgamer/cs16-amxx-android (5fe5132) supplied the
32-bit-cell pointer/offset direction and Android module research.
Cxrgamer/nexora (6d55dc2) uses a separate 64-bit-cell ARM64 branch;
this stage instead retains conventional 32-bit Pawn bytecode. Its
API-24 NDK build and APK patching method are not reused.

All twelve modules are built against the
matched headers with 32-bit cells, packaged per ABI, and resolved through an
explicit allowlist. Fun and nVault were confirmed loading on an ARM64 device,
and Engine, CStrike, Fakemeta and Ham Sandwich passed their smoke tests there.
See [CLAUDE-HANDOFF.md](CLAUDE-HANDOFF.md).
Next: ReAPI
requires ReGameDLL API checks, not assumptions about ReHLDS.
CSX, JSON, Sockets, GeoIP, SQLite and Regex still need their device tests.

YaPB's normal `-dll @yapb` route remains unchanged. Its optional
AMXX module is restricted to desktop i386 by YaPB's CMake; it is not
an Android module yet. YaPB also exports Meta_Init/Query/Attach/Detach
in src/linkage.cpp, but the stage-1 `@metamod` route wraps ReGameDLL
directly. Concurrent AMXX + YaPB will require loading YaPB as a
separately validated Metamod plugin or an equivalent safe chain, not
stacking conflicting -dll flags. Do not interpret successful YaPB
compilation as runtime coexistence.

## Validation

Local Android NDK r28c native CMake build of the complete cs16-client
target set for API 21 ARM64/ARMv7. Validate both Metamod and AMXX ELFs
using their respective `verify-android.py` scripts. Run:

    bash cmake/amxx110/run-vm-smoke.sh
    bash cmake/metamod-r/run-host-smoke.sh
    bash cmake/amxx110/run-attach-smoke.sh

The VM test executes actual upstream patched interpreter bytecode on
x86_64 with a 32-bit cell, including native registration/reregistration,
relative branch/call/return. The Metamod test uses a dummy startup
plugin; the attach test uses the actual AMXX core and its twelve modules and a
simulated engine (asserts 12 modules, 12 correct).
It intentionally does not exercise real Android runtime or map lifecycle.

Device acceptance is still required: stage-1 map change on both ABIs;
AMXX alone on ARM64 and ARMv7; plugin init/task/end and repeated map
changes (dust2 -> inferno -> dust2); clean server shutdown and subsequent
local server restart; local client connection and remote 48/49 server
regression without AMXX; bots in normal and future joint configuration;
crash/log review. No main/master merge until these gates pass.
