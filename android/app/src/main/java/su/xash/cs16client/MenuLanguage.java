package su.xash.cs16client;

import android.content.Context;
import android.content.res.Configuration;
import java.util.Locale;

/** Explicit launcher locale, independent of the Android system language. */
final class MenuLanguage {
    static final String KEY = "menu_language";
    static final String[] CODES = { "en", "es", "pt" };
    static final String[] NAMES = { "English", "Español", "Português" };
    static final String[] ENGINE = { "english", "spanish", "portuguese" };

    private MenuLanguage() {}

    static int selected(Context context) {
        String code = EngineLauncher.prefs(context).getString(KEY, "en");
        for (int i = 0; i < CODES.length; i++)
            if (CODES[i].equals(code)) return i;
        return 0;
    }

    static Context wrap(Context base) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        Locale locale = new Locale(CODES[selected(base)]);
        config.setLocale(locale);
        return base.createConfigurationContext(config);
    }

    static void set(Context context, int index) {
        if (index >= 0 && index < CODES.length)
            EngineLauncher.prefs(context).edit().putString(KEY, CODES[index]).apply();
    }

    static String engineLanguage(Context context) {
        return ENGINE[selected(context)];
    }
}
