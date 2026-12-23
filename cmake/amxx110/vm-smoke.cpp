#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cstdint>
#include "amx.h"

static cell AMX_NATIVE_CALL native(AMX *, cell *params) {
    return params[0] == sizeof(cell) ? params[1] + 1 : -999;
}
static cell AMX_NATIVE_CALL replacement(AMX *, cell *params) {
    return params[1] + 2;
}
static void expect(bool ok, const char *what) {
    if (!ok) { std::fprintf(stderr, "FAIL: %s\n", what); std::exit(1); }
}
// Stable Pawn 3 AMX opcode numbers; this p-code jumps, calls a function,
// passes one parameter to a host native, returns then halts.
int main() {
    static_assert(sizeof(cell)==4, "Pawn plugins require 32-bit cells");
    static_assert(sizeof(void*)==8, "This test must exercise pointer-width mismatch");
    enum { HALT=120, PUSH_C=39, SYSREQ_C=123, STACK=44, PROC=46,
           RETN=48, CALL=49, JUMP=51, CONST_PRI=11, SYSREQ_D=135 };
    alignas(16) unsigned char image[4096]{};
    AMX_HEADER *h = reinterpret_cast<AMX_HEADER*>(image);
    h->magic=AMX_MAGIC; h->file_version=CUR_FILE_VERSION; h->amx_version=CUR_FILE_VERSION;
    h->defsize=sizeof(AMX_FUNCSTUB);
    h->publics=h->natives=sizeof(AMX_HEADER);
    h->libraries=h->pubvars=h->tags=h->nametable=h->natives+h->defsize;
    h->cod=h->nametable;
    // 0: halt; 8: jump over bad value; 16: const 99; 24: call function at 48;
    // 32: halt; 40: const 99; 48: proc, push 41, push byte count 4, syscall, stack pop, retn.
    const cell code[] = {HALT,0,JUMP,24,CONST_PRI,99,PUSH_C,0,CALL,48,HALT,0,
                         PROC,PUSH_C,41,PUSH_C,4,SYSREQ_C,0,STACK,8,RETN};
    h->dat=h->cod+sizeof(code); h->size=h->hea=h->dat; h->stp=sizeof(image); h->cip=8;
    auto *stub=reinterpret_cast<AMX_FUNCSTUB*>(image+h->natives);
    std::strcpy(stub->name,"smoke_native");
    std::memcpy(image+h->cod,code,sizeof(code));
    AMX amx{}; cell result=-1;
    expect(amx_Init(&amx,image)==AMX_ERR_NONE,"initialize");
    AMX_NATIVE_INFO list[]={{"smoke_native",native},{nullptr,nullptr}};
    expect(amx_Register(&amx,list,-1)==AMX_ERR_NONE,"register native");
    expect(amx_Exec(&amx,&result,AMX_EXEC_MAIN)==AMX_ERR_NONE && result==42,"branch + call + registered native");
    AMX_NATIVE_INFO second[]={{"smoke_native",replacement},{nullptr,nullptr}};
    expect(amx_Reregister(&amx,second,-1)==1,"reregister");
    expect(amx_Exec(&amx,&result,AMX_EXEC_MAIN)==AMX_ERR_NONE && result==43,"reregistered native");
    expect(amx_Cleanup(&amx)==AMX_ERR_NONE,"cleanup");
    std::puts("PASS: 32-bit Pawn cells on 64-bit host, branch, call, native dispatch, reregister");
}
