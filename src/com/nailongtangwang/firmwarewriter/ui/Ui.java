package com.nailongtangwang.firmwarewriter.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;


public final class Ui {
    public static final int TEXT = Color.rgb(22, 30, 47);
    public static final int SOFT_TEXT = Color.rgb(72, 88, 112);
    public static final int MUTED = Color.rgb(102, 120, 146);
    public static final int DIM = Color.rgb(130, 145, 166);
    public static final int ACCENT = Color.rgb(0, 111, 202);
    public static final int LIME = Color.rgb(25, 165, 113);
    public static final int WARN = Color.rgb(166, 97, 0);
    public static final int DANGER = Color.rgb(195, 40, 65);
    public static final int INK = Color.rgb(255, 255, 255);

    public static final int PRIMARY = 0;
    public static final int SECONDARY = 1;
    public static final int QUIET = 2;
    public static final int DANGER_BUTTON = 3;

    private Ui() {}

    public static int dp(Context c, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                c.getResources().getDisplayMetrics()));
    }

    public static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    public static Typeface regular() {
        return Typeface.create("sans-serif", Typeface.NORMAL);
    }

    public static TextView text(Context c, CharSequence value, float sp, int colour) {
        return text(c, value, sp, colour, false);
    }

    public static TextView text(Context c, CharSequence value, float sp, int colour, boolean medium) {
        TextView t = new TextView(c);
        t.setText(value);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        t.setTypeface(medium ? medium() : regular());
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0f, 1.14f);
        return t;
    }

    public static TextView sectionLabel(Context c, String value, String english) {
        TextView t = text(c, value + "   " + english, 10.5f, MUTED, true);
        t.setLetterSpacing(0.09f);
        return t;
    }

    public static View space(Context c, float dp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, dp)));
        return v;
    }

    public static View divider(Context c, float topDp, float bottomDp) {
        View v = new View(c);
        v.setBackgroundColor(0xFFE5EBF3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.7f)));
        lp.topMargin = dp(c, topDp);
        lp.bottomMargin = dp(c, bottomDp);
        v.setLayoutParams(lp);
        return v;
    }

    public static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = column(c);
        l.setBackground(GlassDrawable.card(c));
        l.setClipToOutline(true);
        l.setPadding(dp(c, 18), dp(c, 17), dp(c, 18), dp(c, 18));
        l.setElevation(dp(c, 5));
        return l;
    }

    public static LinearLayout tile(Context c) {
        LinearLayout l = column(c);
        l.setBackground(GlassDrawable.tile(c));
        l.setClipToOutline(true);
        l.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
        return l;
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams wrapWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams weightWrap(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    public static LinearLayout.LayoutParams withTop(LinearLayout.LayoutParams source, Context c, float topDp) {
        source.topMargin = dp(c, topDp);
        return source;
    }

    public static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams source, Context c,
                                                     float left, float top, float right, float bottom) {
        source.setMargins(dp(c, left), dp(c, top), dp(c, right), dp(c, bottom));
        return source;
    }

    private static GradientDrawable rounded(int fill, int stroke, float strokeDp, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(radiusDp);
        if (stroke != 0) g.setStroke(Math.max(1, Math.round(strokeDp)), stroke);
        return g;
    }

    private static StateListDrawable stateful(android.graphics.drawable.Drawable normal,
                                               android.graphics.drawable.Drawable pressed,
                                               android.graphics.drawable.Drawable disabled) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {-android.R.attr.state_enabled}, disabled);
        s.addState(new int[] {android.R.attr.state_pressed, android.R.attr.state_enabled}, pressed);
        s.addState(new int[] {android.R.attr.state_focused, android.R.attr.state_enabled}, pressed);
        s.addState(new int[0], normal);
        return s;
    }

    public static TextView button(Context c, String label, int style) {
        TextView b = new TextView(c);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        b.setTypeface(medium());
        b.setIncludeFontPadding(false);
        b.setPadding(dp(c, 15), dp(c, 11), dp(c, 15), dp(c, 11));
        b.setMinHeight(dp(c, 44));
        b.setClickable(true);
        b.setFocusable(true);
        b.setGravity(Gravity.CENTER);
        if (style == PRIMARY) {
            b.setTextColor(Color.WHITE);
            b.setBackground(stateful(
                    rounded(ACCENT, 0, 0, 999),
                    rounded(Color.rgb(0, 84, 154), 0, 0, 999),
                    rounded(Color.rgb(202, 210, 220), 0, 0, 999)));
        } else if (style == DANGER_BUTTON) {
            b.setTextColor(DANGER);
            b.setBackground(stateful(
                    rounded(0xFFFFF1F4, 0xFFF0BCC8, 1f, 999),
                    rounded(0xFFFFE2E8, 0xFFE6A3B2, 1f, 999),
                    rounded(0xFFF4F6F9, 0xFFE2E8F0, 1f, 999)));
        } else if (style == QUIET) {
            b.setTextColor(SOFT_TEXT);
            b.setBackground(stateful(
                    rounded(0xFFF4F7FA, 0xFFDDE6F0, 1f, 999),
                    rounded(0xFFE9EFF5, 0xFFCDD9E7, 1f, 999),
                    rounded(0xFFF8FAFC, 0xFFE6ECF3, 1f, 999)));
        } else {
            b.setTextColor(ACCENT);
            b.setBackground(stateful(
                    rounded(0xFFF0F7FF, 0xFFC4DDF5, 1f, 999),
                    rounded(0xFFE0EFFF, 0xFFAACDEB, 1f, 999),
                    rounded(0xFFF7FAFD, 0xFFE3EBF3, 1f, 999)));
        }
        return b;
    }

    public static TextView compact(TextView b) {
        Context c = b.getContext();
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        b.setPadding(dp(c, 12), dp(c, 7), dp(c, 12), dp(c, 7));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        return b;
    }

    public static void enableButton(TextView button, boolean enabled) {
        button.setEnabled(enabled);
        button.setClickable(enabled);
        float targetAlpha = enabled ? 1f : 0.42f;
        if (Math.abs(button.getAlpha() - targetAlpha) > 0.001f) {
            button.animate().cancel();
            button.animate().alpha(targetAlpha).setDuration(180L).start();
        }
    }

    public static TextView badge(Context c, String label, int colour) {
        TextView t = text(c, label, 10f, colour, true);
        int fill = Color.argb(28, Color.red(colour), Color.green(colour), Color.blue(colour));
        int stroke = Color.argb(72, Color.red(colour), Color.green(colour), Color.blue(colour));
        t.setBackground(rounded(fill, stroke, 0.8f, 999));
        t.setPadding(dp(c, 9), dp(c, 5), dp(c, 9), dp(c, 5));
        return t;
    }

    public static SeekBar seek(Context c) {
        SeekBar bar = new SeekBar(c);
        bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0xFFE3EBF4));
        bar.setThumbTintList(ColorStateList.valueOf(LIME));
        bar.setSplitTrack(false);
        bar.setPadding(0, dp(c, 7), 0, dp(c, 7));
        bar.setMinimumHeight(dp(c, 36));
        return bar;
    }

    public static EditText input(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(DIM);
        e.setTextColor(TEXT);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        e.setTypeface(Typeface.MONOSPACE);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setBackground(rounded(0xFFF8FAFD, 0xFFDCE5F0, 1f, 15f));
        e.setPadding(dp(c, 13), dp(c, 11), dp(c, 13), dp(c, 11));
        e.setSelectAllOnFocus(false);
        return e;
    }

    public static CheckBox check(Context c, String label) {
        CheckBox box = new CheckBox(c);
        box.setText(label);
        box.setTextColor(SOFT_TEXT);
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        box.setButtonTintList(ColorStateList.valueOf(ACCENT));
        box.setLineSpacing(0f, 1.12f);
        box.setPadding(dp(c, 4), dp(c, 8), dp(c, 2), dp(c, 8));
        return box;
    }

    public static LinearLayout screen(Activity activity) {
        FrameLayout root = new FrameLayout(activity);
        root.setBackground(new BackdropDrawable());
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = column(activity);
        content.setPadding(dp(activity, 18), dp(activity, 17), dp(activity, 18), dp(activity, 34));
        scroll.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        activity.setContentView(root);
        return content;
    }

    public static void styleActivityWindow(Activity activity) {
        activity.getWindow().setStatusBarColor(INK);
        activity.getWindow().setNavigationBarColor(INK);
        activity.getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    
    public static LinearLayout header(Activity activity, String title, String subtitle) {
        return header(activity, title, subtitle, 27f);
    }

    public static LinearLayout header(Activity activity, String title, String subtitle, float titleSp) {
        LinearLayout row = row(activity);
        LinearLayout left = column(activity);
        LinearLayout titleRow = row(activity);
        View dot = new View(activity);
        dot.setBackground(rounded(LIME, 0, 0, 999));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(activity, 7), dp(activity, 7));
        dotLp.rightMargin = dp(activity, 8);
        titleRow.addView(dot, dotLp);
        TextView t = text(activity, title, titleSp, TEXT, true);
        t.setLetterSpacing(-0.02f);
        titleRow.addView(t);
        left.addView(titleRow);
        TextView sub = text(activity, subtitle, 9.5f, MUTED, true);
        sub.setLetterSpacing(0.16f);
        LinearLayout.LayoutParams subLp = wrapWrap();
        subLp.topMargin = dp(activity, 8);
        left.addView(sub, subLp);
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    public static void dialogWindow(Activity activity, android.app.Dialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = dialog.getWindow().getAttributes();
            lp.width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.9f);
            lp.dimAmount = 0.62f;
            dialog.getWindow().setAttributes(lp);
        }
    }
}
