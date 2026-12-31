package app.maree;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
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
            TIGHT = Typeface.create("sans-serif-condensed", Typeface.BOLD), PLAIN = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    ClockView(Context c) { super(c); }

    static String[] names() { return new String[]{Ui.t("Fine", "Light"), Ui.t("Empilée", "Stacked"), Ui.t("Aiguilles", "Analog"), Ui.t("Capsule", "Pill"), Ui.t("Eau", "Water"), Ui.t("Carrée", "Square"), Ui.t("Cartes", "Cards")}; }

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
                c.drawText(cut < 0 ? date : date.substring(0, cut).replace(",", ""), next, top + u * .7f, p);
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
            case 5:
            case 6:
                cards(c, w, h, now, hh, mm, date, accent);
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

    /** Deux cartes côte à côte : l'heure en grand et la journée qui avance, ou la date et un cadran de verre. */
    private void cards(Canvas c, float w, float h, Calendar now, String hh, String mm, String date, int accent) {
        float gap = Ui.dp(12), s = Math.min(h - Ui.dp(14), (w - gap * 3) / 2), y = (h - s) / 2, x = w / 2 - gap / 2 - s, round = s * .19f;
        float tint = Prefs.i("folderAlpha") / 100f;
        RectF a = new RectF(x, y, x + s, y + s), b = new RectF(x + s + gap, y, x + s * 2 + gap, y + s);
        float minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int cut = date.indexOf(' ');
        String day = cut < 0 ? date : date.substring(0, cut).replace(",", ""), rest = cut < 0 ? "" : date.substring(cut + 1);
        p.clearShadowLayer();
        if (Prefs.i("clock") == 5) {
            p.setColor(0xFFF7F7F5);
            c.drawRoundRect(a, round, round, p);
            // Un trait par minute, celui de la minute en cours aux couleurs du thème.
            RectF in = new RectF(a);
            in.inset(s * .055f, s * .055f);
            Path way = new Path();
            way.moveTo(in.centerX(), in.top);
            way.lineTo(in.right - round * .75f, in.top);
            way.arcTo(in.right - round * 1.5f, in.top, in.right, in.top + round * 1.5f, -90, 90, false);
            way.arcTo(in.right - round * 1.5f, in.bottom - round * 1.5f, in.right, in.bottom, 0, 90, false);
            way.arcTo(in.left, in.bottom - round * 1.5f, in.left + round * 1.5f, in.bottom, 90, 90, false);
            way.arcTo(in.left, in.top, in.left + round * 1.5f, in.top + round * 1.5f, 180, 90, false);
            way.close();
            PathMeasure m = new PathMeasure(way, false);
            float[] at = new float[2], dir = new float[2];
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 60; i++) {
                m.getPosTan(m.getLength() * i / 60, at, dir);
                boolean on = i == now.get(Calendar.MINUTE);
                float l = s * (on ? .075f : i % 5 == 0 ? .05f : .03f);
                p.setStrokeWidth(s * (on ? .02f : .01f));
                p.setColor(on ? accent : i % 5 == 0 ? 0xFF14181A : 0xFFA9AEB2);
                c.drawLine(at[0], at[1], at[0] - dir[1] * l, at[1] + dir[0] * l, p);
            }
            p.setColor(0xFF14181A);
            p.setTypeface(TIGHT);
            p.setTextSize(s * .36f);
            p.setTextSize(Math.min(s * .36f, s * .36f * s * .74f / p.measureText(hh + ":" + mm)));
            c.drawText(hh + ":" + mm, a.centerX(), a.centerY() + p.getTextSize() * .35f, p);

            Glass.draw(c, b, round, 0x0E1626, Math.max(.45f, tint), 1);
            p.setColor(0xFFFFFFFF);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(PLAIN);
            float e = b.left + s * .11f, room = s * .78f;
            fit(day, s * .135f, room);
            c.drawText(day, e, b.top + s * .2f, p);
            p.setColor(0xB3FFFFFF);
            fit(rest, s * .1f, room);
            c.drawText(rest, e, b.top + s * .34f, p);
            // La journée : minuit aux deux bouts, midi au sommet.
            Path wave = new Path();
            float base = b.top + s * .7f, high = s * .17f;
            for (int i = 0; i <= 40; i++) {
                float px = b.left + s * i / 40, py = base + high * (float) Math.cos(i / 40f * Math.PI * 2);
                if (i == 0) wave.moveTo(px, py);
                else wave.lineTo(px, py);
            }
            c.save();
            Path card = new Path();
            card.addRoundRect(b, round, round, Path.Direction.CW);
            c.clipPath(card);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(s * .012f);
            p.setColor(0x33FFFFFF);
            c.drawLine(b.left, base, b.right, base, p);
            p.setColor(0x99FFFFFF);
            c.drawPath(wave, p);
            c.restore();
            p.setStyle(Paint.Style.FILL);
            float k = minutes / 1440, sx = Ui.mix(b.left + s * .06f, b.right - s * .06f, k), sy = base + high * (float) Math.cos((sx - b.left) / s * Math.PI * 2);
            boolean light = sy < base;
            p.setColor(light ? 0x40FFD27A : 0x30FFFFFF);
            c.drawCircle(sx, sy, s * .085f, p);
            p.setColor(light ? 0xFFFFD27A : 0xFFDDE4F2);
            c.drawCircle(sx, sy, s * .042f, p);
        } else {
            Glass.draw(c, a, round, 0xFFFFFF, tint, 1);
            Glass.draw(c, b, round, 0xFFFFFF, tint, 1);
            p.setColor(Ui.blend(accent, ink, .5f));
            p.setTypeface(PLAIN);
            fit(day, s * .13f, s * .8f);
            c.drawText(day, a.centerX(), a.top + s * .24f, p);
            p.setColor(ink);
            p.setTypeface(BOLD);
            p.setTextSize(s * .42f);
            c.drawText(String.valueOf(now.get(Calendar.DAY_OF_MONTH)), a.centerX(), a.top + s * .63f, p);
            p.setTypeface(PLAIN);
            String month = DateFormat.format("LLLL", now).toString();
            fit(month, s * .12f, s * .8f);
            c.drawText(month, a.centerX(), a.top + s * .83f, p);
            float cx = b.centerX(), cy = b.centerY(), r = s * .4f, hour = minutes % 720 / 720;
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 60; i++) {
                double g = Math.PI / 30 * i;
                float l = i % 5 == 0 ? .86f : .93f, sin = (float) Math.sin(g), cos = (float) Math.cos(g);
                p.setStrokeWidth(s * (i % 5 == 0 ? .012f : .006f));
                p.setColor(Ui.alpha(ink, i % 5 == 0 ? .95f : .45f));
                c.drawLine(cx + sin * r * l, cy - cos * r * l, cx + sin * r, cy - cos * r, p);
            }
            p.setColor(ink);
            hand(c, cx, cy, hour, r * .48f, s * .032f);
            hand(c, cx, cy, minutes % 60 / 60, r * .74f, s * .022f);
            p.setColor(Ui.blend(accent, 0xFFFFFFFF, .25f));
            c.drawCircle(cx, cy, s * .028f, p);
        }
    }

    /** Taille de texte voulue, réduite si le mot dépasse. */
    private void fit(String s, float size, float room) {
        p.setTextSize(size);
        p.setTextSize(Math.min(size, size * room / Math.max(1, p.measureText(s))));
    }

    private void hand(Canvas c, float x, float y, float turn, float length, float thick) {
        double a = turn * Math.PI * 2;
        p.setStrokeWidth(thick);
        c.drawLine(x, y, x + (float) Math.sin(a) * length, y - (float) Math.cos(a) * length, p);
    }
}
