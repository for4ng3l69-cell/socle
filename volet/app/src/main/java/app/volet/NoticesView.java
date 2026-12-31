package app.volet;

import android.accessibilityservice.AccessibilityService;
import android.annotation.SuppressLint;
import android.app.ActivityOptions;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The notification panel. */
@SuppressLint("ClickableViewAccessibility")
final class NoticesView extends Sheet implements NoticeCard.Actions {
    private final ScrollView scroll;
    private final LinearLayout list;
    private final TextView empty, clear;
    private final Parts.IconView tune, gear;
    private Map<String, NoticeCard> cards = new HashMap<>();
    /** The apps whose whole pile is spread out, and the notices shown in full. */
    private final Set<String> spread = new HashSet<>(), unfolded = new HashSet<>();

    NoticesView(AccessibilityService service, Controls controls, Host host) {
        super(service, controls, host);
        gear = add(new Parts.IconView(service, R.drawable.ic_settings, R.string.settings));
        gear.setOnClickListener(v -> host.close(() -> controls.open("android.settings.NOTIFICATION_SETTINGS")));
        tune = add(new Parts.IconView(service, R.drawable.ic_controls, R.string.controls));
        tune.setOnClickListener(v -> host.controls());

        list = new LinearLayout(service);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        // The free space below the cards closes the panel, like the rest of the background.
        list.setOnClickListener(v -> host.close(null));
        list.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() != MotionEvent.ACTION_UP || still(e)) return false;
            v.setPressed(false);
            return true;
        });
        list.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        scroll = add(new ScrollView(service));
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(Math.round(24 * dp));
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));

        empty = add(NoticeCard.text(service, 16, true));
        empty.setGravity(Gravity.CENTER);
        empty.setText(R.string.no_notices);
        clear = add(NoticeCard.text(service, 14, true));
        clear.setGravity(Gravity.CENTER);
        clear.setText(R.string.clear_all);
        clear.setBackground(NoticeCard.glass(24 * dp));
        clear.setOnClickListener(v -> { NoticeListener.dismissAll(); host.close(null); });
        refresh();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        scroll.scrollTo(0, 0);
        // The ages have moved on since the cards were made.
        post(this::refresh);
    }

    @Override protected void onDetachedFromWindow() {
        spread.clear();
        unfolded.clear();
        super.onDetachedFromWindow();
        // Folded again before the next opening. A view that is off the screen can't post.
        Shell.MAIN.post(this::refresh);
    }

    @Override void refresh() {
        Map<String, NoticeCard> next = new HashMap<>();
        List<View> wanted = new ArrayList<>();
        boolean clearable = false;
        for (List<Notice> pile : NoticeListener.piles()) {
            String stack = pile.get(0).stack;
            boolean open = spread.contains(stack);
            for (int i = 0; i < pile.size(); i++) {
                Notice n = pile.get(i);
                clearable |= n.clearable;
                if (i > 0 && !open) continue;
                NoticeCard card = cards.get(n.key);
                if (card == null) card = new NoticeCard(service, this);
                // The top card of a closed pile stands for all of it.
                card.show(n, open ? List.of(n) : pile, i == 0 && pile.size() > 1, open, unfolded.contains(n.key));
                next.put(n.key, card);
                wanted.add(card);
            }
        }
        cards = next;
        // Only moves what changed place, so a card being swiped stays under the finger.
        for (int i = 0; i < wanted.size(); i++) {
            View v = wanted.get(i);
            if (list.getChildAt(i) == v) continue;
            if (v.getParent() != null) list.removeView(v);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.bottomMargin = Math.round(10 * dp);
            list.addView(v, i, p);
        }
        while (list.getChildCount() > wanted.size()) list.removeViewAt(list.getChildCount() - 1);
        empty.setVisibility(wanted.isEmpty() ? VISIBLE : GONE);
        clear.setVisibility(clearable ? VISIBLE : GONE);
        invalidate();
    }

    @Override boolean canPull(float x, float y) {
        return y < scroll.getTop() || y > scroll.getBottom() || !scroll.canScrollVertically(1);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float w = getWidth() - insets.left - insets.right;
        float width = Math.min(w - 32 * dp, 480 * dp), x = insets.left + (w - width) / 2;
        float y = insets.top + 12 * dp, bottom = getHeight() - insets.bottom - 12 * dp;
        headerX = x + 8 * dp;
        headerY = y;
        putButtons(x + width - 4 * dp, y, tune, gear);
        float top = y + HEADER * dp, footer = 48 * dp;
        put(scroll, x, top, width, Math.max(0, bottom - footer - 10 * dp - top));
        put(empty, x, top + 40 * dp, width, 40 * dp);
        put(clear, x + (width - 160 * dp) / 2, bottom - footer, 160 * dp, footer);
        place();
    }

    // ---- What the cards ask for

    @Override public void open(Notice n) {
        if (n.intent == null) return;
        host.close(() -> {
            if (send(n.intent) && n.autoCancel) NoticeListener.dismiss(List.of(n));
        });
    }

    @Override public void act(Notice n, Notification.Action a) {
        // A reply needs a keyboard, which can't open over the panel: the app takes over.
        if (a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) { open(n); return; }
        if (a.actionIntent == null) return;
        if (a.actionIntent.isActivity()) host.close(() -> send(a.actionIntent));
        else send(a.actionIntent);
    }

    private boolean send(PendingIntent intent) {
        try {
            Bundle options = null;
            if (Build.VERSION.SDK_INT >= 34)
                options = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
            intent.send(service, 0, null, null, null, null, options);
            return true;
        } catch (PendingIntent.CanceledException e) {
            return false;
        }
    }

    @Override public void dismiss(List<Notice> gone) { NoticeListener.dismiss(gone); }

    @Override public void settings(Notice n) {
        host.close(() -> controls.open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, n.pkg).putExtra("app_uid", n.uid)));
    }

    @Override public void unfold(Notice n) { flip(unfolded, n.key); }
    @Override public void spread(Notice n) { flip(spread, n.stack); }

    private void flip(Set<String> set, String key) {
        if (!set.remove(key)) set.add(key);
        refresh();
    }
}
