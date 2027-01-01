package app.volet;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** What the lock screen looks like and how it moves. {@link Lock} decides what the gestures do. */
final class LockView extends ViewGroup {
    interface Host {
        /** The finger went all the way up. Answers whether to show the keys. */
        boolean wantsKeys();
        /** Whether the phone is not locked underneath: its own gestures still work, and take the finger away. */
        boolean loose();
        void code(String digits);
        void phoneLock();
        void open(Notice n);
        void camera();
    }

    private static final int MAX_CARDS = 3, MAX_CODE = 16;

    private final Host host;
    private final Controls controls;
    private final LockLook look;
    private final float dp;
    private final int slop, accent;
    private final boolean details, stacked, preview;
    private final Rect insets = new Rect();
    private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path hole = new Path();
    private final Drawable shut, open;
    private final Typeface thin = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 300, false);
    private final Typeface bold = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 600, false);

    private final List<LockParts.Key> keys = new ArrayList<>();
    private final List<LockParts.Card> cards = new ArrayList<>();
    private final LockParts.Key torch, camera;
    private final LockParts.Link other;
    private final Parts.Cover cover;
    private final Parts.MediaButton prev, play, next;
    private int more;

    // The clock, and the digits it is leaving.
    private String time = "", oldTime = "", day = "", power = "";
    private float roll = 1;
    private boolean charging;

    // Where each movement is, from 0 to 1.
    private float wake = 1, up, leave;
    private ValueAnimator waking, sliding, leaving, rolling, dotting, shaking;
    private boolean asleep;

    // The background's own time, which slows to a stop to spare the battery.
    private float drift, pace;
    private long lastFrame;

    // The light under the finger.
    private float touchX, touchY, touched = 1;
    private ValueAnimator touching;

    private final StringBuilder code = new StringBuilder();
    private String message;
    private float dot = 1, shake;
    private boolean checking, refused;

    private float downX, downY, startUp;
    private boolean dragging;
    private VelocityTracker speed;

    LockView(Context c, Controls controls, Host host, boolean details, boolean preview) {
        super(c);
        this.host = host;
        this.controls = controls;
        this.details = details;
        this.preview = preview;
        look = new LockLook(c);
        stacked = Prefs.lockClock(c) == 1;
        accent = Prefs.COLORS[Prefs.color(c)];
        dp = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setWillNotDraw(false);
        setClipChildren(false);
        ink.setColor(0xFFFFFFFF);
        shut = c.getDrawable(R.drawable.ic_lock).mutate();
        open = c.getDrawable(R.drawable.ic_lock_open).mutate();

        cover = add(new Parts.Cover(c));
        prev = add(new Parts.MediaButton(c, R.drawable.ic_prev, R.string.prev));
        play = add(new Parts.MediaButton(c, R.drawable.ic_play, R.string.play));
        next = add(new Parts.MediaButton(c, R.drawable.ic_next, R.string.next));
        prev.setOnClickListener(v -> { MediaController m = controls.player(); if (m != null) m.getTransportControls().skipToPrevious(); later(); });
        next.setOnClickListener(v -> { MediaController m = controls.player(); if (m != null) m.getTransportControls().skipToNext(); later(); });
        play.setOnClickListener(v -> {
            MediaController m = controls.player();
            if (m == null) return;
            if (Controls.playing(m)) m.getTransportControls().pause(); else m.getTransportControls().play();
            later();
        });
        for (int i = 0; i < MAX_CARDS; i++) {
            LockParts.Card card = add(new LockParts.Card(c));
            card.setOnClickListener(v -> host.open(card.notice));
            cards.add(card);
        }
        torch = add(new LockParts.Key(c, "", R.drawable.ic_torch, R.string.torch, accent,
                () -> { if (!asleep) controls.set(Tile.TORCH, !controls.on(Tile.TORCH), () -> { }); }));
        torch.setVisibility(controls.available(Tile.TORCH) ? VISIBLE : GONE);
        camera = add(new LockParts.Key(c, "", R.drawable.ic_camera, R.string.camera, accent, host::camera));
        for (int i = 1; i <= 9; i++) digit(String.valueOf(i));
        keys.add(add(new LockParts.Key(c, "", R.drawable.ic_backspace, R.string.erase, accent, this::erase)));
        digit("0");
        keys.add(add(new LockParts.Key(c, "", R.drawable.ic_check, R.string.validate, accent, this::submit)));
        other = add(new LockParts.Link(c, preview ? R.string.preview_close : R.string.phone_lock, host::phoneLock));
        refresh();
        tick();
        place();
    }

    private <T extends View> T add(T v) { addView(v); return v; }

    private void digit(String d) {
        keys.add(add(new LockParts.Key(getContext(), d, 0, 0, accent, () -> type(d))));
    }

    void setInsets(int l, int t, int r, int b) { insets.set(l, t, r, b); requestLayout(); }

    // ---- What it shows

    private void later() { postDelayed(this::refresh, 350); }

    void refresh() {
        List<List<Notice>> piles = new ArrayList<>();
        for (List<Notice> pile : NoticeListener.piles()) {
            List<Notice> kept = new ArrayList<>();
            for (Notice n : pile) if (!n.secret && !n.media) kept.add(n);
            if (!kept.isEmpty()) piles.add(kept);
        }
        for (int i = 0; i < MAX_CARDS; i++) {
            boolean there = i < piles.size();
            cards.get(i).setVisibility(there ? VISIBLE : GONE);
            if (there) cards.get(i).show(piles.get(i), details);
        }
        more = Math.max(0, piles.size() - MAX_CARDS);

        MediaController m = controls.player();
        MediaMetadata about = m == null ? null : m.getMetadata();
        for (View v : new View[]{cover, prev, play, next}) v.setVisibility(about == null ? GONE : VISIBLE);
        if (about != null) {
            android.graphics.Bitmap art = about.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null) art = about.getBitmap(MediaMetadata.METADATA_KEY_ART);
            CharSequence title = about.getDescription().getTitle(), artist = about.getDescription().getSubtitle();
            cover.show(title == null ? "" : title.toString(), artist == null ? "" : artist.toString(), art);
            play.show(Controls.playing(m) ? R.drawable.ic_pause : R.drawable.ic_play);
        }
        torch.lit(controls.on(Tile.TORCH));
        requestLayout();
        invalidate();
    }

    void battery(boolean charging) { this.charging = charging; tick(); }

    /** Reads the clock again. The digits that changed roll into place. */
    void tick() {
        Date now = new Date();
        String t = DateFormat.format(DateFormat.is24HourFormat(getContext()) ? "HH:mm" : "h:mm", now).toString();
        day = DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), now).toString();
        power = getContext().getString(charging ? R.string.charging : R.string.battery, controls.battery());
        setContentDescription(t + ", " + day);
        if (!t.equals(time)) {
            oldTime = time;
            time = t;
            if (rolling != null) rolling.cancel();
            roll = 1;
            if (!oldTime.isEmpty() && !asleep) {
                rolling = run(0, 1, 520, v -> { roll = v; invalidate(); }, null);
                rolling.setInterpolator(new DecelerateInterpolator(2));
            }
        }
        invalidate();
    }

    // ---- Movements

    private interface Step { void at(float value); }

    private static ValueAnimator run(float from, float to, int ms, Step step, Runnable end) {
        ValueAnimator a = ValueAnimator.ofFloat(from, to).setDuration(ms);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(x -> step.at((float) x.getAnimatedValue()));
        if (end != null) a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(Animator x) { cancelled = true; }
            @Override public void onAnimationEnd(Animator x) { if (!cancelled) end.run(); }
        });
        a.start();
        return a;
    }

    /** Goes a little past its goal, then settles. */
    static float spring(float t) {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        float s = 1.4f, u = t - 1;
        return 1 + (s + 1) * u * u * u + s * u * u;
    }

    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }
    /** The share of a movement for the piece that starts at {@code start} and takes {@code length}. */
    private static float part(float t, float start, float length) { return clamp((t - start) / length); }

    /** Black and still, ready for the screen to turn on. */
    void sleep() {
        for (ValueAnimator a : new ValueAnimator[]{waking, sliding, leaving}) if (a != null) a.cancel();
        asleep = true;
        wake = 0;
        up = 0;
        leave = 0;
        clearCode();
        message = null;
        checking = false;
        place();
    }

    void wake() {
        if (!asleep) return;
        asleep = false;
        tick();
        refresh();
        stir();
        waking = run(0, 1, 950, v -> { wake = v; place(); }, null);
    }

    private void stir() { pace = 1; lastFrame = 0; invalidate(); }

    private void slide(float to) {
        if (sliding != null) sliding.cancel();
        sliding = run(up, to, 420, v -> { up = v; place(); }, null);
        sliding.setInterpolator(t -> to == 1 ? spring(t) : 1 - (1 - t) * (1 - t) * (1 - t));
        if (to == 0) { clearCode(); message = null; }
    }

    void showKeys() { stir(); slide(1); }

    /** The phone is unlocked: a circle opens onto what's behind. */
    void leave(Runnable end) {
        if (leaving != null && leaving.isRunning()) return;
        if (waking != null) waking.end();
        checking = false;
        refused = false;
        if (sliding != null) sliding.cancel();
        performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        leaving = run(0, 1, 520, v -> { leave = v; place(); }, end);
        leaving.setInterpolator(new AccelerateInterpolator(1.3f));
    }

    /** Slides off, and uncovers the phone's own lock screen. */
    void lift(Runnable end) {
        animate().translationY(-getHeight()).setDuration(260).setInterpolator(new AccelerateInterpolator()).withEndAction(end);
    }

    // ---- The code

    private void type(String d) {
        if (checking || code.length() >= MAX_CODE || up < .5f) return;
        code.append(d);
        message = null;
        refused = false;
        pop();
    }

    private void erase() {
        if (checking || code.length() == 0) return;
        code.setLength(code.length() - 1);
        pop();
    }

    private void pop() {
        if (dotting != null) dotting.cancel();
        dotting = run(0, 1, 260, v -> { dot = v; invalidate(); }, null);
        stir();
    }

    private void submit() {
        if (checking || code.length() < 4) return;
        checking = true;
        stir();
        String digits = code.toString();
        host.code(digits);
    }

    private void clearCode() {
        for (int i = 0; i < code.length(); i++) code.setCharAt(i, '0');
        code.setLength(0);
        refused = false;
        invalidate();
    }

    void refused(int text) {
        checking = false;
        refused = true;
        message = getContext().getString(text);
        performHapticFeedback(HapticFeedbackConstants.REJECT);
        announceForAccessibility(message);
        if (shaking != null) shaking.cancel();
        shaking = run(0, 1, 460, v -> { shake = v; invalidate(); }, () -> { shake = 0; clearCode(); });
    }

    // ---- Placing

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h)); }

    private boolean wide() { return getWidth() > getHeight(); }
    private float clockBottom() { return insets.top + (stacked && !wide() ? 330 : 210) * dp; }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float w = getWidth(), h = getHeight(), bottom = h - insets.bottom;
        float width = Math.min(w * (wide() ? .46f : 1) - 32 * dp, 460 * dp);
        float x = wide() ? w - insets.right - width - 16 * dp : (w - width) / 2;
        float round = 54 * dp, corner = 28 * dp;
        Sheet.put(torch, insets.left + corner, bottom - round - 22 * dp, round, round);
        Sheet.put(camera, w - insets.right - round - corner, bottom - round - 22 * dp, round, round);

        float card = 66 * dp, gap = 9 * dp, y = wide() ? insets.top + 16 * dp : clockBottom() + 14 * dp;
        float limit = bottom - (wide() ? 84 : 110) * dp;
        if (cover.getVisibility() == VISIBLE) {
            float tall = 118 * dp, button = 44 * dp;
            Sheet.put(cover, x, y, width, tall);
            float by = y + tall - button - 8 * dp, mid = x + width / 2 - button / 2;
            Sheet.put(prev, mid - 74 * dp, by, button, button);
            Sheet.put(play, mid, by, button, button);
            Sheet.put(next, mid + 74 * dp, by, button, button);
            y += tall + gap;
        }
        int hidden = 0;
        for (LockParts.Card c : cards) {
            if (c.getVisibility() == GONE) continue;
            boolean fits = y + card <= limit;
            // Kept out of the way rather than drawn over the buttons.
            Sheet.put(c, x, fits ? y : h * 2, width, card);
            if (fits) y += card + gap; else hidden++;
        }
        moreY = y + 14 * dp;
        moreX = x + width / 2;
        moreHere = more + hidden;

        float cx = padX(), size = Math.min(78 * dp, Math.min(w * (wide() ? .1f : .205f), (bottom - insets.top) * (wide() ? .19f : .105f)));
        float step = size * 1.24f, top = padTop(size, step, bottom);
        for (int i = 0; i < keys.size(); i++)
            Sheet.put(keys.get(i), cx + (i % 3 - 1) * step * 1.08f - size / 2, top + i / 3 * step, size, size);
        Sheet.put(other, cx - 130 * dp, bottom - 58 * dp, 260 * dp, 48 * dp);
        place();
    }

    private float moreX, moreY;
    private int moreHere;
    private float padX() { return wide() ? getWidth() * .7f : getWidth() / 2f; }
    private float padTop(float size, float step, float bottom) { return bottom - 70 * dp - 3 * step - size; }
    private float dotsY() { return wide() ? getHeight() * .62f : keys.get(0).getTop() - 54 * dp; }

    private void place() {
        if (keys.size() < 12) return;
        float rest = 1 - clamp(up * 2.2f), rise = up * 120 * dp;
        int i = 0;
        for (View v : new View[]{cover, prev, play, next, cards.get(0), cards.get(1), cards.get(2)}) {
            float in = part(wake, .25f + (i < 4 ? 0 : (i - 3) * .07f), .5f);
            v.setTranslationY((1 - spring(in)) * 90 * dp - rise);
            show(v, in * rest);
            i++;
        }
        for (View v : new View[]{torch, camera}) {
            float in = part(wake, .5f, .4f);
            v.setTranslationY((1 - spring(in)) * 60 * dp + up * 60 * dp);
            show(v, in * rest);
        }
        for (int k = 0; k < keys.size(); k++) {
            // The keys arrive row after row.
            float in = part(up, .28f + (k / 3) * .09f + (k % 3) * .03f, .36f);
            View v = keys.get(k);
            v.setTranslationY((1 - in) * 110 * dp);
            show(v, in);
        }
        show(other, part(up, .7f, .3f));
        invalidate();
    }

    private void show(View v, float alpha) {
        v.setAlpha(alpha * (1 - clamp(leave * 1.8f)));
        if (v.getVisibility() != GONE) v.setVisibility(alpha < .02f ? INVISIBLE : VISIBLE);
    }

    // ---- Drawing

    @Override protected void dispatchDraw(Canvas canvas) {
        if (leave > 0) {
            // Everything but the hole is drawn, a little closer each time.
            canvas.save();
            float cx = getWidth() / 2f, cy = getHeight() * .62f;
            canvas.scale(1 + .12f * leave, 1 + .12f * leave, cx, cy);
            super.dispatchDraw(canvas);
            canvas.restore();
        } else super.dispatchDraw(canvas);
    }

    @Override public void draw(Canvas canvas) {
        if (asleep) { canvas.drawColor(0xFF000000); return; }
        if (leave <= 0) { super.draw(canvas); return; }
        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h * .62f, r = (float) Math.hypot(w, h) * leave;
        hole.reset();
        hole.addCircle(cx, cy, r, Path.Direction.CW);
        canvas.save();
        canvas.clipOutPath(hole);
        super.draw(canvas);
        canvas.restore();
        paint.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 3; i++) {
            paint.setStrokeWidth((3 + i * 9) * dp);
            paint.setColor(Math.round((90 - i * 26) * (1 - leave)) << 24 | 0xFFFFFF);
            canvas.drawCircle(cx, cy, r, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    @Override protected void onDraw(Canvas canvas) {
        long now = System.nanoTime();
        if (pace > .02f) {
            float dt = lastFrame == 0 ? .016f : Math.min(.05f, (now - lastFrame) / 1e9f);
            lastFrame = now;
            drift += dt * pace * 1.6f;
            pace *= (float) Math.exp(-dt / 3.5f);
            postInvalidateOnAnimation();
        }
        float in = 1 - (1 - wake) * (1 - wake), keysIn = clamp(up);
        look.draw(canvas, getWidth(), getHeight(), drift, 1.18f - .18f * in + .08f * keysIn, Math.max(1 - in * 1.4f, .34f * keysIn));
        if (touched < 1) {
            paint.setColor(Math.round(46 * (1 - touched)) << 24 | 0xFFFFFF);
            canvas.drawCircle(touchX, touchY, (30 + 130 * touched) * dp, paint);
        }
        drawClock(canvas);
        if (up > .02f) drawCode(canvas);
        float hint = (1 - clamp(up * 3)) * part(wake, .7f, .3f) * (1 - clamp(leave * 3));
        if (hint > 0) {
            ink.setTypeface(Parts.MEDIUM);
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setTextSize(13 * dp);
            ink.setAlpha(Math.round(190 * hint));
            float y = getHeight() - insets.bottom - 40 * dp + (float) Math.sin(drift * 2.4f) * 3 * dp;
            canvas.drawText(getContext().getString(R.string.swipe_up), getWidth() / 2f, y, ink);
            if (moreHere > 0) canvas.drawText(getResources().getQuantityString(R.plurals.others, moreHere, moreHere), moreX, moreY, ink);
        }
    }

    private void drawClock(Canvas canvas) {
        boolean tall = stacked && !wide();
        float alpha = (wide() ? 1 - clamp(up * 2) : 1) * (1 - clamp(leave * 2)), k = 1;
        if (alpha <= 0) return;
        float cx = wide() ? getWidth() * .27f : getWidth() / 2f, top = insets.top + 52 * dp;
        // Above the keys, it takes the room that is left.
        float room = dotsY() - 100 * dp - (top - 30 * dp), small = Math.max(.3f, Math.min(.54f, room / ((tall ? 236 : 98) * dp)));
        if (!wide()) k = 1 - (1 - small) * clamp(up);
        canvas.save();
        canvas.translate(0, -30 * dp * clamp(up));
        canvas.scale(k, k, cx, top);
        float a = part(wake, .15f, .4f);
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setTypeface(Parts.MEDIUM);
        ink.setTextSize(17 * dp);
        ink.setAlpha(Math.round(235 * a * alpha));
        canvas.drawText(day, cx, top + (1 - a) * 14 * dp, ink);
        if (tall) {
            int cut = time.indexOf(':');
            line(canvas, two(time.substring(0, cut)), oldTime.isEmpty() ? "" : two(oldTime.substring(0, oldTime.indexOf(':'))), cx, top + 118 * dp, 128 * dp, bold, alpha, 0);
            line(canvas, time.substring(cut + 1), oldTime.isEmpty() ? "" : oldTime.substring(oldTime.indexOf(':') + 1), cx, top + 234 * dp, 128 * dp, thin, alpha, 2);
        } else line(canvas, time, oldTime, cx, top + 96 * dp, 98 * dp, thin, alpha, 0);
        ink.setTypeface(Parts.MEDIUM);
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setTextSize(14 * dp);
        float later = part(wake, .5f, .4f) * (1 - clamp(up * 2)) * alpha;
        ink.setAlpha(Math.round(200 * later));
        canvas.drawText(power, cx, top + (tall ? 266 : 126) * dp, ink);
        canvas.restore();
    }

    private static String two(String hours) { return hours.length() < 2 ? "0" + hours : hours; }

    /** One line of the clock. Each digit has its own place, so that one can roll without moving the others. */
    private void line(Canvas canvas, String now, String before, float cx, float y, float size, Typeface face, float alpha, int order) {
        ink.setTypeface(face);
        ink.setTextSize(size);
        ink.setTextAlign(Paint.Align.CENTER);
        float digit = ink.measureText("0"), colon = digit * .5f, width = 0;
        for (int i = 0; i < now.length(); i++) width += now.charAt(i) == ':' ? colon : digit;
        float x = cx - width / 2;
        for (int i = 0; i < now.length(); i++) {
            String c = now.substring(i, i + 1);
            float w = c.equals(":") ? colon : digit, in = part(wake, (order + i) * .07f, .5f);
            float at = y + (1 - spring(in)) * 70 * dp;
            boolean changed = roll < 1 && before.length() == now.length() && before.charAt(i) != now.charAt(i);
            if (changed) {
                ink.setAlpha(Math.round(255 * alpha * (1 - roll)));
                canvas.drawText(before.substring(i, i + 1), x + w / 2, at - roll * size * .5f, ink);
            }
            ink.setAlpha(Math.round(255 * alpha * in * (changed ? roll : 1)));
            // The colon sits higher in the line than the font puts it.
            canvas.drawText(c, x + w / 2, at + (changed ? (1 - roll) * size * .5f : 0) - (c.equals(":") ? size * .07f : 0), ink);
            x += w;
        }
    }

    private void drawCode(Canvas canvas) {
        float in = part(up, .35f, .5f) * (1 - clamp(leave * 2)), cx = wide() ? getWidth() * .3f : getWidth() / 2f, y = dotsY();
        if (in <= 0) return;
        Drawable d = leave > 0 ? open : shut;
        float pulse = checking ? 1 + .1f * (float) Math.sin(System.nanoTime() / 1.1e8) : 1;
        d.setAlpha(255);
        Parts.icon(canvas, d, cx, y - 66 * dp, 24 * dp * pulse, Math.round(255 * in) << 24 | 0xFFFFFF);
        ink.setTypeface(Parts.MEDIUM);
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setTextSize(16 * dp);
        ink.setAlpha(Math.round(235 * in));
        String text = message != null ? message : getContext().getString(checking ? R.string.checking : preview ? R.string.enter_any : R.string.enter_code);
        canvas.drawText(text, cx, y - 32 * dp, ink);

        int n = code.length();
        float gap = Math.min(24 * dp, 240 * dp / Math.max(1, n)), move = (float) Math.sin(shake * Math.PI * 6) * (1 - shake) * 16 * dp;
        // The row widens as the new dot comes in, instead of jumping.
        float count = n - 1 + (dot < 1 ? spring(dot) : 1), x = cx - (count - 1) * gap / 2 + move;
        for (int i = 0; i < n; i++) {
            float size = i == n - 1 ? Math.max(0, spring(dot)) : 1;
            float jump = checking ? Math.max(0, (float) Math.sin(System.nanoTime() / 1.2e8 - i * .7)) * 7 * dp : 0;
            paint.setColor((refused ? 0xFF6B6B : 0xFFFFFF) | Math.round(255 * in) << 24);
            canvas.drawCircle(x + i * gap, y - jump, 6.5f * dp * size, paint);
        }
        if (checking) postInvalidateOnAnimation();
    }

    // ---- The finger

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (asleep || leave > 0) return true;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            begin(e);
            return false;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && vertical(e)) { startDrag(e); return true; }
        return false;
    }

    private void begin(MotionEvent e) {
        downX = e.getX();
        downY = e.getY();
        dragging = false;
        startUp = up;
        touchX = downX;
        touchY = downY;
        if (touching != null) touching.cancel();
        touching = run(0, 1, 600, v -> { touched = v; invalidate(); }, null);
        touching.setInterpolator(new DecelerateInterpolator());
        stir();
    }

    private boolean vertical(MotionEvent e) {
        float dy = downY - e.getY();
        // Once the keys are there, only a movement down has a meaning.
        return Math.abs(dy) > slop * 1.5f && Math.abs(dy) > Math.abs(e.getX() - downX) && (startUp < .5f ? dy > 0 : dy < 0) && !checking;
    }

    private void startDrag(MotionEvent e) {
        dragging = true;
        if (waking != null) waking.end();
        if (sliding != null) sliding.cancel();
        speed = VelocityTracker.obtain();
        speed.addMovement(e);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (asleep || leave > 0) return true;
        if (speed != null) speed.addMovement(e);
        // Android took a swipe from the bottom edge for its Home gesture: for the owner, it unlocks.
        boolean home = e.getActionMasked() == MotionEvent.ACTION_CANCEL && startUp < .5f && host.loose()
                && downY > getHeight() - Math.max(insets.bottom, 48 * dp);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (!dragging && vertical(e)) startDrag(e);
                // Follows at a third of the way: the finger pulls a preview, letting go decides.
                if (dragging) { up = Math.max(0, Math.min(1, startUp + (downY - e.getY()) / (getHeight() * .75f))); place(); }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) {
                    // A busy phone can skip the moves, and only tell where the finger landed and left.
                    boolean skipped = e.getActionMasked() == MotionEvent.ACTION_UP && startUp < .5f && vertical(e) && downY - e.getY() > getHeight() * .1f;
                    if (home) host.wantsKeys();
                    else if (skipped && host.wantsKeys()) showKeys();
                    break;
                }
                speed.computeCurrentVelocity(1000);
                float v = -speed.getYVelocity() / dp;
                speed.recycle();
                speed = null;
                dragging = false;
                float moved = up - startUp;
                boolean cancelled = e.getActionMasked() == MotionEvent.ACTION_CANCEL;
                if (startUp >= .5f) slide(!cancelled && (moved < -.12f || v < -500) ? 0 : 1);
                else if (home) host.wantsKeys();
                else if (!cancelled && v > -200 && (moved > .13f || v > 500)) { if (host.wantsKeys()) showKeys(); }
                else slide(0);
                break;
            default:
        }
        return true;
    }
}
