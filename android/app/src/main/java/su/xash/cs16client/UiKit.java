package su.xash.cs16client;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/** Small helpers so the launcher screens share the same look. */
final class UiKit {
    static final int BG = 0xFF14161A;
    static final int FIELD = 0xFF22262D;
    static final int ACCENT = 0xFFFFA000;
    static final int MUTED = 0xFF9AA0A6;
    static final int CARD = 0xFF1B1E24;
    static final int CARD_STROKE = 0xFF2E333B;

    private UiKit() {
    }

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static LinearLayout.LayoutParams lp(Context c, int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(c, topDp);
        return p;
    }

    static TextView label(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(MUTED);
        t.setTextSize(13);
        return t;
    }

    static TextView header(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(ACCENT);
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static EditText field(Context c, String hint, int inputType) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(0xFF6B7178);
        e.setTextColor(Color.WHITE);
        e.setTextSize(15);
        e.setSingleLine(true);
        e.setInputType(inputType);
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(FIELD);
        bg.setCornerRadius(dp(c, 10));
        e.setBackground(bg);
        return e;
    }

    static int decimalInput() {
        return InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED;
    }

    static Button button(Context c, String text, boolean primary) {
        Button b = new Button(c);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(primary ? 0xFF14161A : Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(primary ? ACCENT : FIELD);
        bg.setCornerRadius(dp(c, 12));
        b.setBackground(bg);
        return b;
    }

    /** Wraps a column in a dark ScrollView that stays clear of the system bars (edge-to-edge). */
    static ScrollView screen(Context c, LinearLayout col) {
        int pad = dp(c, 20);
        col.setPadding(pad, pad, pad, pad);
        ScrollView s = new ScrollView(c);
        s.setFillViewport(true);
        s.setBackgroundColor(BG);
        s.addView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        s.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        return s;
    }

    /** Wraps any content in a dark frame that stays clear of the system bars (edge-to-edge). */
    static View withInsets(Context c, View content) {
        FrameLayout f = new FrameLayout(c);
        f.setBackgroundColor(BG);
        f.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        f.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        return f;
    }

    /** A rounded panel that groups related settings. */
    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(c, 14);
        l.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(c, 14));
        bg.setStroke(dp(c, 1), CARD_STROKE);
        l.setBackground(bg);
        return l;
    }

    /** Orange slider with 0..max positions. */
    static SeekBar slider(Context c, int max) {
        SeekBar s = new SeekBar(c);
        s.setMax(max);
        ColorStateList accent = ColorStateList.valueOf(ACCENT);
        s.setProgressTintList(accent);
        s.setThumbTintList(accent);
        s.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF3A4049));
        s.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
        return s;
    }

    /** Small rounded chip background (value boxes, segmented buttons). */
    static GradientDrawable chip(Context c, int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(c, 8));
        return bg;
    }
}
