package su.xash.cs16client;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * Commands that can be bound to a touch button, with a short description.
 * They live in res/values/touch_commands.xml and res/values-es/touch_commands.xml (string-array tb_commands), one item per line:
 * "#Category" starts a group, anything else is "command|icon|description" (icon may be empty).
 */
final class TouchCommands {
    static final class Entry {
        final String category;
        final String command;
        /** Suggested icon (a touch/gfx path) or "". */
        final String icon;
        final String description;

        Entry(String category, String command, String icon, String description) {
            this.category = category;
            this.command = command;
            this.icon = icon;
            this.description = description;
        }

        boolean matches(String lowerQuery) {
            return lowerQuery.isEmpty()
                    || command.toLowerCase().contains(lowerQuery)
                    || description.toLowerCase().contains(lowerQuery)
                    || category.toLowerCase().contains(lowerQuery);
        }
    }

    private TouchCommands() {
    }

    static List<Entry> load(Context ctx) {
        String[] items = ctx.getResources().getStringArray(R.array.tb_commands);
        List<Entry> out = new ArrayList<>();
        String category = "";
        for (String item : items) {
            if (item.startsWith("#")) {
                category = item.substring(1).trim();
                continue;
            }
            String[] p = item.split("\\|", 3);
            if (p.length < 3) {
                continue;
            }
            out.add(new Entry(category, p[0].trim(), p[1].trim(), p[2].trim()));
        }
        return out;
    }
}
