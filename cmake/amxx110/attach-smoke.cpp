// Simulated engine: real Metamod and AMXX libraries; no map or game assets.
#include <extdll.h>
#include <dlfcn.h>
#include <cassert>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cstdarg>
#include <map>
#include <string>

static std::map<std::string,cvar_t*> cvars;
static std::map<std::string,std::string> localinfo;
static std::map<std::string,void(*)()> cmds;
static char info[1024];
static void print(const char *s) { fputs(s,stdout); }
static void alert(ALERT_TYPE,const char *fmt,...) {
    va_list ap; va_start(ap,fmt); vprintf(fmt,ap); va_end(ap);
}
static void game_dir(char *s) { strcpy(s,"cstrike"); }
static void regcvar(cvar_t *v) { cvars[v->name]=v; }
static cvar_t *getcv(const char *name) {
    auto it=cvars.find(name); return it==cvars.end()?nullptr:it->second;
}
static float getfloat(const char *name) { auto *v=getcv(name); return v?v->value:0; }
static const char *getstr(const char *name) { auto *v=getcv(name); return v?v->string:""; }
static void setstr(const char *name,const char *val) { auto *v=getcv(name); if(v) v->string=strdup(val); }
static void regcmd(const char *name,void(*fn)()) { cmds[name]=fn; }
static char *getbuf(edict_t*) { return info; }
static char *getkey(char*,const char *key) { return const_cast<char*>(localinfo[key].c_str()); }
static void setkey(char*,const char *key,const char *value) { localinfo[key]=value; }
static int checkparm(const char *name,char**) { return !strcmp(name,"-amxx"); }
static int dedicated() { return 0; }
static const char *cmdarg(int i) { return i == 0 ? "amxx" : "modules"; }
static int cmdargc() { return 2; }
static const char *cmdargs() { return "modules"; }
int main(int argc,char **argv) {
    assert(argc==3);
    setenv("XASH3D_GAMELIBDIR",argv[2],1);
    void *mm=dlopen(argv[1],RTLD_NOW|RTLD_LOCAL);
    if(!mm) { fprintf(stderr,"%s\n",dlerror()); return 1; }
    enginefuncs_t engine{}; globalvars_t globals{};
    engine.pfnServerPrint=print; engine.pfnAlertMessage=alert;
    engine.pfnGetGameDir=game_dir;
    engine.pfnCVarRegister=regcvar; engine.pfnCvar_RegisterVariable=regcvar;
    engine.pfnCVarGetPointer=getcv; engine.pfnCVarGetFloat=getfloat;
    engine.pfnCVarGetString=getstr; engine.pfnCVarSetString=setstr;
    engine.pfnAddServerCommand=regcmd; engine.pfnIsDedicatedServer=dedicated;
    engine.pfnGetInfoKeyBuffer=getbuf; engine.pfnInfoKeyValue=getkey;
    engine.pfnSetKeyValue=setkey; engine.pfnEngCheckParm=checkparm;
    engine.pfnCmd_Argv=cmdarg; engine.pfnCmd_Argc=cmdargc; engine.pfnCmd_Args=cmdargs;
    auto give=reinterpret_cast<void(*)(enginefuncs_t*,globalvars_t*)>(dlsym(mm,"GiveFnptrsToDll"));
    assert(give); give(&engine,&globals);
    assert(cvars.count("amxmodx_version") && cmds.count("amxx"));
    cmds.at("amxx")();
    printf("PASS: real AMXX Meta_Attach, cvar and command registration\n");
    fflush(stdout);
    // Startup only. Map lifecycle and engine shutdown must be exercised on device.
    std::_Exit(0);
}
