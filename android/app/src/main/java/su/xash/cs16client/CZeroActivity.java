package su.xash.cs16client;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;

public class CZeroActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(MenuLanguage.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Uses the command line saved from the CS16Client menu.
        String argv = EngineLauncher.buildArgs(this, EngineLauncher.savedArgs(this));
        // The experimental Metamod-P target is built for cstrike, not czero.
        argv = argv.replaceAll("(?i)(?<!\\S)-dll\\s+(?:\"@metamod\"|@metamod)(?!\\S)", "").trim();
        EngineLauncher.refreshXashDir(this);
        EngineLauncher.ensureStuffCmds("czero", argv);
        if (!TouchSettings.writeCfg(this, "czero")) {
            Log.w(EngineLauncher.TAG, "touch editor values were not applied (no storage access)");
        }
        EngineLauncher.launch(this, "czero", argv);
    }
}
