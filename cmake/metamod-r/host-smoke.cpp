// Host-only test of the actual native Metamod callback chain with a fake engine/game.
// The real Android GameDLL and loader still need device acceptance.
#include <extdll.h>
#include <physint.h>
#include <cassert>
#include <cstdio>
#include <cstring>

#ifdef CS16_TEST_GAME
static enginefuncs_t callbacks;
static void game_init()
{
    void *value = callbacks.pfnFunctionFromName("test");
    assert(reinterpret_cast<uintptr_t>(value) == UINT64_C(0x1234567800001234));
    assert(!strcmp(callbacks.pfnNameForFunction(value), "test"));
}
static int spawn(edict_t *ent) { ent->v.health += 10; return 7; }
static void shutdown() {}
extern "C" void GiveFnptrsToDll(enginefuncs_t *engine, globalvars_t *)
{
    callbacks = *engine;
}
extern "C" int GetEntityAPI2(DLL_FUNCTIONS *table, int *version)
{
    if (*version != INTERFACE_VERSION) return 0;
    memset(table, 0, sizeof(*table));
    table->pfnGameInit = game_init;
    table->pfnSpawn = spawn;
    return 1;
}
extern "C" int GetNewDLLFunctions(NEW_DLL_FUNCTIONS *table, int *version)
{
    if (*version != NEW_DLL_FUNCTIONS_VERSION) return 0;
    memset(table, 0, sizeof(*table));
    table->pfnGameShutdown = shutdown;
    return 1;
}
extern "C" void worldspawn(entvars_t *vars) { vars->health = 42; }
#elif defined(CS16_TEST_PLUGIN)
#include "meta_api.h"
static meta_globals_t *meta;
static plugin_info_t info = {META_INTERFACE_VERSION, "Stage 1 smoke test", "1", __DATE__, "CS16Client", "", "SMOKE", PT_ANYTIME, PT_ANYTIME};
static int spawn_pre(edict_t *ent) { ent->v.health += 1; meta->mres = MRES_HANDLED; return 0; }
static int spawn_post(edict_t *ent) {
    assert(*static_cast<int *>(meta->orig_ret) == 7);
    ent->v.health += 2;
    meta->mres = MRES_OVERRIDE;
    return 9;
}
static int get_pre(DLL_FUNCTIONS *table, int *version) {
    if (*version != INTERFACE_VERSION) return 0;
    memset(table, 0, sizeof(*table)); table->pfnSpawn = spawn_pre; return 1;
}
static int get_post(DLL_FUNCTIONS *table, int *version) {
    if (*version != INTERFACE_VERSION) return 0;
    memset(table, 0, sizeof(*table)); table->pfnSpawn = spawn_post; return 1;
}
extern "C" void GiveFnptrsToDll(enginefuncs_t *, globalvars_t *) {}
extern "C" int Meta_Query(char *, plugin_info_t **out, mutil_funcs_t *) { *out = &info; return 1; }
extern "C" int Meta_Attach(PLUG_LOADTIME, META_FUNCTIONS *table, meta_globals_t *globals, gamedll_funcs_t *) {
    meta = globals;
    memset(table, 0, sizeof(*table));
    table->pfnGetEntityAPI2 = get_pre; table->pfnGetEntityAPI2_Post = get_post; return 1;
}
extern "C" int Meta_Detach(PLUG_LOADTIME, PL_UNLOAD_REASON) { return 1; }
#else
#include <dlfcn.h>
#include <cstdarg>
#include <cstdlib>
static void print(const char *str) { fputs(str, stdout); }
static void alert(ALERT_TYPE, const char *fmt, ...)
{
    va_list ap;
    va_start(ap, fmt);
    vprintf(fmt, ap);
    va_end(ap);
}
static void gamedir(char *out) { strcpy(out, "cstrike"); }
static void regcvar(cvar_t *) {}
static float cvarfloat(const char *) { return 0; }
static void (*meta_cmd)();
static char cmd_args[1024];
static void regcmd(const char *name, void (*fn)()) { if (!strcmp(name, "meta")) meta_cmd = fn; }
static int cmd_argc() { return 3; }
static const char *cmd_argv(int i) { return i == 0 ? "meta" : i == 1 ? "load" : ""; }
static const char *cmdargs() { return cmd_args; }
static int dedicated() { return 0; }
static bool auto_amxx;
static int checkparm(const char *name, char **) { return auto_amxx && !strcmp(name, "-amxx") ? 1 : 0; }
static entvars_t *vars(edict_t *ent) { return &ent->v; }
static void *from_name(const char *name)
{
    assert(!strcmp(name, "test"));
    return reinterpret_cast<void *>(UINT64_C(0x1234567800001234));
}
static const char *to_name(void *address)
{
    assert(reinterpret_cast<uintptr_t>(address) == UINT64_C(0x1234567800001234));
    return "test";
}
template<typename T> static T symbol(void *mm, const char *name)
{
    auto result = reinterpret_cast<T>(dlsym(mm, name));
    assert(result);
    return result;
}
int main(int argc, char **argv)
{
    assert(argc == 3 || argc == 4);
    auto_amxx = argc == 4 && !strcmp(argv[3], "amxx");
    setenv("XASH3D_GAMELIBDIR", argv[2], 1);
    void *mm = dlopen(argv[1], RTLD_NOW | RTLD_LOCAL);
    if (!mm) { fprintf(stderr, "%s\n", dlerror()); return 1; }

    enginefuncs_t engine{};
    globalvars_t globals{};
    engine.pfnServerPrint = print;
    engine.pfnAlertMessage = alert;
    engine.pfnGetGameDir = gamedir;
    engine.pfnCVarRegister = regcvar;
    engine.pfnCVarGetFloat = cvarfloat;
    engine.pfnAddServerCommand = regcmd;
    engine.pfnCmd_Argc = cmd_argc;
    engine.pfnCmd_Argv = cmd_argv;
    engine.pfnCmd_Args = cmdargs;
    engine.pfnIsDedicatedServer = dedicated;
    engine.pfnEngCheckParm = checkparm;
    engine.pfnGetVarsOfEnt = vars;
    engine.pfnFunctionFromName = from_name;
    engine.pfnNameForFunction = to_name;
    symbol<void (*)(enginefuncs_t *, globalvars_t *)>(mm, "GiveFnptrsToDll")(&engine, &globals);
    DLL_FUNCTIONS api{};
    int version = INTERFACE_VERSION;
    auto getapi = symbol<int (*)(DLL_FUNCTIONS *, int *)>(mm, "GetEntityAPI2");
    if (argc == 4 && !auto_amxx) {
        assert(!getapi(&api, &version));
        dlclose(mm);
        puts("PASS: missing GameDLL rejected");
        return 0;
    }
    assert(getapi(&api, &version));
    api.pfnGameInit();
    physics_interface_t physics{};
    server_physics_api_t physapi{};
    assert(symbol<int (*)(int, server_physics_api_t *, physics_interface_t *)>(mm, "Server_GetPhysicsInterface")(SV_PHYSICS_INTERFACE_VERSION, &physapi, &physics));
    edict_t ent{};
    assert(physics.SV_CreateEntity(&ent, "worldspawn") == 0 && ent.v.health == 42);
    assert(physics.SV_CreateEntity(&ent, "missing_entity") == -1);
    if (auto_amxx) {
        assert(api.pfnSpawn(&ent) == 9 && ent.v.health == 55);
        puts("PASS: opt-in bundled startup plugin callback chain");
    } else {
        assert(api.pfnSpawn(&ent) == 7 && ent.v.health == 52);
        assert(meta_cmd);
        snprintf(cmd_args, sizeof(cmd_args), "load %s/stage1_plugin.so", argv[2]);
        meta_cmd();
        assert(api.pfnSpawn(&ent) == 9 && ent.v.health == 65);
    }
    NEW_DLL_FUNCTIONS newapi{};
    version = NEW_DLL_FUNCTIONS_VERSION;
    assert(symbol<int (*)(NEW_DLL_FUNCTIONS *, int *)>(mm, "GetNewDLLFunctions")(&newapi, &version));
    newapi.pfnGameShutdown();
    dlclose(mm);
    puts("PASS: GameDLL load, 64-bit function pointers, physics fallback, plugin pre/post override, spawn and shutdown");
}
#endif
