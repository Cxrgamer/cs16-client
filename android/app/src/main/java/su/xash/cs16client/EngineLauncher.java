package su.xash.cs16client;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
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
        return out;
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

    static File getXashDir() {
        return new File(Environment.getExternalStorageDirectory(), "xash");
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
                removeDirIfEmpty(dir);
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

    /** Deletes the folder only when nothing is left in it (never touches other files). */
    static void removeDirIfEmpty(File dir) {
        String[] left = dir.list();
        if (dir.isDirectory() && left != null && left.length == 0 && !dir.delete()) {
            Log.w(TAG, "could not remove " + dir);
        }
    }

    /**
     * Puts the xash folder back the way the stock launcher leaves it: removes the files this
     * launcher wrote in userconfig.d (and the folder if that leaves it empty) and forgets the
     * saved touch editor values. Returns how many files were removed.
     */
    static int cleanLauncherFiles(Context ctx) {
        ctx.getSharedPreferences(TouchSettings.PREFS, Context.MODE_PRIVATE).edit().clear().apply();
        int removed = 0;
        for (String gamedir : new String[]{"cstrike", "czero"}) {
            File dir = new File(getXashDir(), gamedir + "/userconfig.d");
            File stuff = new File(dir, "00_cmdline.cfg");
            if (stuff.isFile() && fileMentions(stuff, STUFF_MARKER) && stuff.delete()) {
                removed++;
            }
            File touch = new File(dir, TouchSettings.CFG_NAME);
            if (touch.isFile() && touch.delete()) {
                removed++;
            }
            removeDirIfEmpty(dir);
        }
        return removed;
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
