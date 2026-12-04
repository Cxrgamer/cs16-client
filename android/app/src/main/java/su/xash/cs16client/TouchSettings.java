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

    // Hints: sensitivity/gyro/joy_gyro from a Xash3D FWGS config.cfg, touch_yaw/pitch from touch.cfg.
    static final Cvar[] SENSITIVITY = {
            new Cvar("sensitivity", "7", false),
            new Cvar("touch_yaw", "50", false),
            new Cvar("touch_pitch", "50", false),
    };

    static final Cvar[] GYRO = {
            new Cvar("gyro_enable", "", true),
            new Cvar("gyro_pitch", "0.8", false),
            new Cvar("gyro_yaw", "0.9", false),
            new Cvar("gyro_roll", "0", false),
            new Cvar("gyro_pitch_deadzone", "0", false),
            new Cvar("gyro_yaw_deadzone", "0", false),
            new Cvar("gyro_roll_deadzone", "0.5", false),
    };

    static final Cvar[] JOY_GYRO = {
            new Cvar("joy_gyro_enable", "", true),
            new Cvar("joy_gyro_pitch", "1.0", false),
            new Cvar("joy_gyro_yaw", "1.0", false),
            new Cvar("joy_gyro_roll", "0.0", false),
            new Cvar("joy_gyro_pitch_deadzone", "0.5", false),
            new Cvar("joy_gyro_yaw_deadzone", "0.5", false),
            new Cvar("joy_gyro_roll_deadzone", "0.5", false),
    };

    private static final Pattern FLOAT = Pattern.compile("-?(\\d+(\\.\\d*)?|\\.\\d+)");
    private static final Pattern CFG_LINE = Pattern.compile("^\\s*([A-Za-z0-9_]+)\\s+\"([^\"]*)\"\\s*$");

    private TouchSettings() {
    }

    static Cvar[][] groups() {
        return new Cvar[][]{SENSITIVITY, GYRO, JOY_GYRO};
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
            return true;
        } catch (IOException | RuntimeException e) {
            Log.w(EngineLauncher.TAG, "writeCfg failed", e);
            return false;
        }
    }
}
