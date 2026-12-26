package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** The typing screen's touchpad and its queue, and the omniclip's small rules. */
public class PortalPadTest {

    private final List<String> did = new ArrayList<>();
    private final PortalPad pad = new PortalPad(new PortalPad.Out() {
        @Override public void move(double dx, double dy) {
            did.add("move " + Math.round(dx) + "," + Math.round(dy));
        }

        @Override public void scroll(int dx, int dy) {
            did.add("scroll " + dx + "," + dy);
        }

        @Override public void button(String name, boolean down) {
            did.add(name + (down ? " down" : " up"));
        }
    });

    @Test
    public void oneFingerMovesAfterTheSlopAndATapClicks() {
        pad.down(1, 0, 0, 0);
        pad.move(1, 20, 0);
        pad.move(1, 30, 5);
        pad.up(1, 30, 5, 500);
        pad.down(1, 100, 100, 2000);
        pad.up(1, 100, 100, 2100);
        assertEquals("[move 16,8, left down, left up]", did.toString());
    }

    @Test
    public void twoFingersScrollOrRightClick() {
        pad.down(1, 0, 0, 0);
        pad.down(2, 40, 0, 10);
        pad.up(1, 0, 0, 100);
        pad.up(2, 40, 0, 110);
        pad.down(1, 0, 0, 1000);
        pad.down(2, 40, 0, 1000);
        pad.move(1, 0, 20);
        pad.move(1, 0, 30);
        pad.up(1, 0, 30, 1500);
        pad.up(2, 40, 0, 1500);
        assertEquals("[right down, right up, scroll 0,25]", did.toString());
    }

    @Test
    public void tapThenPressDragsAndLeavingLetsGo() {
        pad.down(1, 0, 0, 0);
        pad.up(1, 0, 0, 50);
        pad.down(1, 0, 0, 150);
        pad.move(1, 20, 0);
        pad.cancel();
        assertEquals("[left down, left up, left down, left up]", did.toString());
    }

    @Test
    public void movementMergesWhileItWaitsAndStaysBehindWhatWasQueuedBefore() {
        List<Runnable> lane = new ArrayList<>();
        List<String> sent = new ArrayList<>();
        PortalPad.Queue q = new PortalPad.Queue(lane::add,
                e -> sent.add(e.t + ("button".equals(e.t) ? " " + e.down : " " + (int) e.dx)));
        q.move(1, 0);
        q.move(2, 0);
        q.seal();
        lane.add(() -> sent.add("words"));
        q.button("left", true);
        q.move(5, 0);
        q.move(5, 0);
        for (Runnable r : lane) r.run();
        assertEquals("[move 3, words, button true, move 10]", sent.toString());
    }

    @Test
    public void theClipboardEventStaysInTheApp() {
        String event = "{\"data\":{\"text\":\"a\\nb\"},\"name\":\"app_clipboard\"}";
        assertTrue(PortalClip.isClipboard(event));
        assertEquals("a\nb", PortalClip.text(event));
        assertFalse(PortalClip.isClipboard("{\"name\":\"clips\",\"data\":[{\"preview\":\"\\\"name\\\":\\\"app_clipboard\\\"\"}]}"));
    }

    @Test
    public void onlyTheClipThatWasPickedIsTyped() {
        assertTrue(PortalClip.matches("a b", "a\nb"));
        assertFalse(PortalClip.matches("a b", "something else"));
        StringBuilder long_ = new StringBuilder();
        for (int i = 0; i < 300; i++) long_.append('x');
        assertTrue(PortalClip.matches(long_.substring(0, 100), long_.toString()));
    }
}
