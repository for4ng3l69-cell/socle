package app.volet;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Finds where the phone draws its own pattern, under Volet's. This is the only time Volet looks into a
 * window: the lock screen's, for the place of that one view. The right to do so is given back at once.
 */
final class PatternFinder {
    interface Found { void found(Rect where); }

    private static final int FLAGS = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
    private static final int PATIENCE = 2500;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();

    private PatternFinder() {}

    /** Answers on the main thread, with null if the pattern isn't there. */
    static void find(AccessibilityService s, Found done) {
        flags(s, true);
        int width = s.getResources().getDisplayMetrics().widthPixels;
        int height = s.getResources().getDisplayMetrics().heightPixels;
        WORK.execute(() -> {
            Rect last = null, answer = null;
            long end = SystemClock.uptimeMillis() + PATIENCE;
            // It slides in: waits until it has been seen twice in the same place.
            while (answer == null && SystemClock.uptimeMillis() < end) {
                Rect now = null;
                try { now = look(s, Math.min(width, height)); } catch (RuntimeException ignored) { }
                if (now != null && now.equals(last)) answer = now;
                last = now;
                if (answer == null) SystemClock.sleep(70);
            }
            Rect where = answer;
            Shell.MAIN.post(() -> { flags(s, false); done.found(where); });
        });
    }

    private static void flags(AccessibilityService s, boolean on) {
        AccessibilityServiceInfo info = s.getServiceInfo();
        if (info == null) return;
        info.flags = on ? info.flags | FLAGS : info.flags & ~FLAGS;
        s.setServiceInfo(info);
    }

    private static Rect look(AccessibilityService s, int side) {
        Rect best = null;
        for (AccessibilityWindowInfo w : s.getWindows()) {
            if (w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY || w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null || root.getPackageName() == null) continue;
            String pkg = root.getPackageName().toString();
            if (pkg.contains("systemui") || pkg.contains("keyguard")) best = search(root, side, best, 0);
        }
        return best;
    }

    /** The smallest view named after the pattern that is still big enough to draw on. */
    private static Rect search(AccessibilityNodeInfo n, int side, Rect best, int depth) {
        if (n == null || depth > 40) return best;
        if (named(n.getViewIdResourceName(), n.getClassName())) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (Math.min(r.width(), r.height()) > side * .35f && (best == null || (long) r.width() * r.height() < (long) best.width() * best.height())) best = r;
        }
        for (int i = 0; i < n.getChildCount(); i++) best = search(n.getChild(i), side, best, depth + 1);
        return best;
    }

    static boolean named(CharSequence id, CharSequence type) {
        String a = id == null ? "" : id.toString().substring(id.toString().indexOf('/') + 1).toLowerCase(Locale.ROOT);
        return a.contains("pattern") || type != null && type.toString().contains("PatternView");
    }

    /** The middle of each dot on the screen, x then y. Dots are numbered from 0, row by row. */
    static float[] dots(int[] cells, int left, int top, int width, int height) {
        float[] out = new float[cells.length * 2];
        for (int i = 0; i < cells.length; i++) {
            out[2 * i] = left + width * (cells[i] % 3 + .5f) / 3;
            out[2 * i + 1] = top + height * (cells[i] / 3 + .5f) / 3;
        }
        return out;
    }
}
