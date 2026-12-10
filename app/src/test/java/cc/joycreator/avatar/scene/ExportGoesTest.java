package cc.joycreator.avatar.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The export sheet's What goes chips (AVA-s): which chips, all in at first, and a tap hands the room what the ticks did. */
public class ExportGoesTest {
    private static List<String[]> cast() {
        return Arrays.asList(new String[]{"c1", "Topps"}, new String[]{"c2", "Pip"});
    }

    @Test
    public void everyCharacterInOrderThenTheSet() {
        List<ExportGoes.Item> l = new ExportGoes(cast(), "The set").items();
        assertEquals(3, l.size());
        assertEquals("Topps", l.get(0).name);
        assertEquals("Pip", l.get(1).name);
        assertTrue("the set is last", l.get(2).isSet());
        assertEquals("The set", l.get(2).name);
        assertFalse(l.get(0).isSet());
    }

    @Test
    public void aSceneWithNoCharactersStillOffersTheSet() {
        List<ExportGoes.Item> l = new ExportGoes(Collections.<String[]>emptyList(), "The set").items();
        assertEquals(1, l.size());
        assertTrue(l.get(0).isSet());
    }

    @Test
    public void allStartInAndNothingIsLeftOut() {
        ExportGoes g = new ExportGoes(cast(), "The set");
        for (ExportGoes.Item it : g.items()) assertTrue(it.name + " starts in", g.in(it.id));
        assertTrue(g.leaveOut().isEmpty());
        assertFalse(g.noSet());
    }

    @Test
    public void aTapLeavesOutAndASecondTapPutsBack() {
        ExportGoes g = new ExportGoes(cast(), "The set");
        assertFalse("Topps out", g.toggle("c1"));
        assertEquals(Collections.singleton("c1"), g.leaveOut());
        assertFalse("the set is not touched by a character", g.noSet());
        assertFalse("the set out", g.toggle(ExportGoes.SET));
        assertTrue(g.noSet());
        assertFalse("the set is never named as a character left out", g.leaveOut().contains(ExportGoes.SET));
        assertTrue("Topps back in", g.toggle("c1"));
        assertTrue(g.leaveOut().isEmpty());
        assertTrue(g.noSet());
        assertTrue(g.toggle(ExportGoes.SET));
        assertFalse(g.noSet());
    }

    @Test
    public void leaveOutIsACopy() {
        ExportGoes g = new ExportGoes(cast(), "The set");
        g.toggle("c2");
        g.leaveOut().clear();
        assertEquals(Collections.singleton("c2"), g.leaveOut());
    }

    @Test
    public void aStrangeIdChangesNothing() {
        ExportGoes g = new ExportGoes(cast(), "The set");
        assertTrue(g.toggle("nobody"));
        assertTrue(g.leaveOut().isEmpty());
    }

    @Test
    public void aCharacterTwiceInTheSceneIsOneChip() {
        ExportGoes g = new ExportGoes(Arrays.asList(new String[]{"c1", "Topps"}, new String[]{"c1", "Topps"}), "The set");
        assertEquals(2, g.items().size());
    }
}
