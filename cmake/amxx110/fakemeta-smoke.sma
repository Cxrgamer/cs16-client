// Checks the Android Fakemeta module. With one player alive in a team, run the
// server command "amxx_fm_smoke", then fire a few shots and run
// "amxx_fm_report". Checks end in PASS or FAIL; "info" lines print raw values.
// Offsets are the usual PC ones: the module translates them.
#include <amxmodx>
#include <fakemeta>
#include <fun>

new failures
new g_keyvalues, g_cmds, g_clientdata, g_fullpack, g_traces, g_models, g_userinfo
new bool:g_kv_ok, bool:g_uc_ok, bool:g_cd_ok, bool:g_es_ok, bool:g_tr_ok

public plugin_precache()
	register_forward(FM_KeyValue, "fw_KeyValue")

public plugin_init()
{
	register_plugin("Fakemeta smoke", "1.0", "cs16-client")
	register_srvcmd("amxx_fm_smoke", "cmd_smoke")
	register_srvcmd("amxx_fm_report", "cmd_report")
	register_forward(FM_CmdStart, "fw_CmdStart")
	register_forward(FM_UpdateClientData, "fw_UpdateClientData", 1)
	register_forward(FM_AddToFullPack, "fw_AddToFullPack", 1)
	register_forward(FM_TraceLine, "fw_TraceLine", 1)
	register_forward(FM_SetModel, "fw_SetModel")
	register_forward(FM_ClientUserInfoChanged, "fw_UserInfo")
}

check(const what[], bool:ok)
{
	if (!ok)
		failures++
	server_print("[fm-smoke] %s %s", what, ok ? "PASS" : "FAIL")
}

// Forwards: the handles must be readable.
public fw_KeyValue(ent, kvd)
{
	new key[32]
	get_kvd(kvd, KV_KeyName, key, charsmax(key))
	g_keyvalues++
	if (key[0])
		g_kv_ok = true
}

public fw_CmdStart(id, uc, seed)
{
	g_cmds++
	if (get_uc(uc, UC_Msec) > 0)
		g_uc_ok = true
}

public fw_UpdateClientData(id, sendweapons, cd)
{
	new Float:health, Float:real
	get_cd(cd, CD_Health, health)
	pev(id, pev_health, real)
	g_clientdata++
	if (real > 0.0 && health == real)
		g_cd_ok = true
}

public fw_AddToFullPack(es, e, ent, host, hostflags, player, pset)
{
	if (!player || ent != host)
		return
	g_fullpack++
	if (get_es(es, ES_Number) == e)
		g_es_ok = true
}

public fw_TraceLine(const Float:start[3], const Float:end[3], monsters, skip, tr)
{
	new Float:fraction
	get_tr2(tr, TR_flFraction, fraction)
	g_traces++
	if (fraction >= 0.0 && fraction <= 1.0)
		g_tr_ok = true
}

public fw_SetModel(ent, const model[])
	g_models++

public fw_UserInfo(id, buffer)
{
	new name[32]
	engfunc(EngFunc_InfoKeyValue, buffer, "name", name, charsmax(name))
	if (name[0])
		g_userinfo++
}

public cmd_smoke()
{
	failures = 0
	new players[32], num
	get_players(players, num, "a")
	if (!num)
	{
		server_print("[fm-smoke] join a team first FAIL")
		return PLUGIN_HANDLED
	}
	new id = players[0]

	test_pev(id)
	test_engine(id)
	test_trace(id)
	test_keyvalue()
	test_infobuffer(id)
	test_pdata(id)
	test_gamerules()

	server_print("[fm-smoke] natives done, failures=%d. Now shoot, then run amxx_fm_report", failures)
	return PLUGIN_HANDLED
}

test_pev(id)
{
	new Float:health
	pev(id, pev_health, health)
	check("pev health", health > 0.0)
	set_pev(id, pev_health, 77.0)
	check("set_pev health", get_user_health(id) == 77)
	set_pev(id, pev_health, health)

	new name[32], netname[32], classname[32]
	get_user_name(id, name, charsmax(name))
	pev(id, pev_netname, netname, charsmax(netname))
	check("pev netname", bool:equal(name, netname))
	pev(id, pev_classname, classname, charsmax(classname))
	check("pev classname", bool:equal(classname, "player"))
	check("pev flags", pev(id, pev_flags) & FL_CLIENT != 0)

	new map[32], map2[32]
	get_mapname(map, charsmax(map))
	global_get(glb_mapname, map2, charsmax(map2))
	check("global mapname", bool:equal(map, map2))
	check("global maxClients", global_get(glb_maxClients) == get_maxplayers())
}

test_engine(id)
{
	new ent = engfunc(EngFunc_CreateNamedEntity, engfunc(EngFunc_AllocString, "info_target"))
	check("create entity", ent > 0 && pev_valid(ent) != 0)

	new Float:origin[3], Float:moved[3]
	pev(id, pev_origin, origin)
	engfunc(EngFunc_SetOrigin, ent, origin)
	pev(ent, pev_origin, moved)
	check("set origin", moved[0] == origin[0] && moved[1] == origin[1] && moved[2] == origin[2])

	set_pev(ent, pev_classname, "fm_smoke")
	check("find entity", engfunc(EngFunc_FindEntityByString, -1, "classname", "fm_smoke") == ent)
	engfunc(EngFunc_RemoveEntity, ent)
}

test_trace(id)
{
	new Float:start[3], Float:end[3]
	pev(id, pev_origin, start)
	end[0] = start[0]
	end[1] = start[1]
	end[2] = start[2] - 500.0

	new tr = create_tr2()
	new tr2 = create_tr2()
	check("create_tr2", tr != 0 && tr2 != 0 && tr != tr2)

	new Float:fraction = -1.0
	engfunc(EngFunc_TraceLine, start, end, IGNORE_MONSTERS, id, tr)
	get_tr2(tr, TR_flFraction, fraction)
	check("trace with handle", fraction >= 0.0 && fraction <= 1.0)

	set_tr2(tr, TR_iHitgroup, 3)
	set_tr2(tr2, TR_iHitgroup, 5)
	check("trace handles stay apart", get_tr2(tr, TR_iHitgroup) == 3 && get_tr2(tr2, TR_iHitgroup) == 5)
	check("free_tr2", free_tr2(tr) == 1 && free_tr2(tr2) == 1)
	check("double free refused", free_tr2(tr) == 0)

	fraction = -1.0
	engfunc(EngFunc_TraceLine, start, end, IGNORE_MONSTERS, id, 0)
	get_tr2(0, TR_flFraction, fraction)
	check("global trace", fraction >= 0.0 && fraction <= 1.0)
}

test_keyvalue()
{
	new ent = engfunc(EngFunc_CreateNamedEntity, engfunc(EngFunc_AllocString, "info_target"))
	new kvd = create_kvd()
	set_kvd(kvd, KV_ClassName, "info_target")
	set_kvd(kvd, KV_KeyName, "targetname")
	set_kvd(kvd, KV_Value, "fm_kv")
	set_kvd(kvd, KV_fHandled, 0)

	new value[32]
	get_kvd(kvd, KV_Value, value, charsmax(value))
	check("set/get kvd", bool:equal(value, "fm_kv"))

	dllfunc(DLLFunc_KeyValue, ent, kvd)
	new targetname[32]
	pev(ent, pev_targetname, targetname, charsmax(targetname))
	check("game applied the key value", get_kvd(kvd, KV_fHandled) != 0 && equal(targetname, "fm_kv"))
	check("free_kvd", free_kvd(kvd) == 1)
	engfunc(EngFunc_RemoveEntity, ent)
}

test_infobuffer(id)
{
	new buffer = engfunc(EngFunc_GetInfoKeyBuffer, id)
	check("info buffer handle", buffer != 0 && buffer == engfunc(EngFunc_GetInfoKeyBuffer, id))

	new value[32]
	engfunc(EngFunc_SetClientKeyValue, id, buffer, "fmkey", "hello")
	engfunc(EngFunc_InfoKeyValue, buffer, "fmkey", value, charsmax(value))
	check("set/get info key", bool:equal(value, "hello"))
}

test_pdata(id)
{
	// CBasePlayer: team 114, money 115 (PC offsets, linux diff added by default).
	check("pdata team", get_pdata_int(id, 114) == get_user_team(id))
	new money = get_pdata_int(id, 115)
	check("pdata money matches get_ent_data", money == get_ent_data(id, "CBasePlayer", "m_iAccount"))
	server_print("[fm-smoke] info money=%d", money)
	set_pdata_int(id, 115, 4321)
	check("set_pdata_int", get_pdata_int(id, 115) == 4321)
	set_ent_data(id, "CBasePlayer", "m_iAccount", money)
	check("set_ent_data", get_pdata_int(id, 115) == money)

	new ak = give_item(id, "weapon_ak47")
	check("weapon clip", ak > 0 && get_pdata_int(ak, 51, 4) == 30)
	set_pdata_int(ak, 51, 12, 4)
	check("set weapon clip", get_ent_data(ak, "CBasePlayerWeapon", "m_iClip") == 12)
	set_pdata_int(ak, 51, 30, 4)

	new bool:defuser = get_pdata_bool(id, 774)
	set_pdata_bool(id, 774, true)
	check("pdata bool", get_pdata_bool(id, 774) && get_ent_data(id, "CBasePlayer", "m_bHasDefuser") == 1)
	set_pdata_bool(id, 774, defuser)

	new anim[32]
	get_ent_data_string(id, "CBasePlayer", "m_szAnimExtention", anim, charsmax(anim))
	server_print("[fm-smoke] info anim extension=%s", anim)
	check("ent data string", anim[0] != 0)
}

test_gamerules()
{
	new players = get_gamerules_int("CHalfLifeMultiplay", "m_iNumCT") + get_gamerules_int("CHalfLifeMultiplay", "m_iNumTerrorist")
	new round = get_gamerules_int("CHalfLifeMultiplay", "m_iRoundTime")
	server_print("[fm-smoke] info players in teams=%d round time=%d", players, round)
	check("gamerules int", players >= 1 && round > 0 && round <= 3600)
	new Float:restart = get_gamerules_float("CHalfLifeMultiplay", "m_fTeamCount")
	check("gamerules float", restart >= 0.0)
}

public cmd_report()
{
	server_print("[fm-smoke] info calls: keyvalue=%d cmdstart=%d clientdata=%d fullpack=%d traceline=%d setmodel=%d userinfo=%d",
		g_keyvalues, g_cmds, g_clientdata, g_fullpack, g_traces, g_models, g_userinfo)
	check("forward KeyValue", g_kv_ok)
	check("forward CmdStart", g_uc_ok)
	check("forward UpdateClientData", g_cd_ok)
	check("forward AddToFullPack", g_es_ok)
	check("forward TraceLine (shoot first)", g_tr_ok)
	check("forward SetModel", g_models > 0)
	server_print("[fm-smoke] finished, failures=%d", failures)
	return PLUGIN_HANDLED
}
