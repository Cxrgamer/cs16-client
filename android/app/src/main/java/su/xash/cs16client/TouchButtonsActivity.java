package su.xash.cs16client;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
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
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(MenuLanguage.wrap(base));
    }

    private static final String GAMEDIR = "cstrike";

    private static final int[] FLAG_VALUES = {
            TouchProfile.FL_HIDE, TouchProfile.FL_NOEDIT, TouchProfile.FL_MP, TouchProfile.FL_SP,
            TouchProfile.FL_DEF_SHOW, TouchProfile.FL_DEF_HIDE, TouchProfile.FL_ADDITIVE,
            TouchProfile.FL_STROKE, TouchProfile.FL_STICK, TouchProfile.FL_LATCH};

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
    private View mSwatch;
    private final CheckBox[] mFlagBoxes = new CheckBox[FLAG_VALUES.length];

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

        mEditPanel.addView(caption(R.string.tb_cap_name, R.string.tb_help_name), UiKit.lp(this, 0));
        mEditPanel.addView(mName, UiKit.lp(this, 4));

        mEditPanel.addView(caption(R.string.tb_cap_command, R.string.tb_help_command), UiKit.lp(this, 16));
        mEditPanel.addView(mCommand, UiKit.lp(this, 4));
        Button cmds = UiKit.button(this, getString(R.string.tb_btn_commands), false);
        cmds.setOnClickListener(v -> onPickCommand());
        mEditPanel.addView(cmds, UiKit.lp(this, 6));

        mEditPanel.addView(caption(R.string.tb_cap_texture, R.string.tb_help_texture), UiKit.lp(this, 16));
        mEditPanel.addView(mTexture, UiKit.lp(this, 4));

        mEditPanel.addView(caption(R.string.tb_cap_pos, R.string.tb_help_pos), UiKit.lp(this, 16));
        mEditPanel.addView(row(labeled(R.string.tb_x1, mX1), labeled(R.string.tb_y1, mY1)), UiKit.lp(this, 4));
        mEditPanel.addView(row(labeled(R.string.tb_x2, mX2), labeled(R.string.tb_y2, mY2)), UiKit.lp(this, 6));

        // colour title with a live preview of the colour and its opacity
        LinearLayout colorHead = new LinearLayout(this);
        colorHead.setOrientation(LinearLayout.HORIZONTAL);
        colorHead.setGravity(Gravity.CENTER_VERTICAL);
        colorHead.addView(caption(R.string.tb_cap_color, R.string.tb_help_color),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout swatchBox = new FrameLayout(this);
        swatchBox.setBackground(UiKit.chip(this, 0xFF6B7178));
        int sw = UiKit.dp(this, 36);
        mSwatch = new View(this);
        swatchBox.addView(mSwatch, new FrameLayout.LayoutParams(sw, sw));
        LinearLayout.LayoutParams swp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        swp.leftMargin = UiKit.dp(this, 8);
        colorHead.addView(swatchBox, swp);
        mEditPanel.addView(colorHead, UiKit.lp(this, 16));
        mEditPanel.addView(row(labeled(R.string.tb_r, mR), labeled(R.string.tb_g, mG),
                labeled(R.string.tb_b, mB), labeled(R.string.tb_a, mA)), UiKit.lp(this, 4));

        mEditPanel.addView(caption(R.string.tb_cap_flags, 0), UiKit.lp(this, 16));
        String[] flagTexts = getResources().getStringArray(R.array.tb_flag_labels);
        for (int i = 0; i < FLAG_VALUES.length; i++) {
            final int bit = FLAG_VALUES[i];
            CheckBox cb = new CheckBox(this);
            cb.setText(flagText(i < flagTexts.length ? flagTexts[i] : ("" + bit)));
            cb.setTextColor(0xFFFFFFFF);
            cb.setTextSize(14);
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
            mEditPanel.addView(cb, UiKit.lp(this, i == 0 ? 4 : 6));
        }

        ScrollView panel = new ScrollView(this);
        panel.addView(col);
        root.addView(panel, new LinearLayout.LayoutParams(UiKit.dp(this, 330),
                LinearLayout.LayoutParams.MATCH_PARENT));
        return UiKit.withInsets(this, root);
    }

    /** Orange title with a muted explanation below it (help may be 0). */
    private LinearLayout caption(int titleRes, int helpRes) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText(titleRes);
        title.setTextColor(UiKit.ACCENT);
        title.setTextSize(14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        l.addView(title);
        if (helpRes != 0) {
            TextView help = UiKit.label(this, getString(helpRes));
            help.setTextSize(12);
            l.addView(help, UiKit.lp(this, 2));
        }
        return l;
    }

    /** A field with a small caption above it, so every box says what it is. */
    private LinearLayout labeled(int captionRes, EditText e) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        TextView cap = UiKit.label(this, getString(captionRes));
        cap.setTextSize(11);
        l.addView(cap);
        l.addView(e, UiKit.lp(this, 2));
        return l;
    }

    /** "Title|explanation" -> bold title and a smaller muted explanation under it. */
    private CharSequence flagText(String raw) {
        int bar = raw.indexOf('|');
        if (bar < 0) {
            return raw;
        }
        String title = raw.substring(0, bar);
        String help = raw.substring(bar + 1);
        SpannableString s = new SpannableString(title + "\n" + help);
        s.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(UiKit.MUTED), title.length() + 1, s.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new RelativeSizeSpan(0.85f), title.length() + 1, s.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    private void updateSwatch() {
        TouchProfile.Button b = mCanvas == null ? null : mCanvas.getSelected();
        if (mSwatch == null) {
            return;
        }
        mSwatch.setBackgroundColor(b == null ? Color.TRANSPARENT : Color.argb(
                Math.max(0, Math.min(255, b.a)), Math.max(0, Math.min(255, b.r)),
                Math.max(0, Math.min(255, b.g)), Math.max(0, Math.min(255, b.b))));
    }

    /** Dialog with the list of known commands; tap replaces the command, long-press appends. */
    private void onPickCommand() {
        if (mCanvas.getSelected() == null) {
            return;
        }
        final java.util.List<TouchCommands.Entry> all = TouchCommands.load(this);
        DisplayMetrics dm = getResources().getDisplayMetrics();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(this, 14);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(UiKit.BG);

        TextView title = UiKit.header(this, getString(R.string.tb_cmd_title));
        title.setTextSize(18);
        root.addView(title);
        TextView hint = UiKit.label(this, getString(R.string.tb_cmd_hint));
        hint.setTextSize(12);
        root.addView(hint, UiKit.lp(this, 4));
        EditText search = UiKit.field(this, getString(R.string.tb_cmd_search),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        root.addView(search, UiKit.lp(this, 8));

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final AlertDialog dlg = new AlertDialog.Builder(this).setView(root)
                .setNegativeButton(android.R.string.cancel, null).create();

        final Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            String q = search.getText().toString().trim().toLowerCase();
            String lastCat = null;
            int shown = 0;
            for (TouchCommands.Entry e : all) {
                if (!e.matches(q)) {
                    continue;
                }
                if (!e.category.equals(lastCat)) {
                    lastCat = e.category;
                    TextView h = UiKit.header(this, e.category);
                    h.setTextSize(14);
                    list.addView(h, UiKit.lp(this, 14));
                }
                list.addView(commandRow(e, dlg), UiKit.lp(this, 6));
                shown++;
            }
            if (shown == 0) {
                list.addView(UiKit.label(this, getString(R.string.tb_cmd_none)), UiKit.lp(this, 14));
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                fill[0].run();
            }
        });
        fill[0].run();

        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(UiKit.BG));
            dlg.getWindow().setLayout((int) (dm.widthPixels * 0.85f), (int) (dm.heightPixels * 0.92f));
        }
    }

    private View commandRow(TouchCommands.Entry e, AlertDialog dlg) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        int p = UiKit.dp(this, 10);
        r.setPadding(p, p, p, p);
        r.setBackground(UiKit.chip(this, UiKit.FIELD));
        TextView cmd = new TextView(this);
        cmd.setText(e.command);
        cmd.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        cmd.setTextColor(Color.WHITE);
        cmd.setTextSize(14);
        r.addView(cmd);
        TextView desc = UiKit.label(this, e.description);
        desc.setTextSize(12);
        r.addView(desc, UiKit.lp(this, 2));
        r.setOnClickListener(v -> {
            useCommand(e, false);
            dlg.dismiss();
        });
        r.setOnLongClickListener(v -> {
            useCommand(e, true);
            dlg.dismiss();
            return true;
        });
        return r;
    }

    private void useCommand(TouchCommands.Entry e, boolean append) {
        if (mCanvas.getSelected() == null) {
            return;
        }
        String cur = mCommand.getText().toString().trim();
        // setText goes through the text watcher, so the button and the canvas are updated
        mCommand.setText(append && !cur.isEmpty() ? cur + ";" + e.command : e.command);
        if (!append && !e.icon.isEmpty() && mTexture.getText().toString().trim().isEmpty()) {
            mTexture.setText(e.icon);
        }
        if (append) {
            Toast.makeText(this, getString(R.string.tb_cmd_added, e.command), Toast.LENGTH_SHORT).show();
        }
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
                    updateSwatch();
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
        updateSwatch();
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
        // Before the engine has started, preview the exact bundled first-install HUD.
        // Opening a preview does not change the active profile in config.cfg.
        File firstCs2 = EngineLauncher.firstCs2Profile();
        if (firstCs2 != null && firstCs2.isFile()) {
            openProfile(firstCs2);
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
            return;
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
