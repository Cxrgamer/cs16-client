// Interface between the two halves of the Android Ham Sandwich port.
// ham_game.cpp is compiled with the ReGameDLL headers and flags (it knows the
// classes); ham_module.cpp with the AMXX SDK (it knows the plugins). The two SDKs
// cannot be mixed in one file, so only plain types cross here.
#ifndef CS16_HAM_BRIDGE_H
#define CS16_HAM_BRIDGE_H

#include <stddef.h>
#include <stdint.h>

enum HamType : uint8_t
{
	HT_VOID = 0,
	HT_INT,       // int, BOOL, enums, string_t
	HT_FLOAT,
	HT_VECTOR,    // Vector passed or returned by value
	HT_PVECTOR,   // Vector owned by the caller, passed by reference or pointer
	HT_STRING,    // const char *
	HT_CBASE,     // CBaseEntity *
	HT_ENTVAR,    // entvars_t *
	HT_TRACE,     // TraceResult *
	HT_ITEMINFO,  // ItemInfo *
	HT_KEYVALUE   // KeyValueData *
};

// Which entities a function may be used on. Hooking a weapon function on a
// player would replace an unrelated vtable slot.
enum HamClass : uint8_t
{
	HC_ENTITY,
	HC_MONSTER,
	HC_PLAYER,
	HC_ITEM
};

union HamValue
{
	int i;
	float f;
	float vec[3];
	const char *s;
	void *p;
};

const int HAM_MAX_PARAMS = 5; // not counting the object

struct HamFunction
{
	int id;          // Ham_* constant
	int slot;        // vtable index, -1 when not virtual in this build
	HamClass klass;
	HamType ret;
	uint8_t paramCount;
	HamType params[HAM_MAX_PARAMS];
	void *thunk;     // what a hooked vtable slot points to
	// Calls `function`, which has this signature. args[0] is the object.
	void (*invoke)(void *function, HamValue *args, HamValue *ret);
};

// Same layout as the game's ItemInfo; ham_game.cpp checks it.
struct HamItemInfo
{
	int iSlot;
	int iPosition;
	const char *pszAmmo1;
	int iMaxAmmo1;
	const char *pszAmmo2;
	int iMaxAmmo2;
	const char *pszName;
	int iMaxClip;
	int iId;
	int iFlags;
	int iWeight;
};

// Implemented by ham_game.cpp.
const HamFunction *HamGameFunctions(int &count);

// Implemented by ham_module.cpp: every hooked slot ends up here.
// args[0] is the object and args[1..] the parameters.
void HamDispatch(int id, HamValue *args, HamValue *ret);

#endif // CS16_HAM_BRIDGE_H
