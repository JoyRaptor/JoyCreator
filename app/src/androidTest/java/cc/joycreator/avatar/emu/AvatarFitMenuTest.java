package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;

/**
 * The Size slider of the Arrange card and the captions on the menu's cards (parity rows 23 and 39). A finger drags the Size slider of the
 * body: the part's size number must follow (one undo step), and the card must show the readout; the menu must say which cards come with the
 * app. The planted fault ({@code -e fault rest}) does not drag: the size must stay and the test must fail. Pictures: pictures/fitmenu/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarFitMenuTest {

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    /** The slider under the label {@code word}, found on screen. */
    private static SeekBar sliderOf(View v, String word) {
        // (12-03, f41868252: a slider is one row, label + bar + value, so the bar is the label's sibling; it was a head row over the bar)
        if (v instanceof TextView && word.contentEquals(((TextView) v).getText()) && v.getParent() instanceof ViewGroup) {
            ViewGroup row = (ViewGroup) v.getParent();
            for (int i = 0; i < row.getChildCount(); i++) if (row.getChildAt(i) instanceof SeekBar) return (SeekBar) row.getChildAt(i);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                SeekBar s = sliderOf(g.getChildAt(i), word);
                if (s != null) return s;
            }
        }
        return null;
    }

    @Test
    public void theSizeSliderResizesAndTheMenuNamesItsCards() throws Exception {
        File out = Emu.dir("fitmenu");
        Emu.turn();
        ActivityScenario.launch(AvatarRoomActivity.class);
        Emu.sleep(4000);
        AvatarRoomActivity room = Emu.resumed(AvatarRoomActivity.class, 60_000);
        TextView[] tabs = (TextView[]) field(room, "stageTabs");
        CharacterDoc doc = (CharacterDoc) field(room, "character");
        final String[] id = new String[1];
        doc.walk((n, d, p) -> {
            if ("torso".equals(n.role) && id[0] == null) id[0] = n.id;
        });
        assertNotNull("the character has a body", id[0]);
        Emu.tap(tabs[1]);
        Emu.sleep(1200);
        Emu.ins().runOnMainSync(() -> room.inHand(id[0]));
        Emu.sleep(1500);
        final SeekBar[] sb = new SeekBar[1];
        Emu.ins().runOnMainSync(() -> {
            sb[0] = sliderOf(room.getWindow().getDecorView(), "Size");
            if (sb[0] != null) Emu.openFoldAround(sb[0]);                           // (Size and turn starts folded, as the pilot's)
        });
        Emu.sleep(600);
        Emu.ins().runOnMainSync(() -> {
            if (sb[0] != null) sb[0].requestRectangleOnScreen(new android.graphics.Rect(0, 0, sb[0].getWidth(), sb[0].getHeight() * 2));
        });
        assertNotNull("the Arrange card has a Size slider", sb[0]);
        Emu.sleep(800);
        double before = room.numbers(id[0])[3];
        Bitmap s1 = Emu.screen();
        Emu.save(s1, new File(out, "1-before.png"));
        if (!"rest".equals(Emu.fault())) {                                     // the planted fault: no finger on the slider
            int[] at = new int[2];
            Emu.ins().runOnMainSync(() -> sb[0].getLocationOnScreen(at));
            float y = at[1] + sb[0].getHeight() / 2f;
            float x0 = at[0] + sb[0].getPaddingLeft() + (sb[0].getWidth() - sb[0].getPaddingLeft() - sb[0].getPaddingRight()) * (sb[0].getProgress() / (float) sb[0].getMax());
            float x1 = at[0] + sb[0].getWidth() * 0.85f;
            Emu.drag(x0, y, x1, y, 400, 200);
        }
        Emu.sleep(1200);
        double after = room.numbers(id[0])[3];
        Bitmap s2 = Emu.screen();
        Emu.save(s2, new File(out, "2-after.png"));
        Log.i(Emu.TAG, "fit: size " + before + " -> " + after);
        assertTrue("dragging the Size slider made the body bigger (" + before + " -> " + after + ")", after > before * 1.3);

        Emu.ins().runOnMainSync(() -> {
            try {
                for (Method m : room.getClass().getDeclaredMethods()) {
                    if (m.getName().equals("openMenu") && m.getParameterTypes().length == 0) {
                        m.setAccessible(true);
                        m.invoke(room);
                    }
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        Emu.sleep(1500);
        Bitmap s3 = Emu.screen();
        Emu.save(s3, new File(out, "3-menu.png"));
        android.view.accessibility.AccessibilityNodeInfo topps = Emu.find("Puddle", 5000);
        // (the card is a container now, its words are in its children or its description: read the whole card's words)
        String cardWords = topps == null ? "not found" : allWords(topps);
        assertTrue("the menu says which cards come with the app (the Puddle card reads: " + cardWords + ")", topps != null && cardWords.contains("built in"));
    }
    /** All the words of a card: its own text and description and those of everything inside it, lower case. */
    private static String allWords(android.view.accessibility.AccessibilityNodeInfo n) {
        StringBuilder b = new StringBuilder();
        if (n.getText() != null) b.append(n.getText()).append(' ');
        if (n.getContentDescription() != null) b.append(n.getContentDescription()).append(' ');
        for (int i = 0; i < n.getChildCount(); i++) {
            android.view.accessibility.AccessibilityNodeInfo c = n.getChild(i);
            if (c != null) b.append(allWords(c)).append(' ');
        }
        return b.toString().toLowerCase(java.util.Locale.ROOT);
    }
}
