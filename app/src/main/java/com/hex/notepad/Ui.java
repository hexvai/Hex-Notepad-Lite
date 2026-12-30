package com.hex.notepad;

import android.app.Activity;
import android.content.*;
import android.os.Build;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.*;
import java.util.Calendar;

/** Shared design-system helpers: #101010 bg, #1C1C1C surface, #C6FF00 accent. */
final class Ui {
    static final int BG = 0xFF101010;
    static final int SURFACE = 0xFF1C1C1C;
    static final int ACCENT = 0xFFC6FF00;
    static final int TEXT = 0xFFFFFFFF;
    static final int SECONDARY = 0xFF999999;
    static final int HINT = 0xFF666666;
    static final int ERROR = 0xFFFF6B6B;

    static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static TextView text(Context c, String s, int sp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return t;
    }

    /** Dark rounded input used inside dialogs, wrapped with dialog margins. */
    static EditText dialogInput(Context c, String hint, String value) {
        EditText in = new EditText(c);
        in.setSingleLine();
        in.setHint(hint);
        in.setText(value);
        in.setTextColor(TEXT);
        in.setHintTextColor(HINT);
        in.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        in.setBackgroundResource(R.drawable.bg_input);
        int p = dp(c, 16);
        in.setPadding(p, dp(c, 14), p, dp(c, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(c, 20), dp(c, 8), dp(c, 20), dp(c, 4));
        in.setLayoutParams(lp);
        if (value != null) in.setSelection(value.length());
        return in;
    }

    static LinearLayout dialogWrap(Context c, EditText in) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.addView(in);
        return wrap;
    }

    /** "Today · 8:26 PM", "Yesterday · 8:26 PM", else "30 Dec 2026 · 8:26 PM". */
    static String modified(Context c, long time) {
        if (time <= 0) return "";
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(time);
        Calendar now = Calendar.getInstance();
        String timePart = DateFormat.getTimeFormat(c).format(then.getTime());
        if (sameDay(then, now)) return "Today · " + timePart;
        now.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(then, now)) return "Yesterday · " + timePart;
        return DateFormat.format("d MMM yyyy", then) + " · " + timePart;
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    static void copy(Activity a, String s) {
        ClipboardManager m = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
        try {
            m.setPrimaryClip(ClipData.newPlainText("note", s));
            if (Build.VERSION.SDK_INT < 33) toast(a, "Copied");
        } catch (RuntimeException e) { toast(a, "Text too large to copy"); }
    }

    /** Copies exactly this text (no trimming) and always confirms with "Copied". */
    static void copyExact(Activity a, String s) {
        ClipboardManager m = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
        try {
            m.setPrimaryClip(ClipData.newPlainText("note", s));
            toast(a, "Copied");
        } catch (RuntimeException e) { toast(a, "Text too large to copy"); }
    }

    static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }
}
