package app.multiboot;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.Locale;

/** Briques communes à toutes les dispositions. */
final class Ui {
    static final int MATCH = -1, WRAP = -2;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static Typeface font(Context c, int res) { return res == 0 ? Typeface.DEFAULT : c.getResources().getFont(res); }

    static GradientDrawable box(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    static Drawable touch(Drawable under, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), under, box(Color.WHITE, radius));
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    static FrameLayout.LayoutParams at(int w, int h, int gravity) { return new FrameLayout.LayoutParams(w, h, gravity); }

    static TextView text(Context c, CharSequence s, float sp, int color, int font) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(font(c, font));
        return t;
    }

    static ImageView button(Context c, Drawable icon, String label, View.OnClickListener tap) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(icon);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setBackground(touch(null, dp(c, 10)));
        v.setContentDescription(label);
        v.setOnClickListener(tap);
        return v;
    }

    /** Une appli : l'icône seule, touchable, avec le menu à l'appui long. */
    static ImageView icon(Home h, Apps.App a, int padding) {
        ImageView v = new ImageView(h);
        v.setPadding(dp(h, padding), dp(h, padding), dp(h, padding), dp(h, padding));
        v.setBackground(touch(null, dp(h, 14)));
        v.setContentDescription(a.label);
        Apps.icon(a, v);
        v.setOnClickListener(x -> h.launch(a));
        v.setOnLongClickListener(x -> { h.appMenu(a, v); return true; });
        return v;
    }

    /** Heure au format du téléphone, avec le jour si demandé. */
    static TextClock clock(Context c, String skeleton, float sp, int font) {
        TextClock t = new TextClock(c);
        Locale l = Locale.getDefault();
        String f = DateFormat.getBestDateTimePattern(l, skeleton.replace("HH", DateFormat.is24HourFormat(c) ? "HH" : "h"));
        t.setFormat12Hour(f);
        t.setFormat24Hour(f);
        t.setTextSize(sp);
        t.setTextColor(Color.WHITE);
        t.setTypeface(font(c, font));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    static EditText field(Context c, String hint, int font) {
        EditText e = new EditText(c);
        e.setSingleLine(true);
        e.setHint(hint);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0xB3FFFFFF);
        e.setTextSize(16);
        e.setTypeface(font(c, font));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // Après setInputType, qui remet la police à zéro sur certains types
        e.setTypeface(font(c, font));
        e.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        return e;
    }

    static void keyboard(View v, boolean show) {
        InputMethodManager m = v.getContext().getSystemService(InputMethodManager.class);
        if (show) { v.requestFocus(); m.showSoftInput(v, 0); }
        else m.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    /** Relance la mise à jour quand les applis changent, tant que la vue est à l'écran. */
    static void live(View v, Runnable update) {
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View x) { Apps.listeners.add(update); update.run(); }
            @Override public void onViewDetachedFromWindow(View x) { Apps.listeners.remove(update); }
        });
    }
}
