// Android port check: register_native style 1, cvar hooks/binds/bounds and
// client_disconnected/client_remove.
// Console: amxx_core_smoke, then "yb add", "yb kick", then amxx_core_report
#include <amxmodx>

native core_sum(a, b)
native core_names(const name[], const model[], const claw[], const info[], health, Float:speed)
native core_write(dest[], len)
native core_refs(&value, &Float:real, list[3])
native core_nested(const text[], out[], len)

new g_fail, g_total
new g_value, g_bounded
new g_boundNum, Float:g_boundFloat, g_boundString[32]
new g_hookCalls, g_hookOld[32], g_hookNew[32]
new cvarhook:g_hook
new g_global[64]
new g_disconnected, g_removed

check(bool:ok, const name[])
{
	g_total++
	if (!ok)
	{
		g_fail++
		server_print("amxx_core_smoke FAIL %s", name)
		log_amx("amxx_core_smoke FAIL %s", name)
	}
}

public plugin_natives()
{
	register_native("core_sum", "native_sum", 1)
	register_native("core_names", "native_names", 1)
	register_native("core_write", "native_write", 1)
	register_native("core_refs", "native_refs", 1)
	register_native("core_nested", "native_nested", 1)
}

public plugin_init()
{
	register_plugin("Android core smoke", "1.0", "cs16-android")
	g_value = register_cvar("core_smoke_value", "5")
	g_bounded = register_cvar("core_smoke_bounded", "1")

	bind_pcvar_num(g_value, g_boundNum)
	bind_pcvar_float(g_value, g_boundFloat)
	bind_pcvar_string(g_value, g_boundString, charsmax(g_boundString))
	g_hook = hook_cvar_change(g_value, "on_change")

	register_srvcmd("amxx_core_smoke", "cmd_smoke")
	register_srvcmd("amxx_core_report", "cmd_report")
}

public on_change(pcvar, const oldValue[], const newValue[])
{
	g_hookCalls++
	check(pcvar == g_value, "hook cvar handle")
	copy(g_hookOld, charsmax(g_hookOld), oldValue)
	copy(g_hookNew, charsmax(g_hookNew), newValue)
}

public native_sum(a, b)
	return a + b

public native_names(const name[], const model[], const claw[], const info[], health, Float:speed)
{
	param_convert(1)
	param_convert(2)
	param_convert(3)
	param_convert(4)
	param_convert(1)

	return equal(name, "Raptor") && equal(model, "models/player/raptor/raptor.mdl")
		&& equal(claw, "models/v_knife.mdl") && equal(info, "Rapido")
		&& health == 1800 && speed == 190.0
}

public native_write(dest[], len)
{
	param_convert(1)
	return copy(dest, len, "escrito por el handler")
}

public native_refs(&value, &Float:real, list[3])
{
	param_convert(1)
	param_convert(2)
	param_convert(3)
	value += 5
	real *= 2.0
	list[1] = 99
}

public native_nested(const text[], out[], len)
{
	param_convert(1)
	param_convert(2)

	new temp[64]
	core_write(temp, charsmax(temp))
	formatex(out, len, "%s/%s", text, temp)
}

public cmd_smoke()
{
	g_fail = 0
	g_total = 0

	// register_native style 1
	check(core_sum(2, 40) == 42, "style1 values")
	check(core_names("Raptor", "models/player/raptor/raptor.mdl", "models/v_knife.mdl",
		"Rapido", 1800, 190.0) == 1, "style1 strings")

	new local[64] = "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"
	new guard = 1234
	core_write(local, charsmax(local))
	check(equal(local, "escrito por el handler") && guard == 1234, "style1 local output")
	core_write(g_global, charsmax(g_global))
	check(equal(g_global, "escrito por el handler"), "style1 global output")

	new value = 10, Float:real = 1.5, list[3] = {1, 2, 3}
	core_refs(value, real, list)
	check(value == 15 && real == 3.0 && list[0] == 1 && list[1] == 99 && list[2] == 3, "style1 references")

	new out[96]
	core_nested("hola", out, charsmax(out))
	check(equal(out, "hola/escrito por el handler"), "style1 nested")

	new before, after
	before = heapspace()
	for (new i = 0; i < 200; i++)
		core_write(local, charsmax(local))
	after = heapspace()
	check(after == before, "style1 heap")

	// cvar binds and hooks
	set_pcvar_num(g_value, 5)
	g_hookCalls = 0
	set_pcvar_num(g_value, 7)
	check(g_boundNum == 7 && g_boundFloat == 7.0 && equal(g_boundString, "7"), "bind after set_pcvar_num")
	check(g_hookCalls == 1 && equal(g_hookOld, "5") && equal(g_hookNew, "7"), "hook values")

	set_pcvar_num(g_value, 7)
	check(g_hookCalls == 1, "hook only on change")

	set_cvar_string("core_smoke_value", "texto")
	check(equal(g_boundString, "texto") && g_boundNum == 0, "bind string")

	disable_cvar_hook(g_hook)
	set_cvar_num("core_smoke_value", 3)
	check(g_hookCalls == 2 && g_boundNum == 3, "disabled hook")
	enable_cvar_hook(g_hook)
	set_cvar_float("core_smoke_value", 1.5)
	check(g_hookCalls == 3 && g_boundFloat == 1.5, "enabled hook")

	server_cmd("core_smoke_value 9")
	server_exec()
	check(g_boundNum == 9, "bind after server_exec")

	set_pcvar_bounds(g_bounded, CvarBound_Upper, true, 10.0)
	set_pcvar_num(g_bounded, 50)
	check(get_pcvar_num(g_bounded) == 10, "upper bound")
	set_pcvar_bounds(g_bounded, CvarBound_Lower, true, 2.0)
	set_pcvar_num(g_bounded, -4)
	check(get_pcvar_num(g_bounded) == 2, "lower bound")

	// a change made outside AMXX is noticed on a later frame
	server_cmd("core_smoke_value 33")
	set_task(0.5, "cmd_late")
}

public cmd_late()
{
	check(g_boundNum == 33 && equal(g_hookNew, "33"), "console change")
	server_print("amxx_core_smoke finished checks=%d failures=%d", g_total, g_fail)
	log_amx("amxx_core_smoke finished checks=%d failures=%d", g_total, g_fail)
}

public client_disconnected(id, bool:drop, message[], maxlen)
{
	g_disconnected++
	server_print("amxx_core_smoke client_disconnected id=%d drop=%d", id, drop)
}

public client_remove(id, bool:drop, const message[])
{
	g_removed++
	server_print("amxx_core_smoke client_remove id=%d drop=%d", id, drop)
}

public cmd_report()
{
	server_print("amxx_core_report disconnected=%d removed=%d failures=%d %s",
		g_disconnected, g_removed, g_fail,
		(g_disconnected > 0 && g_disconnected == g_removed && g_fail == 0) ? "OK" : "REVISAR")
	log_amx("amxx_core_report disconnected=%d removed=%d failures=%d", g_disconnected, g_removed, g_fail)
}
