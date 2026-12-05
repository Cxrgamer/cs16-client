package su.xash.cs16client;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Visual editor for touch_profiles/*.cfg (the files the engine saves from its own editor).
 * Drag buttons on the canvas, resize with the corner handle, edit command / icon / colour / flags.
 */
public class TouchButtonsActivity extends Activity {
    private static final String GAMEDIR = "cstrike";

    private static final int[] FLAG_VALUES = {
            TouchProfile.FL_HIDE, TouchProfile.FL_NOEDIT, TouchProfile.FL_MP, TouchProfile.FL_SP,
            TouchProfile.FL_DEF_SHOW, TouchProfile.FL_DEF_HIDE, TouchProfile.FL_ADDITIVE,
            TouchProfile.FL_STROKE, TouchProfile.FL_STICK, TouchProfile.FL_LATCH};
    private static final String[] FLAG_LABELS = {
            "Hide (1)", "No edit (2)", "Multiplayer only (8)", "Singleplayer only (16)",
            "Always show on start (32)", "Always hide on start (64)", "Additive colour (128)",
            "Stroke (256)", "Analog stick (2048)", "Latch +command (4096)"};

    private interface Apply {
        boolean apply(TouchProfile.Button b, String s);
    }

    private File mFile;
    private TouchProfile mProfile;
    private float mRatio = 9f / 16f;
    private boolean mDirty;
    private boolean mBinding;

    private TouchLayoutView mCanvas;
    private TextView mProfileLabel;
    private TextView mInfo;
    private Button mGrant;
    private Button mSelectBtn;
    private LinearLayout mEditPanel;
    private EditText mName, mCommand, mTexture, mX1, mY1, mX2, mY2, mR, mG, mB, mA;
    private final CheckBox[] mFlagBoxes = new CheckBox[FLAG_VALUES.length];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mProfile == null) {
            openInitial();
        }
    }

    @Override
    public void onBackPressed() {
        if (!mDirty) {
            super.onBackPressed();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.tb_unsaved)
                .setPositiveButton(R.string.btn_save, (d, w) -> {
                    if (save()) {
                        finish();
                    }
                })
                .setNegativeButton(R.string.tb_discard, (d, w) -> finish())
                .setNeutralButton(android.R.string.cancel, null)
                .show();
    }

    // ---------------------------------------------------------------- UI

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);

        FrameLayout left = new FrameLayout(this);
        mCanvas = new TouchLayoutView(this);
        mCanvas.setListener(new TouchLayoutView.Listener() {
            @Override
            public void onSelect(TouchProfile.Button b) {
                bind(b);
            }

            @Override
            public void onEdited(TouchProfile.Button b) {
                mDirty = true;
                bind(b);
            }
        });
        left.addView(mCanvas, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        int pad = UiKit.dp(this, 8);
        left.setPadding(pad, pad, pad, pad);
        root.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int cp = UiKit.dp(this, 12);
        col.setPadding(cp, cp, cp, cp);

        col.addView(UiKit.header(this, getString(R.string.tb_title)));
        mProfileLabel = UiKit.label(this, "");
        col.addView(mProfileLabel, UiKit.lp(this, 4));
        mInfo = UiKit.label(this, getString(R.string.tb_hint_drag));
        col.addView(mInfo, UiKit.lp(this, 4));
        mGrant = UiKit.button(this, getString(R.string.btn_grant), false);
        mGrant.setOnClickListener(v -> EngineLauncher.requestStorageAccess(this));
        mGrant.setVisibility(View.GONE);
        col.addView(mGrant, UiKit.lp(this, 6));

        Button profile = UiKit.button(this, getString(R.string.tb_profile), false);
        profile.setOnClickListener(v -> onPickProfile());
        Button newP = UiKit.button(this, getString(R.string.tb_new), false);
        newP.setOnClickListener(v -> onNewProfile());
        col.addView(row(profile, newP), UiKit.lp(this, 10));

        Button save = UiKit.button(this, getString(R.string.btn_save), true);
        save.setOnClickListener(v -> save());
        Button activate = UiKit.button(this, getString(R.string.tb_activate), false);
        activate.setOnClickListener(v -> onActivate());
        col.addView(row(save, activate), UiKit.lp(this, 6));

        mSelectBtn = UiKit.button(this, getString(R.string.tb_select), false);
        mSelectBtn.setOnClickListener(v -> onPickButton());
        col.addView(mSelectBtn, UiKit.lp(this, 14));

        Button add = UiKit.button(this, getString(R.string.tb_add), false);
        add.setOnClickListener(v -> onAddButton(false));
        Button dup = UiKit.button(this, getString(R.string.tb_copy), false);
        dup.setOnClickListener(v -> onAddButton(true));
        Button del = UiKit.button(this, getString(R.string.tb_delete), false);
        del.setOnClickListener(v -> onDeleteButton());
        col.addView(row(add, dup, del), UiKit.lp(this, 6));

        mEditPanel = new LinearLayout(this);
        mEditPanel.setOrientation(LinearLayout.VERTICAL);
        mEditPanel.setVisibility(View.GONE);
        col.addView(mEditPanel, UiKit.lp(this, 6));

        mName = field(R.string.tb_name, InputType.TYPE_CLASS_TEXT, (b, s) -> {
            String n = s.replace("\"", "");
            if (n.isEmpty()) {
                return false;
            }
            for (TouchProfile.Button o : mProfile.buttons()) {
                if (o != b && o.name.equals(n)) {
                    return false;
                }
            }
            b.name = n;
            mSelectBtn.setText(n);
            return true;
        });
        mCommand = field(R.string.tb_command, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, (b, s) -> {
            b.command = s;
            return true;
        });
        mTexture = field(R.string.tb_texture, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, (b, s) -> {
            b.texture = s.replace("\"", "");
            return true;
        });
        mX1 = coord("x1", (b, v) -> b.x1 = v);
        mY1 = coord("y1", (b, v) -> b.y1 = v);
        mX2 = coord("x2", (b, v) -> b.x2 = v);
        mY2 = coord("y2", (b, v) -> b.y2 = v);
        mR = color("r", (b, v) -> b.r = v);
        mG = color("g", (b, v) -> b.g = v);
        mB = color("b", (b, v) -> b.b = v);
        mA = color("a", (b, v) -> b.a = v);

        mEditPanel.addView(mName, UiKit.lp(this, 0));
        mEditPanel.addView(mCommand, UiKit.lp(this, 6));
        mEditPanel.addView(mTexture, UiKit.lp(this, 6));
        mEditPanel.addView(row(mX1, mY1), UiKit.lp(this, 6));
        mEditPanel.addView(row(mX2, mY2), UiKit.lp(this, 6));
        mEditPanel.addView(row(mR, mG, mB, mA), UiKit.lp(this, 6));

        for (int i = 0; i < FLAG_VALUES.length; i++) {
            final int bit = FLAG_VALUES[i];
            CheckBox cb = new CheckBox(this);
            cb.setText(FLAG_LABELS[i]);
            cb.setTextColor(0xFFFFFFFF);
            cb.setTextSize(13);
            cb.setOnCheckedChangeListener((v, checked) -> {
                if (mBinding) {
                    return;
                }
                TouchProfile.Button b = mCanvas.getSelected();
                if (b == null) {
                    return;
                }
                b.flags = checked ? (b.flags | bit) : (b.flags & ~bit);
                mDirty = true;
                mCanvas.invalidate();
            });
            mFlagBoxes[i] = cb;
            mEditPanel.addView(cb, UiKit.lp(this, i == 0 ? 8 : 0));
        }

        ScrollView panel = new ScrollView(this);
        panel.addView(col);
        root.addView(panel, new LinearLayout.LayoutParams(UiKit.dp(this, 330),
                LinearLayout.LayoutParams.MATCH_PARENT));
        return UiKit.withInsets(this, root);
    }

    private LinearLayout row(View... views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < views.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) {
                p.leftMargin = UiKit.dp(this, 6);
            }
            r.addView(views[i], p);
        }
        return r;
    }

    private EditText field(int hintRes, int inputType, Apply apply) {
        final EditText e = UiKit.field(this, getString(hintRes), inputType);
        e.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (mBinding) {
                    return;
                }
                TouchProfile.Button b = mCanvas.getSelected();
                if (b == null) {
                    return;
                }
                if (apply.apply(b, s.toString().trim())) {
                    e.setError(null);
                    mDirty = true;
                    mCanvas.invalidate();
                } else {
                    e.setError(getString(R.string.err_value));
                }
            }
        });
        return e;
    }

    private interface FloatSet {
        void set(TouchProfile.Button b, float v);
    }

    private interface IntSet {
        void set(TouchProfile.Button b, int v);
    }

    private EditText coord(String hint, FloatSet setter) {
        EditText e = field(R.string.tb_coord, UiKit.decimalInput(), (b, s) -> {
            try {
                float v = Float.parseFloat(s);
                if (v < 0f || v > 1f) {
                    return false;
                }
                float ox1 = b.x1, oy1 = b.y1, ox2 = b.x2, oy2 = b.y2;
                setter.set(b, v);
                if (b.x2 > b.x1 && b.y2 > b.y1) {
                    return true;
                }
                b.x1 = ox1;
                b.y1 = oy1;
                b.x2 = ox2;
                b.y2 = oy2;
                return false;
            } catch (NumberFormatException ex) {
                return false;
            }
        });
        e.setHint(hint);
        return e;
    }

    private EditText color(String hint, IntSet setter) {
        EditText e = field(R.string.tb_color, InputType.TYPE_CLASS_NUMBER, (b, s) -> {
            try {
                int v = Integer.parseInt(s);
                if (v < 0 || v > 255) {
                    return false;
                }
                setter.set(b, v);
                return true;
            } catch (NumberFormatException ex) {
                return false;
            }
        });
        e.setHint(hint);
        return e;
    }

    // ---------------------------------------------------------------- selection

    private static String f(float v) {
        String s = String.format(java.util.Locale.US, "%.4f", v);
        return s.replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private void bind(TouchProfile.Button b) {
        mBinding = true;
        mCanvas.setSelected(b);
        mEditPanel.setVisibility(b == null ? View.GONE : View.VISIBLE);
        mSelectBtn.setText(b == null ? getString(R.string.tb_select) : b.name);
        if (b != null) {
            mName.setText(b.name);
            mCommand.setText(b.command);
            mTexture.setText(b.texture);
            mX1.setText(f(b.x1));
            mY1.setText(f(b.y1));
            mX2.setText(f(b.x2));
            mY2.setText(f(b.y2));
            mR.setText(String.valueOf(b.r));
            mG.setText(String.valueOf(b.g));
            mB.setText(String.valueOf(b.b));
            mA.setText(String.valueOf(b.a));
            for (int i = 0; i < FLAG_VALUES.length; i++) {
                mFlagBoxes[i].setChecked((b.flags & FLAG_VALUES[i]) != 0);
            }
            for (EditText e : new EditText[]{mName, mCommand, mTexture, mX1, mY1, mX2, mY2, mR, mG, mB, mA}) {
                e.setError(null);
            }
        }
        mBinding = false;
    }

    private void onPickButton() {
        if (mProfile == null) {
            return;
        }
        final List<TouchProfile.Button> list = mProfile.buttons();
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = list.get(i).name;
        }
        new AlertDialog.Builder(this).setTitle(R.string.tb_select)
                .setItems(names, (d, which) -> bind(list.get(which)))
                .show();
    }

    private String uniqueName(String base) {
        String n = base;
        int i = 2;
        while (true) {
            boolean used = false;
            for (TouchProfile.Button o : mProfile.buttons()) {
                if (o.name.equals(n)) {
                    used = true;
                    break;
                }
            }
            if (!used) {
                return n;
            }
            n = base + "_" + i++;
        }
    }

    private void onAddButton(boolean copy) {
        if (mProfile == null) {
            return;
        }
        TouchProfile.Button cur = mCanvas.getSelected();
        TouchProfile.Button b;
        if (copy && cur != null) {
            b = cur.copy();
            b.name = uniqueName(cur.name + "_copy");
            float w = b.x2 - b.x1;
            float h = b.y2 - b.y1;
            b.x1 = Math.min(1f - w, b.x1 + 0.02f);
            b.y1 = Math.min(1f - h, b.y1 + 0.02f);
            b.x2 = b.x1 + w;
            b.y2 = b.y1 + h;
        } else {
            b = new TouchProfile.Button();
            b.name = uniqueName("button");
        }
        mProfile.add(b);
        mCanvas.setData(mProfile.buttons(), mRatio, gridOf(mProfile));
        mDirty = true;
        bind(b);
    }

    private void onDeleteButton() {
        final TouchProfile.Button b = mCanvas.getSelected();
        if (b == null || mProfile == null) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.tb_delete_q, b.name))
                .setPositiveButton(R.string.tb_delete, (d, w) -> {
                    mProfile.remove(b);
                    mCanvas.setData(mProfile.buttons(), mRatio, gridOf(mProfile));
                    mDirty = true;
                    bind(null);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ---------------------------------------------------------------- profiles

    private File gameDir() {
        return new File(EngineLauncher.getXashDir(), GAMEDIR);
    }

    private String relative(File f) {
        String base = gameDir().getPath();
        String p = f.getPath();
        return p.startsWith(base + "/") ? p.substring(base.length() + 1) : p;
    }

    private List<File> listProfiles() {
        List<File> out = new ArrayList<>();
        File[] files = new File(gameDir(), "touch_profiles").listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile() && f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".cfg")) {
                    out.add(f);
                }
            }
        }
        Collections.sort(out);
        File root = new File(gameDir(), "touch.cfg");
        if (root.isFile()) {
            out.add(0, root);
        }
        return out;
    }

    private float deviceRatio() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float a = Math.min(dm.widthPixels, dm.heightPixels);
        float b = Math.max(dm.widthPixels, dm.heightPixels);
        return b > 0 ? a / b : 9f / 16f;
    }

    private static int gridOf(TouchProfile p) {
        if ("0".equals(p.cvar("touch_grid_enable", "1"))) {
            return 0;
        }
        try {
            return Math.max(0, Math.min(200, (int) Float.parseFloat(p.cvar("touch_grid_count", "50"))));
        } catch (NumberFormatException e) {
            return 50;
        }
    }

    private boolean checkAccess() {
        if (EngineLauncher.hasStorageAccess(this)) {
            mGrant.setVisibility(View.GONE);
            return true;
        }
        mInfo.setText(BuildConfig.IS_GOOGLE_PLAY_BUILD ? R.string.storage_na : R.string.storage_need);
        mGrant.setVisibility(BuildConfig.IS_GOOGLE_PLAY_BUILD ? View.GONE : View.VISIBLE);
        return false;
    }

    private void openInitial() {
        if (!checkAccess()) {
            return;
        }
        String active = TouchSettings.activeProfile(GAMEDIR);
        File f = TouchSettings.profileFile(GAMEDIR, active);
        if (f != null && f.isFile()) {
            openProfile(f);
            return;
        }
        List<File> all = listProfiles();
        if (!all.isEmpty()) {
            openProfile(all.get(0));
        }
        mInfo.setText(getString(R.string.tb_no_profile, active));
    }

    private void openProfile(File f) {
        try {
            mProfile = TouchProfile.load(f);
        } catch (IOException | RuntimeException e) {
            CfgFile.logError("open profile failed", e);
            Toast.makeText(this, getString(R.string.tb_open_failed, f.getName()), Toast.LENGTH_LONG).show();
            return;
        }
        mFile = f;
        mDirty = false;
        mRatio = mProfile.ratio(deviceRatio());
        mCanvas.setData(mProfile.buttons(), mRatio, gridOf(mProfile));
        String rel = relative(f);
        boolean active = rel.equals(TouchSettings.activeProfile(GAMEDIR));
        mProfileLabel.setText(rel + (active ? "  ●" : ""));
        mInfo.setText(R.string.tb_hint_drag);
        bind(null);
    }

    private void onPickProfile() {
        if (!checkAccess()) {
            return;
        }
        final List<File> all = listProfiles();
        if (all.isEmpty()) {
            Toast.makeText(this, R.string.tb_none, Toast.LENGTH_LONG).show();
            return;
        }
        String[] names = new String[all.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = relative(all.get(i));
        }
        new AlertDialog.Builder(this).setTitle(R.string.tb_profile)
                .setItems(names, (d, which) -> {
                    if (mDirty) {
                        Toast.makeText(this, R.string.tb_save_first, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    openProfile(all.get(which));
                })
                .show();
    }

    private void onNewProfile() {
        if (!checkAccess()) {
            return;
        }
        final boolean canCopy = mProfile != null;
        String[] opts = canCopy
                ? new String[]{getString(R.string.tb_tmpl_engine), getString(R.string.tb_tmpl_analog),
                getString(R.string.tb_tmpl_copy)}
                : new String[]{getString(R.string.tb_tmpl_engine), getString(R.string.tb_tmpl_analog)};
        new AlertDialog.Builder(this).setTitle(R.string.tb_new)
                .setItems(opts, (d, which) -> askName(which))
                .show();
    }

    private void askName(final int template) {
        final EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint(R.string.tb_name_hint);
        new AlertDialog.Builder(this).setTitle(R.string.tb_name_title).setView(name)
                .setPositiveButton(android.R.string.ok, (d, w) ->
                        createProfile(template, name.getText().toString()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void createProfile(int template, String raw) {
        String name = raw.trim().replaceAll("[^A-Za-z0-9 _().\\-]", "");
        if (name.isEmpty()) {
            Toast.makeText(this, R.string.err_value, Toast.LENGTH_SHORT).show();
            return;
        }
        File dir = new File(gameDir(), "touch_profiles");
        File f = new File(dir, name + ".cfg");
        if (f.exists()) {
            Toast.makeText(this, R.string.tb_exists, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            TouchProfile p;
            if (template == 0) {
                p = TouchProfile.engineDefaults();
            } else if (template == 1) {
                p = TouchProfile.fromRaw(this, R.raw.touch_preset_analog);
            } else {
                p = mProfile.copy();
            }
            p.save(f, p.ratio(deviceRatio()));
        } catch (IOException | RuntimeException e) {
            CfgFile.logError("create profile failed", e);
            Toast.makeText(this, R.string.tb_save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        openProfile(f);
    }

    private boolean save() {
        if (mProfile == null || mFile == null) {
            return false;
        }
        try {
            mProfile.save(mFile, mRatio);
        } catch (IOException | RuntimeException e) {
            CfgFile.logError("save failed", e);
            Toast.makeText(this, R.string.tb_save_failed, Toast.LENGTH_LONG).show();
            return false;
        }
        mDirty = false;
        Toast.makeText(this, getString(R.string.tb_saved, relative(mFile)), Toast.LENGTH_SHORT).show();
        return true;
    }

    private void onActivate() {
        if (mProfile == null || mFile == null) {
            return;
        }
        if (mDirty && !save()) {
            return;
        }
        File cfg = TouchSettings.configFile(GAMEDIR);
        if (!cfg.isFile()) {
            Toast.makeText(this, getString(R.string.err_notfound, cfg.getPath()), Toast.LENGTH_LONG).show();
            return;
        }
        String rel = relative(mFile);
        try {
            Map<String, String> v = new java.util.HashMap<>();
            v.put("touch_config_file", rel);
            CfgFile.patchCvars(cfg, v, false);
        } catch (IOException | RuntimeException e) {
            CfgFile.logError("activate failed", e);
            Toast.makeText(this, R.string.tb_save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        mProfileLabel.setText(rel + "  ●");
        Toast.makeText(this, getString(R.string.tb_activated, rel), Toast.LENGTH_SHORT).show();
    }
}
