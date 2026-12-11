package su.xash.cs16client;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Touch editor: sensitivity (sensitivity, touch_yaw, touch_pitch), built-in gyro cvars and
 * a link to the button layout editor.
 * Empty fields are left untouched; filled ones are applied on every launch.
 */
public class TouchEditorActivity extends Activity {
    private interface Input {
        String get();

        void set(String value);
    }

    /** Free numeric field. */
    private static final class FloatInput implements Input {
        final EditText edit;

        FloatInput(EditText edit) {
            this.edit = edit;
        }

        @Override
        public String get() {
            return edit.getText().toString().trim();
        }

        @Override
        public void set(String value) {
            edit.setText(value);
            edit.setError(null);
        }
    }

    /** Cycles: unchanged -> 0 -> 1 -> unchanged. */
    private final class BoolInput implements Input {
        final Button button;
        int state; // 0 = unchanged, 1 = "0", 2 = "1"

        BoolInput(Button button) {
            this.button = button;
            button.setOnClickListener(v -> {
                state = (state + 1) % 3;
                refresh();
            });
            refresh();
        }

        void refresh() {
            button.setText(state == 0 ? getString(R.string.unchanged)
                    : state == 1 ? getString(R.string.val_off) : getString(R.string.val_on));
        }

        @Override
        public String get() {
            return state == 0 ? "" : state == 1 ? "0" : "1";
        }

        @Override
        public void set(String value) {
            state = value.equals("0") ? 1 : value.equals("1") ? 2 : 0;
            refresh();
        }
    }

    private final Map<String, Input> mInputs = new LinkedHashMap<>();
    private TextView mStorage;
    private Button mGrant;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStorage();
    }

    private View buildUi() {
        SharedPreferences p = TouchSettings.prefs(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setText(R.string.touch_title);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(title);

        col.addView(UiKit.label(this, getString(R.string.touch_intro)), UiKit.lp(this, 6));

        Button layout = UiKit.button(this, getString(R.string.btn_buttons_editor), true);
        layout.setOnClickListener(v -> startActivity(new Intent(this, TouchButtonsActivity.class)));
        LinearLayout.LayoutParams lpb = UiKit.lp(this, 16);
        lpb.height = UiKit.dp(this, 52);
        col.addView(layout, lpb);

        mStorage = UiKit.label(this, "");
        col.addView(mStorage, UiKit.lp(this, 14));
        mGrant = UiKit.button(this, getString(R.string.btn_grant), false);
        mGrant.setOnClickListener(v -> EngineLauncher.requestStorageAccess(this));
        col.addView(mGrant, UiKit.lp(this, 6));

        addGroup(col, p, R.string.grp_sens, TouchSettings.SENSITIVITY);
        addGroup(col, p, R.string.grp_gyro, TouchSettings.GYRO);

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        Button load = UiKit.button(this, getString(R.string.btn_load), false);
        load.setOnClickListener(v -> onLoadConfig());
        Button clear = UiKit.button(this, getString(R.string.btn_clear), false);
        clear.setOnClickListener(v -> {
            for (Input in : mInputs.values()) {
                in.set("");
            }
        });
        tools.addView(load, new LinearLayout.LayoutParams(0, UiKit.dp(this, 48), 1f));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 48), 1f);
        cp.leftMargin = UiKit.dp(this, 10);
        tools.addView(clear, cp);
        col.addView(tools, UiKit.lp(this, 28));

        Button save = UiKit.button(this, getString(R.string.btn_save), true);
        save.setOnClickListener(v -> onSave());
        LinearLayout.LayoutParams sp = UiKit.lp(this, 10);
        sp.height = UiKit.dp(this, 52);
        col.addView(save, sp);

        return UiKit.screen(this, col);
    }

    private void addGroup(LinearLayout col, SharedPreferences p, int titleRes, TouchSettings.Cvar[] group) {
        col.addView(UiKit.header(this, getString(titleRes)), UiKit.lp(this, 26));
        for (TouchSettings.Cvar cv : group) {
            TextView name = UiKit.label(this, cv.name);
            name.setTypeface(Typeface.MONOSPACE);
            col.addView(name, UiKit.lp(this, 12));

            Input in;
            if (cv.bool) {
                Button b = UiKit.button(this, "", false);
                col.addView(b, UiKit.lp(this, 4));
                in = new BoolInput(b);
            } else {
                EditText e = UiKit.field(this, cv.hint.isEmpty() ? getString(R.string.hint_number)
                        : getString(R.string.hint_default, cv.hint), UiKit.decimalInput());
                col.addView(e, UiKit.lp(this, 4));
                in = new FloatInput(e);
            }
            in.set(p.getString(cv.name, ""));
            mInputs.put(cv.name, in);
        }
    }

    private void refreshStorage() {
        if (BuildConfig.IS_GOOGLE_PLAY_BUILD) {
            mStorage.setText(R.string.storage_na);
            mGrant.setVisibility(View.GONE);
        } else if (EngineLauncher.hasStorageAccess(this)) {
            mStorage.setText(R.string.storage_ok);
            mGrant.setVisibility(View.GONE);
        } else {
            mStorage.setText(R.string.storage_need);
            mGrant.setVisibility(View.VISIBLE);
        }
    }

    private void onSave() {
        Map<String, String> toSave = new LinkedHashMap<>();
        for (TouchSettings.Cvar[] group : TouchSettings.groups()) {
            for (TouchSettings.Cvar cv : group) {
                Input in = mInputs.get(cv.name);
                String v = in.get();
                if (!v.isEmpty() && !TouchSettings.valid(cv, v)) {
                    if (in instanceof FloatInput) {
                        ((FloatInput) in).edit.setError(getString(R.string.err_value));
                        ((FloatInput) in).edit.requestFocus();
                    }
                    return;
                }
                toSave.put(cv.name, v);
            }
        }
        SharedPreferences.Editor ed = TouchSettings.prefs(this).edit();
        int n = 0;
        for (Map.Entry<String, String> e : toSave.entrySet()) {
            ed.putString(e.getKey(), e.getValue());
            if (!e.getValue().isEmpty()) {
                n++;
            }
        }
        ed.apply();
        Toast.makeText(this, getString(R.string.saved, n), Toast.LENGTH_SHORT).show();
    }

    private void onLoadConfig() {
        if (!EngineLauncher.hasStorageAccess(this)) {
            Toast.makeText(this, R.string.storage_need, Toast.LENGTH_LONG).show();
            return;
        }
        File f = TouchSettings.configFile("cstrike");
        String profile = TouchSettings.activeProfile("cstrike");
        TouchSettings.Current cur = TouchSettings.readCurrent(f,
                TouchSettings.profileFile("cstrike", profile));
        if (!cur.configRead && !cur.profileRead) {
            Toast.makeText(this, getString(R.string.err_notfound, f.getPath()),
                    Toast.LENGTH_LONG).show();
            return;
        }
        for (Map.Entry<String, String> e : cur.values.entrySet()) {
            mInputs.get(e.getKey()).set(e.getValue());
        }
        int n = cur.values.size();
        String msg;
        if (!cur.profileRead) {
            msg = getString(R.string.loaded_noprofile, n, profile);
        } else if (!cur.profileHasTouch) {
            msg = getString(R.string.loaded_profile_partial, n, profile);
        } else {
            msg = getString(R.string.loaded_profile, n, profile);
        }
        Toast.makeText(this, msg, cur.profileRead && cur.profileHasTouch
                ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
    }
}
