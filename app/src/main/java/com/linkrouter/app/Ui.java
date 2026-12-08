package com.linkrouter.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Small view helpers so the screens stay short. Same colours as the desktop app and its browser extension. */
final class Ui {
    private Ui() { }

    // Colours (same palette as the desktop app). They change with the theme, so they are not constants:
    // PURPLE = main accent (indigo), CYAN = second accent (teal).
    static int BG, PANEL, PANEL2, LINE, TEXT, MUTED, SEL, PURPLE, CYAN, OK, ERR, WARN, SOFT, SELFILL, DASH;
    static boolean light = true;

    /** Reads the theme choice (Light / Dark / Auto, default Light) and sets the colours. Call at the start of every screen. */
    static void init(Context c) {
        String t = c.getSharedPreferences("ui", 0).getString("theme", "light");
        boolean dark = "dark".equals(t) || ("auto".equals(t)
                && (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES);
        light = !dark;
        if (light) {
            BG = 0xFFF4F6FB; PANEL = 0xFFFFFFFF; PANEL2 = 0xFFEEF1F8; LINE = 0xFFE1E6F0; TEXT = 0xFF1C2333; MUTED = 0xFF6B7488;
            SEL = 0xFFDFE7FF; PURPLE = 0xFF4F6BED; CYAN = 0xFF0EA5A4; OK = 0xFF16A34A; ERR = 0xFFE5484D; WARN = 0xFFD97706;
            SOFT = 0xFF4F6BED; SELFILL = 0xFFE6ECFF; DASH = 0xFFB7C2E6;
        } else {
            BG = 0xFF171B26; PANEL = 0xFF202637; PANEL2 = 0xFF2A3147; LINE = 0xFF343C55; TEXT = 0xFFE8ECF6; MUTED = 0xFF98A2BD;
            SEL = 0xFF34406B; PURPLE = 0xFF5B74F0; CYAN = 0xFF14A8A6; OK = 0xFF4ADE80; ERR = 0xFFFF7B80; WARN = 0xFFF2C45C;
            SOFT = 0xFFC3CAE0; SELFILL = 0xFF34406B; DASH = 0xFF4F5A7D;
        }
    }

    static { }


    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    // ---------------------------------------------------------------- drawables

    static GradientDrawable rounded(Context c, int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static GradientDrawable outlined(Context c, int fill, int stroke, float radiusDp, boolean dashed) {
        GradientDrawable g = rounded(c, fill, radiusDp);
        if (dashed) g.setStroke(dp(c, 1), stroke, dp(c, 5), dp(c, 3));
        else g.setStroke(dp(c, 1), stroke);
        return g;
    }

    static GradientDrawable gradient(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{PURPLE, CYAN});
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    // ---------------------------------------------------------------- layout

    static LinearLayout vbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout hbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** width / height in px or ViewGroup constants; margins in dp. */
    static LinearLayout.LayoutParams lp(Context c, int w, int h, float left, float top, float right, float bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(c, left), dp(c, top), dp(c, right), dp(c, bottom));
        return p;
    }

    static LinearLayout.LayoutParams wrapW(Context c, float top) {
        return lp(c, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, top, 0, 0);
    }

    static LinearLayout card(Context c) {
        LinearLayout l = vbox(c);
        l.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        l.setBackground(rounded(c, PANEL, 20));
        l.setLayoutParams(lp(c, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 12));
        return l;
    }

    static View space(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, heightDp)));
        return v;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(lp(c, ViewGroup.LayoutParams.MATCH_PARENT, 1, 0, 0, 0, 0));
        return v;
    }

    // ---------------------------------------------------------------- text

    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static TextView oneLine(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** Small upper-case label above a group. */
    static TextView label(Context c, String s) {
        TextView t = text(c, s.toUpperCase(), 11, MUTED, true);
        t.setLetterSpacing(0.06f);
        t.setPadding(dp(c, 4), dp(c, 6), 0, dp(c, 8));
        return t;
    }

    // ---------------------------------------------------------------- buttons

    /** The big gradient button (primary) or a flat panel button. */
    static TextView button(Context c, String label, boolean primary, View.OnClickListener l) {
        TextView t = text(c, label, 16, primary ? 0xFFFFFFFF : TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(primary ? gradient(c, 14) : rounded(c, PANEL2, 14));
        t.setLayoutParams(lp(c, ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 50), 0, 10, 0, 0));
        t.setOnClickListener(l);
        return t;
    }

    /** Small pill button (Retry, Open, Remove...). */
    static TextView pill(Context c, String label, boolean strong, View.OnClickListener l) {
        TextView t = text(c, label, 13, strong ? 0xFFFFFFFF : TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 7), dp(c, 14), dp(c, 7));
        t.setBackground(strong ? gradient(c, 16) : rounded(c, SEL, 16));
        t.setOnClickListener(l);
        return t;
    }

    /** Plain coloured text that acts as a link. */
    static TextView link(Context c, String label, View.OnClickListener l) {
        TextView t = text(c, label, 13, CYAN, true);
        t.setPadding(dp(c, 6), dp(c, 8), dp(c, 6), dp(c, 8));
        t.setOnClickListener(l);
        return t;
    }

    /** A folder / option chip. on = selected (purple outline), dashed = the "+ New folder" chip. */
    static TextView chip(Context c, String label, boolean on, boolean dashed, View.OnClickListener l) {
        TextView t = text(c, label, 14, dashed ? SOFT : TEXT, !dashed && on);
        oneLine(t);
        t.setMaxWidth(dp(c, 260));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 15), dp(c, 9), dp(c, 15), dp(c, 9));
        if (dashed) t.setBackground(outlined(c, 0x00000000, DASH, 18, true));
        else if (on) t.setBackground(outlined(c, SELFILL, PURPLE, 18, false));
        else t.setBackground(outlined(c, PANEL2, PANEL2, 18, false));
        t.setOnClickListener(l);
        return t;
    }

    /** Two-option (or more) segmented control. */
    static LinearLayout segmented(Context c, String[] labels, int selected, final OnPick l) {
        LinearLayout seg = hbox(c);
        seg.setBackground(rounded(c, PANEL2, 12));
        seg.setPadding(dp(c, 3), dp(c, 3), dp(c, 3), dp(c, 3));
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = text(c, labels[i], 14, i == selected ? 0xFFFFFFFF : MUTED, i == selected);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(c, 8), dp(c, 8), dp(c, 8), dp(c, 8));
            if (i == selected) t.setBackground(rounded(c, SEL, 9));
            t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            t.setOnClickListener(v -> l.pick(idx));
            seg.addView(t);
        }
        return seg;
    }

    interface OnPick { void pick(int index); }

    // ---------------------------------------------------------------- inputs

    static EditText edit(Context c, String hint, String value, boolean multiLine) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(TEXT);
        e.setTextSize(15);
        e.setText(value == null ? "" : value);
        e.setBackground(outlined(c, PANEL2, LINE, 12, false));
        e.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        if (multiLine) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            e.setMinLines(3);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            e.setSingleLine(true);
        }
        return e;
    }

    static Switch toggle(Context c, boolean on) {
        Switch s = new Switch(c);
        s.setChecked(on);
        s.setThumbTintList(ColorStateList.valueOf(0xFFFFFFFF));
        s.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{CYAN, LINE}));
        return s;
    }

    // ---------------------------------------------------------------- misc

    static AlertDialog.Builder dialog(Context c) {
        return new AlertDialog.Builder(c, light ? R.style.DlgLight : R.style.Dlg);
    }

    /** A vector icon tinted with a colour. */
    static android.graphics.drawable.Drawable icon(Context c, int res, int color) {
        android.graphics.drawable.Drawable d = c.getDrawable(res).mutate();
        d.setTint(color);
        return d;
    }

    /** Puts an icon in front of a button label. */
    static TextView withIcon(TextView t, int res, int color) {
        Context c = t.getContext();
        android.graphics.drawable.Drawable d = icon(c, res, color);
        int s = dp(c, 18);
        d.setBounds(0, 0, s, s);
        t.setCompoundDrawables(d, null, null, null);
        t.setCompoundDrawablePadding(dp(c, 8));
        return t;
    }

    static LinearLayout dialogBody(Context c) {
        LinearLayout l = vbox(c);
        l.setPadding(dp(c, 22), dp(c, 8), dp(c, 22), dp(c, 4));
        return l;
    }

    static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }

    static void showKeyboard(final EditText e) {
        e.requestFocus();
        e.postDelayed(() -> {
            InputMethodManager m = (InputMethodManager) e.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (m != null) m.showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
        }, 200);
    }

    static String ago(long t) {
        if (t <= 0) return "";
        long m = Math.round((System.currentTimeMillis() - t) / 60000.0);
        if (m < 1) return "just now";
        if (m < 60) return m + " min ago";
        if (m < 1440) return Math.round(m / 60.0) + " h ago";
        return new java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(new java.util.Date(t));
    }
}
