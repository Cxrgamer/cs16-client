// Run only on an offline local test map. Compile with official AMXX 1.10.
#include <amxmodx>
#include <fun>
#include <nvault>

public plugin_init()
{
    register_plugin("Android modules smoke", "1.0", "CS16");
    register_concmd("amxx_modules_smoke", "smoke");
}

public smoke()
{
    new vault = nvault_open("android_modules_smoke");
    if (vault == INVALID_HANDLE)
    {
        server_print("[module-smoke] FAIL: nVault open");
        return PLUGIN_HANDLED;
    }
    nvault_set(vault, "test", "42");
    nvault_close(vault);
    vault = nvault_open("android_modules_smoke");
    if (vault == INVALID_HANDLE)
    {
        server_print("[module-smoke] FAIL: nVault reopen");
        return PLUGIN_HANDLED;
    }
    new data[16];
    nvault_get(vault, "test", data, charsmax(data));
    nvault_close(vault);
    server_print("[module-smoke] nVault persistent value=%s, expected=42", data);
    return PLUGIN_HANDLED;
}

public client_putinserver(id)
{
    // Exercise a read-only Fun native after the game has initialized its edict.
    set_task(2.0, "read_fun", id);
}

public read_fun(id)
{
    if (is_user_connected(id))
        server_print("[module-smoke] Fun user %d godmode=%d", id, get_user_godmode(id));
}

public client_disconnect(id)
{
    remove_task(id);
}
