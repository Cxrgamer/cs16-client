package su.xash.cs16client;

import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads and patches Xash3D .cfg files line by line, keeping everything else untouched. */
final class CfgFile {
    private static final Pattern CVAR_LINE =
            Pattern.compile("^(\\s*)([A-Za-z0-9_]+)(\\s+)\"([^\"]*)\"(\\s*)$");

    private CfgFile() {
    }

    static List<String> readLines(File f) throws IOException {
        byte[] data;
        try (InputStream in = new FileInputStream(f)) {
            data = new byte[(int) f.length()];
            int off = 0;
            while (off < data.length) {
                int n = in.read(data, off, data.length - off);
                if (n < 0) {
                    break;
                }
                off += n;
            }
        }
        String text = new String(data, StandardCharsets.UTF_8);
        List<String> lines = new ArrayList<>();
        for (String l : text.split("\r?\n", -1)) {
            lines.add(l);
        }
        // split() leaves one empty element after a trailing newline
        if (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
            lines.remove(lines.size() - 1);
        }
        return lines;
    }

    /** Writes through a temp file; keeps the very first original as "<name>.orig". */
    static void writeLines(File f, List<String> lines) throws IOException {
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("cannot create " + dir);
        }
        File orig = new File(f.getPath() + ".orig");
        if (f.isFile() && !orig.exists()) {
            copy(f, orig);
        }
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            sb.append(l).append('\n');
        }
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        }
        if (f.exists() && !f.delete()) {
            tmp.delete();
            throw new IOException("cannot replace " + f);
        }
        if (!tmp.renameTo(f)) {
            throw new IOException("cannot rename " + tmp);
        }
    }

    private static void copy(File from, File to) throws IOException {
        try (InputStream in = new FileInputStream(from);
             FileOutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
    }

    static boolean sameValue(String a, String b) {
        if (a.equals(b)) {
            return true;
        }
        try {
            return Float.parseFloat(a) == Float.parseFloat(b);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Sets `name "value"` lines. Existing lines are rewritten only when the value
     * really differs; missing ones are inserted. Returns true when the file changed.
     */
    static boolean patchCvars(File f, Map<String, String> vals, boolean profile) throws IOException {
        List<String> lines = readLines(f);
        Set<String> missing = new LinkedHashSet<>(vals.keySet());
        boolean changed = false;
        for (int i = 0; i < lines.size(); i++) {
            Matcher m = CVAR_LINE.matcher(lines.get(i));
            if (!m.matches() || !vals.containsKey(m.group(2))) {
                continue;
            }
            String name = m.group(2);
            String nv = vals.get(name);
            missing.remove(name);
            if (!sameValue(m.group(4), nv)) {
                lines.set(i, m.group(1) + name + m.group(3) + "\"" + nv + "\"" + m.group(5));
                changed = true;
            }
        }
        if (!missing.isEmpty()) {
            int at = insertionIndex(lines, profile);
            for (String name : missing) {
                lines.add(at++, name + " \"" + vals.get(name) + "\"");
            }
            changed = true;
        }
        if (changed) {
            writeLines(f, lines);
        }
        return changed;
    }

    private static int insertionIndex(List<String> lines, boolean profile) {
        if (profile) {
            for (int i = 0; i < lines.size(); i++) {
                String t = lines.get(i).trim();
                if (t.startsWith("touch_addbutton") || t.startsWith("touch_removeall")) {
                    return i;
                }
            }
            return lines.size();
        }
        for (int i = lines.size() - 1; i >= 0; i--) {
            if (lines.get(i).trim().startsWith("exec ")) {
                return i;
            }
        }
        return lines.size();
    }

    static void logError(String what, Exception e) {
        Log.w(EngineLauncher.TAG, what, e);
    }
}
