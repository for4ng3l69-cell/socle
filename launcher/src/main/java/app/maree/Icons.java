package app.maree;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.TypedValue;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Fabrique les icônes : forme, couleurs, packs. Jamais sur le fil principal. */
final class Icons {
    /** L'habillage demandé, figé pour toute une série d'icônes. */
    static final class Style {
        int px, shape, radius, look, accent;
        boolean dark;
        String pack;
    }

    private static String packName = "";
    private static Map<String, String> pack = new HashMap<>();
    private static Resources packRes;

    private Icons() { }

    /** Taille d'une icône sur l'accueil, avant de tenir compte de la grille. */
    static int size() { return Ui.px(56 * Prefs.i("iconSize") / 100f); }

    static Style style(Context c) {
        Style s = new Style();
        s.px = size();
        s.shape = Prefs.i("shape");
        s.radius = Prefs.i("radius");
        s.look = Prefs.i("iconStyle");
        s.accent = Ui.accent(c);
        s.dark = Ui.dark(c);
        s.pack = Prefs.pack();
        return s;
    }

    /** Contour d'une icône de côté s. */
    static Path shape(int shape, int radius, float s) {
        Path p = new Path();
        RectF r = new RectF(0, 0, s, s);
        float round = s * .5f * radius / 100f;
        switch (shape) {
            case 1: p.addOval(r, Path.Direction.CW); break;
            case 2: // Superellipse
                for (int i = 0; i < 90; i++) {
                    double a = Math.PI * 2 * i / 90, co = Math.cos(a), si = Math.sin(a);
                    float x = (float) (s / 2 * (1 + Math.signum(co) * Math.pow(Math.abs(co), .5)));
                    float y = (float) (s / 2 * (1 + Math.signum(si) * Math.pow(Math.abs(si), .5)));
                    if (i == 0) p.moveTo(x, y);
                    else p.lineTo(x, y);
                }
                p.close();
                break;
            case 3: p.addRoundRect(r, corners(s, .5f, .5f, .14f, .5f), Path.Direction.CW); break;
            case 4: // Fleur
                for (int i = 0; i < 120; i++) {
                    double a = Math.PI * 2 * i / 120, l = s / 2 * (.93 + .07 * Math.cos(8 * a));
                    float x = (float) (s / 2 + l * Math.cos(a)), y = (float) (s / 2 + l * Math.sin(a));
                    if (i == 0) p.moveTo(x, y);
                    else p.lineTo(x, y);
                }
                p.close();
                break;
            case 5: // Hexagone aux coins adoucis
                float[] q = new float[12];
                for (int i = 0; i < 6; i++) {
                    double a = Math.PI / 6 + Math.PI / 3 * i;
                    q[i * 2] = (float) (s / 2 + s * .53 * Math.cos(a));
                    q[i * 2 + 1] = (float) (s / 2 + s * .53 * Math.sin(a));
                }
                for (int i = 0; i < 6; i++) {
                    int b = (i + 1) % 6, d = (i + 2) % 6;
                    float x1 = Ui.mix(q[b * 2], q[i * 2], .22f), y1 = Ui.mix(q[b * 2 + 1], q[i * 2 + 1], .22f);
                    if (i == 0) p.moveTo(x1, y1);
                    else p.lineTo(x1, y1);
                    p.quadTo(q[b * 2], q[b * 2 + 1], Ui.mix(q[b * 2], q[d * 2], .22f), Ui.mix(q[b * 2 + 1], q[d * 2 + 1], .22f));
                }
                p.close();
                break;
            case 6: p.addRoundRect(r, corners(s, .5f, .12f, .5f, .12f), Path.Direction.CW); break;
            default: p.addRoundRect(r, round, round, Path.Direction.CW);
        }
        return p;
    }

    private static float[] corners(float s, float a, float b, float c, float d) {
        return new float[]{s * a, s * a, s * b, s * b, s * c, s * c, s * d, s * d};
    }

    static void make(Context c, App a, Style s) {
        try {
            Bitmap b = draw(c, a, s, s.px);
            if (b == null) return;
            a.color = main(b);
            a.icon = b;
        } catch (RuntimeException | OutOfMemoryError e) {
            // Icône illisible : la pastille grise reste.
        }
    }

    /** L'icône en grand pour l'ouverture. */
    static Bitmap large(Context c, App a, int px) {
        try {
            return draw(c, a, style(c), px);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** Pour l'aperçu des réglages. */
    static Bitmap small(Context c, App a, Style s) {
        try {
            return draw(c, a, s, s.px);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    private static Bitmap draw(Context c, App a, Style s, int px) {
        if (a.info == null) return a.icon;
        Drawable d = s.pack.isEmpty() ? null : packed(c, s.pack, a.info.getComponentName());
        Bitmap b = d != null ? plain(d, px) : render(a.info.getIcon(0), s, px);
        if (a.mine) return b;
        return plain(c.getPackageManager().getUserBadgedIcon(new BitmapDrawable(c.getResources(), b), a.info.getUser()), px);
    }

    private static Bitmap plain(Drawable d, int px) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, px, px);
        d.draw(new Canvas(b));
        return b;
    }

    static Bitmap render(Drawable d, Style s, int px) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Drawable back = null, front = d, mono = null;
        if (d instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) d;
            back = a.getBackground();
            front = a.getForeground();
            if (Build.VERSION.SDK_INT >= 33) mono = a.getMonochrome();
        }
        boolean layered = d instanceof AdaptiveIconDrawable;
        int over = Math.round(px * AdaptiveIconDrawable.getExtraInsetFraction());
        if (s.look == 0) {
            if (layered) {
                put(c, back, -over, px + over);
                put(c, front, -over, px + over);
            } else {
                // Ancienne icône : posée sur un fond clair de sa propre couleur.
                Bitmap raw = plain(d, px);
                c.drawColor(Ui.blend(Color.WHITE, main(raw), .16f));
                int in = Math.round(px * .13f);
                put(c, d, in, px - in);
            }
        } else {
            int deep = Ui.blend(s.accent, Color.BLACK, .62f), pale = Ui.blend(s.accent, Color.WHITE, .82f);
            // 1 : couleur du thème ; 2 : verre ; 3 : noir et blanc ; 4 : verre sombre
            int ground = s.look == 4 ? 0x70101216 : s.look == 2 ? 0x59FFFFFF : s.look == 3 ? (s.dark ? 0xFF17191A : 0xFFF7F8F8) : s.dark ? deep : pale;
            int ink = s.look == 2 || s.look == 4 ? Color.WHITE : s.look == 3 ? (s.dark ? 0xFFF7F8F8 : 0xFF17191A) : s.dark ? pale : deep;
            c.drawColor(ground);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            if (mono != null) {
                mono = mono.mutate();
                mono.setTint(ink);
                put(c, mono, -over, px + over);
            } else {
                // Sans version unie fournie par l'appli : on garde son dessin, ramené à une seule teinte.
                Bitmap raw = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
                int in = layered ? -over : Math.round(px * .16f);
                put(new Canvas(raw), front, in, px - in);
                float r = Color.red(ink) / 255f, g = Color.green(ink) / 255f, l = Color.blue(ink) / 255f;
                if (s.look == 4) {
                    // Le dessin garde ses nuances, en gris ; trop sombre pour ce fond, il passe en négatif.
                    boolean flip = tone(raw) < .38f;
                    float u = flip ? -.85f : .85f, add = flip ? 245 : 42;
                    p.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                            .3f * u, .59f * u, .11f * u, 0, add, .3f * u, .59f * u, .11f * u, 0, add, .3f * u, .59f * u, .11f * u, 0, add, 0, 0, 0, 1, 0})));
                    c.drawBitmap(raw, 0, 0, p);
                    return cut(b, s, px);
                }
                boolean light = Color.luminance(ink) > .5f;
                float k = light ? .6f : -.6f;
                // Encre claire : les tons clairs ressortent ; encre sombre : l'inverse.
                p.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                        0, 0, 0, 0, r * 255, 0, 0, 0, 0, g * 255, 0, 0, 0, 0, l * 255,
                        .3f * k, .59f * k, .11f * k, 1, light ? -150 : 0})));
                c.drawBitmap(raw, 0, 0, p);
            }
        }
        return cut(b, s, px);
    }

    /** La découpe se fait à la fin, avec des bords lisses. */
    private static Bitmap cut(Bitmap b, Style s, int px) {
        Bitmap out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas o = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path edge = shape(s.shape, s.radius, px);
        o.drawPath(edge, p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        o.drawBitmap(b, 0, 0, p);
        b.recycle();
        if (s.look == 4) {
            // Le bord accroche la lumière dans deux coins ; la moitié extérieure du trait est coupée.
            Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(px * .035f);
            rim.setShader(new android.graphics.LinearGradient(0, 0, px, px, new int[]{0x8CFFFFFF, 0x1EFFFFFF, 0x14FFFFFF, 0x66FFFFFF}, new float[]{0, .35f, .65f, 1}, android.graphics.Shader.TileMode.CLAMP));
            rim.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
            o.drawPath(edge, rim);
        }
        return out;
    }

    /** Clarté moyenne de ce qui est peint, de 0 à 1. */
    private static float tone(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 16, 16, true);
        float sum = 0, n = 0;
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int q = s.getPixel(x, y);
            float a = Color.alpha(q) / 255f;
            sum += a * (.3f * Color.red(q) + .59f * Color.green(q) + .11f * Color.blue(q)) / 255;
            n += a;
        }
        return n == 0 ? 1 : sum / n;
    }

    private static void put(Canvas c, Drawable d, int from, int to) {
        if (d == null) return;
        d.setBounds(from, from, to, to);
        d.draw(c);
    }

    /** Couleur qui domine, en laissant les gris de côté quand il y a mieux. */
    static int main(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 16, 16, true);
        float r = 0, g = 0, l = 0, sum = 0;
        float[] hsv = new float[3];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int p = s.getPixel(x, y);
            if (Color.alpha(p) < 128) continue;
            Color.colorToHSV(p, hsv);
            float w = .02f + hsv[1] * hsv[1] * hsv[2];
            r += Color.red(p) * w;
            g += Color.green(p) * w;
            l += Color.blue(p) * w;
            sum += w;
        }
        return sum == 0 ? 0xFF8A9599 : Color.rgb(Math.round(r / sum), Math.round(g / sum), Math.round(l / sum));
    }

    /** Couleur de fond que l'appli montrera elle-même en démarrant : le passage de l'une à l'autre ne se voit pas. */
    static int splash(Context c, App a) {
        int fallback = Ui.dark(c) ? 0xFF121212 : 0xFFFAFAFA;
        if (a.info == null) return a.color;
        try {
            PackageManager pm = c.getPackageManager();
            ActivityInfo ai = pm.getActivityInfo(a.info.getComponentName(), 0);
            Resources r = pm.getResourcesForApplication(ai.applicationInfo);
            Resources.Theme t = r.newTheme();
            if (ai.getThemeResource() == 0) return fallback;
            t.applyStyle(ai.getThemeResource(), true);
            if (Build.VERSION.SDK_INT >= 31) {
                TypedValue v = new TypedValue();
                if (t.resolveAttribute(android.R.attr.windowSplashScreenBackground, v, true)
                        && v.type >= TypedValue.TYPE_FIRST_COLOR_INT && v.type <= TypedValue.TYPE_LAST_COLOR_INT && Color.alpha(v.data) == 255) return v.data;
            }
            TypedArray w = t.obtainStyledAttributes(new int[]{android.R.attr.windowBackground});
            Drawable d = w.getDrawable(0);
            w.recycle();
            if (d == null) return fallback;
            int color;
            if (d instanceof ColorDrawable) color = ((ColorDrawable) d).getColor();
            else {
                // Fond composé, souvent un logo centré : à sa vraie taille, la couleur se lit loin du centre.
                android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
                Bitmap b = Bitmap.createBitmap(45, 90, Bitmap.Config.ARGB_8888);
                Canvas k = new Canvas(b);
                k.scale(45f / m.widthPixels, 90f / m.heightPixels);
                d.setBounds(0, 0, m.widthPixels, m.heightPixels);
                d.draw(k);
                color = b.getPixel(10, 16);
            }
            return Color.alpha(color) == 255 ? color : fallback;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return a.color;
        }
    }

    /** Packs installés : nom du paquet, puis nom affiché. */
    static Map<String, String> packs(Context c) {
        Map<String, String> m = new LinkedHashMap<>();
        PackageManager pm = c.getPackageManager();
        for (String s : new String[]{"org.adw.launcher.THEMES", "com.novalauncher.THEME"})
            for (ResolveInfo i : pm.queryIntentActivities(new Intent(s), 0)) m.put(i.activityInfo.packageName, String.valueOf(i.loadLabel(pm)));
        return m;
    }

    private static synchronized Drawable packed(Context c, String name, ComponentName app) {
        if (!name.equals(packName)) {
            packName = name;
            pack = new HashMap<>();
            packRes = null;
            try {
                packRes = c.getPackageManager().getResourcesForApplication(name);
                XmlPullParser x;
                int id = packRes.getIdentifier("appfilter", "xml", name);
                if (id != 0) x = packRes.getXml(id);
                else {
                    x = XmlPullParserFactory.newInstance().newPullParser();
                    x.setInput(packRes.getAssets().open("appfilter.xml"), "UTF-8");
                }
                pack = filter(x);
            } catch (Exception e) {
                // Pack désinstallé ou abîmé : icônes d'origine.
            }
        }
        String d = pack.get(app.getPackageName() + "/" + app.getClassName());
        if (d == null || packRes == null) return null;
        int id = packRes.getIdentifier(d, "drawable", name);
        return id == 0 ? null : packRes.getDrawable(id, null);
    }

    static Map<String, String> filter(XmlPullParser x) throws Exception {
        Map<String, String> m = new HashMap<>();
        for (int e = x.next(); e != XmlPullParser.END_DOCUMENT; e = x.next()) {
            if (e != XmlPullParser.START_TAG || !"item".equals(x.getName())) continue;
            String k = x.getAttributeValue(null, "component"), d = x.getAttributeValue(null, "drawable");
            if (k == null || d == null || !k.startsWith("ComponentInfo{") || !k.endsWith("}")) continue;
            ComponentName n = ComponentName.unflattenFromString(k.substring(14, k.length() - 1));
            if (n != null) m.put(n.getPackageName() + "/" + n.getClassName(), d);
        }
        return m;
    }
}
