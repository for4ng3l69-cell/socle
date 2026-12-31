package app.volet;

import android.app.Notification;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.List;

/** One notification: a tap opens it, a sideways swipe clears it, a long press opens its settings. */
final class NoticeCard extends LinearLayout {
    interface Actions {
        void open(Notice n);
        void act(Notice n, Notification.Action a);
        void dismiss(List<Notice> gone);
        void settings(Notice n);
        void unfold(Notice n);
        void spread(Notice n);
    }

    private final Actions host;
    private final float dp;
    private final int slop;
    private final ImageView icon, picture, arrow;
    private final TextView app, title, text, others;
    private final ProgressBar progress;
    private final LinearLayout actions;
    private Notice notice;
    private List<Notice> stands;
    private boolean clearable;

    private float downX, downY;
    private boolean swiping;
    private VelocityTracker speed;

    static TextView text(Context c, int sp, boolean strong) {
        TextView t = new TextView(c);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(sp);
        if (strong) t.setTypeface(Parts.MEDIUM);
        return t;
    }

    static GradientDrawable glass(float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(radius);
        d.setColor(new ColorStateList(new int[][]{{android.R.attr.state_pressed}, {}}, new int[]{0x55FFFFFF, Parts.GLASS}));
        return d;
    }

    NoticeCard(Context c, Actions host) {
        super(c);
        this.host = host;
        dp = c.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setOrientation(VERTICAL);
        setBackground(glass(22 * dp));
        setPadding(px(14), px(12), px(14), px(12));
        setOnClickListener(v -> host.open(notice));
        setOnLongClickListener(v -> { host.settings(notice); return true; });

        LinearLayout row = new LinearLayout(c);
        addView(row, new LayoutParams(-1, -2));
        icon = new ImageView(c);
        row.addView(icon, size(38, 38, 0, 12));
        LinearLayout middle = new LinearLayout(c);
        middle.setOrientation(VERTICAL);
        row.addView(middle, new LayoutParams(0, -2, 1));
        app = line(middle, 12, false, 1);
        app.setAlpha(.75f);
        title = line(middle, 15, true, 1);
        text = line(middle, 14, false, 2);
        text.setAlpha(.9f);
        progress = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(0xFFFFFFFF));
        progress.setIndeterminateTintList(ColorStateList.valueOf(0xFFFFFFFF));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(0x88FFFFFF));
        middle.addView(progress, new LayoutParams(-1, px(16)));
        picture = new ImageView(c);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable round = new GradientDrawable();
        round.setCornerRadius(10 * dp);
        picture.setBackground(round);
        picture.setClipToOutline(true);
        row.addView(picture, size(42, 42, 10, 0));
        arrow = new ImageView(c);
        arrow.setImageResource(R.drawable.ic_expand);
        arrow.setScaleType(ImageView.ScaleType.CENTER);
        arrow.setOnClickListener(v -> host.unfold(notice));
        row.addView(arrow, size(40, 40, 4, -6));

        actions = new LinearLayout(c);
        addView(actions, new LayoutParams(-1, -2));
        others = text(c, 13, true);
        others.setGravity(Gravity.CENTER_VERTICAL);
        others.setPadding(px(50), 0, 0, 0);
        others.setOnClickListener(v -> host.spread(notice));
        addView(others, new LayoutParams(-1, px(40)));

        setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(v, info);
                if (clearable) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS);
            }
            @Override public boolean performAccessibilityAction(View v, int action, Bundle args) {
                if (action != AccessibilityNodeInfo.ACTION_DISMISS || !clearable) return super.performAccessibilityAction(v, action, args);
                host.dismiss(stands);
                return true;
            }
        });
    }

    private int px(float v) { return Math.round(v * dp); }

    private LayoutParams size(int w, int h, int left, int right) {
        LayoutParams p = new LayoutParams(px(w), px(h));
        p.leftMargin = px(left);
        p.rightMargin = px(right);
        return p;
    }

    private TextView line(LinearLayout to, int sp, boolean strong, int lines) {
        TextView t = text(getContext(), sp, strong);
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        to.addView(t, new LayoutParams(-1, -2));
        return t;
    }

    /** {@code stands} are the notices this card represents, and that go when it is swiped away. */
    void show(Notice n, List<Notice> stands, boolean leads, boolean open, boolean unfolded) {
        boolean same = notice == n;
        notice = n;
        this.stands = stands;
        clearable = false;
        for (Notice s : stands) clearable |= s.clearable;
        long now = System.currentTimeMillis();
        String age = n.when <= 0 ? "" : "  ·  " + (Math.abs(now - n.when) < DateUtils.MINUTE_IN_MILLIS
                ? getContext().getString(R.string.just_now)
                : DateUtils.getRelativeTimeSpanString(n.when, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE));
        set(app, n.app + age);
        set(title, n.title);
        set(text, n.text);
        text.setMaxLines(unfolded ? 12 : 2);
        icon.setImageDrawable(n.icon);
        picture.setImageDrawable(n.picture);
        picture.setVisibility(n.picture == null ? GONE : VISIBLE);
        boolean bar = n.max > 0 || n.indeterminate;
        progress.setVisibility(bar ? VISIBLE : GONE);
        if (bar) {
            progress.setIndeterminate(n.indeterminate);
            progress.setMax(Math.max(1, n.max));
            progress.setProgress(n.progress);
        }
        boolean more = n.actions.length > 0 || n.text.length() > 70 || n.text.indexOf('\n') >= 0;
        arrow.setVisibility(more ? VISIBLE : GONE);
        arrow.setRotation(unfolded ? 180 : 0);
        arrow.setContentDescription(getContext().getString(unfolded ? R.string.collapse : R.string.expand));
        others.setVisibility(leads ? VISIBLE : GONE);
        if (leads) others.setText(open ? getContext().getString(R.string.fold)
                : getResources().getQuantityString(R.plurals.others, stands.size() - 1, stands.size() - 1));
        actions.setVisibility(unfolded && n.actions.length > 0 ? VISIBLE : GONE);
        if (!same || actions.getChildCount() == 0) {
            actions.removeAllViews();
            for (Notification.Action a : n.actions) {
                if (a == null || a.title == null) continue;
                TextView b = text(getContext(), 14, true);
                b.setText(a.title.toString());
                b.setSingleLine();
                b.setEllipsize(TextUtils.TruncateAt.END);
                b.setGravity(Gravity.CENTER);
                b.setBackground(glass(18 * dp));
                b.setPadding(px(8), 0, px(8), 0);
                b.setOnClickListener(v -> host.act(notice, a));
                LayoutParams p = new LayoutParams(0, px(44), 1);
                p.topMargin = px(10);
                if (actions.getChildCount() > 0) p.leftMargin = px(8);
                actions.addView(b, p);
            }
        }
    }

    private static void set(TextView t, String s) {
        t.setVisibility(s.isEmpty() ? GONE : VISIBLE);
        if (!s.contentEquals(t.getText())) t.setText(s);
    }

    // ---- Swiping away

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) start(e);
        return e.getActionMasked() == MotionEvent.ACTION_MOVE && sideways(e);
    }

    private void start(MotionEvent e) {
        downX = e.getRawX();
        downY = e.getRawY();
        swiping = false;
    }

    private boolean sideways(MotionEvent e) {
        float dx = Math.abs(e.getRawX() - downX);
        if (swiping || dx <= slop || dx <= Math.abs(e.getRawY() - downY)) return swiping;
        swiping = true;
        speed = VelocityTracker.obtain();
        getParent().requestDisallowInterceptTouchEvent(true);
        // This is no longer a tap, nor a long press.
        MotionEvent cancel = MotionEvent.obtain(e);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.onTouchEvent(cancel);
        cancel.recycle();
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) start(e);
        if (action == MotionEvent.ACTION_MOVE) sideways(e);
        if (!swiping) return super.onTouchEvent(e);
        // The card moves with the finger, so only screen coordinates are steady.
        MotionEvent raw = MotionEvent.obtain(e);
        raw.setLocation(e.getRawX(), e.getRawY());
        speed.addMovement(raw);
        raw.recycle();
        float dx = e.getRawX() - downX;
        if (action == MotionEvent.ACTION_MOVE) {
            // A notification that can't be cleared resists.
            setTranslationX(clearable ? dx : dx * .2f);
            setAlpha(clearable ? 1 - .7f * Math.min(1, Math.abs(dx) / getWidth()) : 1);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            speed.computeCurrentVelocity(1000);
            float v = speed.getXVelocity();
            speed.recycle();
            speed = null;
            swiping = false;
            if (action == MotionEvent.ACTION_UP && clearable && leaves(dx, v, getWidth(), 600 * dp)) {
                List<Notice> gone = stands;
                animate().translationX(Math.signum(dx) * getWidth() * 1.2f).alpha(0).setDuration(180).withEndAction(() -> {
                    host.dismiss(gone);
                    // If the phone keeps it after all, it has to come back.
                    postDelayed(this::back, 1500);
                });
            } else back();
        }
        return true;
    }

    private void back() { animate().translationX(0).alpha(1).setDuration(220).withEndAction(null); }

    /** Far enough, or thrown the same way. */
    static boolean leaves(float dx, float velocity, float width, float fast) {
        return Math.abs(dx) > width * .4f || Math.abs(velocity) > fast && Math.signum(velocity) == Math.signum(dx);
    }
}
