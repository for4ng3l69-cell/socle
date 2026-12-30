package app.volet;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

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
        int[] same = flat.clone();
        Blur.blur(same, 20, 10, 3);
        assertArrayEquals(flat, same);

        int[] edge = new int[20 * 10];
        for (int i = 0; i < edge.length; i++) edge[i] = i % 20 < 10 ? 0xFF000000 : 0xFFFFFFFF;
        Blur.blur(edge, 20, 10, 2);
        int middle = edge[5 * 20 + 9] & 255;
        assertTrue(middle > 60 && middle < 200);
        assertTrue((edge[5 * 20] & 255) < (edge[5 * 20 + 19] & 255));
    }
}
