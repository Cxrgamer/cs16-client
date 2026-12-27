# Continuación de AMXX 1.10 en CS16 Android — 23/12/2026

## Estado al 27/12/2026 (leer primero; lo de abajo es el plan original)

- Fun y nVault: cargan en el teléfono (ARM64). Engine: su prueba pasó completa en el teléfono.
- CStrike: portado y su prueba pasó en el teléfono (failures=0).
- Fakemeta: portado y sus pruebas pasaron en el teléfono (failures=0).
- Ham Sandwich: portado (ver README.md, sección "Ham Sandwich module"). `ham-smoke.sma` pasa contra el ReGameDLL real con motor simulado y compila para ARM64 y ARMv7. Su prueba pasó en el teléfono (failures=0). Los hooks de bots CZ (specialbot) no se probaron.
- Núcleo: `register_native` estilo 1, `hook_cvar_change`/`bind_pcvar_*` y `client_disconnected`/`client_remove` portados (README.md, "Core features used by most mods"). `core2-smoke.sma` pasa contra el ReGameDLL real; falta probarlo en el teléfono.
- CSX: portado (README.md, "CSX module"). `csx-smoke.sma` pasa contra el ReGameDLL real junto con statsx, miscstats y stats_logging; falta probarlo en el teléfono.
- JSON, sockets, GeoIP, SQLite y regex: portados (README.md, sección propia). `optional-smoke.sma` pasa (40 comprobaciones, 0 fallos) contra el ReGameDLL real y compila para ARM64 y ARMv7; falta probarlo en el teléfono.
- Fuera del port: mysql (necesita la librería cliente de MySQL) y orpheu (de terceros, parchea código x86).

## Base y restricciones

- Repo: https://github.com/Cxrgamer/cs16-client, rama **experimental/amxx110-stage2**.
- Base funcional en el teléfono del usuario: 4f3656e0b69a2ca9129840c3366a79c792e0e726 (incluye las correcciones de Claude).
- No integrar en main/master hasta validación; no modificar workflows, ni Xash, ni sensibilidad, recoil, registro, interpolación, networking, menús. Mantener minSdk/API 21, arm64-v8a y armeabi-v7a.
- ReGameDLL: 29594522d2426af66cf18f9e5a0f4b3aee21bd95; YaPB: ba0859654e4e5b35b07873f61373858a4bd28909. No reemplazar ni actualizar estos submódulos arbitrariamente.

## Origen exacto del AMXX

Código fuente oficial de AlliedModders, no un binario descargado de Nexora:
https://github.com/alliedmodders/amxmodx/tree/b15db3841d5d2b68250a04f9e2d95eaa357765a7
(submódulo 3rdparty/amxmodx; product.version 1.10.0).
AMTL: https://github.com/alliedmodders/amtl/tree/bee3fc51a95a6aab4143779316353ed64531fbf3.
El nombre "1.10.0-android-stage2" es local, no una versión de release oficial.
Metamod-FWGS: https://github.com/FWGS/metamod-fwgs/tree/7cb9a6cc94c1b0248080691137a6adfb55a468c2,
versión 1.0.0.1 API 5:13 (no es el binario original de Metamod-R de ReHLDS).
Referencias Android: Cxrgamer/cs16-amxx-android (5fe5132) y Cxrgamer/nexora (6d55dc2).
Nexora usa otra adaptación de celdas ARM64 de 64 bits y parcheo APK; aquí se mantienen celdas Pawn de 32 bits en ambos ABI, para bytecode .amxx convencional.

## Estado real

- Capturas ARM64: meta list = AMXX RUN; amxx version = 1.10.0-android-stage2 Normal; 28 plugins Pawn, 12 running. El core anterior tiene cero módulos por diseño.
- Dependencias faltantes: fakemeta, cstrike, engine, hamsandwich, fun. Un plugin distinto falla al abrir archivo (vlhtraining_motd.amxx): revisar existencia, nombre exacto, mayúsculas y permisos. No es un fallo de módulos.
- AMSM advierte sobre bytes UTF-8 195/177 (ñ): revisar su código/plugin y codificación, no desactivar el control global ni modificar Xash.
- Claude corrigió CTextParsers.cpp: índice unsigned i=0 en parse_point[i-1] desbordaba el desplazamiento en ARM64. El parche activo es cmake/amxx110/android-stage2.patch, no la copia de la raíz.
- Nueva etapa: Fun y nVault compilados para ambas ABI/API 21. Prueba de arranque en host con Meta + AMXX reales: 2 modules, 2 correct. No equivale a probar funciones/mapas en Android. No se ha compilado una APK en esta etapa; CMake nativo sí.

## Cómo está integrado

1. CMakeLists.txt agrega cmake/metamod-r y cmake/amxx110 para Android ARM si BUILD_AMXX110_STAGE2 está activo.
2. cmake/amxx110/CMakeLists.txt copia upstream a staging y aplica android-stage2.patch + android-modules.patch. No editar archivos en staging ni cambiar el submódulo sin actualizar parches.
3. cmake/metamod-r/android-stage1.patch carga ReGameDLL desde XASH3D_GAMELIBDIR; argumento -dll @metamod -amxx habilita el core. No requiere parchear APK ni Xash. AMXX es del servidor local; no del servidor remoto.
4. amxmodx/amx.cpp usa intérprete portable, opcodes numéricos, saltos relativos y handles de nativas; PAWN_CELL_SIZE=32 aun en ARM64. CForward.cpp usa intptr_t para punteros de argumentos, nunca transmite punteros raw mediante celdas. natives.cpp usa 512 thunks C++ fijos para register_native estilo 0, no JIT.
5. amxmodx/modules.cpp::LoadModule ahora permite nombres lógicos fun y nvault exclusivamente y resuelve libamxx_<nombre>_android_arm64.so o _android_armv7l.so en XASH3D_GAMELIBDIR. No cargar .so de PC ni desde descargas o rutas de configs. Mantener lista cerrada al portar cada módulo.
6. CModule.cpp::attachMetamod separa las referencias dlopen de ambos gestores y falla si Meta no acepta la librería. public/sdk/amxxmodule.{cpp,h} se adapta a las cabeceras Meta y al layout del core. Los módulos se compilan cada uno con su moduleconfig.h y SDK real, no como stubs. Fun también aparece en meta list (nVault solo en amxx modules).
7. Configs existentes no se pisan. En addons/amxmodx/configs/modules.ini descomentar/agregar fun y nvault o comprobar la autocarga por dependencia. En plugins.ini van exclusivamente .amxx. Durante prueba comentar plugins desconocidos y activar uno a uno.

## Orden de trabajo restante

### A. Puerta de validación de Fun y nVault
- modules/fun/fun.cpp, modules/nvault/{amxxapi,Binary,Journal,NVault}.cpp.
- Ejecutar core-smoke.sma y modules-smoke.sma (compilarlos con amxxpc oficial 1.10, poner .amxx y agregar a plugins.ini). El segundo prueba lectura Fun y persistencia de nVault.
- Probar meta list/amxx modules/amxx plugins, amxx_modules_smoke; 3 cambios de mapa, reinicios, salir y entrar 10 veces, bots y tareas de plugins. Comprobar nuevos errores y tombstones. Repetir en ARMv7 real.
- Revisar CModule::detachModule, detachModules, detachReloadModules, Meta_Detach y MPluginList::unload_all; confirmar que las referencias y callbacks no quedan colgando, incluso si falla AMXX_Attach después de Meta_Attach. Evitar recarga en caliente hasta probarla.
- Verificar distinción entre 32/64 bits en SDK (tagAMX, offset/sizeof), y pruebas de native calls. El smoke de host solo hace attach y registra nativas, no ejecuta un mapa.
- Asegurar empaquetado y extracción de ambas librerías en APK mediante CMake/Gradle existente. Confirmar nombres con unzip -l; no modificar workflow.

### B. Engine
Estado (2026-12-23): portado. Ver "Engine module" en README.md. Compila y pasa en PC x86_64
(motor simulado, tres cambios de mapa, ASan). Falta compilar el APK y probar en Android con
engine-smoke.sma. Ojo para los próximos módulos: MAKE_STRING con literales falla en 64 bits,
CDetour es código x86, y los headers de Metamod-FWGS usan coop_/deathmatch_.
- modules/engine/{amxxapi,engine,entity,forwards,globals}.cpp, módulo como target aparte.
- Revisar edict/entvars, índices, string_t, llamadas de engine y forwards; usar cabeceras Xash/Meta de esta build, comprobar todos los argumentos variádicos de MF_ExecuteForward (intptr_t para punteros de C++, valores Pawn de 32 bits). Verificar funciones obligatorias en engine table y ausencia de supuestos de GoldSrc.
- Probar entity_get/set, create/remove entidad de prueba, trace, touch/think y callbacks al cambiar mapas.

### C. CStrike y CSX
- modules/cstrike/cstrike/ y modules/cstrike/csx/ (cada AMBuilder lista fuentes y dependencias).
- Usar ReGameDLL actual y API exportada si es válida; revisar offsets privados, clases, mensajes y GameRules. No aplicar desplazamientos Linux i386 a ARM64. Extraer layout de clases mediante compilador NDK (record layouts), con idénticos defines y headers del submódulo, o adaptador tipado. Validar símbolos de interfaz y rangos.
- Probar dinero, equipo, munición, armas, eventos, puntuación y estadísticas; no cambiar la lógica/precisión/recoil de ReGameDLL.

### D. Fakemeta
- modules/fakemeta/{fakemeta_amxx,engfunc,dllfunc,forward,pev,glb,pdata,pdata_entities,pdata_gamerules,fm_tr,fm_tr2}.cpp.
- Separar natives seguros de engine/pev/trace/forward de ptrs crudos y accesos pdata. Usar handles tipados para trace/objetos, no (cell)ptr. Auditar todas las conversiones; no implementar funciones peligrosas con dummy success.
- Compatibilidad get/set_pdata: legacy offsets están en unidades i386; ARM64 cambia layout por alineación y punteros. No basta multiplicar por dos. Construir mapeos por clase/campo de offsets conocidos al layout real, rechazar desconocidos con mensaje explícito; para gamedata por nombre generar tabla por ABI. Mantener compatibilidad de plugins existentes solo si se demuestra su equivalencia.
- Pruebas: register_forward con pre/post, pev, engfunc, dllfunc, trace, pdata conocido y casos fuera de rango; bots y cambio de mapa.

### E. Ham Sandwich (alto riesgo)
- modules/hamsandwich/{hook_native,hook_create,hook_callbacks,call_funcs,hook_specialbot,pdata,DataHandler,config_parser,amxx_api}.cpp, Trampolines.h, hook.h, offsets.h, ham_const.h, typetocell.h y celltotype.h.
- Portar vtable por ABI con dump del ReGameDLL exacto. Verificar this/return, float/vector struct return (AAPCS64 y AAPCS32), ARM Thumb, alineación. No ejecutar bytes x86 ni truncar Hook* a cell; handles tipados.
- Preferir trampolines tipados estáticos por firma y slots acotados o un mecanismo ARM auditado (no RWX). Si modificar vtable es imprescindible, proteger páginas, restaurar entradas y asegurar vida de hooks. Revisar firmas/slots de gamedata y bots específicos. No asumir que ReGameDLL hookchains sustituyen todos los tipos Ham.
- Test de Ham_Spawn, Ham_TakeDamage pre/post, supercede, ExecuteHam/ExecuteHamB, HamHook enable/disable, bots, cambio de mapa y shutdown antes de plugins de terceros.

### F. Core y datos que siguen incompletos
- Ver README.md: style 1 register_native, JIT (no necesario si VM portable), debug helpers que devolvían punteros, ArrayGetStringHandle, GameConfGetAddress; port mediante handles y semántica verificable o rechazo explícito. No prometer compatibilidad universal de bytecode.
- cvars.cpp hook/bind, client_disconnected/client_remove, MemoryUtils, Xash VFS (no reinterpretar GoldSrc IFileSystem como Xash). Implementar respaldos por API compatible; cubrir file I/O, configs, lang, gamedata y ciclo de vida. Mantener datos oficiales .txt/.cfg/.ini y compilados .amxx compatibles, con gamedata real separado, sin sobrescribir instalaciones.
- Añadir paquete base oficial de scripts y traducciones AMXX/CS, respetando licencias, permisos y assets del usuario; validar admin/menu/mapchooser/statistics.
- Otros módulos opcionales: regex, json, sqlite, sockets, geoip, mysqlx; verificar sus bibliotecas y API21, archivos, TLS/red, memoria y licencias. DOD/NS/TFC/TS no son necesarios para CS; separarlos.

### G. YaPB con AMXX
- YaPB actual (-dll @yapb) permanece funcional independientemente. No está probada coexistencia con @metamod.
- YaPB src/linkage.cpp ya exporta funciones Meta; estudiar su inicialización y acceso a GameDLL cuando lo carga Metamod en lugar de -dll directo. Añadir opt-in de carga de su .so del APK en Meta de forma controlada y ordenada; verificar GameInit, sus cvars/commands, creación bots, fake clients y cierre. No apilar dos -dll.
- El módulo AMXX opcional de YaPB tiene gate x86 i386; portar al SDK de 32-bit-cell si se necesita su API Pawn. ReAPI es fase opcional aparte; depende de API ReGameDLL y no se puede asumir ReHLDS en Xash.

## Comandos y validación

git checkout experimental/amxx110-stage2
git submodule update --init --recursive
# NDK r28c, el CMake existente, ANDROID_PLATFORM=android-21
# Configurar para arm64-v8a y armeabi-v7a con la toolchain NDK, STL c++_static.
# Construir amxmodx amxx_fun amxx_nvault y después APK completa.
bash cmake/amxx110/run-vm-smoke.sh
bash cmake/metamod-r/run-host-smoke.sh
bash cmake/amxx110/run-attach-smoke.sh
# verify-android.py <llvm-readelf> <lib arm64> <lib armv7> por cada target.

En local: -dll @metamod -amxx -console -log
meta list
amxx version
amxx modules
amxx plugins
amxx_modules_smoke

Criterio final: reproducir pruebas en las dos ABI, API21, mapas múltiples, reinicios y YaPB conjunto, no regresiones de modo sin AMXX ni conexión remota protocolos 48/49. No declarar estable por compilar únicamente.
