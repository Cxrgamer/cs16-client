// Run only on an offline local test map. Compile with official AMXX 1.10.
// amxx_engine_smoke  -> checks the natives (switches to third person and strips your weapons).
// amxx_engine_report -> prints callback counters and restores camera and lights.
#include <amxmodx>
#include <engine>
#include <fun>

new g_fail, g_playargs, g_kvargs, g_think, g_pfnthink, g_touch, g_impulse, g_cmdstart, g_pre, g_post, g_spawnfw, g_kv, g_play, g_frame
new g_ent, g_other

check(bool:ok, const name[])
{
    if (!ok) g_fail++
    server_print("[engine-smoke] %s %s", ok ? "PASS" : "FAIL", name)
}

public plugin_precache()
{
    precache_model("models/w_awp.mdl")
}

public plugin_init()
{
    register_plugin("Engine smoke", "1.0", "CS16")
    register_srvcmd("amxx_engine_smoke", "cmd_test")
    register_srvcmd("amxx_engine_report", "cmd_report")
    register_think("smoke_ent", "on_think")
    register_touch("smoke_ent", "smoke_other", "on_touch")
    register_impulse(100, "on_impulse")
    register_touch("weaponbox", "player", "on_pickup")
}

public cmd_test()
{
    new buf[64], map[64], Float:v[3], Float:o[3], Float:end[3]
    g_fail = 0

    g_ent = create_entity("info_target")
    g_other = create_entity("info_target")
    check(g_ent > get_maxplayers() && is_valid_ent(g_ent) == 1, "create_entity")

    entity_set_string(g_ent, EV_SZ_classname, "smoke_ent")
    entity_set_string(g_other, EV_SZ_classname, "smoke_other")
    entity_get_string(g_ent, EV_SZ_classname, buf, charsmax(buf))
    check(bool:equal(buf, "smoke_ent"), "entity_set/get_string")

    entity_set_int(g_ent, EV_INT_iuser1, -123456)
    check(entity_get_int(g_ent, EV_INT_iuser1) == -123456, "entity_set/get_int")

    entity_set_float(g_ent, EV_FL_health, 77.5)
    check(entity_get_float(g_ent, EV_FL_health) == 77.5, "entity_set/get_float")

    v[0] = 1.5; v[1] = -2.0; v[2] = 3.0
    entity_set_vector(g_ent, EV_VEC_velocity, v)
    entity_get_vector(g_ent, EV_VEC_velocity, o)
    check(o[0] == 1.5 && o[1] == -2.0 && o[2] == 3.0, "entity_set/get_vector")

    entity_set_edict(g_ent, EV_ENT_owner, g_other)
    check(entity_get_edict2(g_ent, EV_ENT_owner) == g_other, "entity_set/get_edict")

    entity_set_byte(g_ent, EV_BYTE_controller2, 999)
    check(entity_get_byte(g_ent, EV_BYTE_controller2) == 255, "entity_set/get_byte")

    v[0] = 100.0; v[1] = 0.0; v[2] = 0.0
    entity_set_origin(g_ent, v)
    entity_set_origin(g_other, v)
    entity_get_vector(g_ent, EV_VEC_origin, o)
    check(o[0] == 100.0, "entity_set_origin")

    entity_set_model(g_ent, "models/w_awp.mdl")
    entity_get_string(g_ent, EV_SZ_model, buf, charsmax(buf))
    check(bool:equal(buf, "models/w_awp.mdl"), "entity_set_model")

    check(find_ent_by_class(-1, "smoke_ent") == g_ent, "find_ent_by_class from -1")
    check(find_ent_by_model(0, "info_target", "nothing") == 0, "find_ent_by_model miss")
    check(find_ent_by_owner(0, "smoke_ent", g_other) == g_ent, "find_ent_by_owner")
    new list[4]
    check(find_sphere_class(g_ent, "smoke_other", 64.0, list, sizeof(list)) == 1 && list[0] == g_other, "find_sphere_class")
    check(entity_range(g_ent, g_other) == 0.0, "entity_range")

    if (is_user_alive(1))
        entity_get_vector(1, EV_VEC_origin, o)
    else
        o[0] = o[1] = o[2] = 0.0
    v[0] = o[0]; v[1] = o[1]; v[2] = o[2] - 4096.0
    trace_line(1, o, v, end)
    new Float:fraction
    traceresult(TR_Fraction, fraction)
    check(fraction < 1.0 && end[2] < o[2], "trace_line / traceresult")

    check(get_global_int(GL_maxClients) == get_maxplayers(), "get_global_int")
    check(get_global_float(GL_time) > 0.0, "get_global_float")
    get_global_string(GL_mapname, buf, charsmax(buf))
    get_mapname(map, charsmax(map))
    check(bool:equal(buf, map), "get_global_string")

    DispatchSpawn(g_ent)
    DispatchKeyValue(g_ent, "renderfx", "3")
    entity_set_float(g_ent, EV_FL_nextthink, get_gametime() + 0.1)

    set_lights("z")

    if (is_user_alive(1))
    {
        set_view(1, CAMERA_3RDPERSON)
        check(find_ent_by_class(-1, "VexdCam") > get_maxplayers(), "set_view creates camera")
        check(strip_user_weapons(1) == 1, "fun strip_user_weapons")
    }
    else
        server_print("[engine-smoke] SKIP camera checks: join a team and spawn first")

    new tmp = create_entity("info_target")
    remove_entity(tmp)
    check(is_valid_ent(tmp) == 0, "remove_entity")

    server_print("[engine-smoke] natives done, failures=%d", g_fail)
    return PLUGIN_HANDLED
}

public on_think(ent) { if (ent == g_ent) g_think++; }
public on_touch(a, b) { if (a == g_ent && b == g_other) g_touch++; }
public on_impulse(id, impulse) { if (id == 1 && impulse == 100) g_impulse++; }
public pfn_think(ent) { g_pfnthink++; }
public client_cmdStart(id) { if (id == 1 && get_usercmd(usercmd_buttons) >= 0) g_cmdstart++; }
public on_pickup(box, id) { g_touch++; }
public client_PreThink(id) { if (id == 1) g_pre++; }
public client_PostThink(id) { if (id == 1) g_post++; }
public pfn_spawn(ent) { g_spawnfw++; }
public pfn_keyvalue(ent) { new c[32], k[32], v[32]; copy_keyvalue(c, 31, k, 31, v, 31); g_kv++; if (equal(k, "mapkey") && equal(v, "mapvalue")) g_kvargs++; }
public pfn_playbackevent(flags, invoker, eventid, Float:delay, Float:origin[3], Float:angles[3], Float:f1, Float:f2, i1, i2, b1, b2)
{
    if (invoker == 1) g_play++
    if (delay == 0.5 && origin[0] == 4.0 && f2 == 2.25 && i2 == 9) g_playargs++
}
public server_frame() { g_frame++; }

public cmd_report()
{
    server_print("[engine-smoke] test arguments keyvalue=%d playback=%d", g_kvargs, g_playargs)
    server_print("[engine-smoke] callbacks think=%d pfn_think=%d touch=%d impulse=%d cmdstart=%d pre=%d post=%d spawn=%d keyvalue=%d playback=%d frame=%d",
        g_think, g_pfnthink > 0, g_touch, g_impulse, g_cmdstart > 0, g_pre > 0, g_post > 0, g_spawnfw > 0, g_kv > 0, g_play > 0, g_frame > 0)
    g_playargs = g_kvargs = g_think = g_pfnthink = g_touch = g_impulse = g_cmdstart = g_pre = g_post = g_spawnfw = g_kv = g_play = g_frame = 0
    set_lights("#OFF")
    if (is_user_connected(1))
        set_view(1, CAMERA_NONE)
    return PLUGIN_HANDLED
}
