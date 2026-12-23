// Compile with the regular AMX Mod X 1.10 compiler (32-bit Pawn cells).
#include <amxmodx>

public plugin_init()
{
    register_plugin("CS16 Android Core Smoke", "1.0", "CS16Client");
    server_print("[CS16 AMXX] plugin_init OK");
    register_srvcmd("amxx_core_smoke", "core_smoke");
    set_task(1.0, "task_smoke");
}

public core_smoke()
{
    new values[4] = { 3, 7, 11, 19 };
    new sum;
    for (new i = 0; i < sizeof values; i++)
        sum += values[i];

    new Float:result = float(sum) / 2.0;
    server_print("[CS16 AMXX] sum=%d float=%.1f expected 40 and 20.0", sum, result);
    return PLUGIN_HANDLED;
}

public task_smoke()
{
    server_print("[CS16 AMXX] task OK");
}

public plugin_end()
{
    server_print("[CS16 AMXX] plugin_end OK");
}
