package su.xash.cs16client;

import android.app.Activity;
import android.os.Bundle;

public class CZeroActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Uses the command line saved from the CS16Client menu (default: -dev 2 -log -dll @yapb)
        String argv = EngineLauncher.buildArgs(this, EngineLauncher.savedArgs(this));
        EngineLauncher.ensureStuffCmds("czero");
        EngineLauncher.launch(this, "czero", argv);
    }
}
