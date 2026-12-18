package su.xash.cs16client;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Touch editor: sensitivity (sensitivity, touch_yaw, touch_pitch) and the built-in gyro cvars,
 * grouped in expandable cards and set with sliders, plus a link to the button layout editor.
 * The screen shows the values the game is using (config.cfg + the active touch profile) and
 * reloads them when the profile or the files change. Only the values you change are saved and
 * applied on every launch; a setting left at "game default" is never written.
 */
public class TouchEditorActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(MenuLanguage.wrap(base));
    }

    private interface Input {
        /** The value to store, or "" when the setting is left as the game has it. */
        String get();

        void set(String value);
    }

    /** Numeric setting: slider plus a tappable number for typing an exact value. */
    private final class SliderInput implements Input {
        final TouchSettings.Cvar cv;
        final SeekBar bar;
        final TextView valueText;
        final TextView reset;
        boolean isSet;
        String value = "";

        SliderInput(LinearLayout card, TouchSettings.Cvar cv, boolean first) {
            this.cv = cv;

            LinearLayout top = new LinearLayout(TouchEditorActivity.this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            TextView name = new TextView(TouchEditorActivity.this);
            name.setText(cv.name);
            name.setTypeface(Typeface.MONOSPACE);
            name.setTextColor(Color.WHITE);
            name.setTextSize(14);
            top.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            reset = new TextView(TouchEditorActivity.this);
            reset.setText(R.string.slider_reset);
            reset.setTextColor(UiKit.MUTED);
            reset.setTextSize(13);
            reset.setPadding(UiKit.dp(TouchEditorActivity.this, 8), UiKit.dp(TouchEditorActivity.this, 6),
                    UiKit.dp(TouchEditorActivity.this, 8), UiKit.dp(TouchEditorActivity.this, 6));
            reset.setOnClickListener(v -> set(""));
            top.addView(reset);

            valueText = new TextView(TouchEditorActivity.this);
            valueText.setTextSize(15);
            valueText.setTypeface(Typeface.DEFAULT_BOLD);
            valueText.setGravity(Gravity.CENTER);
            valueText.setMinWidth(UiKit.dp(TouchEditorActivity.this, 72));
            valueText.setPadding(UiKit.dp(TouchEditorActivity.this, 10), UiKit.dp(TouchEditorActivity.this, 6),
                    UiKit.dp(TouchEditorActivity.this, 10), UiKit.dp(TouchEditorActivity.this, 6));
            valueText.setBackground(UiKit.chip(TouchEditorActivity.this, UiKit.FIELD));
            valueText.setOnClickListener(v -> showExact());
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vp.leftMargin = UiKit.dp(TouchEditorActivity.this, 4);
            top.addView(valueText, vp);

            card.addView(top, UiKit.lp(TouchEditorActivity.this, first ? 0 : 16));

            bar = UiKit.slider(TouchEditorActivity.this, cv.steps());
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (!fromUser) {
                        return;
                    }
                    value = cv.format(cv.valueAt(progress));
                    isSet = true;
                    refresh();
                }

                @Override
                public void onStartTrackingTouch(SeekBar sb) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar sb) {
                }
            });
            card.addView(bar, UiKit.lp(TouchEditorActivity.this, 2));

            TextView desc = UiKit.label(TouchEditorActivity.this, getString(cv.descRes));
            desc.setTextSize(12);
            card.addView(desc, UiKit.lp(TouchEditorActivity.this, 0));
        }

        void refresh() {
            if (isSet) {
                valueText.setText(value);
                valueText.setTextColor(Color.WHITE);
                reset.setVisibility(View.VISIBLE);
                bar.setAlpha(1f);
            } else {
                valueText.setText(cv.hint.isEmpty() ? getString(R.string.slider_game_nohint)
                        : getString(R.string.slider_game, cv.hint));
                valueText.setTextColor(UiKit.MUTED);
                reset.setVisibility(View.INVISIBLE);
                bar.setAlpha(0.45f);
            }
        }

        void showExact() {
            EditText e = UiKit.field(TouchEditorActivity.this, getString(R.string.hint_number),
                    UiKit.decimalInput());
            e.setText(isSet ? value : cv.hint);
            e.setSelection(e.getText().length());

            FrameLayout box = new FrameLayout(TouchEditorActivity.this);
            int pad = UiKit.dp(TouchEditorActivity.this, 20);
            box.setPadding(pad, UiKit.dp(TouchEditorActivity.this, 8), pad, 0);
            box.addView(e, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            AlertDialog dlg = new AlertDialog.Builder(TouchEditorActivity.this)
                    .setTitle(cv.name + " - " + getString(R.string.slider_exact))
                    .setView(box)
                    .setPositiveButton(android.R.string.ok, null)
                    .setNegativeButton(android.R.string.cancel, null)
                    .create();
            dlg.setOnShowListener(d -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String s = e.getText().toString().trim();
                if (!TouchSettings.valid(cv, s)) {
                    e.setError(getString(R.string.err_value));
                    return;
                }
                set(s);
                dlg.dismiss();
            }));
            dlg.show();
        }

        @Override
        public String get() {
            return isSet ? value : "";
        }

        @Override
        public void set(String v) {
            String s = v == null ? "" : v.trim();
            double pos = cv.min;
            if (!s.isEmpty() && TouchSettings.valid(cv, s)) {
                isSet = true;
                // "0.700000" (config.cfg) is shown as "0.7"
                value = new java.math.BigDecimal(s).stripTrailingZeros().toPlainString();
                pos = Double.parseDouble(s);
            } else {
                isSet = false;
                value = "";
                if (!cv.hint.isEmpty() && TouchSettings.valid(cv, cv.hint)) {
                    pos = Double.parseDouble(cv.hint);
                }
            }
            bar.setProgress(cv.progressFor(pos));
            refresh();
        }
    }

    /** On/off setting with a third choice, "unchanged". */
    private final class SegmentInput implements Input {
        final TextView[] segs = new TextView[3];
        int state; // 0 = unchanged, 1 = "0", 2 = "1"

        SegmentInput(LinearLayout card, TouchSettings.Cvar cv, boolean first) {
            TextView name = new TextView(TouchEditorActivity.this);
            name.setText(cv.name);
            name.setTypeface(Typeface.MONOSPACE);
            name.setTextColor(Color.WHITE);
            name.setTextSize(14);
            card.addView(name, UiKit.lp(TouchEditorActivity.this, first ? 0 : 16));

            LinearLayout row = new LinearLayout(TouchEditorActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            int[] labels = {R.string.unchanged, R.string.val_off, R.string.val_on};
            for (int i = 0; i < 3; i++) {
                final int idx = i;
                TextView t = new TextView(TouchEditorActivity.this);
                t.setText(labels[i]);
                t.setGravity(Gravity.CENTER);
                t.setTextSize(14);
                t.setTypeface(Typeface.DEFAULT_BOLD);
                t.setOnClickListener(v -> {
                    state = idx;
                    refresh();
                });
                segs[i] = t;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, UiKit.dp(TouchEditorActivity.this, 44), 1f);
                if (i > 0) {
                    lp.leftMargin = UiKit.dp(TouchEditorActivity.this, 6);
                }
                row.addView(t, lp);
            }
            card.addView(row, UiKit.lp(TouchEditorActivity.this, 8));

            TextView desc = UiKit.label(TouchEditorActivity.this, getString(cv.descRes));
            desc.setTextSize(12);
            card.addView(desc, UiKit.lp(TouchEditorActivity.this, 6));
            refresh();
        }

        void refresh() {
            for (int i = 0; i < 3; i++) {
                boolean on = i == state;
                segs[i].setBackground(UiKit.chip(TouchEditorActivity.this, on ? UiKit.ACCENT : UiKit.FIELD));
                segs[i].setTextColor(on ? 0xFF14161A : Color.WHITE);
            }
        }

        @Override
        public String get() {
            return state == 0 ? "" : state == 1 ? "0" : "1";
        }

        @Override
        public void set(String value) {
            state = "0".equals(value) ? 1 : "1".equals(value) ? 2 : 0;
            refresh();
        }
    }

    private final Map<String, Input> mInputs = new LinkedHashMap<>();
    /** Values last read from config.cfg / the touch profile, to tell what the user really changed. */
    private Map<String, String> mFileValues = new HashMap<>();
    /** Which profile and file versions the fields were last loaded from. */
    private String mLoadedSig;
    private TextView mStorage;
    private Button mGrant;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EngineLauncher.refreshXashDir(this);
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        EngineLauncher.refreshXashDir(this);
        refreshStorage();
        // loads on first open and again whenever the profile or the files changed since
        loadCurrent(false);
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

        // Card 1: touch sensitivity
        LinearLayout sens = addExpandableCard(col, R.string.grp_sens);
        addCvars(sens, p, TouchSettings.SENSITIVITY, true);

        // Card 2: gyro (on/off, per-axis sensitivity, deadzones)
        LinearLayout gyro = addExpandableCard(col, R.string.grp_gyro);
        addCvars(gyro, p, TouchSettings.GYRO_ENABLE, true);
        addSubheader(gyro, R.string.grp_gyro_axes);
        addCvars(gyro, p, TouchSettings.GYRO_AXES, true);
        addSubheader(gyro, R.string.grp_gyro_dead);
        addCvars(gyro, p, TouchSettings.GYRO_DEADZONE, true);

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        Button load = UiKit.button(this, getString(R.string.btn_load), false);
        load.setOnClickListener(v -> loadCurrent(true));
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

    private LinearLayout addExpandableCard(LinearLayout col, int titleRes) {
        String title = getString(titleRes);
        Button toggle = UiKit.button(this, title + "  ▾", false);
        col.addView(toggle, UiKit.lp(this, 14));

        LinearLayout card = UiKit.card(this);
        card.setVisibility(View.GONE);
        col.addView(card, UiKit.lp(this, 8));
        toggle.setOnClickListener(v -> {
            boolean expand = card.getVisibility() == View.GONE;
            card.setVisibility(expand ? View.VISIBLE : View.GONE);
            toggle.setText(title + (expand ? "  ▴" : "  ▾"));
        });
        return card;
    }

    private void addSubheader(LinearLayout card, int textRes) {
        TextView t = UiKit.header(this, getString(textRes));
        t.setTextSize(14);
        card.addView(t, UiKit.lp(this, 22));
    }

    private void addCvars(LinearLayout card, SharedPreferences p, TouchSettings.Cvar[] cvars, boolean firstInBlock) {
        boolean first = firstInBlock;
        for (TouchSettings.Cvar cv : cvars) {
            Input in = cv.bool ? new SegmentInput(card, cv, first) : new SliderInput(card, cv, first);
            first = false;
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
                String v = mInputs.get(cv.name).get();
                if (!v.isEmpty() && !TouchSettings.valid(cv, v)) {
                    Toast.makeText(this, cv.name + ": " + getString(R.string.err_value), Toast.LENGTH_LONG).show();
                    return;
                }
                // a value equal to what the files already hold needs no override
                toSave.put(cv.name, TouchSettings.overrideFor(v, mFileValues.get(cv.name)));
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

    private static String stamp(File f) {
        return f == null ? "-" : f.lastModified() + ":" + f.length();
    }

    /**
     * Fills the fields from the game files. Automatic mode (manual = false) runs when the screen
     * opens and skips itself unless the active profile or the files changed; values that are saved
     * but not applied yet win over the file values. Manual mode always reloads and shows the file
     * values as they are.
     */
    private void loadCurrent(boolean manual) {
        if (!EngineLauncher.hasStorageAccess(this)) {
            if (manual) {
                Toast.makeText(this, R.string.storage_need, Toast.LENGTH_LONG).show();
            }
            return;
        }
        File cfg = TouchSettings.configFile("cstrike");
        String profile = TouchSettings.activeProfile("cstrike");
        File pf = TouchSettings.profileFile("cstrike", profile);
        String sig = profile + "|" + stamp(cfg) + "|" + stamp(pf);
        if (!manual && sig.equals(mLoadedSig)) {
            return;
        }
        TouchSettings.Current cur = TouchSettings.readCurrent(cfg, pf);
        if (!cur.configRead && !cur.profileRead) {
            if (manual) {
                Toast.makeText(this, getString(R.string.err_notfound, cfg.getPath()),
                        Toast.LENGTH_LONG).show();
            }
            return;
        }
        boolean first = mLoadedSig == null;
        mLoadedSig = sig;
        mFileValues = cur.values;
        SharedPreferences p = TouchSettings.prefs(this);
        for (Map.Entry<String, Input> e : mInputs.entrySet()) {
            String pending = manual ? "" : p.getString(e.getKey(), "");
            String v = !pending.isEmpty() ? pending : cur.values.get(e.getKey());
            e.getValue().set(v == null ? "" : v);
        }
        if (manual) {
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
        } else if (!first) {
            Toast.makeText(this, getString(R.string.reloaded_profile, profile), Toast.LENGTH_SHORT).show();
        }
    }
}
