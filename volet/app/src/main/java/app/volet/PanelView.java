package app.volet;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The panel itself. {@link PanelService} tells it how far it is open. */
final class PanelView extends ViewGroup {
    interface Host {
        /** The finger pulls the open panel up by this many pixels. */
        void pull(float up);
        void release(float velocityY);
        void close(Runnable then);
    }

    private static final int COLUMNS = 4;

    private final AccessibilityService service;
    private final Controls controls;
    private final Host host;
    private final float dp;
    private final int slop;

    private final List<Parts.TileView> wide = new ArrayList<>(), round = new ArrayList<>();
    private final Parts.Cover cover;
    private final Parts.MediaButton prev, play, next;
    private final Parts.SliderView brightness, volume;
    private final Parts.IconView bell, gear;

    private final Paint backdropPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF full = new RectF();
    private final Rect insets = new Rect();
    private Bitmap backdrop;
    private float dim = .3f;
    private float open;
    private float headerX, headerY, cell, gap;
    private float downX, downY, lastY;
    private boolean dragging;
    private VelocityTracker speed;
    /** Until then, a tile shows what was asked for: some settings take a moment to follow. */
    private final long[] trustUntil = new long[Tile.values().length];
    private final Runnable tick = this::tick;

    PanelView(AccessibilityService service, Controls controls, Host host) {
        super(service);
        this.service = service;
        this.controls = controls;
        this.host = host;
        dp = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(service).getScaledTouchSlop();
        setWillNotDraw(false);
        setClipChildren(false);
        setFocusableInTouchMode(true);
        ink.setColor(0xFFFFFFFF);
        ink.setTypeface(Parts.MEDIUM);
        ColorMatrix vivid = new ColorMatrix();
        vivid.setSaturation(1.25f);
        backdropPaint.setColorFilter(new ColorMatrixColorFilter(vivid));

        int accent = Prefs.COLORS[Prefs.color(service)];
        for (Tile t : Tile.WIDE) wide.add(tile(t, true, accent));
        cover = add(new Parts.Cover(service));
        prev = media(R.drawable.ic_prev, R.string.prev, m -> m.getTransportControls().skipToPrevious());
        play = media(R.drawable.ic_play, R.string.play, m -> {
            if (Controls.playing(m)) m.getTransportControls().pause(); else m.getTransportControls().play();
        });
        next = media(R.drawable.ic_next, R.string.next, m -> m.getTransportControls().skipToNext());
        brightness = add(new Parts.SliderView(service, R.drawable.ic_brightness, R.string.brightness, controls::setBrightness));
        volume = add(new Parts.SliderView(service, R.drawable.ic_volume, R.string.volume, controls::setVolume));
        for (Tile t : Tile.ROUND) if (controls.available(t)) round.add(tile(t, false, accent));
        bell = add(new Parts.IconView(service, R.drawable.ic_bell, R.string.notifications));
        bell.setOnClickListener(v -> host.close(() -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)));
        gear = add(new Parts.IconView(service, R.drawable.ic_settings, R.string.settings));
        gear.setOnClickListener(v -> host.close(() -> controls.open(android.provider.Settings.ACTION_SETTINGS)));
        refresh();
    }

    private <T extends View> T add(T v) { addView(v); return v; }

    private Parts.TileView tile(Tile t, boolean wide, int accent) {
        Parts.TileView v = add(new Parts.TileView(service, t, wide, accent));
        v.setOnClickListener(x -> tap(v));
        if (t.settings != null) v.setOnLongClickListener(x -> {
            host.close(() -> controls.open(t.settings));
            return true;
        });
        return v;
    }

    private interface Action { void run(MediaController m); }

    private Parts.MediaButton media(int icon, int label, Action action) {
        Parts.MediaButton b = add(new Parts.MediaButton(service, icon, label));
        b.setOnClickListener(v -> {
            MediaController m = controls.player();
            if (m != null) action.run(m);
            postDelayed(this::refresh, 250);
        });
        return b;
    }

    private void tap(Parts.TileView v) {
        Tile t = v.tile;
        v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        switch (t) {
            // Once the panel is gone, so that it isn't in the picture.
            case SCREENSHOT:
                host.close(() -> Shell.MAIN.postDelayed(() -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT), 200));
                return;
            case LOCK:
                host.close(() -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN));
                return;
            case POWER:
                host.close(() -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG));
                return;
            case HOTSPOT:
                host.close(() -> controls.open(t.settings));
                return;
            default:
        }
        if (controls.blocked(t)) {
            controls.toast(R.string.shell_down);
            host.close(() -> controls.open(t.settings));
            return;
        }
        boolean on = !v.on();
        trustUntil[t.ordinal()] = SystemClock.uptimeMillis() + 3000;
        v.show(on, controls.detail(t, on));
        controls.set(t, on, () -> { trustUntil[t.ordinal()] = 0; refresh(); });
    }

    // ---- What it shows

    private void tick() {
        refresh();
        postDelayed(tick, 1000);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        controls.refreshSsid(this::refresh);
        // After the first frame, so that reading the settings doesn't hold up the opening.
        post(tick);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    void refresh() {
        long now = SystemClock.uptimeMillis();
        for (Parts.TileView v : wide) refresh(v, now);
        for (Parts.TileView v : round) refresh(v, now);
        brightness.show(controls.brightness());
        volume.show(controls.volume());
        MediaController m = controls.player();
        MediaMetadata about = m == null ? null : m.getMetadata();
        CharSequence title = about == null ? null : about.getDescription().getTitle();
        CharSequence artist = about == null ? null : about.getDescription().getSubtitle();
        Bitmap art = about == null ? null : about.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null && about != null) art = about.getBitmap(MediaMetadata.METADATA_KEY_ART);
        cover.show(title == null ? service.getString(R.string.no_media) : title.toString(), artist == null ? "" : artist.toString(), art);
        play.show(Controls.playing(m) ? R.drawable.ic_pause : R.drawable.ic_play);
        prev.setEnabled(m != null);
        play.setEnabled(m != null);
        next.setEnabled(m != null);
        for (View v : new View[]{prev, play, next}) v.invalidate();
        invalidate();
    }

    private void refresh(Parts.TileView v, long now) {
        if (now < trustUntil[v.tile.ordinal()]) return;
        boolean on = controls.on(v.tile);
        v.show(on, controls.detail(v.tile, on));
    }

    // ---- Opening

    /** {@code picture} is null when the system blurs what's behind, or when nothing can. */
    void setBackdrop(Bitmap picture, float dim) {
        backdrop = picture;
        this.dim = dim;
        invalidate();
    }

    void setInsets(int left, int top, int right, int bottom) {
        insets.set(left, top, right, bottom);
        requestLayout();
    }

    /** 0 is closed, 1 is open; a little more when the spring overshoots. */
    void setOpen(float p) {
        open = p;
        place();
        invalidate();
    }

    private void place() {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            float depth = getHeight() == 0 ? 0 : v.getTop() / (float) getHeight();
            // Lower tiles follow a little later.
            float start = .25f * depth;
            float p = open >= 1 ? open : Math.max(0, (open - start) / (1 - start));
            v.setTranslationY((p - 1) * 70 * dp);
            boolean faded = v == brightness && !controls.canSetBrightness();
            v.setAlpha(Math.min(1, p) * (faded ? .5f : 1));
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        float p = Math.max(0, Math.min(1, open));
        if (backdrop != null) {
            full.set(0, 0, getWidth(), getHeight());
            backdropPaint.setAlpha(Math.round(255 * Math.min(1, p * 1.6f)));
            canvas.drawBitmap(backdrop, null, full, backdropPaint);
        }
        canvas.drawColor(Math.round(255 * dim * p) << 24 | 0x0A0E18);

        float shift = (open - 1) * 40 * dp;
        ink.setTextSize(34 * dp);
        ink.setAlpha(Math.round(255 * p));
        Date now = new Date();
        canvas.drawText(DateFormat.getTimeFormat(service).format(now), headerX, headerY + 32 * dp + shift, ink);
        ink.setTextSize(13 * dp);
        ink.setAlpha(Math.round(210 * p));
        String day = DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), now).toString();
        canvas.drawText(day + "  ·  " + controls.battery() + " %", headerX, headerY + 52 * dp + shift, ink);
    }

    // ---- Layout: a grid four cells wide, with the round tiles below, or beside it in landscape

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float w = getWidth() - insets.left - insets.right, h = getHeight() - insets.top - insets.bottom;
        boolean beside = w > h;
        float margin = 20 * dp, header = 72 * dp, label = 20 * dp;
        gap = 12 * dp;
        int rows = (round.size() + COLUMNS - 1) / COLUMNS;
        int across = beside ? 2 * COLUMNS : COLUMNS;
        float room = h - header - 2 * 12 * dp;
        float byWidth = (w - 2 * margin - (across - 1) * gap - (beside ? gap : 0)) / across;
        float byHeight = beside
                ? Math.min((room - 3 * gap) / 4, (room - rows * label - (rows - 1) * gap) / Math.max(1, rows))
                : (room - rows * label - (3 + rows) * gap) / (4 + rows);
        cell = Math.max(24 * dp, Math.min(88 * dp, Math.min(byWidth, byHeight)));

        float step = cell + gap;
        float width = across * step - gap + (beside ? gap : 0);
        float x = insets.left + (w - width) / 2, y = insets.top + 12 * dp;
        headerX = x + 4 * dp;
        headerY = y;
        float button = 40 * dp;
        put(gear, x + width - button, y + 6 * dp, button, button);
        put(bell, x + width - 2 * button - 10 * dp, y + 6 * dp, button, button);
        y += header;

        float two = 2 * cell + gap;
        put(wide.get(0), x, y, two, cell);
        put(wide.get(1), x, y + step, two, cell);
        put(cover, x + 2 * step, y, two, two);
        float third = two / 3, buttonsY = y + two * .56f;
        put(prev, x + 2 * step, buttonsY, third, two * .36f);
        put(play, x + 2 * step + third, buttonsY, third, two * .36f);
        put(next, x + 2 * step + 2 * third, buttonsY, third, two * .36f);
        put(wide.get(2), x, y + 2 * step, two, cell);
        put(wide.get(3), x, y + 3 * step, two, cell);
        put(brightness, x + 2 * step, y + 2 * step, cell, two);
        put(volume, x + 3 * step, y + 2 * step, cell, two);

        float rx = beside ? x + 4 * step + gap : x, ry = beside ? y : y + 4 * step;
        for (int i = 0; i < round.size(); i++)
            put(round.get(i), rx + i % COLUMNS * step, ry + i / COLUMNS * (step + label), cell, cell + label);
        place();
    }

    private static void put(View v, float x, float y, float w, float h) {
        int l = Math.round(x), t = Math.round(y), r = Math.round(x + w), b = Math.round(y + h);
        v.measure(MeasureSpec.makeMeasureSpec(r - l, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(b - t, MeasureSpec.EXACTLY));
        v.layout(l, t, r, b);
    }

    // ---- Closing by hand

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            dragging = false;
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && upward(e)) {
            startDrag(e);
            return true;
        }
        return false;
    }

    private boolean upward(MotionEvent e) {
        float up = downY - e.getY();
        return up > slop && up > Math.abs(e.getX() - downX);
    }

    private void startDrag(MotionEvent e) {
        dragging = true;
        lastY = e.getY();
        speed = VelocityTracker.obtain();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (speed != null) speed.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (!dragging && upward(e)) startDrag(e);
                if (dragging) { host.pull(lastY - e.getY()); lastY = e.getY(); }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    speed.computeCurrentVelocity(1000);
                    float v = speed.getYVelocity();
                    speed.recycle();
                    speed = null;
                    dragging = false;
                    host.release(v);
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP) host.close(null);
                break;
            default:
        }
        return true;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) host.close(null);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
