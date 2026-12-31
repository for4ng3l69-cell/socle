package app.maree;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Random;

public final class BoardTest {
    private static void sound(Board b) {
        for (Item i : b.items) {
            assertTrue(b.fits(i.page, i.x, i.y, i.w, i.h));
            for (Item o : b.items) if (o != i) assertFalse(o.hits(i.page, i.x, i.y, i.w, i.h));
        }
    }

    @Test public void pushesWhatIsInTheWay() {
        Board b = new Board(4, 6, 4);
        Item a = Item.app("a"), c = Item.app("c");
        b.add(a, 0);
        b.add(c, 0);
        assertTrue(b.drop(c, 0, 0, 0));
        assertEquals(0, c.x);
        assertEquals(1, a.x + a.y);
        sound(b);
    }

    @Test public void swapsWhenTheDockIsFull() {
        Board b = new Board(4, 6, 1);
        Item a = Item.app("a"), c = Item.app("c");
        assertTrue(b.drop(a, Board.DOCK, 0, 0));
        b.add(c, 0);
        assertTrue(b.drop(c, Board.DOCK, 0, 0));
        assertEquals(0, a.page);
        assertEquals(Board.DOCK, c.page);
        // Un nouveau venu n'a pas de place à échanger.
        assertFalse(b.drop(Item.app("n"), Board.DOCK, 0, 0));
        assertEquals(2, b.items.size());
        assertFalse(b.drop(Item.of(Item.CLOCK, 1, 1), Board.DOCK, 0, 0));
        sound(b);
    }

    @Test public void foldersOpenAndClose() {
        Board b = new Board(4, 6, 4);
        Item a = Item.app("a"), c = Item.app("c");
        b.add(a, 0);
        b.add(c, 0);
        b.merge(a, c);
        assertEquals(Item.FOLDER, c.type);
        assertEquals(2, c.in.size());
        assertTrue(b.resize(c, 2, 2));
        b.take(c, "a");
        assertEquals(Item.APP, c.type);
        assertEquals("c", c.key);
        assertTrue(c.single());
        b.remove("c");
        assertTrue(b.items.isEmpty());
    }

    /** Des milliers de gestes au hasard : rien ne se perd, rien ne se chevauche. */
    @Test public void survivesAnything() throws Exception {
        Random r = new Random(7);
        for (int run = 0; run < 60; run++) {
            Board b = new Board(4, 6, 4);
            for (int i = 0; i < 34; i++) b.add(Item.app("k" + i), 0);
            b.add(Item.of(Item.CLOCK, 4, 2), 0);
            for (int n = 0; n < 120; n++) {
                Item it = b.items.get(r.nextInt(b.items.size()));
                int p = r.nextInt(b.pages() + 2) - 1;
                switch (r.nextInt(5)) {
                    case 0:
                        Item o = b.items.get(r.nextInt(b.items.size()));
                        if (o != it && it.type <= 1 && o.type <= 1) b.merge(it, o);
                        break;
                    case 1: b.resize(it, 1 + r.nextInt(4), 1 + r.nextInt(3)); break;
                    case 2: b.fit(3 + r.nextInt(5), 4 + r.nextInt(6), 3 + r.nextInt(5)); break;
                    case 3: b.trim(); break;
                    default: b.drop(it, p, r.nextInt(7), r.nextInt(9));
                }
                sound(b);
                assertEquals(34, b.keys().size());
            }
            Board c = Board.load(new JSONObject(b.save().toString()));
            assertEquals(b.items.size(), c.items.size());
            assertEquals(b.keys(), c.keys());
        }
    }
}
