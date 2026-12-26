// Ham Sandwich for Android: the AMXX side. Hooks are the C++ thunks of
// ham_game.cpp written into the game's vtables; what plugins see follows
// upstream modules/hamsandwich. Differences, forced by 64 bits or by this game:
//  - hook, trace, KeyValueData and ItemInfo handles are numbers, not pointers
//    (trace and KeyValueData ones are Fakemeta's, so get_tr2/get_kvd work);
//  - get_pdata_cbase translates PC offsets like Fakemeta's pdata natives;
//  - Ham_StartSneaking/StopSneaking are not virtual in ReGameDLL;
//  - a function is only accepted on the classes that have it;
//  - GetHamReturnEntity returns the entity (upstream returned garbage) and
//    SetHamParamTraceResult replaces the trace (upstream corrupted it).

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <unistd.h>

#include <set>
#include <string>
#include <vector>

#include "amxxmodule.h"
#include <HLTypeConversion.h>

#include "ham_bridge.h"
#include "ham_const.h"
#include "fm_share.h"

HLTypeConversion TypeConversion;

#include "fm_pdata.h" // PC pdata offsets translated to this build

namespace
{
const char *const g_names[] = {
#include "ham_names.inc"
};
static_assert(sizeof(g_names) / sizeof(g_names[0]) == HAM_LAST_ENTRY_DONT_USE_ME_LOL,
	"ham_names.inc does not match ham_const.h");

enum
{
	ItemInfo_iSlot,
	ItemInfo_iPosition,
	ItemInfo_pszAmmo1,
	ItemInfo_iMaxAmmo1,
	ItemInfo_pszAmmo2,
	ItemInfo_iMaxAmmo2,
	ItemInfo_pszName,
	ItemInfo_iMaxClip,
	ItemInfo_iId,
	ItemInfo_iFlags,
	ItemInfo_iWeight
};

struct Forward
{
	int id;      // AMXX single plugin forward
	bool enabled;
};

struct Hook
{
	void **vtable;
	void *original;
	std::string classname;      // for "ham hooks"
	std::vector<int> pre, post; // indexes in g_forwards
};

struct PatchedSlot
{
	void **address;
	void *original;
};

struct Frame
{
	const HamFunction *function;
	HamValue args[HAM_MAX_PARAMS + 1];
	cell cells[HAM_MAX_PARAMS + 1]; // what forwards get for entities and handles
	HamValue ret, orig;
	std::string retText;            // SetHamReturnString
	std::string text;               // SetHamParamString
	int status;                     // highest HAM_* result so far
};

const HamFunction *g_functions[HAM_LAST_ENTRY_DONT_USE_ME_LOL];
std::vector<Hook *> g_hooks[HAM_LAST_ENTRY_DONT_USE_ME_LOL];
std::vector<Forward> g_forwards; // the plugin's HamHook is the index + 1
std::vector<PatchedSlot> g_slots; // every slot ever replaced
std::vector<Frame *> g_frames;   // innermost hook last
bool g_doForwards = true;        // false while ExecuteHam calls a hooked slot

/* ---------------------------------------------------------------- handles */

// Recently lent pointers. A handle stops resolving after 256 newer ones.
struct LentRing
{
	struct Entry
	{
		void *ptr;
		int kind;
		uint32_t serial;
	};

	Entry entries[256];
	uint32_t serial;

	cell lend(uint32_t tag, const void *ptr, int kind)
	{
		serial = (serial + 1) & 0x00FFFFFF;
		Entry &entry = entries[serial % 256];
		entry.ptr = const_cast<void *>(ptr);
		entry.kind = kind;
		entry.serial = serial;
		return static_cast<cell>(tag | serial);
	}

	void *resolve(uint32_t tag, cell handle, int kind) const
	{
		const uint32_t h = static_cast<uint32_t>(handle);
		if ((h & 0xFF000000) != tag)
			return nullptr;
		const Entry &entry = entries[(h & 0x00FFFFFF) % 256];
		return (entry.serial == (h & 0x00FFFFFF) && entry.kind == kind) ? entry.ptr : nullptr;
	}
};

const uint32_t LOCAL_TAG = 0x71000000;
const uint32_t ITEM_LENT_TAG = 0x72000000;
const uint32_t ITEM_OWNED_TAG = 0x73000000;

LentRing g_lentLocal, g_lentItems;
std::vector<HamItemInfo *> g_items; // CreateHamItemInfo
std::set<std::string> g_strings;    // strings stored in ItemInfo stay valid

// Trace and KeyValueData handles come from Fakemeta when it is loaded. Without
// it they only need to make sense to Ham's own natives.
const Cs16FmHandles *Fakemeta()
{
	return static_cast<const Cs16FmHandles *>(MF_RequestFunction(CS16_FM_HANDLES_API));
}

cell LendHandle(const void *ptr, int kind)
{
	if (!ptr)
		return 0;
	if (const Cs16FmHandles *fm = Fakemeta())
		return fm->lend(ptr, kind);
	return g_lentLocal.lend(LOCAL_TAG, ptr, kind);
}

void *ResolveHandle(cell handle, int kind)
{
	if (!handle)
		return nullptr;
	if (const Cs16FmHandles *fm = Fakemeta())
		return fm->resolve(handle, kind);
	return g_lentLocal.resolve(LOCAL_TAG, handle, kind);
}

HamItemInfo *ResolveItem(cell handle)
{
	if (void *lent = g_lentItems.resolve(ITEM_LENT_TAG, handle, HT_ITEMINFO))
		return static_cast<HamItemInfo *>(lent);

	const uint32_t h = static_cast<uint32_t>(handle);
	if ((h & 0xFF000000) == ITEM_OWNED_TAG && (h & 0x00FFFFFF) < g_items.size())
		return g_items[h & 0x00FFFFFF];
	return nullptr;
}

/* --------------------------------------------------------------- entities */

cell EntityIndex(void *cbase)
{
	return cbase ? TypeConversion.cbase_to_id(cbase) : -1;
}

bool CheckEntity(AMX *amx, int index)
{
	if (index < 0 || index > gpGlobals->maxEntities)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Entity out of range (%d)", index);
		return false;
	}
	edict_t *edict = TypeConversion.id_to_edict(index);
	if (!edict)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Invalid entity (%d)", index);
		return false;
	}
	if (!edict->pvPrivateData)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Entity has null private data (%d)", index);
		return false;
	}
	return true;
}

// Which classnames are objects of the C++ class a function belongs to.
bool Accepts(HamClass klass, const char *classname, int index)
{
	static const char *const monsters[] = { "hostage_entity", "monster_scientist", "monster_hevsuit_dead",
		"monster_mortar", "grenade", "item_airtank", "env_explosion", "func_guntarget", "cycler",
		"cycler_prdroid", "cycler_wreckage" };
	const bool player = (index >= 1 && index <= gpGlobals->maxClients) || !strcmp(classname, "player");

	switch (klass)
	{
	case HC_PLAYER:
		return player;
	case HC_MONSTER:
		for (const char *name : monsters)
		{
			if (!strcmp(classname, name))
				return true;
		}
		return player;
	case HC_ITEM:
		return (!strncmp(classname, "weapon_", 7) && strcmp(classname, "weapon_shield"))
			|| !strcmp(classname, "cycler_weapon");
	default:
		return true;
	}
}

bool CheckClass(AMX *amx, const HamFunction &function, const char *classname, int index)
{
	if (Accepts(function.klass, classname, index))
		return true;
	MF_LogError(amx, AMX_ERR_NATIVE, "Function %s does not exist for \"%s\"", g_names[function.id], classname);
	return false;
}

/* ---------------------------------------------------------------- vtables */

int PageProtection(uintptr_t address)
{
	int protection = PROT_READ | PROT_WRITE;
	FILE *maps = fopen("/proc/self/maps", "r");
	if (!maps)
		return protection;

	char line[512];
	while (fgets(line, sizeof(line), maps))
	{
		unsigned long start, end;
		char perms[5];
		if (sscanf(line, "%lx-%lx %4s", &start, &end, perms) == 3 && address >= start && address < end)
		{
			protection = (perms[0] == 'r' ? PROT_READ : 0) | (perms[1] == 'w' ? PROT_WRITE : 0)
				| (perms[2] == 'x' ? PROT_EXEC : 0);
			break;
		}
	}
	fclose(maps);
	return protection;
}

// Vtables sit in pages the loader made read only after relocating them.
bool WriteSlot(void **slot, void *value)
{
	const uintptr_t size = static_cast<uintptr_t>(sysconf(_SC_PAGESIZE));
	const uintptr_t page = reinterpret_cast<uintptr_t>(slot) & ~(size - 1);
	const int protection = PageProtection(page);
	void *address = reinterpret_cast<void *>(page);

	if (!(protection & PROT_WRITE) && mprotect(address, size, protection | PROT_WRITE) != 0)
		return false;
	*slot = value;
	if (!(protection & PROT_WRITE))
		mprotect(address, size, protection);
	return true;
}

void *OriginalOf(void **slot)
{
	for (const PatchedSlot &patched : g_slots)
	{
		if (patched.address == slot)
			return patched.original;
	}
	return nullptr;
}

Hook *FindHook(int id, void **vtable)
{
	for (Hook *hook : g_hooks[id])
	{
		if (hook->vtable == vtable)
			return hook;
	}
	return nullptr;
}

Hook *GetHook(const HamFunction &function, void **vtable, const char *classname)
{
	if (Hook *hook = FindHook(function.id, vtable))
		return hook;

	void **slot = vtable + function.slot;
	void *original = *slot;
	if (original == function.thunk)
		original = OriginalOf(slot);
	if (!original)
		return nullptr;

	bool known = false;
	for (PatchedSlot &patched : g_slots)
	{
		if (patched.address == slot)
		{
			patched.original = original;
			known = true;
		}
	}
	if (!known)
		g_slots.push_back({ slot, original });

	if (!WriteSlot(slot, function.thunk))
		return nullptr;

	Hook *hook = new Hook{ vtable, original, classname, {}, {} };
	g_hooks[function.id].push_back(hook);
	return hook;
}

/* -------------------------------------------------------------- specialbot */

// The game's own bots are another C++ class, known once one says it is a bot.
// (YaPB bots are plain players, already covered by the "player" hook.)
struct BotRequest
{
	int id;
	bool post;
	int forward;
};

std::vector<void **> g_botVtables;     // one per bot class seen
std::vector<BotRequest> g_botRequests; // also applied to classes seen later

void Attach(Hook &hook, int forward, bool post)
{
	std::vector<int> &list = post ? hook.post : hook.pre;
	for (int other : list)
	{
		if (other == forward)
			return; // bots that are plain players share the "player" vtable
	}
	list.push_back(forward);
}

void AttachBot(const BotRequest &request, void **vtable)
{
	if (Hook *hook = GetHook(*g_functions[request.id], vtable, "player"))
		Attach(*hook, request.forward, request.post);
}

void CheckBot(int index, const char *key, const char *value)
{
	if (!key || !value || strcmp(key, "*bot") != 0 || strcmp(value, "1") != 0)
		return;

	edict_t *edict = MF_GetPlayerEdict(index);
	if (!edict || !edict->pvPrivateData)
		return;
	if (!(edict->v.flags & FL_FAKECLIENT))
	{
		const char *auth = GETPLAYERAUTHID(edict);
		if (auth && strcmp(auth, "BOT") != 0)
			return;
	}

	void **vtable = *static_cast<void ***>(edict->pvPrivateData);
	for (void **seen : g_botVtables)
	{
		if (seen == vtable)
			return;
	}
	g_botVtables.push_back(vtable);
	for (const BotRequest &request : g_botRequests)
		AttachBot(request, vtable);
}

void RemoveHooks()
{
	for (int id = 0; id < HAM_LAST_ENTRY_DONT_USE_ME_LOL; ++id)
	{
		for (Hook *hook : g_hooks[id])
		{
			void **slot = hook->vtable + g_functions[id]->slot;
			if (*slot == g_functions[id]->thunk)
				WriteSlot(slot, hook->original);
			delete hook;
		}
		g_hooks[id].clear();
	}
	for (const Forward &forward : g_forwards)
		MF_UnregisterSPForward(forward.id);
	g_forwards.clear();
	g_botRequests.clear();
}

/* --------------------------------------------------------------- dispatch */

void PrepareCells(Frame &frame)
{
	const HamFunction &function = *frame.function;
	for (int i = 0; i <= function.paramCount; ++i)
	{
		const HamValue &value = frame.args[i];
		switch (i ? function.params[i - 1] : HT_CBASE)
		{
		case HT_CBASE:
			frame.cells[i] = EntityIndex(value.p);
			break;
		case HT_ENTVAR:
			frame.cells[i] = value.p ? TypeConversion.entvars_to_id(static_cast<entvars_t *>(value.p)) : -1;
			break;
		case HT_TRACE:
			frame.cells[i] = LendHandle(value.p, CS16_FM_TRACE);
			break;
		case HT_KEYVALUE:
			frame.cells[i] = LendHandle(value.p, CS16_FM_KEYVALUE);
			break;
		case HT_ITEMINFO:
			frame.cells[i] = value.p ? g_lentItems.lend(ITEM_LENT_TAG, value.p, HT_ITEMINFO) : 0;
			break;
		default:
			frame.cells[i] = 0;
			break;
		}
	}
}

cell ExecuteForward(int forward, Frame &frame)
{
	const HamFunction &function = *frame.function;
	cell c[HAM_MAX_PARAMS + 1] = {};
	static float nothing[3];
	const char *text = nullptr;
	int textAt = -1;

	c[0] = frame.cells[0];
	for (int i = 1; i <= function.paramCount; ++i)
	{
		HamValue &value = frame.args[i];
		switch (function.params[i - 1])
		{
		case HT_INT:
			c[i] = value.i;
			break;
		case HT_FLOAT:
			c[i] = amx_ftoc(value.f);
			break;
		case HT_VECTOR:
			c[i] = MF_PrepareCellArrayA(reinterpret_cast<cell *>(value.vec), 3, false);
			break;
		case HT_PVECTOR:
			c[i] = MF_PrepareCellArrayA(reinterpret_cast<cell *>(value.p ? value.p : nothing), 3, false);
			break;
		case HT_STRING:
			text = value.s ? value.s : "";
			textAt = i;
			break;
		default:
			c[i] = frame.cells[i];
			break;
		}
	}

	// The only string parameter is GiveAmmo's second one.
	if (textAt == 2)
		return MF_ExecuteForward(forward, c[0], c[1], reinterpret_cast<intptr_t>(text), c[3], c[4], c[5]);
	return MF_ExecuteForward(forward, c[0], c[1], c[2], c[3], c[4], c[5]);
}

void RunForwards(const std::vector<int> &list, Frame &frame, cell &last)
{
	// By index: a forward may register more hooks.
	for (size_t i = 0; i < list.size(); ++i)
	{
		const Forward forward = g_forwards[list[i]];
		if (!forward.enabled)
			continue;
		last = ExecuteForward(forward.id, frame);
		if (last > frame.status)
			frame.status = last;
	}
}

void FailPlugin(AMX *amx, cell id, cell error, const char *reason)
{
	const int forward = MF_RegisterSPForwardByName(amx, "__fatal_ham_error", FP_CELL, FP_CELL, FP_STRING, FP_DONE);
	MF_ExecuteForward(forward, id, error, reinterpret_cast<intptr_t>(reason));
	MF_UnregisterSPForward(forward);
}

const HamFunction *CheckFunction(AMX *amx, cell id)
{
	char message[256];
	if (id < 0 || id >= HAM_LAST_ENTRY_DONT_USE_ME_LOL)
	{
		snprintf(message, sizeof(message), "Function out of bounds.  Got: %d  Max: %d", id,
			HAM_LAST_ENTRY_DONT_USE_ME_LOL - 1);
		FailPlugin(amx, id, HAM_INVALID_FUNC, message);
		return nullptr;
	}
	if (g_functions[id])
		return g_functions[id];

	if (id == Ham_StartSneaking || id == Ham_StopSneaking)
	{
		snprintf(message, sizeof(message), "Function %s is no more available in the mod.", g_names[id]);
		FailPlugin(amx, id, HAM_FUNC_NOT_AVAILABLE, message);
		return nullptr;
	}
	snprintf(message, sizeof(message), "Function %s is not configured in gamedata.", g_names[id]);
	FailPlugin(amx, id, HAM_FUNC_NOT_CONFIGURED, message);
	return nullptr;
}

/* ----------------------------------------------------- register / execute */

int MakeForward(AMX *amx, const HamFunction &function, const char *callback)
{
	int types[HAM_MAX_PARAMS] = { FP_DONE, FP_DONE, FP_DONE, FP_DONE, FP_DONE };
	for (int i = 0; i < function.paramCount; ++i)
	{
		const HamType type = function.params[i];
		if (type == HT_STRING)
			types[i] = FP_STRING;
		else if (type == HT_VECTOR || type == HT_PVECTOR)
			types[i] = FP_ARRAY;
		else
			types[i] = FP_CELL; // floats travel as their bits
	}
	return MF_RegisterSPForwardByName(amx, callback, FP_CELL, types[0], types[1], types[2], types[3], types[4], FP_DONE);
}

// Returns the HamHook value, or 0 after logging why.
cell AddHookForward(AMX *amx, const HamFunction &function, void **vtable, const char *classname,
	const char *callback, bool post, int *index)
{
	const int id = MakeForward(amx, function, callback);
	if (id == -1)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Function %s not found.", callback);
		return 0;
	}
	Hook *hook = GetHook(function, vtable, classname);
	if (!hook)
	{
		MF_UnregisterSPForward(id);
		MF_LogError(amx, AMX_ERR_NATIVE, "Could not hook %s of \"%s\"", g_names[function.id], classname);
		return 0;
	}
	g_forwards.push_back({ id, true });
	const int forward = static_cast<int>(g_forwards.size()) - 1;
	Attach(*hook, forward, post);
	if (index)
		*index = forward;
	return forward + 1;
}

cell AMX_NATIVE_CALL RegisterHam(AMX *amx, cell *params)
{
	const HamFunction *function = CheckFunction(amx, params[1]);
	if (!function)
		return 0;

	// Copies: creating and removing the entity runs plugin forwards, which
	// reuse AMXX's static string buffers.
	const std::string classname = MF_GetAmxString(amx, params[2], 0, nullptr);
	const std::string callback = MF_GetAmxString(amx, params[3], 1, nullptr);
	const bool post = params[4] != 0;
	if (!CheckClass(amx, *function, classname.c_str(), 0))
		return 0;

	edict_t *entity = CREATE_ENTITY();
	CALL_GAME_ENTITY(PLID, classname.c_str(), &entity->v);
	void **vtable = entity->pvPrivateData ? *static_cast<void ***>(entity->pvPrivateData) : nullptr;
	REMOVE_ENTITY(entity);
	if (!vtable)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Failed to retrieve classtype for \"%s\", hook for \"%s\" not active.",
			classname.c_str(), callback.c_str());
		return 0;
	}

	int forward = -1;
	const cell handle = AddHookForward(amx, *function, vtable, classname.c_str(), callback.c_str(), post, &forward);

	// Old plugins do not pass the specialbot parameter.
	if (handle && params[0] / sizeof(cell) >= 5 && params[5] > 0 && classname == "player")
	{
		const BotRequest request = { function->id, post, forward };
		g_botRequests.push_back(request);
		for (void **botVtable : g_botVtables)
			AttachBot(request, botVtable);
	}
	return handle;
}

cell AMX_NATIVE_CALL RegisterHamFromEntity(AMX *amx, cell *params)
{
	const HamFunction *function = CheckFunction(amx, params[1]);
	if (!function)
		return 0;

	const std::string callback = MF_GetAmxString(amx, params[3], 0, nullptr);
	const int index = params[2];
	edict_t *entity = TypeConversion.id_to_edict(index);
	if (!entity || !entity->pvPrivateData)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Failed to retrieve classtype for entity id \"%d\", hook for \"%s\" not active.",
			index, callback.c_str());
		return 0;
	}
	const std::string classname = STRING(entity->v.classname);
	if (!CheckClass(amx, *function, classname.c_str(), index))
		return 0;

	void **vtable = *static_cast<void ***>(entity->pvPrivateData);
	return AddHookForward(amx, *function, vtable, classname.c_str(), callback.c_str(), params[4] != 0, nullptr);
}

// ExecuteHam(function, this, parameters..., outputs...). Everything after
// "this" is passed by reference.
cell Execute(AMX *amx, cell *params, bool forwards)
{
	const HamFunction *function = CheckFunction(amx, params[1]);
	if (!function)
		return 0;

	const int count = function->paramCount;
	const int outputs = (function->ret == HT_FLOAT || function->ret == HT_VECTOR) ? 1
		: (function->ret == HT_STRING ? 2 : 0);
	const int expected = 2 + count + outputs;
	const int given = static_cast<int>(params[0] / sizeof(cell));
	if (given < expected)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Bad arg count.  Expected %d, got %d.", expected, given);
		return 0;
	}

	const int index = params[2];
	if (!CheckEntity(amx, index))
		return 0;
	edict_t *edict = TypeConversion.id_to_edict(index);
	if (!CheckClass(amx, *function, STRING(edict->v.classname), index))
		return 0;

	HamValue args[HAM_MAX_PARAMS + 1];
	memset(args, 0, sizeof(args));
	args[0].p = edict->pvPrivateData;
	float vectors[HAM_MAX_PARAMS][3];
	std::string text;

	for (int i = 1; i <= count; ++i)
	{
		cell *address = MF_GetAmxAddr(amx, params[2 + i]);
		HamValue &value = args[i];
		switch (function->params[i - 1])
		{
		case HT_INT:
			value.i = *address;
			break;
		case HT_FLOAT:
			value.f = amx_ctof(*address);
			break;
		case HT_VECTOR:
			memcpy(value.vec, address, sizeof(value.vec));
			break;
		case HT_PVECTOR:
			memcpy(vectors[i - 1], address, sizeof(vectors[0]));
			value.p = vectors[i - 1];
			break;
		case HT_STRING:
			text = MF_GetAmxString(amx, params[2 + i], 0, nullptr);
			value.s = text.c_str();
			break;
		case HT_CBASE:
			if (!CheckEntity(amx, *address))
				return 0;
			value.p = TypeConversion.id_to_cbase(*address);
			break;
		case HT_ENTVAR:
			if (!CheckEntity(amx, *address))
				return 0;
			value.p = TypeConversion.id_to_entvars(*address);
			break;
		case HT_TRACE:
			value.p = ResolveHandle(*address, CS16_FM_TRACE);
			if (!value.p)
			{
				MF_LogError(amx, AMX_ERR_NATIVE, "Null traceresult provided.");
				return 0;
			}
			break;
		case HT_KEYVALUE:
			value.p = ResolveHandle(*address, CS16_FM_KEYVALUE);
			if (!value.p)
			{
				MF_LogError(amx, AMX_ERR_NATIVE, "Invalid KeyValueData handle");
				return 0;
			}
			break;
		case HT_ITEMINFO:
			value.p = ResolveItem(*address);
			if (!value.p)
			{
				MF_LogError(amx, AMX_ERR_NATIVE, "Null ItemInfo handle!");
				return 0;
			}
			break;
		default:
			break;
		}
	}

	void **vtable = *static_cast<void ***>(args[0].p);
	void *target = vtable[function->slot];
	// Only a hooked slot consumes the flag; otherwise it must not leak into the
	// hooks the function calls.
	g_doForwards = target == function->thunk ? forwards : true;
	HamValue ret;
	memset(&ret, 0, sizeof(ret));
	function->invoke(target, args, &ret);
	g_doForwards = true;

	for (int i = 1; i <= count; ++i)
	{
		if (function->params[i - 1] == HT_PVECTOR)
			memcpy(MF_GetAmxAddr(amx, params[2 + i]), vectors[i - 1], sizeof(vectors[0]));
	}

	switch (function->ret)
	{
	case HT_INT:
		return ret.i;
	case HT_CBASE:
		return EntityIndex(ret.p);
	case HT_FLOAT:
		*MF_GetAmxAddr(amx, params[3 + count]) = amx_ftoc(ret.f);
		return 1;
	case HT_VECTOR:
		memcpy(MF_GetAmxAddr(amx, params[3 + count]), ret.vec, sizeof(ret.vec));
		return 1;
	case HT_STRING:
		return MF_SetAmxString(amx, params[3 + count], ret.s ? ret.s : "", *MF_GetAmxAddr(amx, params[4 + count]));
	default:
		return 1;
	}
}

cell AMX_NATIVE_CALL ExecuteHam(AMX *amx, cell *params)
{
	return Execute(amx, params, false);
}

cell AMX_NATIVE_CALL ExecuteHamB(AMX *amx, cell *params)
{
	return Execute(amx, params, true);
}

cell AMX_NATIVE_CALL IsHamValid(AMX *amx, cell *params)
{
	const cell id = params[1];
	return id >= 0 && id < HAM_LAST_ENTRY_DONT_USE_ME_LOL && g_functions[id] ? 1 : 0;
}

cell SetHamForward(AMX *amx, cell handle, bool enabled)
{
	if (handle < 1 || handle > static_cast<cell>(g_forwards.size()))
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Invalid HamHook handle.");
		return -1;
	}
	g_forwards[handle - 1].enabled = enabled;
	return 0;
}

cell AMX_NATIVE_CALL DisableHamForward(AMX *amx, cell *params)
{
	return SetHamForward(amx, params[1], false);
}

cell AMX_NATIVE_CALL EnableHamForward(AMX *amx, cell *params)
{
	return SetHamForward(amx, params[1], true);
}

/* ------------------------------------------------- returns and parameters */

Frame *TopFrame(AMX *amx, const char *stack)
{
	if (g_frames.empty())
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "%s is empty!", stack);
		return nullptr;
	}
	return g_frames.back();
}

// 0, or upstream's -1 (wrong type) and -2 (no value).
int CheckType(AMX *amx, HamType actual, HamType wanted)
{
	static const char *const names[] = { "void", "integer", "float", "vector", "vector", "string",
		"entity", "entity", "traceresult", "iteminfo", "keyvalue" };
	if (actual == HT_VOID)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Data pointer is NULL!");
		return -2;
	}
	if (actual != wanted)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Wrong data type (data is of type %s)", names[actual]);
		return -1;
	}
	return 0;
}

cell GetReturn(AMX *amx, cell *params, HamType type, bool original)
{
	Frame *frame = TopFrame(amx, original ? "OrigReturnStack" : "ReturnStack");
	if (!frame)
		return 0;
	if (const int error = CheckType(amx, frame->function->ret, type))
		return error;

	HamValue value = original ? frame->orig : frame->ret;
	switch (type)
	{
	case HT_INT:
		*MF_GetAmxAddr(amx, params[1]) = value.i;
		break;
	case HT_FLOAT:
		*MF_GetAmxAddr(amx, params[1]) = amx_ftoc(value.f);
		break;
	case HT_VECTOR:
		memcpy(MF_GetAmxAddr(amx, params[1]), value.vec, sizeof(value.vec));
		break;
	case HT_CBASE:
		*MF_GetAmxAddr(amx, params[1]) = EntityIndex(value.p);
		break;
	case HT_STRING:
		{
			const char *text = original ? (value.s ? value.s : "") : frame->retText.c_str();
			MF_SetAmxString(amx, params[1], text, params[2] > 0 ? params[2] - 1 : 0);
			break;
		}
	default:
		break;
	}
	return 0;
}

cell SetReturn(AMX *amx, cell *params, HamType type)
{
	Frame *frame = TopFrame(amx, "ReturnStack");
	if (!frame)
		return 0;
	if (const int error = CheckType(amx, frame->function->ret, type))
		return error;

	switch (type)
	{
	case HT_INT:
		frame->ret.i = params[1];
		break;
	case HT_FLOAT:
		frame->ret.f = amx_ctof(params[1]);
		break;
	case HT_VECTOR:
		memcpy(frame->ret.vec, MF_GetAmxAddr(amx, params[1]), sizeof(frame->ret.vec));
		break;
	case HT_CBASE:
		frame->ret.p = TypeConversion.id_to_cbase(params[1]);
		break;
	case HT_STRING:
		frame->retText = MF_GetAmxString(amx, params[1], 0, nullptr);
		break;
	default:
		break;
	}
	return 0;
}

#define HAM_GETTER(name, type, original) \
	cell AMX_NATIVE_CALL name(AMX *amx, cell *params) { return GetReturn(amx, params, type, original); }
#define HAM_SETTER(name, type) \
	cell AMX_NATIVE_CALL name(AMX *amx, cell *params) { return SetReturn(amx, params, type); }

HAM_GETTER(GetHamReturnInteger, HT_INT, false)
HAM_GETTER(GetHamReturnFloat, HT_FLOAT, false)
HAM_GETTER(GetHamReturnVector, HT_VECTOR, false)
HAM_GETTER(GetHamReturnEntity, HT_CBASE, false)
HAM_GETTER(GetHamReturnString, HT_STRING, false)
HAM_GETTER(GetOrigHamReturnInteger, HT_INT, true)
HAM_GETTER(GetOrigHamReturnFloat, HT_FLOAT, true)
HAM_GETTER(GetOrigHamReturnVector, HT_VECTOR, true)
HAM_GETTER(GetOrigHamReturnEntity, HT_CBASE, true)
HAM_GETTER(GetOrigHamReturnString, HT_STRING, true)
HAM_SETTER(SetHamReturnInteger, HT_INT)
HAM_SETTER(SetHamReturnFloat, HT_FLOAT)
HAM_SETTER(SetHamReturnVector, HT_VECTOR)
HAM_SETTER(SetHamReturnEntity, HT_CBASE)
HAM_SETTER(SetHamReturnString, HT_STRING)

cell AMX_NATIVE_CALL GetHamReturnStatus(AMX *amx, cell *params)
{
	Frame *frame = TopFrame(amx, "ReturnStatus");
	return frame ? frame->status : 0;
}

// The current hook and the type of its parameter `which` (1 is "this").
Frame *ParamFrame(AMX *amx, cell which, HamType &type)
{
	Frame *frame = TopFrame(amx, "ParamStack");
	if (!frame)
		return nullptr;
	const int count = frame->function->paramCount + 1;
	if (which < 1 || which > count)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Invalid parameter number, got %d, expected %d", which, count);
		return nullptr;
	}
	type = which == 1 ? HT_CBASE : frame->function->params[which - 2];
	return frame;
}

cell AMX_NATIVE_CALL SetHamParamInteger(AMX *amx, cell *params)
{
	HamType type;
	Frame *frame = ParamFrame(amx, params[1], type);
	if (!frame)
		return 0;
	const int k = params[1] - 1;

	// Upstream passes KeyValueData as an integer.
	if (type == HT_KEYVALUE)
	{
		void *ptr = ResolveHandle(params[2], CS16_FM_KEYVALUE);
		if (!ptr)
		{
			MF_LogError(amx, AMX_ERR_NATIVE, "Invalid KeyValueData handle");
			return -1;
		}
		frame->args[k].p = ptr;
		frame->cells[k] = params[2];
		return 0;
	}
	if (const int error = CheckType(amx, type, HT_INT))
		return error;
	frame->args[k].i = params[2];
	return 0;
}

cell AMX_NATIVE_CALL SetHamParamFloat(AMX *amx, cell *params)
{
	HamType type;
	Frame *frame = ParamFrame(amx, params[1], type);
	if (!frame)
		return 0;
	if (const int error = CheckType(amx, type, HT_FLOAT))
		return error;
	frame->args[params[1] - 1].f = amx_ctof(params[2]);
	return 0;
}

cell AMX_NATIVE_CALL SetHamParamVector(AMX *amx, cell *params)
{
	HamType type;
	Frame *frame = ParamFrame(amx, params[1], type);
	if (!frame)
		return 0;
	HamValue &value = frame->args[params[1] - 1];
	cell *source = MF_GetAmxAddr(amx, params[2]);
	if (type == HT_PVECTOR)
	{
		if (value.p)
			memcpy(value.p, source, 3 * sizeof(float));
		return 0;
	}
	if (const int error = CheckType(amx, type, HT_VECTOR))
		return error;
	memcpy(value.vec, source, sizeof(value.vec));
	return 0;
}

cell SetParamEntity(AMX *amx, cell *params, bool updateIndex)
{
	HamType type;
	Frame *frame = ParamFrame(amx, params[1], type);
	if (!frame)
		return 0;
	if (type != HT_CBASE && type != HT_ENTVAR)
		return CheckType(amx, type, HT_CBASE);

	const int k = params[1] - 1;
	const cell entity = params[2];
	void *ptr = type == HT_CBASE ? TypeConversion.id_to_cbase(entity)
		: static_cast<void *>(TypeConversion.id_to_entvars(entity));
	if (k == 0)
	{
		if (!ptr)
		{
			MF_LogError(amx, AMX_ERR_NATIVE, "Invalid entity (%d)", entity);
			return -1;
		}
		if (!CheckClass(amx, *frame->function, STRING(TypeConversion.id_to_edict(entity)->v.classname), entity))
			return -1;
	}
	frame->args[k].p = ptr;
	if (updateIndex)
		frame->cells[k] = entity;
	return 0;
}

cell AMX_NATIVE_CALL SetHamParamEntity(AMX *amx, cell *params)
{
	return SetParamEntity(amx, params, false);
}

cell AMX_NATIVE_CALL SetHamParamEntity2(AMX *amx, cell *params)
{
	return SetParamEntity(amx, params, true);
}

cell AMX_NATIVE_CALL SetHamParamString(AMX *amx, cell *params)
{
	HamType type;
	Frame *frame = ParamFrame(amx, params[1], type);
	if (!frame)
		return 0;
	if (const int error = CheckType(amx, type, HT_STRING))
		return error;
	frame->text = MF_GetAmxString(amx, params[2], 0, nullptr);
	frame->args[params[1] - 1].s = frame->text.c_str();
	return 0;
}

cell SetParamHandle(AMX *amx, cell *params, HamType wanted)
{
	if (!params[2])
	{
		MF_LogError(amx, AMX_ERR_NATIVE, wanted == HT_TRACE ? "Null traceresult provided."
			: "Null ItemInfo handle provided.");
		return 0;
	}
	HamType type;
	Frame *frame = ParamFrame(amx, params[1], type);
	if (!frame)
		return 0;
	if (const int error = CheckType(amx, type, wanted))
		return error;

	void *ptr = wanted == HT_TRACE ? ResolveHandle(params[2], CS16_FM_TRACE)
		: static_cast<void *>(ResolveItem(params[2]));
	if (!ptr)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Invalid or expired handle");
		return -1;
	}
	frame->args[params[1] - 1].p = ptr;
	frame->cells[params[1] - 1] = params[2];
	return 0;
}

cell AMX_NATIVE_CALL SetHamParamTraceResult(AMX *amx, cell *params)
{
	return SetParamHandle(amx, params, HT_TRACE);
}

cell AMX_NATIVE_CALL SetHamParamItemInfo(AMX *amx, cell *params)
{
	return SetParamHandle(amx, params, HT_ITEMINFO);
}

/* --------------------------------------------------------------- ItemInfo */

cell AMX_NATIVE_CALL GetHamItemInfo(AMX *amx, cell *params)
{
	const HamItemInfo *item = ResolveItem(params[1]);
	if (!item)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Null iteminfo handle provided.");
		return 0;
	}

	const char *text = nullptr;
	switch (params[2])
	{
	case ItemInfo_iSlot: return item->iSlot;
	case ItemInfo_iPosition: return item->iPosition;
	case ItemInfo_iMaxAmmo1: return item->iMaxAmmo1;
	case ItemInfo_iMaxAmmo2: return item->iMaxAmmo2;
	case ItemInfo_iMaxClip: return item->iMaxClip;
	case ItemInfo_iId: return item->iId;
	case ItemInfo_iFlags: return item->iFlags;
	case ItemInfo_iWeight: return item->iWeight;
	case ItemInfo_pszAmmo1: text = item->pszAmmo1; break;
	case ItemInfo_pszAmmo2: text = item->pszAmmo2; break;
	case ItemInfo_pszName: text = item->pszName; break;
	default:
		MF_LogError(amx, AMX_ERR_NATIVE, "Unknown ItemInfo type %d", params[2]);
		return 0;
	}

	if (params[0] / sizeof(cell) != 4)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Bad arg count.  Expected %d, got %d.", 4,
			static_cast<int>(params[0] / sizeof(cell)));
		return 0;
	}
	return MF_SetAmxString(amx, params[3], text ? text : "", *MF_GetAmxAddr(amx, params[4]));
}

cell AMX_NATIVE_CALL SetHamItemInfo(AMX *amx, cell *params)
{
	HamItemInfo *item = ResolveItem(params[1]);
	if (!item)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Null iteminfo handle provided.");
		return 0;
	}

	cell *value = MF_GetAmxAddr(amx, params[3]);
	int length = 0;
	const char **text = nullptr;
	switch (params[2])
	{
	case ItemInfo_iSlot: item->iSlot = *value; return 1;
	case ItemInfo_iPosition: item->iPosition = *value; return 1;
	case ItemInfo_iMaxAmmo1: item->iMaxAmmo1 = *value; return 1;
	case ItemInfo_iMaxAmmo2: item->iMaxAmmo2 = *value; return 1;
	case ItemInfo_iMaxClip: item->iMaxClip = *value; return 1;
	case ItemInfo_iId: item->iId = *value; return 1;
	case ItemInfo_iFlags: item->iFlags = *value; return 1;
	case ItemInfo_iWeight: item->iWeight = *value; return 1;
	case ItemInfo_pszAmmo1: text = &item->pszAmmo1; break;
	case ItemInfo_pszAmmo2: text = &item->pszAmmo2; break;
	case ItemInfo_pszName: text = &item->pszName; break;
	default:
		MF_LogError(amx, AMX_ERR_NATIVE, "Unknown ItemInfo type %d", params[2]);
		return 0;
	}
	*text = g_strings.insert(MF_GetAmxString(amx, params[3], 0, &length)).first->c_str();
	return length;
}

cell AMX_NATIVE_CALL CreateHamItemInfo(AMX *amx, cell *params)
{
	size_t i = 0;
	while (i < g_items.size() && g_items[i])
		++i;
	if (i == g_items.size())
		g_items.push_back(nullptr);
	g_items[i] = new HamItemInfo();
	return static_cast<cell>(ITEM_OWNED_TAG | static_cast<uint32_t>(i));
}

cell AMX_NATIVE_CALL FreeHamItemInfo(AMX *amx, cell *params)
{
	const uint32_t h = static_cast<uint32_t>(params[1]);
	const size_t i = h & 0x00FFFFFF;
	if ((h & 0xFF000000) != ITEM_OWNED_TAG || i >= g_items.size() || !g_items[i])
		return 0;
	delete g_items[i];
	g_items[i] = nullptr;
	return 1;
}

/* ------------------------------------------------------------ pdata_cbase */

// Field holding an entity pointer at a PC offset (in cells) of `index`.
bool FindPointer(AMX *amx, int index, int offset, int linuxDiff, FmField &field)
{
	if (!CheckEntity(amx, index))
		return false;
	const int cells = offset + linuxDiff;
	if (cells < 0)
	{
		MF_LogError(amx, AMX_ERR_NATIVE, "Invalid offset provided. (got: %d)", cells);
		return false;
	}
	return FmExpect(amx, index, cells * 4, field, CS16_PD_POINTER, CS16_PD_POINTER);
}

// Compares addresses only: the stored pointer is never dereferenced.
int IndexOfPrivate(const void *ptr)
{
	const edict_t *first = TypeConversion.id_to_edict(0);
	for (int i = 0; i < gpGlobals->maxEntities; ++i)
	{
		if (!first[i].free && first[i].pvPrivateData == ptr)
			return i;
	}
	return -1;
}

cell GetPointer(AMX *amx, cell *params, cell notAnEntity)
{
	FmField field;
	if (!FindPointer(amx, params[1], params[2], params[3], field))
		return 0;
	void *ptr;
	memcpy(&ptr, field.address, sizeof(ptr));
	if (!ptr)
		return -1;
	const int index = IndexOfPrivate(ptr);
	return index < 0 ? notAnEntity : index;
}

cell AMX_NATIVE_CALL get_pdata_cbase(AMX *amx, cell *params)
{
	return GetPointer(amx, params, -1);
}

cell AMX_NATIVE_CALL get_pdata_cbase_safe(AMX *amx, cell *params)
{
	return GetPointer(amx, params, -2);
}

cell AMX_NATIVE_CALL set_pdata_cbase(AMX *amx, cell *params)
{
	const int value = params[3];
	if (value != -1 && !CheckEntity(amx, value))
		return 0;
	FmField field;
	if (!FindPointer(amx, params[1], params[2], params[4], field))
		return 0;
	void *ptr = value == -1 ? nullptr : TypeConversion.id_to_cbase(value);
	memcpy(field.address, &ptr, sizeof(ptr));
	return 1;
}

AMX_NATIVE_INFO g_natives[] = {
	{ "RegisterHam", RegisterHam },
	{ "RegisterHamFromEntity", RegisterHamFromEntity },
	{ "ExecuteHam", ExecuteHam },
	{ "ExecuteHamB", ExecuteHamB },
	{ "IsHamValid", IsHamValid },
	{ "DisableHamForward", DisableHamForward },
	{ "EnableHamForward", EnableHamForward },

	{ "GetHamReturnInteger", GetHamReturnInteger },
	{ "GetHamReturnFloat", GetHamReturnFloat },
	{ "GetHamReturnVector", GetHamReturnVector },
	{ "GetHamReturnEntity", GetHamReturnEntity },
	{ "GetHamReturnString", GetHamReturnString },
	{ "GetOrigHamReturnInteger", GetOrigHamReturnInteger },
	{ "GetOrigHamReturnFloat", GetOrigHamReturnFloat },
	{ "GetOrigHamReturnVector", GetOrigHamReturnVector },
	{ "GetOrigHamReturnEntity", GetOrigHamReturnEntity },
	{ "GetOrigHamReturnString", GetOrigHamReturnString },
	{ "SetHamReturnInteger", SetHamReturnInteger },
	{ "SetHamReturnFloat", SetHamReturnFloat },
	{ "SetHamReturnVector", SetHamReturnVector },
	{ "SetHamReturnEntity", SetHamReturnEntity },
	{ "SetHamReturnString", SetHamReturnString },
	{ "GetHamReturnStatus", GetHamReturnStatus },

	{ "SetHamParamInteger", SetHamParamInteger },
	{ "SetHamParamFloat", SetHamParamFloat },
	{ "SetHamParamVector", SetHamParamVector },
	{ "SetHamParamEntity", SetHamParamEntity },
	{ "SetHamParamEntity2", SetHamParamEntity2 },
	{ "SetHamParamString", SetHamParamString },
	{ "SetHamParamTraceResult", SetHamParamTraceResult },
	{ "SetHamParamItemInfo", SetHamParamItemInfo },

	{ "GetHamItemInfo", GetHamItemInfo },
	{ "SetHamItemInfo", SetHamItemInfo },
	{ "CreateHamItemInfo", CreateHamItemInfo },
	{ "FreeHamItemInfo", FreeHamItemInfo },

	{ "get_pdata_cbase", get_pdata_cbase },
	{ "set_pdata_cbase", set_pdata_cbase },
	{ "get_pdata_cbase_safe", get_pdata_cbase_safe },

	{ nullptr, nullptr }
};

void HamCommand()
{
	const char *command = CMD_ARGV(1);
	if (!strcmp(command, "list"))
	{
		for (int id = 0; id < HAM_LAST_ENTRY_DONT_USE_ME_LOL; ++id)
		{
			if (g_functions[id])
				MF_PrintSrvConsole("%-32s %d\n", g_names[id], g_functions[id]->slot);
		}
		return;
	}
	if (!strcmp(command, "hooks"))
	{
		for (int id = 0; id < HAM_LAST_ENTRY_DONT_USE_ME_LOL; ++id)
		{
			for (const Hook *hook : g_hooks[id])
				MF_PrintSrvConsole("%-32s %-24s pre %d post %d\n", g_names[id], hook->classname.c_str(),
					static_cast<int>(hook->pre.size()), static_cast<int>(hook->post.size()));
		}
		return;
	}
	MF_PrintSrvConsole("Usage: ham < list | hooks >\n");
}
} // namespace

void HamDispatch(int id, HamValue *args, HamValue *ret)
{
	const bool doForwards = g_doForwards;
	g_doForwards = true;

	const HamFunction *function = g_functions[id];
	void **vtable = *static_cast<void ***>(args[0].p);
	Hook *hook = FindHook(id, vtable);
	void *original = hook ? hook->original : OriginalOf(vtable + function->slot);
	if (!original)
		return;
	if (!hook || !doForwards)
	{
		function->invoke(original, args, ret);
		return;
	}

	Frame frame;
	frame.function = function;
	memset(frame.args, 0, sizeof(frame.args));
	memcpy(frame.args, args, sizeof(HamValue) * (function->paramCount + 1));
	memset(&frame.ret, 0, sizeof(frame.ret));
	memset(&frame.orig, 0, sizeof(frame.orig));
	frame.status = HAM_UNSET;
	PrepareCells(frame);
	g_frames.push_back(&frame);

	cell last = HAM_UNSET; // upstream decides with the last forward's result
	RunForwards(hook->pre, frame, last);
	if (frame.status < HAM_SUPERCEDE)
		function->invoke(original, frame.args, &frame.orig);
	RunForwards(hook->post, frame, last);
	g_frames.pop_back();

	if (last < HAM_OVERRIDE)
	{
		*ret = frame.orig;
		return;
	}
	*ret = frame.ret;
	if (function->ret == HT_STRING)
	{
		// The pointer must outlive this call.
		static std::string returned[16];
		static int next;
		next = (next + 1) % 16;
		returned[next] = frame.retText;
		ret->s = returned[next].c_str();
	}
}

void OnAmxxAttach()
{
	int count = 0;
	const HamFunction *functions = HamGameFunctions(count);
	for (int i = 0; i < count; ++i)
	{
		if (functions[i].slot >= 0)
			g_functions[functions[i].id] = &functions[i];
	}
	MF_AddNatives(g_natives);
}

void OnAmxxDetach()
{
	RemoveHooks();
	// The game library may be reloaded before this module is used again.
	g_botVtables.clear();
	g_slots.clear();
}

void OnPluginsLoaded()
{
	TypeConversion.init();
}

void OnPluginsUnloaded()
{
	RemoveHooks();
}

void OnMetaAttach()
{
	REG_SVR_COMMAND("ham", HamCommand);
}

void SetClientKeyValue(int clientIndex, char *infobuffer, const char *key, const char *value)
{
	CheckBot(clientIndex, key, value);
	RETURN_META(MRES_IGNORED);
}
