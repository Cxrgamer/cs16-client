// Android port check: json, sockets, geoip, sqlite and regex modules.
// modules.ini needs: json, sockets, geoip, sqlite, regex.
// Console (with a map running): amxx_opt_smoke, the result appears 3 seconds later.
#include <amxmodx>
#include <json>
#include <regex>
#include <sockets>
#include <geoip>
#include <sqlx>

new g_fail, g_total, g_threadDone
new g_socket = -1

check(any:ok, const name[])
{
	g_total++
	if (!ok)
	{
		g_fail++
		server_print("amxx_opt_smoke FAIL %s", name)
		log_amx("amxx_opt_smoke FAIL %s", name)
	}
}

public plugin_init()
{
	register_plugin("Android optional smoke", "1.0", "cs16-android")
	register_srvcmd("amxx_opt_smoke", "cmd_smoke")
}

public cmd_smoke()
{
	g_fail = g_total = g_threadDone = 0

	test_json()
	test_regex()
	test_geoip()
	test_sockets()
	test_sqlite()

	set_task(3.0, "report")
	return PLUGIN_HANDLED
}

public report()
{
	check(g_threadDone == 2, "threaded queries answered")
	server_print("amxx_opt_smoke checks=%d failures=%d", g_total, g_fail)
	log_amx("amxx_opt_smoke checks=%d failures=%d", g_total, g_fail)
}

test_json()
{
	new const file[] = "addons/amxmodx/data/opt_smoke.json"
	new JSON:root = json_init_object()
	check(root != Invalid_JSON, "json object")
	check(json_object_set_number(root, "kills", 42), "json set number")
	check(json_object_set_string(root, "name", "Ñandú"), "json set string")
	check(json_serial_to_file(root, file, true), "json write file")
	check(json_free(root), "json free")

	new JSON:loaded = json_parse(file, true)
	check(loaded != Invalid_JSON, "json read file")
	if (loaded != Invalid_JSON)
	{
		new name[32]
		json_object_get_string(loaded, "name", name, charsmax(name))
		check(json_object_get_number(loaded, "kills") == 42, "json number back")
		check(equal(name, "Ñandú"), "json utf8 string back")
		json_free(loaded)
	}

	new JSON:list = json_parse("[1, 2, 3]")
	check(list != Invalid_JSON && json_array_get_count(list) == 3, "json parse text")
	if (list != Invalid_JSON)
		json_free(list)
	check(json_parse("{ broken") == Invalid_JSON, "json rejects bad text")
}

test_regex()
{
	new error[128], code, part[32]
	new Regex:id = regex_compile("^^STEAM_(\d):(\d):(\d+)$", code, error, charsmax(error))
	check(_:id > 0, "regex compile")
	if (_:id > 0)
	{
		check(regex_match_c("STEAM_0:1:12345", id, code) > 0 && code == 4, "regex match")
		regex_substr(id, 3, part, charsmax(part))
		check(equal(part, "12345"), "regex substring")
		regex_free(id)
	}

	new Regex:ci = regex_match("Hello World", "world", code, error, charsmax(error), "i")
	check(_:ci > 0, "regex flags")
	if (_:ci > 0)
		regex_free(ci)

	new text[64] = "aaa bbbb ccc"
	new Regex:rep = regex_compile("b+", code, error, charsmax(error))
	if (_:rep > 0)
	{
		regex_replace(rep, text, charsmax(text), "x")
		regex_free(rep)
	}
	check(equal(text, "aaa x ccc"), "regex replace")

	// Deep backtracking must not overflow the thread stack.
	new long[2001]
	for (new i = 0; i < 2000; i++)
		long[i] = 'a'
	new Regex:deep = regex_compile("^^(a|b)*$", code, error, charsmax(error))
	if (_:deep > 0)
	{
		check(regex_match_c(long, deep, code) != 0, "regex long subject")
		regex_free(deep)
	}

	check(_:regex_compile("(", code, error, charsmax(error)) == -1, "regex rejects bad pattern")
}

test_geoip()
{
	check(floatround(geoip_distance(0.0, 0.0, 0.0, 1.0)) == 111, "geoip distance")

	new country[45], code[3]
	new bool:found = geoip_code2_ex("81.2.69.160", code)
	geoip_country_ex("81.2.69.160", country, charsmax(country))
	// Needs GeoLite2-Country.mmdb in addons/amxmodx/data/ (not shipped).
	server_print("amxx_opt_smoke info geoip database=%d code=%s country=%s", found, code, country)
}

test_sockets()
{
	new error

	new refused = socket_open("127.0.0.1", 1, SOCKET_TCP, error)
	check(refused == -1 && error != 0, "socket refused connection")
	check(socket_is_readable(-1, 1000) == 0, "socket bad descriptor")
	check(socket_close(0) == 0, "socket foreign descriptor")

	g_socket = socket_open("127.0.0.1", 27999, SOCKET_UDP, error)
	check(g_socket > 0 && error == 0, "socket udp open")
	if (g_socket > 0)
	{
		check(socket_send(g_socket, "ping", 4) == 4, "socket send")
		set_task(1.0, "socket_reply")
	}
}

public socket_reply()
{
	// Only a test echo server answers on that port; silence is normal on a phone.
	if (socket_is_readable(g_socket, 1000))
	{
		new data[32]
		new bytes = socket_recv(g_socket, data, sizeof(data))
		if (bytes > 0)
			check(equal(data, "ping"), "socket echo")
		server_print("amxx_opt_smoke info socket bytes=%d", bytes)
	}
	check(socket_close(g_socket) == 1, "socket close")
	check(socket_close(g_socket) == 0, "socket double close")
}

test_sqlite()
{
	check(SQL_SetAffinity("sqlite"), "sqlite affinity")

	new error[255], errcode, name[32], quoted[64]
	new Handle:tuple = SQL_MakeDbTuple("", "", "", "opt_smoke")
	new Handle:db = SQL_Connect(tuple, errcode, error, charsmax(error))
	check(db != Empty_Handle, "sqlite connect")
	if (db == Empty_Handle)
	{
		server_print("amxx_opt_smoke info sqlite error=%s", error)
		return
	}

	run(db, "DROP TABLE IF EXISTS players", "sqlite drop")
	run(db, "CREATE TABLE players (name TEXT, score INTEGER)", "sqlite create")
	SQL_QuoteString(db, quoted, charsmax(quoted), "O'Brien")
	new Handle:insert = SQL_PrepareQuery(db, "INSERT INTO players VALUES ('%s', %d)", quoted, 77)
	check(SQL_Execute(insert), "sqlite insert")
	SQL_FreeHandle(insert)

	new Handle:select = SQL_PrepareQuery(db, "SELECT name, score FROM players")
	check(SQL_Execute(select) && SQL_NumResults(select) == 1, "sqlite select")
	if (SQL_NumResults(select) == 1)
	{
		SQL_ReadResult(select, 0, name, charsmax(name))
		check(equal(name, "O'Brien"), "sqlite read text")
		check(SQL_ReadResult(select, 1) == 77, "sqlite read number")
	}
	SQL_FreeHandle(select)
	SQL_FreeHandle(db)

	new data[1]
	data[0] = 1234
	SQL_ThreadQuery(tuple, "on_query", "SELECT score FROM players", data, 1)
	data[0] = 4321
	SQL_ThreadQuery(tuple, "on_bad_query", "SELECT nothing FROM nowhere", data, 1)
	SQL_FreeHandle(tuple)
}

run(Handle:db, const text[], const name[])
{
	new Handle:query = SQL_PrepareQuery(db, "%s", text)
	check(SQL_Execute(query), name)
	SQL_FreeHandle(query)
}

public on_query(failstate, Handle:query, error[], errnum, data[], size, Float:queuetime)
{
	g_threadDone++
	check(failstate == TQUERY_SUCCESS, "thread query state")
	check(size == 1 && data[0] == 1234, "thread query data")
	if (failstate == TQUERY_SUCCESS)
		check(SQL_NumResults(query) == 1 && SQL_ReadResult(query, 0) == 77, "thread query result")
}

public on_bad_query(failstate, Handle:query, error[], errnum, data[], size, Float:queuetime)
{
	g_threadDone++
	check(failstate == TQUERY_QUERY_FAILED, "thread bad query state")
	check(data[0] == 4321 && strlen(error) > 0, "thread bad query error")
}
