package su.xash.cs16client;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cvars edited from the touch editor screen (sensitivity + gyro).
 * Values are stored in preferences and written on every launch to
 * &lt;xash&gt;/&lt;gamedir&gt;/userconfig.d/10_touch_editor.cfg. An empty value means
 * "do not touch this cvar".
 */
final class TouchSettings {
    static final String PREFS = "touch_editor";
    static final String CFG_NAME = "10_touch_editor.cfg";

    static final class Cvar {
        final String name;
        final String hint;
        final boolean bool;

        Cvar(String name, String hint, boolean bool) {
            this.name = name;
            this.hint = hint;
            this.bool = bool;
        }
    }

    // Hints are the engine defaults (in_touch.c / in_gyro.c). `gyro_*` is the phone's built-in gyroscope.
    static final Cvar[] SENSITIVITY = {
            new Cvar("sensitivity", "", false),
            new Cvar("touch_yaw", "120", false),
            new Cvar("touch_pitch", "90", false),
    };

    static final Cvar[] GYRO = {
            new Cvar("gyro_enable", "", true),
            new Cvar("gyro_pitch", "1.0", false),
            new Cvar("gyro_yaw", "1.0", false),
            new Cvar("gyro_roll", "0.0", false),
            new Cvar("gyro_pitch_deadzone", "0.5", false),
            new Cvar("gyro_yaw_deadzone", "0.5", false),
            new Cvar("gyro_roll_deadzone", "0.5", false),
    };

    private static final Pattern FLOAT = Pattern.compile("-?(\\d+(\\.\\d*)?|\\.\\d+)");
    private static final Pattern CFG_LINE = Pattern.compile("^\\s*([A-Za-z0-9_]+)\\s+\"([^\"]*)\"\\s*$");

    private TouchSettings() {
    }

    static Cvar[][] groups() {
        return new Cvar[][]{SENSITIVITY, GYRO};
    }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean valid(Cvar cv, String value) {
        if (cv.bool) {
            return value.equals("0") || value.equals("1");
        }
        return FLOAT.matcher(value).matches();
    }

    /** Saved, valid, non-empty values in display order. */
    static Map<String, String> collect(Context ctx) {
        SharedPreferences p = prefs(ctx);
        Map<String, String> out = new LinkedHashMap<>();
        for (Cvar[] group : groups()) {
            for (Cvar cv : group) {
                String v = p.getString(cv.name, "").trim();
                if (!v.isEmpty() && valid(cv, v)) {
                    out.put(cv.name, v);
                }
            }
        }
        return out;
    }

    static File configFile(String gamedir) {
        return new File(EngineLauncher.getXashDir(), gamedir + "/config.cfg");
    }

    /** What "load current values" found: config.cfg plus the active touch profile. */
    static final class Current {
        final Map<String, String> values = new LinkedHashMap<>();
        boolean configRead;
        boolean profileRead;
        /** The profile has both touch_yaw and touch_pitch lines. */
        boolean profileHasTouch;
    }

    /**
     * Reads the values the game is using right now. touch_yaw / touch_pitch are not in config.cfg:
     * the engine keeps them in the active touch profile, which also wins over config.cfg because
     * the engine runs it last. Either file may be missing (null or not a file).
     */
    static Current readCurrent(File cfgFile, File profileFile) {
        Current cur = new Current();
        Map<String, String> cfg = cfgFile == null ? null : parseConfig(cfgFile);
        cur.configRead = cfg != null;
        TouchProfile prof = null;
        if (profileFile != null && profileFile.isFile()) {
            try {
                prof = TouchProfile.load(profileFile);
            } catch (IOException | RuntimeException e) {
                CfgFile.logError("read touch profile failed", e);
            }
        }
        cur.profileRead = prof != null;
        cur.profileHasTouch = prof != null && prof.cvar("touch_yaw", null) != null
                && prof.cvar("touch_pitch", null) != null;
        for (Cvar[] group : groups()) {
            for (Cvar cv : group) {
                String v = prof != null ? prof.cvar(cv.name, null) : null;
                if (v == null && cfg != null) {
                    v = cfg.get(cv.name);
                }
                if (v != null && valid(cv, v.trim())) {
                    cur.values.put(cv.name, v.trim());
                }
            }
        }
        return cur;
    }

    /** Resolves a path like touch_profiles/x.cfg inside the game dir; null if it looks unsafe. */
    static File profileFile(String gamedir, String rel) {
        if (rel == null || rel.isEmpty() || rel.startsWith("/") || rel.contains("..")) {
            return null;
        }
        return new File(EngineLauncher.getXashDir(), gamedir + "/" + rel);
    }

    /** Profile the engine will load: touch_config_file from config.cfg, default touch.cfg. */
    static String activeProfile(String gamedir) {
        Map<String, String> cfg = parseConfig(configFile(gamedir));
        String v = cfg == null ? null : cfg.get("touch_config_file");
        return v == null || v.isEmpty() ? "touch.cfg" : v;
    }

    /**
     * The engine runs the touch profile after config.cfg, userconfig.d and the command line,
     * and the profile stores touch_pitch / touch_yaw, so those two must be changed inside the
     * profile itself. When the profile does not exist the engine builds its default layout and
     * keeps the cvars set earlier, so userconfig.d is enough.
     */
    static void applyToProfile(Context ctx, String gamedir) {
        Map<String, String> vals = collect(ctx);
        Map<String, String> touch = new LinkedHashMap<>();
        for (String k : new String[]{"touch_yaw", "touch_pitch"}) {
            if (vals.containsKey(k)) {
                touch.put(k, vals.get(k));
            }
        }
        if (touch.isEmpty() || !EngineLauncher.hasStorageAccess(ctx)) {
            return;
        }
        File profile = profileFile(gamedir, activeProfile(gamedir));
        if (profile == null || !profile.isFile()) {
            return;
        }
        try {
            CfgFile.patchCvars(profile, touch, true);
        } catch (IOException | RuntimeException e) {
            CfgFile.logError("applyToProfile failed", e);
        }
    }

    /** Reads `name "value"` lines from a Xash3D config.cfg, or null if unreadable. */
    static Map<String, String> parseConfig(File f) {
        if (!f.isFile()) {
            return null;
        }
        Map<String, String> out = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = r.readLine()) != null) {
                Matcher m = CFG_LINE.matcher(line);
                if (m.matches()) {
                    out.put(m.group(1), m.group(2));
                }
            }
        } catch (IOException | RuntimeException e) {
            Log.w(EngineLauncher.TAG, "parseConfig failed", e);
            return null;
        }
        return out;
    }

    /**
     * Writes (or removes) userconfig.d/10_touch_editor.cfg for the given game dir.
     * Returns false only when there were values to apply and they could not be written.
     */
    static boolean writeCfg(Context ctx, String gamedir) {
        Map<String, String> vals = collect(ctx);
        File dir = new File(EngineLauncher.getXashDir(), gamedir + "/userconfig.d");
        File cfg = new File(dir, CFG_NAME);
        try {
            if (vals.isEmpty()) {
                if (cfg.isFile() && !cfg.delete()) {
                    Log.w(EngineLauncher.TAG, "could not remove " + cfg);
                }
                return true;
            }
            if (!EngineLauncher.hasStorageAccess(ctx)) {
                return false;
            }
            if (!dir.isDirectory() && !dir.mkdirs()) {
                return false;
            }
            try (FileWriter w = new FileWriter(cfg)) {
                w.write("// written by the CS16Client touch editor, regenerated on every launch\n");
                for (Map.Entry<String, String> e : vals.entrySet()) {
                    w.write(e.getKey() + " \"" + e.getValue() + "\"\n");
                }
            }
            applyToProfile(ctx, gamedir);
            return true;
        } catch (IOException | RuntimeException e) {
            Log.w(EngineLauncher.TAG, "writeCfg failed", e);
            return false;
        }
    }
}
