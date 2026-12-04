package su.xash.cs16client;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A Xash3D touch profile (touch_profiles/*.cfg). Only touch_addbutton lines are
 * understood; every other line (cvars, comments, touch_roundall, ...) is kept as is.
 */
final class TouchProfile {
    static final int FL_HIDE = 1;
    static final int FL_NOEDIT = 2;
    static final int FL_CLIENT = 4;
    static final int FL_MP = 8;
    static final int FL_SP = 16;
    static final int FL_DEF_SHOW = 32;
    static final int FL_DEF_HIDE = 64;
    static final int FL_ADDITIVE = 128;
    static final int FL_STROKE = 256;
    static final int FL_STICK = 2048;
    static final int FL_LATCH = 4096;

    static final class Button {
        String name = "button";
        String texture = "";
        String command = "";
        float x1 = 0.4f, y1 = 0.4f, x2 = 0.5f, y2 = 0.5f;
        int r = 255, g = 255, b = 255, a = 255;
        int flags;
        /** Engine keeps the icon proportion for buttons that carry an aspect value. */
        boolean hasAspect;
        float aspect;

        Button copy() {
            Button c = new Button();
            c.name = name;
            c.texture = texture;
            c.command = command;
            c.x1 = x1;
            c.y1 = y1;
            c.x2 = x2;
            c.y2 = y2;
            c.r = r;
            c.g = g;
            c.b = b;
            c.a = a;
            c.flags = flags;
            c.hasAspect = hasAspect;
            c.aspect = aspect;
            return c;
        }
    }

    private static final class Item {
        String raw;
        Button button;
    }

    /** Engine built-in layout (Touch_InitEditor in in_touch.c): name, texture, command, x1, y1, x2, y2, aspect, flags. */
    private static final String[][] ENGINE_DEFAULTS = {
            {"look", "", "_look", "0.500000", "0.000000", "1.000000", "1", "0", "0"},
            {"move", "", "_move", "0.000000", "0.000000", "0.500000", "1", "0", "0"},
            {"invnext", "touch_default/next_weap", "invnext", "0.000000", "0.530200", "0.120000", "0.757428", "1", "0"},
            {"invprev", "touch_default/prev_weap", "invprev", "0.000000", "0.075743", "0.120000", "0.302971", "1", "0"},
            {"use", "touch_default/use", "+use", "0.880000", "0.454457", "1.000000", "0.681685", "1", "0"},
            {"jump", "touch_default/jump", "+jump", "0.880000", "0.227228", "1.000000", "0.454457", "1", "0"},
            {"attack", "touch_default/shoot", "+attack", "0.760000", "0.530200", "0.880000", "0.757428", "1", "0"},
            {"attack2", "touch_default/shoot_alt", "+attack2", "0.760000", "0.302971", "0.880000", "0.530200", "1", "0"},
            {"loadquick", "touch_default/load", "loadquick", "0.760000", "0.000000", "0.840000", "0.142222", "1", "16"},
            {"savequick", "touch_default/save", "savequick", "0.840000", "0.000000", "0.920000", "0.142222", "1", "16"},
            {"messagemode", "touch_default/keyboard", "messagemode", "0.840000", "0.000000", "0.920000", "0.142222", "1", "8"},
            {"reload", "touch_default/reload", "+reload", "0.000000", "0.302971", "0.120000", "0.530200", "1", "0"},
            {"flashlight", "touch_default/flash_light_filled", "impulse 100", "0.920000", "0.000000", "1.000000", "0.151486", "1", "0"},
            {"scores", "touch_default/map", "+showscores", "0.760000", "0.000000", "0.840000", "0.142222", "1", "8"},
            {"show_numbers", "touch_default/show_weapons", "exec touch_default/numbers.cfg", "0.440000", "0.833171", "0.520000", "0.984656", "1", "0"},
            {"duck", "touch_default/crouch", "+duck", "0.880000", "0.757428", "1.000000", "0.984656", "1", "0"},
            {"tduck", "touch_default/tduck", ";+duck", "0.560000", "0.833171", "0.620000", "0.946785", "1", "0"},
            {"edit", "touch_default/settings", "touch_enableedit", "0.420000", "0.000000", "0.500000", "0.151486", "1", "32"},
            {"menu", "touch_default/menu", "cancelselect", "0.000000", "0.833171", "0.080000", "0.984656", "1", "0"},
            {"spray", "touch_default/spray", "impulse 201", "0.680000", "0.000000", "0.760000", "0.142222", "1", "8"},
            {"voicechat", "touch_default/microphone", "+voicerecord", "0.780000", "0.817778", "0.860000", "0.960000", "1", "8"},
    };

    private final List<Item> items = new ArrayList<>();

    private TouchProfile() {
    }

    static TouchProfile load(File f) throws IOException {
        return fromLines(CfgFile.readLines(f));
    }

    static TouchProfile fromRaw(Context ctx, int resId) throws IOException {
        List<String> lines = new ArrayList<>();
        try (InputStream in = ctx.getResources().openRawResource(resId);
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String l;
            while ((l = r.readLine()) != null) {
                lines.add(l);
            }
        }
        return fromLines(lines);
    }

    static TouchProfile engineDefaults() {
        List<String> lines = new ArrayList<>();
        lines.add("// created by CS16Client from the engine default layout");
        lines.add("touch_pitch \"90\"");
        lines.add("touch_yaw \"120\"");
        lines.add("touch_forwardzone \"0.06\"");
        lines.add("touch_sidezone \"0.06\"");
        lines.add("touch_grid_count \"50\"");
        lines.add("touch_grid_enable \"1\"");
        lines.add("touch_removeall");
        TouchProfile p = fromLines(lines);
        for (String[] d : ENGINE_DEFAULTS) {
            Button b = new Button();
            b.name = d[0];
            b.texture = d[1];
            b.command = d[2];
            b.x1 = Float.parseFloat(d[3]);
            b.y1 = Float.parseFloat(d[4]);
            b.x2 = Float.parseFloat(d[5]);
            b.y2 = Float.parseFloat(d[6]);
            b.aspect = Float.parseFloat(d[7]);
            b.hasAspect = b.aspect != 0f;
            b.flags = Integer.parseInt(d[8]);
            p.add(b);
        }
        return p;
    }

    static TouchProfile fromLines(List<String> lines) {
        TouchProfile p = new TouchProfile();
        for (String line : lines) {
            Item it = new Item();
            it.raw = line;
            it.button = parseButton(line);
            p.items.add(it);
        }
        return p;
    }

    /** Copy with the same lines and independent buttons. */
    TouchProfile copy() {
        TouchProfile p = new TouchProfile();
        for (Item it : items) {
            Item c = new Item();
            c.raw = it.raw;
            c.button = it.button == null ? null : it.button.copy();
            p.items.add(c);
        }
        return p;
    }

    List<Button> buttons() {
        List<Button> out = new ArrayList<>();
        for (Item it : items) {
            if (it.button != null) {
                out.add(it.button);
            }
        }
        return out;
    }

    void add(Button b) {
        Item it = new Item();
        it.button = b;
        int at = items.size();
        for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i).button != null) {
                at = i + 1;
                break;
            }
        }
        items.add(at, it);
    }

    void remove(Button b) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).button == b) {
                items.remove(i);
                return;
            }
        }
    }

    /** Value of a `name "value"` / `name value` line, or def. */
    String cvar(String name, String def) {
        for (Item it : items) {
            if (it.button != null) {
                continue;
            }
            List<String> t = tokenize(it.raw);
            if (t != null && t.size() >= 2 && t.get(0).equalsIgnoreCase(name)) {
                return t.get(1);
            }
        }
        return def;
    }

    /** Screen height/width the coordinates were made for (touch_aspectratio). */
    float ratio(float fallback) {
        try {
            float v = Float.parseFloat(cvar("touch_aspectratio", "0"));
            return v >= 0.25f ? v : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    void save(File f, float ratio) throws IOException {
        List<String> lines = new ArrayList<>();
        for (Item it : items) {
            if (it.button == null) {
                lines.add(it.raw);
                continue;
            }
            Button b = it.button;
            if (b.hasAspect && b.x2 > b.x1) {
                b.aspect = (b.y2 - b.y1) / ((b.x2 - b.x1) / ratio);
            }
            lines.add(toLine(b));
        }
        CfgFile.writeLines(f, lines);
    }

    // ---- text format ----

    private static String fmt(float v) {
        String s = String.format(Locale.US, "%.6f", v);
        if (s.indexOf('.') >= 0) {
            s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return s.isEmpty() || s.equals("-0") ? "0" : s;
    }

    private static String q(String s) {
        return "\"" + s.replace("\"", "") + "\"";
    }

    private static String escapeCommand(String c) {
        return "\"" + c.replace("\"", "\\\"").replace("$", "$$") + "\"";
    }

    static String toLine(Button b) {
        StringBuilder sb = new StringBuilder("touch_addbutton ");
        sb.append(q(b.name)).append(' ').append(q(b.texture)).append(' ')
                .append(escapeCommand(b.command)).append(' ')
                .append(fmt(b.x1)).append(' ').append(fmt(b.y1)).append(' ')
                .append(fmt(b.x2)).append(' ').append(fmt(b.y2)).append(' ')
                .append(b.r).append(' ').append(b.g).append(' ')
                .append(b.b).append(' ').append(b.a).append(' ').append(b.flags);
        if (b.hasAspect) {
            sb.append(' ').append(fmt(b.aspect));
        }
        return sb.toString();
    }

    /** Splits a cfg line like the engine does (quotes, \" and // comments). Null if it has several commands. */
    static List<String> tokenize(String line) {
        List<String> out = new ArrayList<>();
        int i = 0;
        int n = line.length();
        while (i < n) {
            char c = line.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == '/' && i + 1 < n && line.charAt(i + 1) == '/') {
                break;
            }
            StringBuilder sb = new StringBuilder();
            if (c == '"') {
                i++;
                boolean closed = false;
                while (i < n) {
                    char d = line.charAt(i);
                    if (d == '\\' && i + 1 < n && line.charAt(i + 1) == '"') {
                        sb.append('"');
                        i += 2;
                        continue;
                    }
                    if (d == '"') {
                        closed = true;
                        i++;
                        break;
                    }
                    sb.append(d);
                    i++;
                }
                if (!closed) {
                    return null;
                }
            } else {
                while (i < n && !Character.isWhitespace(line.charAt(i))) {
                    char d = line.charAt(i);
                    if (d == ';') {
                        return null;
                    }
                    sb.append(d);
                    i++;
                }
            }
            out.add(sb.toString());
        }
        return out;
    }

    private static Button parseButton(String line) {
        String t = line.trim();
        if (!t.regionMatches(true, 0, "touch_addbutton", 0, 15)) {
            return null;
        }
        List<String> tok = tokenize(line);
        if (tok == null || tok.size() < 8 || !tok.get(0).equalsIgnoreCase("touch_addbutton")) {
            return null;
        }
        try {
            Button b = new Button();
            b.name = tok.get(1);
            b.texture = tok.get(2);
            b.command = tok.get(3).replace("$$", "$");
            b.x1 = Float.parseFloat(tok.get(4));
            b.y1 = Float.parseFloat(tok.get(5));
            b.x2 = Float.parseFloat(tok.get(6));
            b.y2 = Float.parseFloat(tok.get(7));
            if (tok.size() >= 12) {
                b.r = Integer.parseInt(tok.get(8));
                b.g = Integer.parseInt(tok.get(9));
                b.b = Integer.parseInt(tok.get(10));
                b.a = Integer.parseInt(tok.get(11));
            }
            if (tok.size() >= 13) {
                b.flags = Integer.parseInt(tok.get(12));
            }
            if (tok.size() >= 14) {
                b.aspect = Float.parseFloat(tok.get(13));
                b.hasAspect = b.aspect != 0f;
            }
            return b;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
