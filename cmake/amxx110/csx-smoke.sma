// Android port check for CSX (statistics).
// Join a team, add a bot of the other team ("yb add"), then: amxx_csx_smoke
#include <amxmodx>
#include <amxmisc>
#include <hlsdk_const>
#include <csx>
#include <cstrike>
#include <fun>
#include <hamsandwich>

#define HEGRENADE 4
#define AK47 28

new g_checks, g_fail
new g_damage, g_damageValue, g_deaths, g_grenades
new g_planting, g_planted, g_exploded
new g_attacker, g_victim, g_kills, g_victimDeaths

check(any:ok, const name[])
{
	g_checks++
	if (!ok)
	{
		g_fail++
		server_print("amxx_csx_smoke FAIL %s", name)
		log_amx("amxx_csx_smoke FAIL %s", name)
	}
}

public plugin_init()
{
	register_plugin("Android CSX smoke", "1.0", "cs16-android")
	register_srvcmd("amxx_csx_smoke", "cmd_smoke")
	register_srvcmd("amxx_csx_report", "cmd_report")
}

public plugin_cfg()
{
	// count bots too, so the check works on a local game
	set_cvar_num("csstats_rankbots", 1)
}

public client_damage(attacker, victim, damage, wpnindex, hitplace, TA)
{
	g_damage++
	g_damageValue = damage
}

public client_death(killer, victim, wpnindex, hitplace, TK)
{
	g_deaths++
	server_print("amxx_csx_smoke client_death killer=%d victim=%d weapon=%d", killer, victim, wpnindex)
}

public grenade_throw(index, greindex, wId)
{
	g_grenades++
	server_print("amxx_csx_smoke grenade_throw index=%d weapon=%d", index, wId)
}

public bomb_planting(planter)
	g_planting = planter

public bomb_planted(planter)
	g_planted = planter

public bomb_explode(planter, defuser)
	g_exploded = planter

stats_of(id, &kills, &deaths, &position)
{
	new stats[STATSX_MAX_STATS], hits[MAX_BODYHITS]
	position = get_user_stats(id, stats, hits)
	kills = stats[STATSX_KILLS]
	deaths = stats[STATSX_DEATHS]
}

public cmd_smoke()
{
	g_checks = 0
	g_fail = 0
	g_damage = g_deaths = g_planting = g_planted = g_exploded = 0

	new players[32], num
	get_players(players, num, "a")
	g_attacker = 0
	g_victim = 0
	for (new i = 0; i < num; i++)
	{
		if (!g_attacker)
			g_attacker = players[i]
		else if (cs_get_user_team(players[i]) != cs_get_user_team(g_attacker))
		{
			g_victim = players[i]
			break
		}
	}
	if (!g_victim)
	{
		server_print("amxx_csx_smoke needs two alive players of different teams (yb add)")
		return
	}

	// names come from the game's WeaponList messages
	new name[32]
	xmod_get_wpnname(AK47, name, charsmax(name))
	check(equal(name, "ak47"), "weapon name")
	check(xmod_get_maxweapons() == 38 && xmod_get_stats_size() == 8, "limits")
	new custom = custom_weapon_add("testgun", 0, "testgun_log")
	xmod_get_wpnlogname(custom, name, charsmax(name))
	check(custom >= 32 && equal(name, "testgun_log"), "custom weapon")
	server_print("amxx_csx_smoke map objectives=%d (1 bomb, 2 hostages)", _:get_map_objectives())
	check(get_statsnum() > 0, "rank entries")

	new kills, deaths, position
	stats_of(g_attacker, g_kills, deaths, position)
	check(position > 0, "rank position")
	stats_of(g_victim, kills, g_victimDeaths, position)

	// a real kill through the game's damage code
	set_user_health(g_victim, 30)
	ExecuteHamB(Ham_TakeDamage, g_victim, g_attacker, g_attacker, 500.0, DMG_BULLET)

	// the messages the game sends for the bomb
	emessage_begin(MSG_ONE, get_user_msgid("BarTime"), _, g_attacker)
	ewrite_short(3)
	emessage_end()

	set_task(0.3, "cmd_bomb")
	set_task(1.0, "cmd_after")
}

public cmd_bomb()
{
	emessage_begin(MSG_BROADCAST, get_user_msgid("SendAudio"))
	ewrite_byte(0)
	ewrite_string("%!MRAD_BOMBPL")
	ewrite_short(100)
	emessage_end()
}

public cmd_after()
{
	check(g_damage > 0 && g_damageValue > 0, "client_damage")
	check(g_deaths > 0, "client_death")
	check(g_planting == g_attacker, "bomb_planting")
	check(g_planted == g_attacker, "bomb_planted")

	new kills, deaths, position
	stats_of(g_attacker, kills, deaths, position)
	check(kills == g_kills + 1, "attacker kills")
	stats_of(g_victim, kills, deaths, position)
	check(deaths == g_victimDeaths + 1, "victim deaths")

	new stats[STATSX_MAX_STATS], hits[MAX_BODYHITS], name[32], authid[32]
	get_stats(0, stats, hits, name, charsmax(name), authid, charsmax(authid))
	check(name[0] != 0 && stats[STATSX_RANK] == 1, "top list")

	give_item(g_attacker, "weapon_hegrenade")
	server_print("amxx_csx_smoke now throw the grenade, then: amxx_csx_report")

	server_print("amxx_csx_smoke finished checks=%d failures=%d top=%s kills=%d", g_checks, g_fail, name, stats[STATSX_KILLS])
	log_amx("amxx_csx_smoke finished checks=%d failures=%d", g_checks, g_fail)
}

public cmd_report()
{
	new players[32], num
	get_players(players, num, "ch")
	for (new i = 0; i < num; i++)
	{
		new kills, deaths, position, name[32]
		stats_of(players[i], kills, deaths, position)
		get_user_name(players[i], name, charsmax(name))
		server_print("amxx_csx_report %s kills=%d deaths=%d rank=%d/%d", name, kills, deaths, position, get_statsnum())
	}
	server_print("amxx_csx_report damage=%d deaths=%d grenades=%d exploded=%d", g_damage, g_deaths, g_grenades, g_exploded)
}
