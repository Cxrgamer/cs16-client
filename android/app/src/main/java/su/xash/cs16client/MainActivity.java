package su.xash.cs16client;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Launcher menu with an editable engine command line, optional resolution
 * and quick connect. Ported from the CS16Metax launcher menu.
 */
public class MainActivity extends Activity {
    private static final int BG = 0xFF14161A;
    private static final int FIELD = 0xFF22262D;
    private static final int ACCENT = 0xFFFFA000;
    private static final int MUTED = 0xFF9AA0A6;

    private EditText mCommand;
    private EditText mWidth;
    private EditText mHeight;
    private EditText mServer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
    }

    private View buildUi() {
        SharedPreferences p = EngineLauncher.prefs(this);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(title);

        TextView version = label(BuildConfig.VERSION_NAME);
        col.addView(version, lp(0, 2));

        col.addView(label(getString(R.string.cmd_label)), lp(0, 24));
        mCommand = field(getString(R.string.cmd_hint), InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        mCommand.setTypeface(Typeface.MONOSPACE);
        mCommand.setText(EngineLauncher.savedArgs(this));
        col.addView(mCommand, lp(0, 6));

        col.addView(label(getString(R.string.res_label)), lp(0, 20));
        LinearLayout res = new LinearLayout(this);
        res.setOrientation(LinearLayout.HORIZONTAL);
        mWidth = field(getString(R.string.width_hint), InputType.TYPE_CLASS_NUMBER);
        mHeight = field(getString(R.string.height_hint), InputType.TYPE_CLASS_NUMBER);
        int w = p.getInt(EngineLauncher.KEY_WIDTH, 0);
        int h = p.getInt(EngineLauncher.KEY_HEIGHT, 0);
        if (w > 0) mWidth.setText(String.valueOf(w));
        if (h > 0) mHeight.setText(String.valueOf(h));
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        res.addView(mWidth, half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half2.leftMargin = dp(10);
        res.addView(mHeight, half2);
        col.addView(res, lp(0, 6));

        col.addView(label(getString(R.string.server_label)), lp(0, 20));
        mServer = field(getString(R.string.server_hint), InputType.TYPE_CLASS_TEXT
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
        col.addView(mServer, lp(0, 6));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);

        Button reset = button(getString(R.string.btn_reset), false);
        reset.setOnClickListener(v -> {
            mCommand.setText(EngineLauncher.DEFAULT_ARGS);
            mWidth.setText("");
            mHeight.setText("");
            mServer.setText("");
        });
        Button launch = button(getString(R.string.btn_launch), true);
        launch.setOnClickListener(v -> onLaunch());

        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, dp(52), 1f);
        buttons.addView(reset, rp);
        LinearLayout.LayoutParams lpl = new LinearLayout.LayoutParams(0, dp(52), 2f);
        lpl.leftMargin = dp(10);
        buttons.addView(launch, lpl);
        col.addView(buttons, lp(0, 28));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        scroll.addView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // Targeting SDK 35+ draws edge-to-edge: keep content clear of system bars.
        final int pad = dp(20);
        col.setPadding(pad, pad, pad, pad);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        return scroll;
    }

    private void onLaunch() {
        String args = mCommand.getText().toString().trim();
        if (args.isEmpty()) {
            args = EngineLauncher.DEFAULT_ARGS;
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

        EngineLauncher.ensureStuffCmds("cstrike");
        EngineLauncher.launch(this, "cstrike", argv);
    }

    private static int parseInt(EditText e) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(MUTED);
        t.setTextSize(13);
        return t;
    }

    private EditText field(String hint, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(0xFF6B7178);
        e.setTextColor(Color.WHITE);
        e.setTextSize(15);
        e.setSingleLine(true);
        e.setInputType(inputType);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(FIELD);
        bg.setCornerRadius(dp(10));
        e.setBackground(bg);
        return e;
    }

    private Button button(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(primary ? 0xFF14161A : Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(primary ? ACCENT : FIELD);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        return b;
    }

    private LinearLayout.LayoutParams lp(int left, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = dp(left);
        p.topMargin = dp(topDp);
        return p;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
