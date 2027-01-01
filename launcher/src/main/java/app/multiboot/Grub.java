package app.multiboot;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Le menu de démarrage, où l'on choisit son système, et les lignes qui défilent au lancement. */
final class Grub {
    static View menu(Home h) {
        LinearLayout l = Ui.column(h);
        int pad = Ui.dp(h, 14);
        l.setPadding(pad, pad, pad, pad);
        l.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(h, h.getString(R.string.grub_title, version(h)), 14, 0xFFC8C8C8, R.font.mono);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, pad, 0, pad);
        l.addView(title, Ui.MATCH, Ui.WRAP);

        LinearLayout box = Ui.column(h);
        GradientDrawable g = Ui.box(Color.BLACK, 0);
        g.setStroke(Ui.dp(h, 1), 0xFFC8C8C8);
        box.setBackground(g);
        int line = Ui.dp(h, 5);
        box.setPadding(line, line, line, line);
        Distro current = h.distro == null ? Distro.UBUNTU : h.distro;
        for (Distro d : Distro.values()) box.addView(entry(h, d.label, h.getString(d.about), d == current, v -> h.boot(d)), Ui.MATCH, Ui.WRAP);
        if (!h.isDefault()) box.addView(entry(h, h.getString(R.string.grub_default), null, false, v -> h.askDefault()), Ui.MATCH, Ui.WRAP);
        box.addView(entry(h, h.getString(R.string.grub_android), null, false, v -> h.androidSettings()), Ui.MATCH, Ui.WRAP);
        l.addView(box, Ui.MATCH, Ui.WRAP);

        TextView help = Ui.text(h, h.getString(R.string.grub_help), 13, 0xFFC8C8C8, R.font.mono);
        help.setPadding(pad, pad, pad, pad);
        l.addView(help, Ui.MATCH, Ui.WRAP);

        ScrollView s = new ScrollView(h);
        s.setFillViewport(true);
        s.setBackgroundColor(Color.BLACK);
        s.setClickable(true);
        s.addView(l);
        return s;
    }

    private static View entry(Home h, String name, String about, boolean on, View.OnClickListener tap) {
        LinearLayout l = Ui.row(h);
        l.setMinimumHeight(Ui.dp(h, 56));
        l.setBackground(Ui.touch(on ? Ui.box(0xFFC8C8C8, 0) : null, 0));
        l.setOnClickListener(tap);
        int color = on ? Color.BLACK : 0xFFE6E6E6;
        TextView star = Ui.text(h, on ? "*" : "", 15, color, R.font.mono);
        star.setGravity(Gravity.CENTER);
        l.addView(star, Ui.dp(h, 24), Ui.WRAP);
        LinearLayout t = Ui.column(h);
        t.addView(Ui.text(h, name, 15, color, R.font.mono));
        if (about != null) t.addView(Ui.text(h, about, 12.5f, on ? 0xFF303030 : 0xFFA8A8A8, R.font.mono));
        l.addView(t, Ui.lp(0, Ui.WRAP, 1));
        return l;
    }

    static String version(Home h) {
        try {
            return h.getPackageManager().getPackageInfo(h.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    /** Écran noir et messages de systemd, le temps d'installer le nouveau bureau dessous. */
    static View splash(Home h, Distro d, Runnable done) {
        TextView t = Ui.text(h, "", 12.5f, 0xFFD0D0D0, R.font.mono);
        t.setBackgroundColor(Color.BLACK);
        t.setPadding(Ui.dp(h, 14), Ui.dp(h, 14), Ui.dp(h, 14), 0);
        t.setClickable(true);
        String ok = "[  OK  ] ";
        String[] lines = {"Loading " + d.label + " ...", "Welcome to " + d.label + "!", ok + "Mounted /home.",
                ok + "Reached target Local File Systems.", ok + "Started Journal Service.", ok + "Started D-Bus System Message Bus.",
                ok + "Found " + Apps.all.size() + " apps.", ok + "Started User Login Management.",
                ok + "Reached target Graphical Interface.", ok + "Starting " + d.desktop + " ..."};
        Runnable[] step = new Runnable[1];
        int[] at = {0};
        step[0] = () -> {
            if (!t.isAttachedToWindow()) return;
            if (at[0] == lines.length) {
                t.animate().alpha(0).setDuration(260).withEndAction(done);
                return;
            }
            String s = lines[at[0]++];
            int from = t.length();
            t.append(s + "\n");
            if (s.startsWith(ok)) ((android.text.Spannable) t.getText()).setSpan(new android.text.style.ForegroundColorSpan(0xFF5FD75F), from + 3, from + 5, 0);
            t.postDelayed(step[0], 70);
        };
        t.setText("", TextView.BufferType.EDITABLE);
        t.post(step[0]);
        return t;
    }
}
