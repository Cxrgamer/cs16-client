// Compiled with the ReGameDLL include paths, definitions and flags, so vtable
// layout and signatures are those of the game library shipped in the same APK.
// It references no game symbol: every call goes through a function pointer that
// came out of an object's vtable.
//
// Upstream AMXX writes x86 machine code at run time for each hook. Here every
// function has an ordinary C++ thunk with the signature of the virtual method,
// and that thunk is what goes into the vtable slot.

#include <stddef.h>
#include <stdint.h>
#include <string.h>
#include <type_traits>
#include <utility>

#include "precompiled.h"

#include "ham_const.h"
#include "ham_bridge.h"

static_assert(sizeof(HamItemInfo) == sizeof(ItemInfo)
	&& offsetof(HamItemInfo, pszName) == offsetof(ItemInfo, pszName)
	&& offsetof(HamItemInfo, iWeight) == offsetof(ItemInfo, iWeight), "ItemInfo layout changed");
static_assert(sizeof(Vector) == 3 * sizeof(float), "Vector layout changed");

namespace
{
// How each parameter or return type travels in a HamValue.
template <typename T, typename Enable = void> struct Convert;

template <typename T>
struct Convert<T, typename std::enable_if<std::is_integral<T>::value || std::is_enum<T>::value>::type>
{
	static_assert(sizeof(T) <= sizeof(int), "wider than a cell");
	static HamType type() { return HT_INT; }
	static void put(HamValue &v, T x) { v.i = static_cast<int>(x); }
	static T get(HamValue &v) { return static_cast<T>(v.i); }
};

template <> struct Convert<float>
{
	static HamType type() { return HT_FLOAT; }
	static void put(HamValue &v, float x) { v.f = x; }
	static float get(HamValue &v) { return v.f; }
};

// The game headers rename string_t to QString, a wrapper around the same value.
template <> struct Convert<QString>
{
	static HamType type() { return HT_INT; }
	static void put(HamValue &v, QString x) { v.i = static_cast<int>(static_cast<QString::qstring_t>(x)); }
	static QString get(HamValue &v) { return QString(static_cast<QString::qstring_t>(v.i)); }
};

template <> struct Convert<Vector>
{
	static HamType type() { return HT_VECTOR; }
	static void put(HamValue &v, const Vector &x) { v.vec[0] = x.x; v.vec[1] = x.y; v.vec[2] = x.z; }
	static Vector get(HamValue &v) { return Vector(v.vec[0], v.vec[1], v.vec[2]); }
};

template <> struct Convert<const Vector &>
{
	static HamType type() { return HT_PVECTOR; }
	static void put(HamValue &v, const Vector &x) { v.p = const_cast<Vector *>(&x); }
	static Vector &get(HamValue &v) { return *static_cast<Vector *>(v.p); }
};

template <> struct Convert<const Vector *>
{
	static HamType type() { return HT_PVECTOR; }
	static void put(HamValue &v, const Vector *x) { v.p = const_cast<Vector *>(x); }
	static const Vector *get(HamValue &v) { return static_cast<const Vector *>(v.p); }
};

template <> struct Convert<const char *>
{
	static HamType type() { return HT_STRING; }
	static void put(HamValue &v, const char *x) { v.s = x; }
	static const char *get(HamValue &v) { return v.s; }
};

template <typename T, HamType Type> struct ConvertPointer
{
	static HamType type() { return Type; }
	static void put(HamValue &v, T *x) { v.p = x; }
	static T *get(HamValue &v) { return static_cast<T *>(v.p); }
};

template <> struct Convert<entvars_t *> : ConvertPointer<entvars_t, HT_ENTVAR> {};
template <> struct Convert<TraceResult *> : ConvertPointer<TraceResult, HT_TRACE> {};
template <> struct Convert<KeyValueData *> : ConvertPointer<KeyValueData, HT_KEYVALUE> {};
template <> struct Convert<ItemInfo *> : ConvertPointer<ItemInfo, HT_ITEMINFO> {};

template <typename T>
struct Convert<T *, typename std::enable_if<std::is_base_of<CBaseEntity, T>::value>::type>
{
	static HamType type() { return HT_CBASE; }
	static void put(HamValue &v, T *x) { v.p = static_cast<CBaseEntity *>(x); }
	static T *get(HamValue &v) { return static_cast<T *>(static_cast<CBaseEntity *>(v.p)); }
};

// CSquadMonster is only declared in this game; the pointer is always NULL.
template <> struct Convert<CSquadMonster *>
{
	static HamType type() { return HT_CBASE; }
	static void put(HamValue &v, CSquadMonster *x) { v.p = reinterpret_cast<CBaseEntity *>(x); }
	static CSquadMonster *get(HamValue &v) { return reinterpret_cast<CSquadMonster *>(v.p); }
};

template <typename R> struct Result
{
	static HamType type() { return Convert<R>::type(); }
	template <typename F, typename... A> static void call(HamValue &out, F function, A &&... args)
	{
		Convert<R>::put(out, function(std::forward<A>(args)...));
	}
	static R get(HamValue &v) { return Convert<R>::get(v); }
};

template <> struct Result<void>
{
	static HamType type() { return HT_VOID; }
	template <typename F, typename... A> static void call(HamValue &, F function, A &&... args)
	{
		function(std::forward<A>(args)...);
	}
	static void get(HamValue &) {}
};

// Index of a virtual method in the vtable, read from its member pointer
// (Itanium C++ ABI). -1 when the method is not virtual in this build.
template <typename Method> int VirtualSlot(Method method)
{
	static_assert(sizeof(Method) == 2 * sizeof(intptr_t), "unexpected member pointer");
	intptr_t raw[2];
	memcpy(raw, &method, sizeof(raw));
#if defined(__arm__) || defined(__aarch64__)
	// ARM variant: the virtual flag is the low bit of the adjustment.
	if (!(raw[1] & 1) || (raw[1] >> 1) != 0)
		return -1;
	return static_cast<int>(raw[0] / static_cast<intptr_t>(sizeof(void *)));
#else
	if (!(raw[0] & 1) || raw[1] != 0)
		return -1;
	return static_cast<int>((raw[0] - 1) / static_cast<intptr_t>(sizeof(void *)));
#endif
}

template <int Id, typename Method, Method method> struct Virtual;

// A free function taking the object first has the calling convention of the
// method it replaces (also for Vector results).
template <int Id, typename C, typename R, typename... A, R (C::*method)(A...)>
struct Virtual<Id, R (C::*)(A...), method>
{
	static_assert(sizeof...(A) <= HAM_MAX_PARAMS, "raise HAM_MAX_PARAMS");

	static R thunk(C *self, A... args)
	{
		HamValue values[sizeof...(A) + 1];
		memset(values, 0, sizeof(values));
		values[0].p = static_cast<CBaseEntity *>(self);
		int n = 1;
		const int expand[] = { 0, (Convert<A>::put(values[n++], args), 0)... };
		(void)expand;
		(void)n;

		HamValue result;
		memset(&result, 0, sizeof(result));
		HamDispatch(Id, values, &result);
		return Result<R>::get(result);
	}

	template <size_t... I>
	static void call(R (*function)(C *, A...), HamValue *values, HamValue &result, std::index_sequence<I...>)
	{
		C *self = static_cast<C *>(static_cast<CBaseEntity *>(values[0].p));
		Result<R>::call(result, function, self, Convert<A>::get(values[I + 1])...);
	}

	static void invoke(void *function, HamValue *values, HamValue *result)
	{
		call(reinterpret_cast<R (*)(C *, A...)>(function), values, *result, std::index_sequence_for<A...>());
	}

	static HamFunction describe(HamClass klass)
	{
		HamFunction f;
		memset(&f, 0, sizeof(f));
		f.id = Id;
		f.slot = VirtualSlot(method);
		f.klass = klass;
		f.ret = Result<R>::type();
		f.paramCount = sizeof...(A);
		const HamType types[] = { HT_VOID, Convert<A>::type()... };
		for (size_t i = 0; i < sizeof...(A); ++i)
			f.params[i] = types[i + 1];
		f.thunk = reinterpret_cast<void *>(&thunk);
		f.invoke = &invoke;
		return f;
	}
};

using SeesEntity = BOOL (CBaseEntity::*)(CBaseEntity *);
using SeesPoint = BOOL (CBaseEntity::*)(const Vector &);
using ConeEntity = BOOL (CBaseMonster::*)(CBaseEntity *);
using ConePoint = BOOL (CBaseMonster::*)(const Vector *);
} // namespace

#define HAM(id, klass, cls, method) Virtual<id, decltype(&cls::method), &cls::method>::describe(klass)
#define HAM_OVERLOAD(id, klass, signature, cls, method) Virtual<id, signature, &cls::method>::describe(klass)

// The functions of AMXX's cstrike gamedata. Ham_StartSneaking and
// Ham_StopSneaking are absent: ReGameDLL made them non virtual.
const HamFunction *HamGameFunctions(int &count)
{
	static const HamFunction functions[] = {
		HAM(Ham_Spawn, HC_ENTITY, CBaseEntity, Spawn),
		HAM(Ham_Precache, HC_ENTITY, CBaseEntity, Precache),
		HAM(Ham_Keyvalue, HC_ENTITY, CBaseEntity, KeyValue),
		HAM(Ham_ObjectCaps, HC_ENTITY, CBaseEntity, ObjectCaps),
		HAM(Ham_Activate, HC_ENTITY, CBaseEntity, Activate),
		HAM(Ham_SetObjectCollisionBox, HC_ENTITY, CBaseEntity, SetObjectCollisionBox),
		HAM(Ham_Classify, HC_ENTITY, CBaseEntity, Classify),
		HAM(Ham_DeathNotice, HC_ENTITY, CBaseEntity, DeathNotice),
		HAM(Ham_TraceAttack, HC_ENTITY, CBaseEntity, TraceAttack),
		HAM(Ham_TakeDamage, HC_ENTITY, CBaseEntity, TakeDamage),
		HAM(Ham_TakeHealth, HC_ENTITY, CBaseEntity, TakeHealth),
		HAM(Ham_Killed, HC_ENTITY, CBaseEntity, Killed),
		HAM(Ham_BloodColor, HC_ENTITY, CBaseEntity, BloodColor),
		HAM(Ham_TraceBleed, HC_ENTITY, CBaseEntity, TraceBleed),
		HAM(Ham_IsTriggered, HC_ENTITY, CBaseEntity, IsTriggered),
		HAM(Ham_MyMonsterPointer, HC_ENTITY, CBaseEntity, MyMonsterPointer),
		HAM(Ham_MySquadMonsterPointer, HC_ENTITY, CBaseEntity, MySquadMonsterPointer),
		HAM(Ham_GetToggleState, HC_ENTITY, CBaseEntity, GetToggleState),
		HAM(Ham_AddPoints, HC_ENTITY, CBaseEntity, AddPoints),
		HAM(Ham_AddPointsToTeam, HC_ENTITY, CBaseEntity, AddPointsToTeam),
		HAM(Ham_AddPlayerItem, HC_ENTITY, CBaseEntity, AddPlayerItem),
		HAM(Ham_RemovePlayerItem, HC_ENTITY, CBaseEntity, RemovePlayerItem),
		HAM(Ham_GiveAmmo, HC_ENTITY, CBaseEntity, GiveAmmo),
		HAM(Ham_GetDelay, HC_ENTITY, CBaseEntity, GetDelay),
		HAM(Ham_IsMoving, HC_ENTITY, CBaseEntity, IsMoving),
		HAM(Ham_OverrideReset, HC_ENTITY, CBaseEntity, OverrideReset),
		HAM(Ham_DamageDecal, HC_ENTITY, CBaseEntity, DamageDecal),
		HAM(Ham_SetToggleState, HC_ENTITY, CBaseEntity, SetToggleState),
		HAM(Ham_OnControls, HC_ENTITY, CBaseEntity, OnControls),
		HAM(Ham_IsSneaking, HC_ENTITY, CBaseEntity, IsSneaking),
		HAM(Ham_IsAlive, HC_ENTITY, CBaseEntity, IsAlive),
		HAM(Ham_IsBSPModel, HC_ENTITY, CBaseEntity, IsBSPModel),
		HAM(Ham_ReflectGauss, HC_ENTITY, CBaseEntity, ReflectGauss),
		HAM(Ham_HasTarget, HC_ENTITY, CBaseEntity, HasTarget),
		HAM(Ham_IsInWorld, HC_ENTITY, CBaseEntity, IsInWorld),
		HAM(Ham_IsPlayer, HC_ENTITY, CBaseEntity, IsPlayer),
		HAM(Ham_IsNetClient, HC_ENTITY, CBaseEntity, IsNetClient),
		HAM(Ham_TeamId, HC_ENTITY, CBaseEntity, TeamID),
		HAM(Ham_GetNextTarget, HC_ENTITY, CBaseEntity, GetNextTarget),
		HAM(Ham_Think, HC_ENTITY, CBaseEntity, Think),
		HAM(Ham_Touch, HC_ENTITY, CBaseEntity, Touch),
		HAM(Ham_Use, HC_ENTITY, CBaseEntity, Use),
		HAM(Ham_Blocked, HC_ENTITY, CBaseEntity, Blocked),
		HAM(Ham_Respawn, HC_ENTITY, CBaseEntity, Respawn),
		HAM(Ham_UpdateOwner, HC_ENTITY, CBaseEntity, UpdateOwner),
		HAM(Ham_FBecomeProne, HC_ENTITY, CBaseEntity, FBecomeProne),
		HAM(Ham_Center, HC_ENTITY, CBaseEntity, Center),
		HAM(Ham_EyePosition, HC_ENTITY, CBaseEntity, EyePosition),
		HAM(Ham_EarPosition, HC_ENTITY, CBaseEntity, EarPosition),
		HAM(Ham_BodyTarget, HC_ENTITY, CBaseEntity, BodyTarget),
		HAM(Ham_Illumination, HC_ENTITY, CBaseEntity, Illumination),
		HAM_OVERLOAD(Ham_FVisible, HC_ENTITY, SeesEntity, CBaseEntity, FVisible),
		HAM_OVERLOAD(Ham_FVecVisible, HC_ENTITY, SeesPoint, CBaseEntity, FVisible),

		HAM(Ham_ChangeYaw, HC_MONSTER, CBaseMonster, ChangeYaw),
		HAM(Ham_HasHumanGibs, HC_MONSTER, CBaseMonster, HasHumanGibs),
		HAM(Ham_HasAlienGibs, HC_MONSTER, CBaseMonster, HasAlienGibs),
		HAM(Ham_FadeMonster, HC_MONSTER, CBaseMonster, FadeMonster),
		HAM(Ham_GibMonster, HC_MONSTER, CBaseMonster, GibMonster),
		HAM(Ham_GetDeathActivity, HC_MONSTER, CBaseMonster, GetDeathActivity),
		HAM(Ham_BecomeDead, HC_MONSTER, CBaseMonster, BecomeDead),
		HAM(Ham_IRelationship, HC_MONSTER, CBaseMonster, IRelationship),
		HAM(Ham_PainSound, HC_MONSTER, CBaseMonster, PainSound),
		HAM(Ham_ReportAIState, HC_MONSTER, CBaseMonster, ReportAIState),
		HAM(Ham_MonsterInitDead, HC_MONSTER, CBaseMonster, MonsterInitDead),
		HAM(Ham_Look, HC_MONSTER, CBaseMonster, Look),
		HAM(Ham_BestVisibleEnemy, HC_MONSTER, CBaseMonster, BestVisibleEnemy),
		HAM_OVERLOAD(Ham_FInViewCone, HC_MONSTER, ConeEntity, CBaseMonster, FInViewCone),
		HAM_OVERLOAD(Ham_FVecInViewCone, HC_MONSTER, ConePoint, CBaseMonster, FInViewCone),

		HAM(Ham_Player_Jump, HC_PLAYER, CBasePlayer, Jump),
		HAM(Ham_Player_Duck, HC_PLAYER, CBasePlayer, Duck),
		HAM(Ham_Player_PreThink, HC_PLAYER, CBasePlayer, PreThink),
		HAM(Ham_Player_PostThink, HC_PLAYER, CBasePlayer, PostThink),
		HAM(Ham_Player_GetGunPosition, HC_PLAYER, CBasePlayer, GetGunPosition),
		HAM(Ham_Player_ShouldFadeOnDeath, HC_PLAYER, CBasePlayer, ShouldFadeOnDeath),
		HAM(Ham_Player_ImpulseCommands, HC_PLAYER, CBasePlayer, ImpulseCommands),
		HAM(Ham_Player_UpdateClientData, HC_PLAYER, CBasePlayer, UpdateClientData),

		HAM(Ham_Item_AddToPlayer, HC_ITEM, CBasePlayerItem, AddToPlayer),
		HAM(Ham_Item_AddDuplicate, HC_ITEM, CBasePlayerItem, AddDuplicate),
		HAM(Ham_Item_GetItemInfo, HC_ITEM, CBasePlayerItem, GetItemInfo),
		HAM(Ham_Item_CanDeploy, HC_ITEM, CBasePlayerItem, CanDeploy),
		HAM(Ham_Item_Deploy, HC_ITEM, CBasePlayerItem, Deploy),
		HAM(Ham_Item_CanHolster, HC_ITEM, CBasePlayerItem, CanHolster),
		HAM(Ham_Item_Holster, HC_ITEM, CBasePlayerItem, Holster),
		HAM(Ham_Item_UpdateItemInfo, HC_ITEM, CBasePlayerItem, UpdateItemInfo),
		HAM(Ham_Item_PreFrame, HC_ITEM, CBasePlayerItem, ItemPreFrame),
		HAM(Ham_Item_PostFrame, HC_ITEM, CBasePlayerItem, ItemPostFrame),
		HAM(Ham_Item_Drop, HC_ITEM, CBasePlayerItem, Drop),
		HAM(Ham_Item_Kill, HC_ITEM, CBasePlayerItem, Kill),
		HAM(Ham_Item_AttachToPlayer, HC_ITEM, CBasePlayerItem, AttachToPlayer),
		HAM(Ham_Item_PrimaryAmmoIndex, HC_ITEM, CBasePlayerItem, PrimaryAmmoIndex),
		HAM(Ham_Item_SecondaryAmmoIndex, HC_ITEM, CBasePlayerItem, SecondaryAmmoIndex),
		HAM(Ham_Item_UpdateClientData, HC_ITEM, CBasePlayerItem, UpdateClientData),
		HAM(Ham_Item_GetWeaponPtr, HC_ITEM, CBasePlayerItem, GetWeaponPtr),
		HAM(Ham_Item_ItemSlot, HC_ITEM, CBasePlayerItem, iItemSlot),

		HAM(Ham_Weapon_ExtractAmmo, HC_ITEM, CBasePlayerWeapon, ExtractAmmo),
		HAM(Ham_Weapon_ExtractClipAmmo, HC_ITEM, CBasePlayerWeapon, ExtractClipAmmo),
		HAM(Ham_Weapon_AddWeapon, HC_ITEM, CBasePlayerWeapon, AddWeapon),
		HAM(Ham_Weapon_PlayEmptySound, HC_ITEM, CBasePlayerWeapon, PlayEmptySound),
		HAM(Ham_Weapon_ResetEmptySound, HC_ITEM, CBasePlayerWeapon, ResetEmptySound),
		HAM(Ham_Weapon_IsUsable, HC_ITEM, CBasePlayerWeapon, IsUseable),
		HAM(Ham_Weapon_PrimaryAttack, HC_ITEM, CBasePlayerWeapon, PrimaryAttack),
		HAM(Ham_Weapon_SecondaryAttack, HC_ITEM, CBasePlayerWeapon, SecondaryAttack),
		HAM(Ham_Weapon_Reload, HC_ITEM, CBasePlayerWeapon, Reload),
		HAM(Ham_Weapon_WeaponIdle, HC_ITEM, CBasePlayerWeapon, WeaponIdle),
		HAM(Ham_Weapon_RetireWeapon, HC_ITEM, CBasePlayerWeapon, RetireWeapon),
		HAM(Ham_Weapon_ShouldWeaponIdle, HC_ITEM, CBasePlayerWeapon, ShouldWeaponIdle),
		HAM(Ham_Weapon_UseDecrement, HC_ITEM, CBasePlayerWeapon, UseDecrement),

		HAM(Ham_CS_Restart, HC_ENTITY, CBaseEntity, Restart),
		HAM(Ham_CS_RoundRespawn, HC_PLAYER, CBasePlayer, RoundRespawn),
		HAM(Ham_CS_Item_CanDrop, HC_ITEM, CBasePlayerItem, CanDrop),
		HAM(Ham_CS_Item_IsWeapon, HC_ITEM, CBasePlayerItem, IsWeapon),
		HAM(Ham_CS_Item_GetMaxSpeed, HC_ITEM, CBasePlayerItem, GetMaxSpeed),
		HAM(Ham_CS_Weapon_SendWeaponAnim, HC_ITEM, CBasePlayerWeapon, SendWeaponAnim),
		HAM(Ham_CS_Player_ResetMaxSpeed, HC_PLAYER, CBasePlayer, ResetMaxSpeed),
		HAM(Ham_CS_Player_IsBot, HC_PLAYER, CBasePlayer, IsBot),
		HAM(Ham_CS_Player_GetAutoaimVector, HC_PLAYER, CBasePlayer, GetAutoaimVector),
		HAM(Ham_CS_Player_Blind, HC_PLAYER, CBasePlayer, Blind),
		HAM(Ham_CS_Player_OnTouchingWeapon, HC_PLAYER, CBasePlayer, OnTouchingWeapon),
	};
	count = static_cast<int>(sizeof(functions) / sizeof(functions[0]));
	return functions;
}
