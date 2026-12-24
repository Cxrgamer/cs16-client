// Compiled with the ReGameDLL include paths, definitions and flags, so the
// layout seen here is the layout of the game library shipped in the same APK.
// This file only takes offsets and sizes; it must not call into the game.

#include <stddef.h>
#include <string.h>
#include <stdio.h>
#include <stdlib.h>

// Several of the fields AMXX exposes are private in the game classes. Standard
// headers come first because they reject the redefined access keywords.
#include <algorithm>
#include <deque>
#include <fstream>
#include <functional>
#include <iomanip>
#include <list>
#include <map>
#include <sstream>
#include <string>
#include <type_traits>
#include <vector>
#define private public
#define protected public
#include "precompiled.h"
#undef private
#undef protected

#include "cs16_offsets.h"

namespace
{
struct Entry
{
	const char *classname;
	const char *member;
	int offset;
};

// The size check catches a game update that changes a field's type, which
// would otherwise make a native read or write the neighbouring members.
#define FIELD(key_class, key_member, cls, path, type)                               \
	static_assert(sizeof(static_cast<cls *>(nullptr)->path) == sizeof(type),        \
	              "unexpected size of " #cls "::" #path);                          \
	const Entry entry_##key_class##_##key_member =                                   \
		{ #key_class, #key_member, static_cast<int>(offsetof(cls, path)) };

#define PLAYER(member, type) FIELD(CBasePlayer, member, CBasePlayer, member, type)

PLAYER(m_bHasC4, bool)
PLAYER(m_bHasDefuser, bool)
PLAYER(m_bHasNightVision, bool)
PLAYER(m_bHasPrimary, bool)
PLAYER(m_bIsVIP, bool)
PLAYER(m_bJustKilledTeammate, bool)
PLAYER(m_bOwnsShield, bool)
PLAYER(m_fLastMovement, float)
PLAYER(m_iAccount, int)
PLAYER(m_iClientHideHUD, int)
PLAYER(m_iDeaths, int)
PLAYER(m_iFOV, int)
PLAYER(m_iHostagesKilled, int)
PLAYER(m_iKevlar, int)
PLAYER(m_iMenu, int)
PLAYER(m_iModelName, int)
PLAYER(m_iTeam, int)
PLAYER(m_iTrain, int)
PLAYER(m_modelIndexPlayer, int)
FIELD(CBasePlayer, m_pActiveItem, CBasePlayer, m_pActiveItem, void *)
FIELD(CBasePlayer, m_rgAmmo, CBasePlayer, m_rgAmmo[0], int)
FIELD(CBasePlayer, m_signals, CBasePlayer, m_signals, int[2])
FIELD(CBasePlayer, m_szAnimExtention, CBasePlayer, m_szAnimExtention, char[32])

FIELD(CArmoury, m_iCount, CArmoury, m_iCount, int)
FIELD(CArmoury, m_iInitialCount, CArmoury, m_iInitialCount, int)
FIELD(CArmoury, m_iItem, CArmoury, m_iItem, int)

FIELD(CBaseMonster, m_hTargetEnt, CBaseMonster, m_hTargetEnt, EHANDLE)

FIELD(CBasePlayerItem, m_iId, CBasePlayerItem, m_iId, int)

FIELD(CBasePlayerWeapon, m_flNextPrimaryAttack, CBasePlayerWeapon, m_flNextPrimaryAttack, float)
FIELD(CBasePlayerWeapon, m_flNextSecondaryAttack, CBasePlayerWeapon, m_flNextSecondaryAttack, float)
FIELD(CBasePlayerWeapon, m_flTimeWeaponIdle, CBasePlayerWeapon, m_flTimeWeaponIdle, float)
FIELD(CBasePlayerWeapon, m_iClip, CBasePlayerWeapon, m_iClip, int)
FIELD(CBasePlayerWeapon, m_iPrimaryAmmoType, CBasePlayerWeapon, m_iPrimaryAmmoType, int)
FIELD(CBasePlayerWeapon, m_iWeaponState, CBasePlayerWeapon, m_iWeaponState, int)

FIELD(CGrenade, m_bStartDefuse, CGrenade, m_bStartDefuse, bool)
FIELD(CGrenade, m_flC4Blow, CGrenade, m_flC4Blow, float)

FIELD(CHostage, m_flNextChange, CHostage, m_flNextChange, float)
FIELD(CHostage, m_flPathAcquired, CHostage, m_flPathAcquired, float)
FIELD(CHostage, m_iHostageIndex, CHostage, m_iHostageIndex, int)
FIELD(CHostage, m_improv, CHostage, m_improv, void *)

FIELD(CHostageImprov, m_behavior, CHostageImprov, m_behavior, HostageStateMachine)
FIELD(CHostageImprov, m_followState, CHostageImprov, m_followState, HostageFollowState)
FIELD(CHostageImprov, m_idleState, CHostageImprov, m_idleState, HostageIdleState)
FIELD(HostageFollowState, m_leader, HostageFollowState, m_leader, EHANDLE)

// Relative to CHostageImprov::m_behavior. These already include the IImprovEvent
// base that upstream adds by hand as "+ 4".
FIELD(SimpleStateMachine, m_state, HostageStateMachine, m_state, void *)
FIELD(SimpleStateMachine, m_stateTimer, HostageStateMachine, m_stateTimer.m_timestamp, float)

FIELD(CWeaponBox, m_rgpPlayerItems, CWeaponBox, m_rgpPlayerItems[0], void *)

#define REF(key_class, key_member) &entry_##key_class##_##key_member
const Entry *const entries[] =
{
	REF(CBasePlayer, m_bHasC4), REF(CBasePlayer, m_bHasDefuser), REF(CBasePlayer, m_bHasNightVision),
	REF(CBasePlayer, m_bHasPrimary), REF(CBasePlayer, m_bIsVIP), REF(CBasePlayer, m_bJustKilledTeammate),
	REF(CBasePlayer, m_bOwnsShield), REF(CBasePlayer, m_fLastMovement), REF(CBasePlayer, m_iAccount),
	REF(CBasePlayer, m_iClientHideHUD), REF(CBasePlayer, m_iDeaths), REF(CBasePlayer, m_iFOV),
	REF(CBasePlayer, m_iHostagesKilled), REF(CBasePlayer, m_iKevlar), REF(CBasePlayer, m_iMenu),
	REF(CBasePlayer, m_iModelName), REF(CBasePlayer, m_iTeam), REF(CBasePlayer, m_iTrain),
	REF(CBasePlayer, m_modelIndexPlayer), REF(CBasePlayer, m_pActiveItem), REF(CBasePlayer, m_rgAmmo),
	REF(CBasePlayer, m_signals), REF(CBasePlayer, m_szAnimExtention),
	REF(CArmoury, m_iCount), REF(CArmoury, m_iInitialCount), REF(CArmoury, m_iItem),
	REF(CBaseMonster, m_hTargetEnt), REF(CBasePlayerItem, m_iId),
	REF(CBasePlayerWeapon, m_flNextPrimaryAttack), REF(CBasePlayerWeapon, m_flNextSecondaryAttack),
	REF(CBasePlayerWeapon, m_flTimeWeaponIdle), REF(CBasePlayerWeapon, m_iClip),
	REF(CBasePlayerWeapon, m_iPrimaryAmmoType), REF(CBasePlayerWeapon, m_iWeaponState),
	REF(CGrenade, m_bStartDefuse), REF(CGrenade, m_flC4Blow),
	REF(CHostage, m_flNextChange), REF(CHostage, m_flPathAcquired), REF(CHostage, m_iHostageIndex),
	REF(CHostage, m_improv),
	REF(CHostageImprov, m_behavior), REF(CHostageImprov, m_followState), REF(CHostageImprov, m_idleState),
	REF(HostageFollowState, m_leader),
	REF(SimpleStateMachine, m_state), REF(SimpleStateMachine, m_stateTimer),
	REF(CWeaponBox, m_rgpPlayerItems),
};
}

extern "C" int cs16_offset(const char *classname, const char *member)
{
	for (const Entry *entry : entries)
	{
		if (!strcmp(entry->classname, classname) && !strcmp(entry->member, member))
			return entry->offset;
	}
	return -1;
}
