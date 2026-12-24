// Checks the Android CStrike module. With one player alive in a team, run the
// server command "amxx_cstrike_smoke", then buy something and run
// "amxx_cstrike_report" (it respawns you once). Checks end in PASS or FAIL;
// "info" lines only print raw game values.
#include <amxmodx>
#include <cstrike>
#include <engine>
#include <fun>

new failures
new g_internal, g_attempt, g_bought

public plugin_init()
{
	register_plugin("CStrike smoke", "1.0", "cs16-client")
	register_srvcmd("amxx_cstrike_smoke", "cmd_smoke")
	register_srvcmd("amxx_cstrike_report", "cmd_report")
}

check(const what[], bool:ok)
{
	if (!ok)
		failures++
	server_print("[cs-smoke] %s %s", what, ok ? "PASS" : "FAIL")
}

pick_player()
{
	new players[32], num
	get_players(players, num, "a")
	return num ? players[0] : 0
}

public CS_InternalCommand(id, const command[])
	g_internal++

public CS_OnBuyAttempt(id, item)
	g_attempt++

public CS_OnBuy(id, item)
	g_bought++

public cmd_smoke()
{
	failures = 0
	new id = pick_player()
	if (!id)
	{
		server_print("[cs-smoke] join a team first FAIL")
		return PLUGIN_HANDLED
	}

	// Values the game itself wrote: these prove the field offsets.
	new CsTeams:team = cs_get_user_team(id)
	check("team", team == CS_TEAM_CT || team == CS_TEAM_T)
	server_print("[cs-smoke] info money=%d mp_startmoney=%d", cs_get_user_money(id), get_cvar_num("mp_startmoney"))
	check("deaths start at zero", cs_get_user_deaths(id) == 0)

	new model[32], original[32]
	cs_get_user_model(id, original, charsmax(original))
	check("model name", original[0] != 0)
	new weapon = cs_get_user_weapon(id)
	server_print("[cs-smoke] info active weapon=%d entity=%d", weapon, cs_get_user_weapon_entity(id))

	give_item(id, "item_assaultsuit")
	new CsArmorType:armor
	check("armor given by the game", cs_get_user_armor(id, armor) == 100 && armor == CS_ARMOR_VESTHELM)

	check("no primary yet", !cs_get_user_hasprim(id))
	new ak = give_item(id, "weapon_ak47")
	check("primary given by the game", bool:cs_get_user_hasprim(id))
	check("weapon id", cs_get_weapon_id(ak) == CSW_AK47)
	check("clip filled by the game", cs_get_weapon_ammo(ak) == 30)

	// Round trips.
	cs_set_user_money(id, 4321)
	check("set money", cs_get_user_money(id) == 4321)
	cs_set_user_deaths(id, 3)
	check("set deaths", cs_get_user_deaths(id) == 3)
	cs_set_weapon_ammo(ak, 11)
	check("set clip", cs_get_weapon_ammo(ak) == 11 && cs_get_weapon_id(ak) == CSW_AK47)
	cs_set_user_bpammo(id, CSW_AK47, 77)
	check("set backpack ammo", cs_get_user_bpammo(id, CSW_AK47) == 77)
	cs_set_user_armor(id, 55, CS_ARMOR_KEVLAR)
	check("set armor", cs_get_user_armor(id, armor) == 55 && armor == CS_ARMOR_KEVLAR)
	cs_set_user_nvg(id, 1)
	check("set nvg", cs_get_user_nvg(id) == 1 && cs_get_user_money(id) == 4321)
	cs_set_user_vip(id, 1)
	check("set vip", cs_get_user_vip(id) == 1)
	cs_set_user_vip(id, 0)
	cs_set_user_tked(id, 1, 0)
	check("set team killer", cs_get_user_tked(id) == 1)
	cs_set_user_tked(id, 0, 0)
	cs_set_user_hostagekills(id, 2)
	check("set hostage kills", cs_get_user_hostagekills(id) == 2)
	cs_set_user_lastactivity(id, 5.0)
	check("set last activity", cs_get_user_lastactivity(id) == 5.0)
	// Raw game fields (train state and HUD hide flags), so only printed.
	server_print("[cs-smoke] info driving=%d stationary=%d", cs_get_user_driving(id), cs_get_user_stationary(id))
	cs_get_user_mapzones(id)
	cs_get_user_buyzone(id)

	cs_set_user_zoom(id, CS_SET_AUGSG552_ZOOM, 0)
	check("set zoom", cs_get_user_zoom(id) == CS_SET_AUGSG552_ZOOM)
	cs_set_user_zoom(id, CS_RESET_ZOOM, 0)

	cs_set_user_submodel(id, 1)
	check("set submodel", cs_get_user_submodel(id) == 1)
	cs_set_user_submodel(id, 0)

	cs_set_user_model(id, "vip")
	cs_get_user_model(id, model, charsmax(model))
	check("set model", equal(model, "vip") != 0)
	cs_reset_user_model(id)

	cs_set_user_team(id, CS_TEAM_T, CS_T_LEET)
	cs_get_user_model(id, model, charsmax(model))
	check("switch to terrorist", cs_get_user_team(id) == CS_TEAM_T && equal(model, "leet"))
	cs_set_user_plant(id, 1, 0)
	check("set c4 carrier", cs_get_user_plant(id) == 1)
	cs_set_user_plant(id, 0, 0)
	cs_set_user_team(id, CS_TEAM_CT, CS_CT_GIGN)
	check("switch back", cs_get_user_team(id) == CS_TEAM_CT)

	cs_set_user_defuse(id, 1)
	check("set defuser", cs_get_user_defuse(id) == 1)
	cs_set_user_defuse(id, 0)
	check("remove defuser", cs_get_user_defuse(id) == 0)

	// Weapon modes.
	new m4 = give_item(id, "weapon_m4a1")
	cs_set_weapon_silen(m4, 1, 0)
	check("set silencer", cs_get_weapon_silen(m4) == 1)
	new famas = give_item(id, "weapon_famas")
	cs_set_weapon_burst(famas, 1)
	check("set burst", cs_get_weapon_burst(famas) == 1)

	// A dropped weapon keeps its item inside a weaponbox pointer array.
	engclient_cmd(id, "drop", "weapon_famas")
	new box = find_ent_by_class(0, "weaponbox"), boxed
	while (box && !boxed)
	{
		boxed = cs_get_weaponbox_item(box)
		if (!boxed)
			box = find_ent_by_class(box, "weaponbox")
	}
	check("weaponbox item", boxed > 0 && cs_get_weapon_id(boxed) != 0)

	new armoury = cs_create_entity("armoury_entity")
	DispatchSpawn(armoury)
	cs_set_armoury_type(armoury, CSW_AWP, 2)
	check("armoury type", cs_get_armoury_type(armoury) == CSW_AWP)

	new bomb = cs_create_entity("grenade")
	cs_set_c4_explode_time(bomb, 12.5)
	check("c4 explode time", cs_get_c4_explode_time(bomb) == 12.5)
	cs_set_c4_defusing(bomb, true)
	check("c4 defusing", cs_get_c4_defusing(bomb))

	new hostage = cs_create_entity("hostage_entity")
	DispatchSpawn(hostage)
	check("hostage entity", bool:is_valid_ent(hostage))
	check("hostage id", cs_get_hostage_id(hostage) >= 0)
	cs_set_hostage_foll(hostage, id)
	check("hostage follows player", cs_get_hostage_foll(hostage) == id)
	cs_set_hostage_foll(hostage, 0)
	check("hostage stops", cs_get_hostage_foll(hostage) == 0)
	cs_set_hostage_lastuse(hostage, 3.0)
	check("hostage last use", cs_get_hostage_lastuse(hostage) == 3.0)
	cs_set_hostage_nextuse(hostage, 4.0)
	check("hostage next use", cs_get_hostage_nextuse(hostage) == 4.0)

	// Entity helpers.
	new ent = cs_create_entity("info_target")
	check("create entity", bool:is_valid_ent(ent))
	cs_set_ent_class(ent, "smoke_class")
	check("rename and find by class", cs_find_ent_by_class(0, "smoke_class") == ent)
	entity_set_edict(ent, EV_ENT_owner, id)
	check("find by owner", cs_find_ent_by_owner(0, "smoke_class", id) == ent)
	remove_entity(ent)

	// Item tables.
	new name[32], translated[32]
	check("item id", cs_get_item_id("ak47") == CSI_AK47)
	check("item alias", cs_get_item_alias(CSI_AK47, name, charsmax(name), translated, charsmax(translated)) && equal(name, "ak47"))
	check("weapon price", cs_get_weapon_info(CSW_AK47, CS_WEAPONINFO_COST) == 2500)

	// Knives are withheld at the next spawn while enabled. cs_user_spawn only
	// respawns dead players (same as on PC), so kill first.
	cs_set_no_knives(1)
	check("no knives enabled", cs_get_no_knives() == 1)
	user_kill(id, 1)
	cs_user_spawn(id)
	check("respawned without knife", is_user_alive(id) && !user_has_weapon(id, CSW_KNIFE))
	cs_set_no_knives(0)

	cs_set_user_money(id, 16000, 0)
	g_internal = g_attempt = g_bought = 0
	server_print("[cs-smoke] natives done, failures=%d. Now buy armor or a weapon.", failures)
	return PLUGIN_HANDLED
}

public cmd_report()
{
	server_print("[cs-smoke] forwards internal=%d attempt=%d bought=%d", g_internal, g_attempt, g_bought)
	check("CS_InternalCommand", g_internal > 0)
	check("CS_OnBuyAttempt", g_attempt > 0)

	// Checked here because the game only allows one suicide per second.
	new id = pick_player()
	if (id)
	{
		user_kill(id, 1)
		cs_user_spawn(id)
		check("respawned with knife", is_user_alive(id) && user_has_weapon(id, CSW_KNIFE))
	}
	server_print("[cs-smoke] finished, failures=%d", failures)
	return PLUGIN_HANDLED
}
