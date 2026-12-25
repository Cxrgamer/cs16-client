// Android: plugins pass PC (i386) pdata offsets. Every access is translated to
// the field this build really has; unknown offsets are rejected, never guessed.
// Included only by Fakemeta's pdata.cpp.
#ifndef CS16_FM_PDATA_H
#define CS16_FM_PDATA_H

#include <string.h>
#include <strings.h>
#include <stdio.h>
#include "pdata_map.h"

struct FmField
{
	char *address;
	int avail; // bytes from address to the end of the field
	Cs16PdataKind kind;
};

static int FmClasses(const char *name, const char **out, char (&weapon)[64])
{
	int n = 0;
	auto add = [&](const char *cls) { out[n++] = cls; };
	auto entity = [&]() { add("CBaseAnimating"); add("CBaseDelay"); add("CBaseEntity"); };
	auto monster = [&]() { add("CBaseMonster"); add("CBaseToggle"); entity(); };

	if (!strcmp(name, "player")) { add("CBasePlayer"); monster(); }
	else if (!strncmp(name, "weapon_", 7))
	{
		if (!strcmp(name + 7, "mp5navy")) add("CMP5N");
		else if (!strcmp(name + 7, "shield")) add("CWShield");
		else { snprintf(weapon, sizeof(weapon), "C%s", name + 7); add(weapon); }
		add("CBasePlayerWeapon"); add("CBasePlayerItem"); entity();
	}
	else if (!strcmp(name, "weaponbox")) { add("CWeaponBox"); add("CBaseEntity"); }
	else if (!strcmp(name, "armoury_entity")) { add("CArmoury"); add("CBaseEntity"); }
	else if (!strcmp(name, "grenade")) { add("CGrenade"); monster(); }
	else if (!strcmp(name, "hostage_entity") || !strcmp(name, "monster_scientist")) { add("CHostage"); monster(); }
	else if (!strncmp(name, "func_door", 9)) { add("CBaseDoor"); add("CBaseToggle"); entity(); }
	else if (!strcmp(name, "func_button")) { add("CBaseButton"); add("CBaseToggle"); entity(); }
	else { add("CBaseToggle"); entity(); }
	return n;
}

static bool FmLookup(AMX *amx, int index, int pcByte, FmField &field)
{
	edict_t *edict = TypeConversion.id_to_edict(index);
	const char *name = STRING(edict->v.classname);
	const char *classes[8];
	char weapon[64];
	const int count = FmClasses(name, classes, weapon);

	for (int c = 0; c < count; c++)
	{
		for (int i = 0; i < cs16_pdata_count; i++)
		{
			const Cs16PdataEntry &e = cs16_pdata_entries[i];
			const int delta = pcByte - e.pcOffset;
			if (delta < 0 || delta >= e.pcSize * e.count || strcasecmp(e.classname, classes[c]))
				continue;
			const int element = delta / e.pcSize, rest = delta % e.pcSize;
			// Elements that changed size can only be addressed at their start.
			if (rest && (e.size != e.pcSize || e.kind >= CS16_PD_CHARPTR))
				continue;
			field.address = static_cast<char *>(edict->pvPrivateData) + e.offset + element * e.size + rest;
			field.avail = e.kind <= CS16_PD_CHARS ? e.size * (e.count - element) - rest : e.size;
			field.kind = e.kind;
			return true;
		}
	}
	MF_LogError(amx, AMX_ERR_NATIVE, "pdata offset %d is not a known field of %s on Android", pcByte, name);
	return false;
}

static bool FmExpect(AMX *amx, int index, int pcByte, FmField &field, Cs16PdataKind a, Cs16PdataKind b)
{
	if (!FmLookup(amx, index, pcByte, field))
		return false;
	if (field.kind == a || field.kind == b)
		return true;
	MF_LogError(amx, AMX_ERR_NATIVE, "pdata offset %d holds another type of field", pcByte);
	return false;
}

// Never reads or writes past the field: an int access on a bool touches only
// the bool.
template <typename T> static T FmRead(AMX *amx, int index, int pcByte)
{
	T value;
	memset(static_cast<void *>(&value), 0, sizeof(value));
	FmField f;
	if (FmExpect(amx, index, pcByte, f, CS16_PD_VALUE, CS16_PD_CHARS))
		memcpy(static_cast<void *>(&value), f.address, f.avail < (int)sizeof(T) ? f.avail : sizeof(T));
	return value;
}

template <typename T> static void FmWrite(AMX *amx, int index, int pcByte, const T &value)
{
	FmField f;
	if (FmExpect(amx, index, pcByte, f, CS16_PD_VALUE, CS16_PD_CHARS))
		memcpy(f.address, static_cast<const void *>(&value), f.avail < (int)sizeof(T) ? f.avail : sizeof(T));
}

static edict_t *FmReadEdict(AMX *amx, int index, int pcByte, bool handle)
{
	FmField f;
	const Cs16PdataKind kind = handle ? CS16_PD_EHANDLE : CS16_PD_EDICT;
	if (!FmExpect(amx, index, pcByte, f, kind, kind))
		return nullptr;
	return handle ? reinterpret_cast<EHANDLE *>(f.address)->Get() : *reinterpret_cast<edict_t **>(f.address);
}

static void FmWriteEdict(AMX *amx, int index, int pcByte, edict_t *value, bool handle)
{
	FmField f;
	const Cs16PdataKind kind = handle ? CS16_PD_EHANDLE : CS16_PD_EDICT;
	if (!FmExpect(amx, index, pcByte, f, kind, kind))
		return;
	if (handle)
		reinterpret_cast<EHANDLE *>(f.address)->Set(value);
	else
		*reinterpret_cast<edict_t **>(f.address) = value;
}

#endif
