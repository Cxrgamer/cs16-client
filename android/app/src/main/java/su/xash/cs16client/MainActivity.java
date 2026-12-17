package su.xash.cs16client;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Launcher menu with an editable engine command line, optional resolution,
 * quick connect and a link to the touch editor. Ported from the CS16Metax launcher menu.
 */
public class MainActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(MenuLanguage.wrap(base));
    }

    private EditText mCommand;
    private EditText mWidth;
    private EditText mHeight;
    private EditText mServer;
    private Button mYapb;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EngineLauncher.refreshXashDir(this);
        setContentView(buildUi());
        if (savedInstanceState != null && savedInstanceState.containsKey("language_cmd")) {
            mCommand.setText(savedInstanceState.getString("language_cmd"));
            mWidth.setText(savedInstanceState.getString("language_width"));
            mHeight.setText(savedInstanceState.getString("language_height"));
            mServer.setText(savedInstanceState.getString("language_server"));
        }
        askStorageFirstRun();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // the folder can be changed in the Xash app while this one stays open
        EngineLauncher.refreshXashDir(this);
    }

    /**
     * The first time the app opens, asks for the storage access the launcher needs to read and
     * save the game files (config.cfg, touch profiles). Asked once; the Settings screen keeps a
     * button for it if it was declined. Not shown in builds without that permission.
     */
    private void askStorageFirstRun() {
        SharedPreferences p = EngineLauncher.prefs(this);
        if (BuildConfig.IS_GOOGLE_PLAY_BUILD || EngineLauncher.hasStorageAccess(this)
                || p.getBoolean(EngineLauncher.KEY_STORAGE_ASKED, false)) {
            return;
        }
        p.edit().putBoolean(EngineLauncher.KEY_STORAGE_ASKED, true).apply();
        new AlertDialog.Builder(this)
                .setTitle(R.string.storage_first_title)
                .setMessage(R.string.storage_first_msg)
                .setPositiveButton(R.string.storage_first_ok, (d, w) -> EngineLauncher.requestStorageAccess(this))
                .setNegativeButton(R.string.storage_first_later, null)
                .show();
    }

    private View buildUi() {
        SharedPreferences p = EngineLauncher.prefs(this);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(title);
        col.addView(UiKit.label(this, BuildConfig.VERSION_NAME), UiKit.lp(this, 2));

        Button language = UiKit.button(this,
                getString(R.string.language_label) + ": " + MenuLanguage.NAMES[MenuLanguage.selected(this)], false);
        language.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.language_label)
                .setSingleChoiceItems(MenuLanguage.NAMES, MenuLanguage.selected(this), (dialog, which) -> {
                    dialog.dismiss();
                    if (which != MenuLanguage.selected(this)) {
                        MenuLanguage.set(this, which);
                        recreate();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show());
        col.addView(language, UiKit.lp(this, 14));

        col.addView(UiKit.label(this, getString(R.string.cmd_label)), UiKit.lp(this, 24));
        mCommand = UiKit.field(this, getString(R.string.cmd_hint),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        mCommand.setTypeface(Typeface.MONOSPACE);
        mCommand.setText(EngineLauncher.savedArgs(this));
        col.addView(mCommand, UiKit.lp(this, 6));

        // YaPB on/off: edits "-dll @yapb" in the command line, so the line is always what runs.
        mYapb = UiKit.button(this, "", false);
        mYapb.setOnClickListener(v -> {
            String cur = mCommand.getText().toString();
            mCommand.setText(EngineLauncher.setYapb(cur, !EngineLauncher.hasYapb(cur)));
        });
        LinearLayout.LayoutParams yp = UiKit.lp(this, 8);
        yp.height = UiKit.dp(this, 46);
        col.addView(mYapb, yp);
        mCommand.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                refreshYapb();
            }
        });
        refreshYapb();

        col.addView(UiKit.label(this, getString(R.string.res_label)), UiKit.lp(this, 20));
        LinearLayout res = new LinearLayout(this);
        res.setOrientation(LinearLayout.HORIZONTAL);
        mWidth = UiKit.field(this, getString(R.string.width_hint), InputType.TYPE_CLASS_NUMBER);
        mHeight = UiKit.field(this, getString(R.string.height_hint), InputType.TYPE_CLASS_NUMBER);
        int w = p.getInt(EngineLauncher.KEY_WIDTH, 0);
        int h = p.getInt(EngineLauncher.KEY_HEIGHT, 0);
        if (w > 0) mWidth.setText(String.valueOf(w));
        if (h > 0) mHeight.setText(String.valueOf(h));
        res.addView(mWidth, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        hp.leftMargin = UiKit.dp(this, 10);
        res.addView(mHeight, hp);
        col.addView(res, UiKit.lp(this, 6));

        col.addView(UiKit.label(this, getString(R.string.server_label)), UiKit.lp(this, 20));
        mServer = UiKit.field(this, getString(R.string.server_hint), InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        mServer.setTypeface(Typeface.MONOSPACE);
        mServer.setText(p.getString(EngineLauncher.KEY_SERVER, ""));
        mServer.setImeOptions(EditorInfo.IME_ACTION_GO);
        mServer.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO) {
                onLaunch();
                return true;
            }
            return false;
        });
        col.addView(mServer, UiKit.lp(this, 6));

        Button touch = UiKit.button(this, getString(R.string.btn_settings), false);
        touch.setOnClickListener(v -> startActivity(new Intent(this, TouchEditorActivity.class)));
        LinearLayout.LayoutParams tp = UiKit.lp(this, 24);
        tp.height = UiKit.dp(this, 52);
        col.addView(touch, tp);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);

        Button reset = UiKit.button(this, getString(R.string.btn_reset), false);
        reset.setOnClickListener(v -> {
            mCommand.setText(EngineLauncher.DEFAULT_ARGS);
            mWidth.setText("");
            mHeight.setText("");
            mServer.setText("");
        });
        Button launch = UiKit.button(this, getString(R.string.btn_launch), true);
        launch.setOnClickListener(v -> onLaunch());

        buttons.addView(reset, new LinearLayout.LayoutParams(0, UiKit.dp(this, 52), 1f));
        LinearLayout.LayoutParams lpl = new LinearLayout.LayoutParams(0, UiKit.dp(this, 52), 2f);
        lpl.leftMargin = UiKit.dp(this, 10);
        buttons.addView(launch, lpl);
        col.addView(buttons, UiKit.lp(this, 14));

        return UiKit.screen(this, col);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("language_cmd", mCommand.getText().toString());
        state.putString("language_width", mWidth.getText().toString());
        state.putString("language_height", mHeight.getText().toString());
        state.putString("language_server", mServer.getText().toString());
    }

    private void refreshYapb() {
        boolean on = EngineLauncher.hasYapb(mCommand.getText().toString());
        mYapb.setText(on ? R.string.yapb_on : R.string.yapb_off);
        mYapb.setTextColor(on ? UiKit.ACCENT : 0xFFFFFFFF);
    }

    private void onLaunch() {
        String args = mCommand.getText().toString().trim();
        if (args.isEmpty()) {
            // an empty line shows YaPB as OFF, so the fallback must not switch it back on
            args = EngineLauncher.setYapb(EngineLauncher.DEFAULT_ARGS, false);
        }

        String serverText = mServer.getText().toString().trim();
        String hostPort = null;
        if (!serverText.isEmpty()) {
            hostPort = EngineLauncher.normalizeServer(serverText);
            if (hostPort == null) {
                mServer.setError(getString(R.string.err_server));
                mServer.requestFocus();
                return;
            }
        }

        SharedPreferences.Editor ed = EngineLauncher.prefs(this).edit();
        ed.putString(EngineLauncher.KEY_ARGS, args);
        ed.putInt(EngineLauncher.KEY_WIDTH, parseInt(mWidth));
        ed.putInt(EngineLauncher.KEY_HEIGHT, parseInt(mHeight));
        ed.putString(EngineLauncher.KEY_SERVER, serverText);
        ed.apply();

        String argv = EngineLauncher.buildArgs(this, args);
        if (hostPort != null) {
            argv = EngineLauncher.withConnect(argv, hostPort);
        }

        EngineLauncher.refreshXashDir(this);
        EngineLauncher.ensureStuffCmds("cstrike", argv);
        if (!TouchSettings.writeCfg(this, "cstrike")) {
            Toast.makeText(this, R.string.not_applied, Toast.LENGTH_LONG).show();
        }
        EngineLauncher.launch(this, "cstrike", argv);
    }

    private static int parseInt(EditText e) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
