package app.maree;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.view.View;

import java.util.Calendar;
import java.util.Locale;

/** L'horloge de l'accueil. Se redessine une fois par minute, pas plus. */
final class ClockView extends View {
    int ink = 0xFFFFFFFF;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Typeface THIN = Typeface.create("sans-serif-light", Typeface.NORMAL), BOLD = Typeface.create("sans-serif-black", Typeface.NORMAL),
            PLAIN = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    ClockView(Context c) { super(c); }

    static String[] names() { return new String[]{Ui.t("Fine", "Light"), Ui.t("Empilée", "Stacked"), Ui.t("Aiguilles", "Analog"), Ui.t("Capsule", "Pill"), Ui.t("Eau", "Water")}; }

    @Override public boolean hasOverlappingRendering() { return false; }

    private long lively;

    /** L'eau bouge un moment, puis se repose. */
    void stir() {
        lively = android.os.SystemClock.uptimeMillis() + 5000;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        paint(c, getWidth(), getHeight(), Calendar.getInstance());
        if (Prefs.i("clock") == 4 && Ui.motion() && android.os.SystemClock.uptimeMillis() < lively) postInvalidateOnAnimation();
    }

    void paint(Canvas c, float w, float h, Calendar now) {
        boolean day = DateFormat.is24HourFormat(getContext());
        String hh = day ? String.format(Locale.ROOT, "%02d", now.get(Calendar.HOUR_OF_DAY)) : String.valueOf((now.get(Calendar.HOUR) + 11) % 12 + 1);
        String mm = String.format(Locale.ROOT, "%02d", now.get(Calendar.MINUTE));
        String date = DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), now).toString();
        date = date.substring(0, 1).toUpperCase() + date.substring(1);
        int accent = Ui.accent(getContext());
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        if (ink == 0xFFFFFFFF) p.setShadowLayer(Ui.dp(4), 0, Ui.dp(1), 0x40000000);
        else p.clearShadowLayer();
        p.setColor(ink);
        float cx = w / 2, u = Math.min(h, w * .55f), top = (h - u) / 2;
        switch (Prefs.i("clock")) {
            case 1:
                p.setTypeface(BOLD);
                p.setTextSize(u * .47f);
                p.setTextAlign(Paint.Align.LEFT);
                float x = Ui.dp(20);
                c.drawText(hh, x, top + u * .42f, p);
                float next = x + p.measureText("00") + Ui.dp(16);
                p.setColor(Ui.blend(accent, ink, .45f));
                c.drawText(mm, x, top + u * .84f, p);
                p.setColor(ink);
                p.setTypeface(PLAIN);
                p.setTextSize(u * .115f);
                int cut = date.indexOf(' ');
                c.drawText(cut < 0 ? date : date.substring(0, cut), next, top + u * .7f, p);
                if (cut > 0) c.drawText(date.substring(cut + 1), next, top + u * .84f, p);
                break;
            case 2:
                float r = u * .44f, cy = h / 2;
                p.setColor(Ui.alpha(ink, .16f));
                p.clearShadowLayer();
                c.drawCircle(cx, cy, r, p);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(Ui.alpha(ink, .7f));
                for (int i = 0; i < 12; i++) {
                    double a = Math.PI / 6 * i;
                    c.drawCircle(cx + (float) Math.sin(a) * r * .85f, cy - (float) Math.cos(a) * r * .85f, r * (i % 3 == 0 ? .035f : .018f), p);
                }
                float min = now.get(Calendar.MINUTE), hour = now.get(Calendar.HOUR) + min / 60;
                p.setColor(ink);
                hand(c, cx, cy, hour / 12, r * .48f, r * .09f);
                p.setColor(Ui.blend(accent, ink, .3f));
                hand(c, cx, cy, min / 60, r * .72f, r * .06f);
                p.setColor(ink);
                c.drawCircle(cx, cy, r * .07f, p);
                break;
            case 3:
                float ph = u * .5f, pw = Math.min(w - Ui.dp(24), u * 1.75f);
                p.clearShadowLayer();
                p.setColor(Ui.alpha(ink, .2f));
                c.drawRoundRect(cx - pw / 2, h / 2 - ph / 2, cx + pw / 2, h / 2 + ph / 2, ph / 2, ph / 2, p);
                p.setColor(ink);
                p.setTypeface(PLAIN);
                p.setTextSize(ph * .5f);
                float tw = p.measureText(hh + ":" + mm);
                p.setTextAlign(Paint.Align.LEFT);
                c.drawText(hh + ":" + mm, cx - pw / 2 + ph * .38f, h / 2 + ph * .18f, p);
                float room = pw - ph * .38f * 2 - tw - ph * .25f;
                p.setTextSize(ph * .24f);
                p.setTextSize(Math.min(ph * .24f, ph * .24f * room / Math.max(1, p.measureText(date))));
                p.setTextAlign(Paint.Align.RIGHT);
                c.drawText(date, cx + pw / 2 - ph * .38f, h / 2 + ph * .09f, p);
                break;
            case 4:
                // Les chiffres se remplissent d'eau, au niveau de la batterie.
                android.os.BatteryManager bm = getContext().getSystemService(android.os.BatteryManager.class);
                int full = bm == null ? 0 : bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if (full <= 0 || full > 100) full = 60;
                p.setTypeface(BOLD);
                p.setTextSize(u * .56f);
                p.setTextSize(Math.min(p.getTextSize(), p.getTextSize() * (w - Ui.dp(40)) / p.measureText(hh + ":" + mm)));
                android.graphics.Path digits = new android.graphics.Path();
                float line = top + u * .56f, tall = p.getTextSize() * .72f;
                p.getTextPath(hh + ":" + mm, 0, hh.length() + mm.length() + 1, cx, line, digits);
                p.setColor(Ui.alpha(ink, .32f));
                c.drawPath(digits, p);
                p.clearShadowLayer();
                c.save();
                c.clipPath(digits);
                float surface = line - tall * full / 100f, flow = (android.os.SystemClock.uptimeMillis() % 1000000) / 420f;
                for (int k = 0; k < 2; k++) {
                    android.graphics.Path wave = new android.graphics.Path();
                    wave.moveTo(0, line + tall);
                    for (int i = 0; i <= 40; i++) wave.lineTo(w * i / 40, surface + tall * .055f * (float) Math.sin(i * .5 + flow * (1 + k * .4f) + k * 2));
                    wave.lineTo(w, line + tall);
                    wave.close();
                    p.setColor(k == 0 ? Ui.alpha(ink, .45f) : ink);
                    c.drawPath(wave, p);
                }
                c.restore();
                p.setColor(ink);
                p.setTypeface(PLAIN);
                p.setTextSize(u * .1f);
                c.drawText(date + "  ·  " + full + " %", cx, top + u * .78f, p);
                break;
            default:
                p.setTypeface(THIN);
                p.setTextSize(u * .56f);
                c.drawText(hh + ":" + mm, cx, top + u * .56f, p);
                p.setTypeface(PLAIN);
                p.setTextSize(u * .115f);
                c.drawText(date, cx, top + u * .78f, p);
        }
    }

    private void hand(Canvas c, float x, float y, float turn, float length, float thick) {
        double a = turn * Math.PI * 2;
        p.setStrokeWidth(thick);
        c.drawLine(x, y, x + (float) Math.sin(a) * length, y - (float) Math.cos(a) * length, p);
    }
}
