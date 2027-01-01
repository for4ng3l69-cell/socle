package app.volet;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class VoletTest {
    private static final String ME = "app.volet/app.volet.PanelService", SHORT = "app.volet/.PanelService";

    @Test public void otherAccessibilityServicesAreKept() {
        assertEquals("a/b:c/d", Setup.remove("a/b:" + ME + ":c/d", ME, SHORT));
        assertEquals("a/b", Setup.remove(SHORT + ":a/b\n", ME, SHORT));
        assertEquals("", Setup.remove("null", ME, SHORT));
        assertEquals("", Setup.remove(null, ME, SHORT));
        assertEquals("", Setup.remove(ME, ME, SHORT));
    }

    @Test public void answersAreSplitIntoCodeAndText() {
        assertEquals(0, Shell.code("0\nhello\nyou\n"));
        assertEquals("hello\nyou", Shell.body("0\nhello\nyou\n"));
        assertEquals(-1, Shell.code("oops"));
        assertEquals("", Shell.body("3"));
    }

    @Test public void commandsReturnTheirCodeAndText() {
        String raw = new ShellService().exec(new String[]{"sh", "-c", "echo out; echo err >&2; exit 3"});
        assertEquals(3, Shell.code(raw));
        assertEquals("out\nerr", Shell.body(raw));
        assertEquals(-1, Shell.code(new ShellService().exec(new String[]{"/no/such/command"})));
    }

    @Test public void networkNameIsFound() {
        assertEquals("Chez moi", Controls.ssid("Wifi is enabled\nWifi is connected to \"Chez moi\"\nWifiInfo: SSID: x"));
        assertEquals("", Controls.ssid("Wifi is enabled\nWifi is not connected"));
    }

    @Test public void onAndOffAreDifferentCommands() {
        for (Tile t : Tile.values()) {
            String[][] on = t.commands(true), off = t.commands(false);
            assertEquals(on.length, off.length);
            for (int i = 0; i < on.length; i++) assertFalse(t.name(), Arrays.equals(on[i], off[i]));
        }
    }

    @Test public void flickBeatsPosition() {
        assertTrue(PanelService.opens(.1f, 3));
        assertFalse(PanelService.opens(.9f, -3));
        assertTrue(PanelService.opens(.5f, 0));
        assertFalse(PanelService.opens(.2f, 0));
    }

    @Test public void brightnessRoundTrips() {
        for (float v = 0; v <= 1; v += .1f) assertEquals(v, Controls.toSlider(Controls.toLevel(v)), .001f);
    }

    @Test public void blurKeepsFlatColorsAndSpreadsEdges() {
        int[] flat = new int[20 * 10];
        Arrays.fill(flat, 0xFF336699);
        assertArrayEquals(flat, Blur.blur(flat, 20, 10, 3, 1));
        int[] twice = new int[40 * 20];
        Arrays.fill(twice, 0xFF336699);
        assertArrayEquals(twice, Blur.blur(flat, 20, 10, 3, 2));

        int[] edge = new int[20 * 10];
        for (int i = 0; i < edge.length; i++) edge[i] = i % 20 < 10 ? 0xFF000000 : 0xFFFFFFFF;
        edge = Blur.blur(edge, 20, 10, 2, 1);
        int middle = edge[5 * 20 + 9] & 255;
        assertTrue(middle > 60 && middle < 200);
        assertTrue((edge[5 * 20] & 255) < (edge[5 * 20 + 19] & 255));
    }

    @Test public void lockKindIsReadFromAndroid() {
        assertEquals("PIN", Lock.kind("  User 0\n    Quality: 0\n    CredentialType: PIN\n  User 10\n    CredentialType: None"));
        assertEquals("PATTERN", Lock.kind("CredentialType: Pattern"));
        assertNull(Lock.kind("nothing"));
    }

    @Test public void patternCrossesTheDotBetween() {
        assertEquals(1, PatternPad.between(0, 2));
        assertEquals(4, PatternPad.between(8, 0));
        assertEquals(4, PatternPad.between(1, 7));
        assertEquals(-1, PatternPad.between(0, 1));
        assertEquals(-1, PatternPad.between(0, 5));
        assertEquals(-1, PatternPad.between(3, 3));
    }

    @Test public void patternIsDrawnAtTheMiddleOfItsDots() {
        assertArrayEquals(new float[]{150, 250, 250, 450}, PatternFinder.dots(new int[]{0, 7}, 100, 200, 300, 300), .01f);
        assertTrue(PatternFinder.named("com.android.systemui:id/lockPatternView", null));
        assertFalse(PatternFinder.named("com.android.systemui:id/pinEntry", "android.view.View"));
    }

    @Test public void onlyACoveredLockMakesVoletStepAside() {
        assertTrue(Lock.covered("    mKeyguardOccluded=true mKeyguardOccludedChanged=false"));
        assertFalse(Lock.covered("    mKeyguardOccluded=false mKeyguardOccludedChanged=true"));
    }

    @Test public void springStartsAndEndsInPlace() {
        assertEquals(0, LockView.spring(0), 0);
        assertEquals(1, LockView.spring(1), 0);
        assertTrue(LockView.spring(.7f) > 1);
    }

    @Test public void blurDoesNotDarken() {
        int[] px = new int[60 * 60];
        long before = 0, after = 0;
        for (int i = 0; i < px.length; i++) { int v = 200 + i % 2; px[i] = 0xFF000000 | v << 16 | v << 8 | v; before += v; }
        for (int p : Blur.blur(px, 60, 60, 5, 1)) after += p & 255;
        assertEquals(before / 3600.0, after / 3600.0, .1);
    }

    private static Notice notice(String app, String group, String title, boolean summary) {
        Notice n = new Notice();
        n.stack = app;
        n.group = group;
        n.title = title;
        n.summary = summary;
        return n;
    }

    @Test public void noticesPileUpByAppInOrder() {
        List<List<Notice>> piles = Notice.piles(Arrays.asList(
                notice("chat", "g1", "2 messages", true), notice("chat", "g1", "Ana", false),
                notice("mail", "g2", "Seul", true), notice("chat", "g1", "Bob", false), notice("vide", "g3", "", false)));
        assertEquals(2, piles.size());
        // The summary goes, since its messages are there; the lone one stays, the empty one goes.
        assertEquals("Ana", piles.get(0).get(0).title);
        assertEquals("Bob", piles.get(0).get(1).title);
        assertEquals("Seul", piles.get(1).get(0).title);
    }

    @Test public void cardLeavesWhenFarOrThrown() {
        assertTrue(NoticeCard.leaves(500, 0, 1000, 600));
        assertTrue(NoticeCard.leaves(-100, -900, 1000, 600));
        assertFalse(NoticeCard.leaves(100, -900, 1000, 600));
        assertFalse(NoticeCard.leaves(100, 100, 1000, 600));
    }
}
