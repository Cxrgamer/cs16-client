package su.xash.cs16client;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.io.BufferedInputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared launch logic for MainActivity and CZeroActivity.
 * Ported from the CS16Metax launcher (MainActivity.launchArgs/launchEngine/
 * ensureStuffCmds, ResolutionDialog.buildArgs, onServerConnectPressed).
 */
final class EngineLauncher {
    static final String TAG = "CS16Client";

    static final String DEFAULT_ARGS = "-dev 2 -log -dll @yapb";

    static final String PREFS = "launcher";
    static final String KEY_ARGS = "launch_args";
    static final String KEY_WIDTH = "width";
    static final String KEY_HEIGHT = "height";
    static final String KEY_SERVER = "server";
    static final String KEY_STORAGE_ASKED = "storage_asked";

    private static final int DEFAULT_PORT = 27015;
    private static final Pattern SERVER =
            Pattern.compile("^([A-Za-z0-9.\\-]+)(?::(\\d{1,5}))?$");

    private EngineLauncher() {
    }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Saved command line, or the default when empty. */
    static String savedArgs(Context ctx) {
        String args = prefs(ctx).getString(KEY_ARGS, DEFAULT_ARGS).trim();
        return args.isEmpty() ? DEFAULT_ARGS : args;
    }

    /** True when the command line loads YaPB as the server library ("-dll @yapb"). */
    static boolean hasYapb(String args) {
        String[] t = args.trim().split("\\s+");
        for (int i = 0; i + 1 < t.length; i++) {
            if (t[i].equalsIgnoreCase("-dll") && t[i + 1].equalsIgnoreCase("@yapb")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Switches YaPB on ("-dll @yapb") or off in a command line and keeps every other argument.
     * Off means the engine loads the game's own server library, i.e. the original bots.
     */
    static String setYapb(String args, boolean on) {
        String trimmed = args.trim();
        String[] t = trimmed.isEmpty() ? new String[0] : trimmed.split("\\s+");
        List<String> out = new ArrayList<>();
        boolean placed = false;
        for (int i = 0; i < t.length; i++) {
            if (t[i].equalsIgnoreCase("-dll") && i + 1 < t.length) {
                boolean isYapb = t[i + 1].equalsIgnoreCase("@yapb");
                if (on) {
                    if (!placed) {
                        out.add("-dll");
                        out.add("@yapb");
                        placed = true;
                    }
                } else if (!isYapb) {
                    out.add(t[i]);
                    out.add(t[i + 1]);
                }
                i++;
                continue;
            }
            out.add(t[i]);
        }
        if (on && !placed) {
            out.add("-dll");
            out.add("@yapb");
        }
        StringBuilder sb = new StringBuilder();
        for (String a : out) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(a);
        }
        return sb.toString();
    }

    /** Appends -width/-height from saved prefs (both must be > 0 and not already in args). */
    static String buildArgs(Context ctx, String args) {
        SharedPreferences p = prefs(ctx);
        int w = p.getInt(KEY_WIDTH, 0);
        int h = p.getInt(KEY_HEIGHT, 0);
        String lower = args.toLowerCase(Locale.ROOT);
        String out = args;
        if (w > 0 && h > 0 && !lower.contains("-width") && !lower.contains("-height")) {
            out += " -width " + w + " -height " + h;
        }
        // Replace an old manual -language argument; the menu selection is authoritative.
        out = out.replaceAll("(?i)(?<!\\S)-language\\s+(?:\"[^\"]*\"|\\S+)", "").trim();
        return out + " -language " + MenuLanguage.engineLanguage(ctx);
    }

    /** Returns "host:port" (port defaults to 27015) or null if the text is not valid. */
    static String normalizeServer(String text) {
        Matcher m = SERVER.matcher(text.trim());
        if (!m.matches()) {
            return null;
        }
        int port = DEFAULT_PORT;
        if (m.group(2) != null) {
            port = Integer.parseInt(m.group(2));
            if (port < 1 || port > 65535) {
                return null;
            }
        }
        return m.group(1) + ":" + port;
    }

    /** Appends the connect command the way CS16Metax does. */
    static String withConnect(String args, String hostPort) {
        return args + " +wait 300 +connect " + hostPort;
    }

    /** True when the launcher may read/write the shared xash folder. */
    static boolean hasStorageAccess(Context ctx) {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        if (Build.VERSION.SDK_INT >= 23) {
            return ctx.checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE")
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    /** Opens the "all files access" screen (Android 11+) or asks the runtime permission. */
    static void requestStorageAccess(Activity a) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                a.startActivity(new Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION",
                        Uri.parse("package:" + a.getPackageName())));
            } catch (RuntimeException e) {
                a.startActivity(new Intent("android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION"));
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            a.requestPermissions(new String[]{"android.permission.WRITE_EXTERNAL_STORAGE",
                    "android.permission.READ_EXTERNAL_STORAGE"}, 1);
        }
    }

    /** The engine apps, in the order they are used. The test build wins when both are installed. */
    private static final String[] ENGINE_PACKAGES = {"su.xash.engine.test", "su.xash.engine"};

    private static final String PATH_METHOD = "get_game_path";
    private static final String PATH_KEY = "path";

    /** Folder the engine reads the games from, as last asked from it. Null until the first ask. */
    private static volatile File sXashDir;
    private static volatile File sFirstCs2Profile;

    /** The bundled default profile waiting for its first native activation, if available. */
    static File firstCs2Profile() {
        return sFirstCs2Profile;
    }

    private static boolean matchesPreset(File file, byte[] preset) throws IOException {
        if (!file.isFile() || file.length() != preset.length) {
            return false;
        }
        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(file))) {
            for (byte b : preset) {
                if (in.read() != (b & 0xff)) return false;
            }
            return in.read() == -1;
        }
    }

    /** Copy the bundled profile for the editor. Never overwrite a user's custom layout. */
    private static File materializeCs2(File game, String presetText) {
        if (!game.isDirectory() || presetText == null || presetText.isEmpty()) return null;
        byte[] preset = presetText.getBytes(StandardCharsets.UTF_8);
        File dir = new File(game, "touch_profiles");
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            // Use the same names and exact-content comparison as the engine.
            for (int i = 0; i < 1000; i++) {
                File dst = new File(dir, i == 0 ? "cs2.cfg" : "cs2-default-" + i + ".cfg");
                if (!dst.createNewFile()) {
                    if (matchesPreset(dst, preset)) return dst;
                    continue;
                }
                try (FileOutputStream out = new FileOutputStream(dst)) {
                    out.write(preset);
                } catch (IOException | RuntimeException e) {
                    dst.delete(); // only the file created by this invocation
                    throw e;
                }
                return dst;
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "could not import bundled cs2 HUD", e);
        }
        return null;
    }

    static File defaultXashDir() {
        return new File(Environment.getExternalStorageDirectory(), "xash");
    }

    /**
     * The game folder (the one that holds cstrike/ and czero/) the user picked in the Xash app.
     * Falls back to the default one while the engine can't be asked.
     */
    static File getXashDir() {
        File dir = sXashDir;
        return dir != null ? dir : defaultXashDir();
    }

    /**
     * Asks the installed engine which game folder it is set to use, so this app reads and writes
     * the same files. The user can change it in the Xash app at any time, so this is called when a
     * screen opens and before the engine is launched. Old engines don't answer, then the default
     * folder is used.
     */
    static void refreshXashDir(Context ctx) {
        File found = null;
        String bundledCs2 = null;

        for (String pkg : ENGINE_PACKAGES) {
            try {
                Bundle b = ctx.getContentResolver().call(Uri.parse("content://" + pkg + ".gamepath"),
                        PATH_METHOD, null, null);
                String path = b != null ? b.getString(PATH_KEY) : null;
                if (path != null && !path.isEmpty()) {
                    found = new File(path);
                    if (b.getBoolean("cs2_first_run", false)) {
                        bundledCs2 = b.getString("cs2_preset");
                    }
                    break;
                }
            } catch (RuntimeException e) {
                // not installed, or too old to have the provider
                Log.d(TAG, "no game path from " + pkg + ": " + e);
            }
        }

        if (found == null) {
            found = defaultXashDir();
        }
        if (!found.equals(sXashDir)) {
            Log.i(TAG, "game folder: " + found);
        }
        sXashDir = found;
        sFirstCs2Profile = null;
        if (bundledCs2 != null && hasStorageAccess(ctx)) {
            sFirstCs2Profile = materializeCs2(new File(found, "cstrike"), bundledCs2);
        }
    }

    private static final String STUFF_MARKER = "CS16Client";

    /** True when argv has a +command (+map, +connect ...), which the engine only runs through stuffcmds. */
    static boolean hasPlusCommands(String argv) {
        for (String t : argv.trim().split("\\s+")) {
            if (t.length() > 1 && t.charAt(0) == '+' && !Character.isDigit(t.charAt(1))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Keeps &lt;xash&gt;/&lt;gamedir&gt;/userconfig.d/00_cmdline.cfg ("stuffcmds") only while argv really
     * has +commands. Without them the file is useless, so a file written by this launcher is removed
     * and nothing extra runs inside the engine's script system. Best effort: needs storage access.
     */
    static void ensureStuffCmds(String gamedir, String argv) {
        try {
            File dir = new File(getXashDir(), gamedir + "/userconfig.d");
            File cfg = new File(dir, "00_cmdline.cfg");
            if (!hasPlusCommands(argv)) {
                if (cfg.isFile() && fileMentions(cfg, STUFF_MARKER) && !cfg.delete()) {
                    Log.w(TAG, "could not remove " + cfg);
                }
                return;
            }
            if (!dir.isDirectory() && !dir.mkdirs()) {
                return;
            }
            if (cfg.isFile() && cfg.length() > 0 && !fileMentions(cfg, STUFF_MARKER)) {
                return; // somebody else's file (e.g. CS16Metax), already does the job
            }
            try (FileWriter w = new FileWriter(cfg)) {
                w.write("// " + STUFF_MARKER + ": runs the +commands of the command line (+map, +connect ...)\n");
                w.write("stuffcmds\n");
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "ensureStuffCmds failed", e);
        }
    }

    private static boolean fileMentions(File f, String text) {
        try {
            return CfgFile.readLines(f).toString().contains(text);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** Starts the Xash3D engine activity (same intent the old MainActivity sent). */
    static void launch(Activity a, String gamedir, String argv) {
        String pkg = "su.xash.engine.test";

        try {
            a.getPackageManager().getPackageInfo(pkg, 0);
        } catch (PackageManager.NameNotFoundException e) {
            try {
                pkg = "su.xash.engine";
                a.getPackageManager().getPackageInfo(pkg, 0);
            } catch (PackageManager.NameNotFoundException ex) {
                a.startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/FWGS/xash3d-fwgs/releases/tag/continuous"))
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                a.finish();
                return;
            }
        }

        a.startActivity(new Intent().setComponent(new ComponentName(pkg, "su.xash.engine.XashActivity"))
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra("gamedir", gamedir)
                .putExtra("gamelibdir", a.getApplicationInfo().nativeLibraryDir)
                .putExtra("argv", argv)
                .putExtra("package", a.getPackageName()));
        a.finish();
    }
}
