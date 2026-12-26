// Checks the Android Ham Sandwich module. With one player alive in a team, run
// the server command "amxx_ham_smoke", then attack with the knife and run
// "amxx_ham_report" (it kills the player). Checks end in PASS or FAIL.
#include <amxmodx>
#include <fakemeta>
#include <hamsandwich>

new failures
new HamHook:g_hhDamage, bool:g_target_hooked
new g_spawns, g_attacks, g_deploys, g_maxspeed, g_kills, g_thinks
new g_dmg_mode, g_dmg_calls, Float:g_post_damage, g_post_bits, g_status
new g_blood_mode, g_orig_blood, g_post_blood
new g_speed_mode, Float:g_orig_speed
new g_entity_mode, g_entity_answer, g_orig_entity
new g_team_mode
new g_body_mode, Float:g_body_src
new g_ammo_mode, g_ammo_name[32]
new g_trace_mode, g_trace_other, Float:g_trace_fraction, Float:g_trace_dir
new Float:g_post_fraction, Float:g_post_dir
new g_touch_mode, g_touch_other, g_touch_post
new g_iteminfo_name[32]

public plugin_init()
{
	register_plugin("Ham smoke", "1.0", "cs16-client")
	register_srvcmd("amxx_ham_smoke", "cmd_smoke")
	register_srvcmd("amxx_ham_report", "cmd_report")

	RegisterHam(Ham_Spawn, "player", "fw_SpawnPost", 1)
	g_hhDamage = RegisterHamPlayer(Ham_TakeDamage, "fw_TakeDamage")
	RegisterHamPlayer(Ham_TakeDamage, "fw_TakeDamagePost", 1)
	RegisterHam(Ham_Killed, "player", "fw_KilledPost", 1)
	RegisterHam(Ham_BloodColor, "player", "fw_BloodColor")
	RegisterHam(Ham_BloodColor, "player", "fw_BloodColorPost", 1)
	RegisterHam(Ham_Item_GetWeaponPtr, "weapon_knife", "fw_WeaponPtr")
	RegisterHam(Ham_Item_GetWeaponPtr, "weapon_knife", "fw_WeaponPtrPost", 1)
	RegisterHam(Ham_TeamId, "player", "fw_TeamId")
	RegisterHam(Ham_BodyTarget, "player", "fw_BodyTarget", 1)
	RegisterHam(Ham_GiveAmmo, "player", "fw_GiveAmmo")
	RegisterHam(Ham_TraceAttack, "player", "fw_TraceAttack")
	RegisterHam(Ham_TraceAttack, "player", "fw_TraceAttackPost", 1)
	RegisterHam(Ham_CS_Player_ResetMaxSpeed, "player", "fw_MaxSpeedPost", 1)
	RegisterHam(Ham_Item_Deploy, "weapon_knife", "fw_DeployPost", 1)
	RegisterHam(Ham_Weapon_PrimaryAttack, "weapon_knife", "fw_PrimaryAttack")
	RegisterHam(Ham_CS_Item_GetMaxSpeed, "weapon_knife", "fw_ItemSpeed")
	RegisterHam(Ham_CS_Item_GetMaxSpeed, "weapon_knife", "fw_ItemSpeedPost", 1)
	RegisterHam(Ham_Item_GetItemInfo, "weapon_knife", "fw_ItemInfoPost", 1)
}

check(const what[], bool:ok)
{
	if (!ok)
		failures++
	server_print("[ham-smoke] %s %s", what, ok ? "PASS" : "FAIL")
}

// Forwards: they only change something while a test asks for it.
public fw_SpawnPost(id)
	g_spawns++

public fw_TakeDamage(id, inflictor, attacker, Float:damage, bits)
{
	g_dmg_calls++
	if (g_dmg_mode == 1)
	{
		SetHamParamFloat(4, 5.0)
		SetHamParamInteger(5, DMG_NEVERGIB)
	}
	else if (g_dmg_mode == 2)
	{
		SetHamReturnInteger(0)
		return HAM_SUPERCEDE
	}
	return HAM_IGNORED
}

public fw_TakeDamagePost(id, inflictor, attacker, Float:damage, bits)
{
	g_post_damage = damage
	g_post_bits = bits
	g_status = GetHamReturnStatus()
}

public fw_KilledPost(id, attacker, gib)
	g_kills++

public fw_BloodColor(id)
{
	if (!g_blood_mode)
		return HAM_IGNORED
	SetHamReturnInteger(77)
	return HAM_OVERRIDE
}

// As on PC, the last forward that runs, post ones included, decides whether the
// replaced value is used: these post forwards must answer HAM_OVERRIDE too.
public fw_BloodColorPost(id)
{
	if (!g_blood_mode)
		return HAM_IGNORED
	GetOrigHamReturnInteger(g_orig_blood)
	GetHamReturnInteger(g_post_blood)
	return HAM_OVERRIDE
}

public fw_WeaponPtr(weapon)
{
	if (g_entity_mode != 1)
		return HAM_IGNORED
	SetHamReturnEntity(g_entity_answer)
	return HAM_SUPERCEDE
}

public fw_WeaponPtrPost(weapon)
{
	if (!g_entity_mode)
		return HAM_IGNORED
	GetOrigHamReturnEntity(g_orig_entity)
	return g_entity_mode == 1 ? HAM_OVERRIDE : HAM_IGNORED
}

public fw_TeamId(id)
{
	if (!g_team_mode)
		return HAM_IGNORED
	SetHamReturnString("HAM")
	return HAM_SUPERCEDE
}

public fw_BodyTarget(id, const Float:source[3])
{
	if (!g_body_mode)
		return HAM_IGNORED
	g_body_src = source[2]
	new Float:answer[3] = {1.0, 2.0, 3.0}
	SetHamReturnVector(answer)
	return HAM_OVERRIDE
}

public fw_GiveAmmo(id, amount, const name[], max)
{
	if (!g_ammo_mode)
		return HAM_IGNORED
	copy(g_ammo_name, charsmax(g_ammo_name), name)
	SetHamParamString(3, "762Nato")
	return HAM_HANDLED
}

public fw_TraceAttack(id, attacker, Float:damage, const Float:dir[3], tr, bits)
{
	if (!g_trace_mode)
		return HAM_IGNORED
	get_tr2(tr, TR_flFraction, g_trace_fraction)
	g_trace_dir = dir[0]
	new Float:changed[3] = {2.0, 0.0, 0.0}
	SetHamParamVector(4, changed)
	SetHamParamTraceResult(5, g_trace_other)
	return HAM_SUPERCEDE
}

public fw_TraceAttackPost(id, attacker, Float:damage, const Float:dir[3], tr, bits)
{
	if (!g_trace_mode)
		return
	get_tr2(tr, TR_flFraction, g_post_fraction)
	g_post_dir = dir[0]
}

public fw_MaxSpeedPost(id)
	g_maxspeed++

public fw_DeployPost(weapon)
	g_deploys++

public fw_PrimaryAttack(weapon)
	g_attacks++

public fw_ItemSpeed(weapon)
{
	if (!g_speed_mode)
		return HAM_IGNORED
	SetHamReturnFloat(123.0)
	return HAM_SUPERCEDE
}

public fw_ItemSpeedPost(weapon)
{
	if (!g_speed_mode)
		return HAM_IGNORED
	GetOrigHamReturnFloat(g_orig_speed)
	return HAM_OVERRIDE
}

public fw_ItemInfoPost(weapon, info)
	GetHamItemInfo(info, Ham_ItemInfo_pszName, g_iteminfo_name, charsmax(g_iteminfo_name))

public fw_Think(ent)
	g_thinks++

public fw_Touch(ent, other)
{
	g_touch_other = other
	if (g_touch_mode == 1)
		SetHamParamEntity(2, 0)
	else if (g_touch_mode == 2)
		SetHamParamEntity2(2, 0)
}

public fw_TouchPost(ent, other)
	g_touch_post = other

alive_player()
{
	new players[32], num
	get_players(players, num, "a")
	return num ? players[0] : 0
}

public cmd_smoke()
{
	failures = 0
	new id = alive_player()
	if (!id)
	{
		server_print("[ham-smoke] join a team first FAIL")
		return PLUGIN_HANDLED
	}

	check("IsHamValid", IsHamValid(Ham_TakeDamage) && !IsHamValid(Ham_StartSneaking))
	test_spawn(id)
	test_damage(id)
	test_returns(id)
	test_ammo(id)
	test_trace(id)
	test_target(id)
	test_deploy(id)

	new knife = find_knife(id)
	check("player has a knife", knife > 0)
	if (knife > 0)
	{
		test_weapon(id, knife)
		test_pdata(id, knife)
	}

	server_print("[ham-smoke] natives done, failures=%d. Now attack with the knife, then run amxx_ham_report", failures)
	return PLUGIN_HANDLED
}

find_knife(id)
{
	new ent = -1
	while ((ent = engfunc(EngFunc_FindEntityByString, ent, "classname", "weapon_knife")) > 0)
	{
		if (pev(ent, pev_owner) == id)
			return ent
	}
	return 0
}

test_spawn(id)
{
	new before = g_spawns
	ExecuteHamB(Ham_CS_RoundRespawn, id)
	check("respawn runs the Spawn hook", g_spawns > before && is_user_alive(id) == 1)
}

damage(id)
	return ExecuteHamB(Ham_TakeDamage, id, 0, 0, 10.0, DMG_GENERIC)

Float:health_of(id)
{
	new Float:health
	pev(id, pev_health, health)
	return health
}

test_damage(id)
{
	new Float:armor
	pev(id, pev_armorvalue, armor)
	set_pev(id, pev_armorvalue, 0.0)

	set_pev(id, pev_health, 100.0)
	g_dmg_mode = 1
	damage(id)
	check("SetHamParamFloat changes the damage", health_of(id) == 95.0)
	check("post sees the new parameters", g_post_damage == 5.0 && g_post_bits == DMG_NEVERGIB)

	set_pev(id, pev_health, 100.0)
	g_dmg_mode = 2
	new ret = damage(id)
	check("HAM_SUPERCEDE blocks the game", health_of(id) == 100.0 && ret == 0)
	check("GetHamReturnStatus", g_status == HAM_SUPERCEDE)

	new before = g_dmg_calls
	ExecuteHam(Ham_TakeDamage, id, 0, 0, 10.0, DMG_GENERIC)
	check("ExecuteHam skips the hooks", g_dmg_calls == before && health_of(id) == 90.0)

	DisableHamForward(g_hhDamage)
	damage(id)
	check("DisableHamForward", g_dmg_calls == before && health_of(id) == 80.0)
	EnableHamForward(g_hhDamage)
	damage(id)
	check("EnableHamForward", g_dmg_calls == before + 1 && health_of(id) == 80.0)

	g_dmg_mode = 0
	set_pev(id, pev_health, 100.0)
	set_pev(id, pev_armorvalue, armor)
}

test_returns(id)
{
	new blood = ExecuteHam(Ham_BloodColor, id)
	g_blood_mode = 1
	new changed = ExecuteHamB(Ham_BloodColor, id)
	check("HAM_OVERRIDE replaces the return", changed == 77 && g_post_blood == 77)
	check("GetOrigHamReturnInteger", g_orig_blood == blood && blood != 77)
	check("ExecuteHam returns the game value", ExecuteHam(Ham_BloodColor, id) == blood)
	g_blood_mode = 0

	new team[32], again[32], fake[32]
	ExecuteHam(Ham_TeamId, id, team, charsmax(team))
	g_team_mode = 1
	ExecuteHamB(Ham_TeamId, id, fake, charsmax(fake))
	g_team_mode = 0
	ExecuteHamB(Ham_TeamId, id, again, charsmax(again))
	check("SetHamReturnString", bool:equal(fake, "HAM") && bool:equal(team, again))

	new Float:origin[3], Float:source[3], Float:target[3]
	pev(id, pev_origin, origin)
	source[0] = origin[0]
	source[1] = origin[1]
	source[2] = 500.0
	ExecuteHam(Ham_BodyTarget, id, source, target)
	check("vector return", floatabs(target[0] - origin[0]) < 1.0 && floatabs(target[2] - origin[2]) < 100.0)
	g_body_mode = 1
	ExecuteHamB(Ham_BodyTarget, id, source, target)
	g_body_mode = 0
	check("vector parameter and SetHamReturnVector",
		g_body_src == 500.0 && target[0] == 1.0 && target[1] == 2.0 && target[2] == 3.0)
}

test_ammo(id)
{
	new index = ExecuteHam(Ham_GiveAmmo, id, 1, "762Nato", 999)
	g_ammo_mode = 1
	new changed = ExecuteHamB(Ham_GiveAmmo, id, 1, "9mm", 999)
	g_ammo_mode = 0
	check("string parameter", bool:equal(g_ammo_name, "9mm"))
	check("SetHamParamString", index >= 0 && changed == index)
}

test_trace(id)
{
	new tr = create_tr2()
	g_trace_other = create_tr2()
	set_tr2(tr, TR_flFraction, 0.5)
	set_tr2(g_trace_other, TR_flFraction, 0.25)

	new Float:dir[3] = {1.0, 0.0, 0.0}
	g_trace_mode = 1
	ExecuteHamB(Ham_TraceAttack, id, 0, 1.0, dir, tr, DMG_BULLET)
	g_trace_mode = 0
	check("trace handle and vector parameters", g_trace_fraction == 0.5 && g_trace_dir == 1.0)
	check("SetHamParamTraceResult and SetHamParamVector", g_post_fraction == 0.25 && g_post_dir == 2.0)
	free_tr2(tr)
	free_tr2(g_trace_other)
}

test_target(id)
{
	new ent = engfunc(EngFunc_CreateNamedEntity, engfunc(EngFunc_AllocString, "info_target"))
	if (!g_target_hooked)
	{
		g_target_hooked = true
		RegisterHamFromEntity(Ham_Think, ent, "fw_Think")
		RegisterHamFromEntity(Ham_Touch, ent, "fw_Touch")
		RegisterHamFromEntity(Ham_Touch, ent, "fw_TouchPost", 1)
	}

	new before = g_thinks
	ExecuteHamB(Ham_Think, ent)
	check("RegisterHamFromEntity", g_thinks == before + 1)

	g_touch_mode = 0
	ExecuteHamB(Ham_Touch, ent, id)
	check("entity parameter", g_touch_other == id && g_touch_post == id)
	g_touch_mode = 1
	ExecuteHamB(Ham_Touch, ent, id)
	check("SetHamParamEntity", g_touch_post == id)
	g_touch_mode = 2
	ExecuteHamB(Ham_Touch, ent, id)
	check("SetHamParamEntity2", g_touch_post == 0)
	g_touch_mode = 0
	engfunc(EngFunc_RemoveEntity, ent)
}

test_deploy(id)
{
	// The game itself calls Deploy: switch to another weapon and back.
	new deploys = g_deploys
	engclient_cmd(id, "weapon_usp")
	engclient_cmd(id, "weapon_glock18")
	engclient_cmd(id, "weapon_knife")
	check("Item_Deploy hook on weapon switch", g_deploys > deploys)
}

test_weapon(id, knife)
{
	check("entity return", ExecuteHam(Ham_Item_GetWeaponPtr, knife) == knife)
	g_entity_mode = 2
	ExecuteHamB(Ham_Item_GetWeaponPtr, knife)
	check("GetOrigHamReturnEntity", g_orig_entity == knife)
	g_entity_mode = 1
	g_entity_answer = id
	new answer = ExecuteHamB(Ham_Item_GetWeaponPtr, knife)
	g_entity_mode = 0
	check("SetHamReturnEntity", answer == id)

	new Float:speed
	ExecuteHam(Ham_CS_Item_GetMaxSpeed, knife, speed)
	check("float return", speed == 250.0)
	g_speed_mode = 1
	g_orig_speed = -1.0
	ExecuteHamB(Ham_CS_Item_GetMaxSpeed, knife, speed)
	g_speed_mode = 0
	check("SetHamReturnFloat", speed == 123.0 && g_orig_speed == 0.0)

	new info = CreateHamItemInfo()
	g_iteminfo_name[0] = 0
	ExecuteHamB(Ham_Item_GetItemInfo, knife, info)
	new name[32]
	GetHamItemInfo(info, Ham_ItemInfo_pszName, name, charsmax(name))
	check("Item_GetItemInfo", bool:equal(name, "weapon_knife") && GetHamItemInfo(info, Ham_ItemInfo_iId) == CSW_KNIFE)
	check("GetHamItemInfo in a hook", bool:equal(g_iteminfo_name, "weapon_knife"))
	SetHamItemInfo(info, Ham_ItemInfo_iSlot, 4)
	check("SetHamItemInfo", GetHamItemInfo(info, Ham_ItemInfo_iSlot) == 4)
	check("FreeHamItemInfo", FreeHamItemInfo(info) == 1)
}

test_pdata(id, knife)
{
	// m_pPlayer 41 (linux diff 4), m_pActiveItem 373, m_pLastItem 375.
	check("get_pdata_cbase", get_pdata_cbase(knife, 41, 4) == id && get_pdata_cbase(id, 373) == knife)
	new last = get_pdata_cbase(id, 375)
	set_pdata_cbase(id, 375, knife)
	check("set_pdata_cbase", get_pdata_cbase(id, 375) == knife)
	set_pdata_cbase(id, 375, last)
	check("get_pdata_cbase_safe", get_pdata_cbase_safe(knife, 41, 4) == id)
}

public cmd_report()
{
	check("knife PrimaryAttack hook (attack first)", g_attacks > 0)
	check("ResetMaxSpeed hook", g_maxspeed > 0)
	new id = alive_player()
	if (id)
	{
		new before = g_kills
		ExecuteHamB(Ham_TakeDamage, id, 0, 0, 1000.0, DMG_GENERIC)
		check("Killed hook", g_kills == before + 1 && !is_user_alive(id))
	}
	server_print("[ham-smoke] finished, failures=%d", failures)
	return PLUGIN_HANDLED
}
