package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.C;
import static com.fadcam.fadrec.ui.HoverRig.FLOOR;
import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.drag;
import static com.fadcam.fadrec.ui.HoverRig.firstOf;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.tapAt;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Color;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.SeekBar;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.fadrec.ui.annotation.objects.AnnotationObject;
import com.fadcam.fadrec.ui.annotation.objects.PathObject;
import com.fadcam.fadrec.ui.annotation.objects.ShapeObject;
import com.fadcam.fadrec.ui.annotation.objects.TextObject;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** The hover widget's contract: drawing on the screen, text, shapes, picking and moving things. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class HoverDrawTest extends HoverCase {
    static final int RED = 0xFFF44336;

    AnnotationView canvas() { return firstOf(AnnotationView.class); }

    // ---- drawing

    @Test @Covers({"D1", "D2"}) public void drawingSwitch() {
        int was = rig.fellThrough;
        rig.stroke(0.2f, 0.25f, 0.7f, 0.25f);
        assertEquals("LOST: before drawing is on, the app below gets the touch", was + 1, rig.fellThrough);
        assertEquals("nothing is drawn while it is off", 0, rig.things().size());
        rig.openMenu();
        rig.open(C.PEN);
        assertTrue("LOST: the tools are grey while it is off", rig.find(C.PEN).getAlpha() < 0.5f);
        rig.drawingOn();
        assertTrue("LOST: the tools light up", rig.find(C.PEN).getAlpha() > 0.9f);
        rig.shot("20_drawing_tools_on");
        was = rig.fellThrough;
        rig.stroke(0.2f, 0.25f, 0.7f, 0.25f);
        assertEquals("LOST: the finger draws", 1, rig.things().size());
        assertEquals("the app below gets nothing while drawing", was, rig.fellThrough);
        assertTrue("LOST: the stroke is red, where the finger was", rig.colourAt(RED, 0.45f, 0.25f));
        rig.shot("21_a_stroke");
        rig.press(C.ANNOTATE);
        until("drawing goes off", 3000, () -> !canvas().isEnabled());
        rig.closeMenu();
        assertTrue("LOST: the drawing stays when drawing goes off", rig.colourAt(RED, 0.45f, 0.25f));
        tapAt(rig.w * 0.4f, rig.h * 0.4f);
        assertEquals("LOST: the app below gets touches again", was + 1, rig.fellThrough);
    }

    @Test @Covers("D3") public void hideAndShow() {
        rig.drawingOn();
        rig.stroke(0.2f, 0.25f, 0.7f, 0.25f);
        rig.press(C.HIDE_CANVAS);
        rig.closeMenu();
        assertTrue("LOST: Hide takes the drawing off the screen", rig.colourAt(FLOOR, 0.45f, 0.25f));
        assertEquals("LOST: hidden is not deleted", 1, rig.things().size());
        rig.press(C.HIDE_CANVAS);
        rig.closeMenu();
        assertTrue("LOST: Show brings it back", rig.colourAt(RED, 0.45f, 0.25f));
    }

    @Test @Covers("D4") public void sixColours() {
        rig.drawingOn();
        C[] c = {C.RED, C.BLUE, C.GREEN, C.YELLOW, C.WHITE, C.BLACK};
        int[] want = {RED, 0xFF2196F3, 0xFF4CAF50, 0xFFFFEB3B, Color.WHITE, Color.BLACK};
        for (int i = 0; i < c.length; i++) {
            rig.press(c[i]);
            float y = 0.12f + i * 0.035f;
            rig.stroke(0.15f, y, 0.75f, y);
            assertTrue("LOST: " + c[i] + " draws in its colour", rig.colourAt(want[i], 0.45f, y));
        }
        rig.shot("22_six_colours");
    }

    @Test @Covers("D5") public void palette() {
        rig.drawingOn();
        rig.press(C.ERASER);
        rig.press(C.PALETTE);
        until("the palette opens", 8000, () -> grid() != null && grid().isShown());
        assertTrue("LOST: 24 colours: " + grid().getChildCount(), grid().getChildCount() >= 24);
        rig.shot("23_palette");
        rig.readable("the palette");
        tap(grid().getChildAt(5));
        sleep(1000);
        rig.stroke(0.2f, 0.2f, 0.7f, 0.2f);
        assertTrue("LOST: picking a colour picks up the pen, in that colour", rig.colourAt(0xFF0288D1, 0.45f, 0.2f));
    }

    private static GridLayout grid() { return firstOf(GridLayout.class); }

    @Test @Covers("D6") public void fourWidths() {
        rig.drawingOn();
        C[] c = {C.THIN, C.MEDIUM, C.THICK, C.EXTRA};
        int before = 0;
        for (int i = 0; i < 4; i++) {
            rig.press(c[i]);
            float y = 0.12f + i * 0.05f;
            rig.stroke(0.15f, y, 0.75f, y);
        }
        for (int i = 0; i < 4; i++) {
            int t = rig.thickness(RED, 0.45f, 0.12f + i * 0.05f);
            assertTrue("LOST: " + c[i] + " is thicker than the one before: " + before + " > " + t, t > before);
            before = t;
        }
        rig.shot("24_four_widths");
    }

    @Test @Covers("D7") public void eraser() {
        rig.drawingOn();
        rig.press(C.EXTRA);
        rig.stroke(0.15f, 0.2f, 0.75f, 0.2f);
        rig.press(C.ERASER);
        rig.stroke(0.45f, 0.17f, 0.45f, 0.23f);
        assertTrue("LOST: the eraser rubs out what it touches", rig.colourAt(FLOOR, 0.45f, 0.2f));
        assertTrue("and only that", rig.colourAt(RED, 0.25f, 0.2f));
        rig.shot("25_eraser");
        rig.press(C.PEN);
        rig.stroke(0.15f, 0.3f, 0.75f, 0.3f);
        assertTrue("LOST: back to the pen", rig.colourAt(RED, 0.45f, 0.3f));
    }

    @Test @Covers({"D8", "D9"}) public void undoRedoClear() {
        rig.drawingOn();
        rig.stroke(0.2f, 0.2f, 0.7f, 0.2f);
        rig.stroke(0.2f, 0.25f, 0.7f, 0.25f);
        rig.openMenu();
        rig.open(C.UNDO);
        assertEquals("LOST: undo says how many steps", "2", rig.words(C.UNDO_N));
        rig.press(C.UNDO);
        assertEquals("LOST: undo takes one step back", 1, rig.things().size());
        assertEquals("1", rig.words(C.UNDO_N));
        assertEquals("LOST: redo says how many steps", "1", rig.words(C.REDO_N));
        rig.press(C.REDO);
        assertEquals("LOST: redo", 2, rig.things().size());
        rig.press(C.CLEAR);
        sleep(600);
        if (byId(android.R.id.button1) != null && HoverRig.shown(byId(android.R.id.button1))) tap(byId(android.R.id.button1));
        until("Clear all empties the page", 4000, () -> rig.things().isEmpty());
        rig.press(C.UNDO);
        until("one undo brings everything back", 4000, () -> rig.things().size() == 2);
    }

    @Test @Covers("D10") public void boards() {
        rig.drawingOn();
        rig.press(C.BOARD_BLACK);
        rig.closeMenu();
        assertTrue("LOST: a black board", rig.colourAt(Color.BLACK, 0.3f, 0.3f));
        rig.stroke(0.2f, 0.25f, 0.7f, 0.25f);
        rig.shot("26_black_board");
        rig.press(C.BOARD_WHITE);
        rig.closeMenu();
        assertTrue("LOST: a white board", rig.colourAt(Color.WHITE, 0.3f, 0.3f));
        assertTrue("the drawing is on top of the board", rig.colourAt(RED, 0.45f, 0.25f));
        rig.shot("27_white_board");
        rig.press(C.BOARD_NONE);
        rig.closeMenu();
        assertTrue("LOST: no board: the app below shows", rig.colourAt(FLOOR, 0.3f, 0.3f));
    }

    // ---- text and shapes

    private void write(String words) {
        rig.press(C.TEXT);
        until("the text editor opens", 8000, () -> HoverRig.shown(byId(R.id.btnDone)));
        type(words);
    }

    private static void type(String words) {
        EditText e = (EditText) byId(R.id.editText);
        main(() -> { e.setText(words); e.setSelection(words.length()); return null; });
    }

    private <T extends AnnotationObject> T only(Class<T> k) {
        T out = null;
        for (AnnotationObject o : rig.things()) if (k.isInstance(o)) out = k.cast(o);
        return out;
    }

    /** The keyboard lay over the size slider and half of every colour (12-24). */
    @Test @Covers({"O1", "O2"}) public void textWithTheKeyboard() {
        rig.drawingOn();
        rig.floorAside(true);
        write("Joy 123");
        tap(byId(R.id.editText));
        until("the keyboard comes up", 10_000, () -> HoverRig.keyboard(byId(R.id.editText)) > 0);
        rig.shot("33_text_keyboard");
        for (int id : new int[]{R.id.btnDone, R.id.scrollContainer, R.id.colorPickerLayout, R.id.fontSizeSlider}) {
            until("LOST: under the keyboard: " + rig.app.getResources().getResourceEntryName(id), 4000,
                    () -> HoverRig.aboveKeyboard(byId(id)));
        }
        SeekBar size = (SeekBar) byId(R.id.fontSizeSlider);
        float small = ((EditText) byId(R.id.editText)).getTextSize();
        android.graphics.Rect s = HoverRig.settled(size);
        tapAt(s.left + s.width() * 0.85f, s.centerY());
        assertTrue("LOST: the size slider with the keyboard up", ((EditText) byId(R.id.editText)).getTextSize() > small);
        assertEquals("the tap typed a letter", "Joy 123", ((EditText) byId(R.id.editText)).getText().toString());
        rig.shot("34_text_keyboard_bigger");
        tap(byId(R.id.btnDone));
        until("the words land on the screen", 6000, () -> only(TextObject.class) != null);
    }

    @Test @Covers({"O1", "O2", "O3", "O6"}) public void text() {
        rig.drawingOn();
        rig.floorAside(true);
        write("Joy 123");
        for (int id : new int[]{R.id.btnAlignLeft, R.id.btnAlignCenter, R.id.btnAlignRight, R.id.btnBold, R.id.btnItalic,
                R.id.btnBackground, R.id.fontSizeSlider}) {
            assertTrue("LOST: in the text editor: " + rig.app.getResources().getResourceEntryName(id), HoverRig.shown(byId(id)));
        }
        assertTrue("LOST: text colours", ((ViewGroup) byId(R.id.colorPickerLayout)).getChildCount() >= 6);
        tap(byId(R.id.btnBold));
        until("LOST: bold", 3000, () -> byId(R.id.btnBold).isSelected());
        tap(byId(R.id.btnItalic));
        until("LOST: italic", 3000, () -> byId(R.id.btnItalic).isSelected());
        tap(byId(R.id.btnAlignLeft));
        until("LOST: left", 3000, () -> byId(R.id.btnAlignLeft).isSelected());
        tap(byId(R.id.btnBackground));
        until("LOST: a background behind the words", 3000, () -> byId(R.id.btnBackground).isSelected());
        SeekBar size = (SeekBar) byId(R.id.fontSizeSlider);
        float small = ((EditText) byId(R.id.editText)).getTextSize();
        android.graphics.Rect s = HoverRig.settled(size);
        tapAt(s.left + s.width() * 0.85f, s.centerY());
        assertTrue("LOST: the size slider", ((EditText) byId(R.id.editText)).getTextSize() > small);
        rig.shot("30_text_editor");
        tap(byId(R.id.btnDone));
        until("the words land on the screen", 6000, () -> only(TextObject.class) != null);
        TextObject t = only(TextObject.class);
        assertEquals("Joy 123", t.getText().toString());
        if (rig.menuOpen()) rig.closeMenu();
        rig.shot("31_text_on_screen");

        pick(t);
        RectF b = main(t::getBounds);
        rig.shot("32_text_picked");
        dragCanvas(b.centerX(), b.centerY(), b.centerX(), b.centerY() - rig.h * 0.2f, 0);
        RectF moved = main(t::getBounds);
        assertTrue("LOST: a picked thing moves with the finger: " + b + " > " + moved, b.centerY() - moved.centerY() > rig.h * 0.12f);
        b = moved;
        tapCanvas(b.centerX(), b.centerY() + b.height() / 2 * t.getScale() + 30);
        until("the pencil under the text opens the editor", 8000, () -> HoverRig.shown(byId(R.id.btnDone)));
        assertEquals("LOST: with the words in it", "Joy 123", ((EditText) byId(R.id.editText)).getText().toString());
        type("Joy 456");
        tap(byId(R.id.btnDone));
        until("the change lands", 6000, () -> only(TextObject.class) != null && "Joy 456".contentEquals(only(TextObject.class).getText()));

        t = only(TextObject.class);
        pick(t);
        b = main(t::getBounds);
        tapCanvas(b.centerX(), b.centerY() + b.height() / 2 * t.getScale() + 30);
        until("the editor again", 8000, () -> HoverRig.shown(byId(R.id.btnDelete)));
        tap(byId(R.id.btnDelete));
        until("Delete removes the text", 6000, () -> only(TextObject.class) == null);
    }

    @Test @Covers("O13") public void backgroundBehindTheWords() {
        for (android.graphics.Paint.Align a : android.graphics.Paint.Align.values()) {
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(1200, 400, android.graphics.Bitmap.Config.ARGB_8888);
            TextObject t = new TextObject("HH", 600, 200);
            t.setFontSize(80);
            t.setTextColor(Color.RED);
            t.setAlignment(a);
            t.setMaxWidth(900);
            t.setHasBackground(true);
            t.setBackgroundColor(Color.BLUE);
            t.draw(new android.graphics.Canvas(b), new android.graphics.Matrix());
            int words0 = -1, words1 = -1, back0 = -1, back1 = -1;
            for (int x = 0; x < b.getWidth(); x++) {
                boolean word = false, back = false;
                for (int y = 0; y < b.getHeight(); y++) {
                    int c = b.getPixel(x, y);
                    word |= Color.red(c) > 200;
                    back |= Color.blue(c) > 200;
                }
                if (word) { if (words0 < 0) words0 = x; words1 = x; }
                if (back) { if (back0 < 0) back0 = x; back1 = x; }
            }
            String at = a + ": words " + words0 + ".." + words1 + ", background " + back0 + ".." + back1;
            assertTrue("no words, " + at, words0 > 0 && back0 > 0);
            assertTrue("LOST: the background is behind the words, " + at, back0 < words0 && back1 > words1
                    && Math.abs((back0 + back1) - (words0 + words1)) < 16);
        }
    }

    @Test @Covers("O4") public void shapes() {
        rig.drawingOn();
        int[] shape = {R.id.btnShapeRectangle, R.id.btnShapeCircle, R.id.btnShapeArrow, R.id.btnShapeTriangle, R.id.btnShapeStar, R.id.btnShapeLine};
        ShapeObject.ShapeType[] want = {ShapeObject.ShapeType.RECTANGLE, ShapeObject.ShapeType.CIRCLE, ShapeObject.ShapeType.ARROW,
                ShapeObject.ShapeType.TRIANGLE, ShapeObject.ShapeType.STAR, ShapeObject.ShapeType.LINE};
        int[] colour = {R.id.shapeColorRed, R.id.shapeColorOrange, R.id.shapeColorYellow, R.id.shapeColorGreen, R.id.shapeColorBlue,
                R.id.shapeColorPurple};
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int i = 0; i < 6; i++) {
            rig.press(C.SHAPE);
            until("the shapes open", 6000, () -> HoverRig.shown(byId(R.id.btnShapeRectangle)));
            tap(byId(shape[i]));
            tap(byId(colour[i]));
            if (i == 3) tap(byId(R.id.switchFillShape));
            if (i == 0) rig.shot("33_shape_picker");
            tap(byId(R.id.btnDismiss));
            int n = i + 1;
            until(want[i] + " lands on the screen", 5000, () -> rig.things().size() == n);
            ShapeObject s = (ShapeObject) rig.things().get(i);
            assertEquals("LOST: the shape", want[i], s.getShapeType());
            seen.add(s.getStrokeColor());
        }
        assertEquals("LOST: six colours", 6, seen.size());
        if (rig.menuOpen()) rig.closeMenu();
        sleep(600);             // nothing else is touched: a new shape shows by itself (was fault 16)
        rig.shot("34_shapes");
        android.graphics.Bitmap b = HoverRig.screen();
        int cx = b.getWidth() / 2, cy = b.getHeight() / 2;
        for (int c : seen) {
            int n = 0;
            for (int y = cy - 220; y < cy + 220; y++) for (int x = cx - 130; x < cx + 130; x++) if (HoverRig.near(b.getPixel(x, y), c)) n++;
            assertTrue("LOST: the shape in " + Integer.toHexString(c) + " is on the screen (" + n + ")", n > 20);
        }
    }

    // ---- picking and moving

    /** Where a point of the drawing is on the screen. */
    private void tapCanvas(float x, float y) {
        int[] at = new int[2];
        main(() -> { canvas().getLocationOnScreen(at); return null; });
        tapAt(x + at[0], y + at[1]);
    }

    private void dragCanvas(float x, float y, float x2, float y2, long hold) {
        int[] at = new int[2];
        main(() -> { canvas().getLocationOnScreen(at); return null; });
        drag(x + at[0], y + at[1], x2 + at[0], y2 + at[1], hold);
        sleep(200);
    }

    private void pick(AnnotationObject o) {
        rig.closeMenu();
        if (canvas().isSelectionMode() && canvas().getSelectedObject() == o) return;
        rig.press(C.SELECT);
        rig.closeMenu();
        RectF b = main(o::getBounds);
        tapCanvas(b.centerX(), b.centerY());
        until("a tap picks a thing", 4000, () -> canvas().getSelectedObject() == o);
    }

    private ShapeObject square() {
        int n = rig.things().size();
        rig.press(C.SHAPE);
        until("the shapes open", 6000, () -> HoverRig.shown(byId(R.id.btnShapeRectangle)));
        tap(byId(R.id.btnShapeRectangle));
        tap(byId(R.id.btnDismiss));
        until("the square lands", 5000, () -> rig.things().size() == n + 1);
        if (rig.menuOpen()) rig.closeMenu();
        return (ShapeObject) rig.things().get(n);
    }

    @Test @Covers({"O5", "O7", "O8"}) public void pickMoveSizeTurn() {
        rig.drawingOn();
        ShapeObject a = square();
        pick(a);
        rig.shot("35_picked");
        RectF b = new RectF(main(a::getBounds));
        dragCanvas(b.centerX(), b.centerY(), b.centerX() - rig.w * 0.1f, b.centerY() - rig.h * 0.2f, 0);
        RectF m = new RectF(main(a::getBounds));
        assertTrue("it moved out of the way: " + b + " > " + m, b.centerY() - m.centerY() > rig.h * 0.12f);

        ShapeObject c = square();
        pick(c);
        tapCanvas(m.centerX(), m.centerY());
        until("a tap on another picks that one", 4000, () -> canvas().getSelectedObject() == a);

        float scale = a.getScale();
        dragCanvas(m.right, m.centerY(), m.right + 80, m.centerY(), 0);
        assertTrue("LOST: the side handle makes it bigger", a.getScale() > scale + 0.3f);
        scale = a.getScale();
        float left = m.centerX() - m.width() / 2 * scale;
        dragCanvas(left, m.centerY(), left + 50, m.centerY(), 0);
        assertTrue("LOST: the other side handle makes it smaller", a.getScale() < scale - 0.2f);

        float top = m.centerY() - m.height() / 2 * a.getScale() - 30;
        dragCanvas(m.centerX(), top, m.centerX() + 200, m.centerY(), 0);
        assertEquals("LOST: the top handle turns it", 90, a.getRotation(), 20);
        rig.shot("36_sized_and_turned");

        tapCanvas(rig.w * 0.15f, rig.h * 0.85f);
        until("a tap on nothing lets go", 4000, () -> canvas().getSelectedObject() == null);
        assertFalse(canvas().isSelectionMode());
    }

    private void steps(String n) {
        rig.openMenu();
        rig.open(C.UNDO);
        assertEquals("LOST: one step for one change", n, rig.words(C.UNDO_N));
    }

    @Test @Covers({"O11", "D8"}) public void undoThings() {
        rig.drawingOn();
        ShapeObject a = square();
        steps("1");
        RectF start = new RectF(main(a::getBounds));
        pick(a);
        dragCanvas(start.centerX(), start.centerY(), start.centerX(), start.centerY() - rig.h * 0.2f, 0);
        RectF m = new RectF(main(a::getBounds));
        assertTrue("it moved", start.centerY() - m.centerY() > rig.h * 0.12f);
        dragCanvas(m.right, m.centerY(), m.right + 80, m.centerY(), 0);
        float big = a.getScale();
        assertTrue("it grew", big > 1.3f);
        dragCanvas(m.centerX(), m.centerY() - m.height() / 2 * big - 30, m.centerX() + 200, m.centerY(), 0);
        float turned = a.getRotation();
        assertTrue("it turned", turned > 60);
        steps("4");
        rig.press(C.UNDO);
        until("LOST: undo takes back a turn", 3000, () -> a.getRotation() == 0 && a.getScale() == big);
        rig.press(C.UNDO);
        until("LOST: undo takes back a size", 3000, () -> a.getScale() == 1);
        rig.press(C.UNDO);
        until("LOST: undo takes back a move", 3000, () -> Math.abs(a.getBounds().centerY() - start.centerY()) < 2);
        rig.press(C.UNDO);
        until("LOST: undo takes back a shape", 3000, () -> rig.things().isEmpty());
        assertNull("nothing that is gone stays picked", canvas().getSelectedObject());
        for (int i = 0; i < 4; i++) {
            rig.press(C.REDO);
            sleep(300);
        }
        assertEquals("LOST: redo puts it all back", turned, a.getRotation(), 0.01f);
        assertEquals(big, a.getScale(), 0.01f);
        assertEquals(m.centerY(), main(a::getBounds).centerY(), 2);

        // the steps are still there after the widget was closed
        rig.closeMenu();
        sleep(1500);
        rig.stop();
        rig.start();
        assertEquals(1, rig.things().size());
        rig.drawingOn();        // it always comes up with drawing off, and the tools grey
        steps("4");
        for (int i = 0; i < 4; i++) {
            rig.press(C.UNDO);
            sleep(300);
        }
        assertTrue("LOST: undo after closing and opening it", rig.things().isEmpty());

        // a thing that was undone cannot be picked
        rig.press(C.SELECT);
        rig.closeMenu();
        tapCanvas(start.centerX(), start.centerY());
        sleep(500);
        assertNull("LOST: a thing that is not there cannot be picked", canvas().getSelectedObject());
    }

    @Test @Covers({"O11", "O1", "D1"}) public void undoWords() {
        rig.drawingOn();
        rig.floorAside(true);
        write("Joy");
        tap(byId(R.id.btnDone));
        until("the words land on the screen", 6000, () -> only(TextObject.class) != null);
        sleep(800);
        steps("1");
        rig.press(C.UNDO);
        until("LOST: undo takes back words", 3000, () -> only(TextObject.class) == null);
        rig.press(C.REDO);
        until("LOST: redo puts them back", 3000, () -> only(TextObject.class) != null);
        TextObject t = only(TextObject.class);
        pick(t);
        RectF b = main(t::getBounds);
        tapCanvas(b.centerX(), b.centerY() + b.height() / 2 * t.getScale() + 30);
        until("the editor", 8000, () -> HoverRig.shown(byId(R.id.btnDelete)));
        tap(byId(R.id.btnDelete));
        until("Delete removes the text", 6000, () -> only(TextObject.class) == null);
        sleep(800);
        rig.openMenu();
        rig.open(C.UNDO);
        rig.press(C.UNDO);
        until("LOST: undo brings deleted words back", 3000, () -> only(TextObject.class) != null);

        // with drawing off, the app below has its touches back once the editor closes
        rig.press(C.ANNOTATE);
        until("drawing is off", 3000, () -> !canvas().isEnabled());
        rig.closeMenu();
        rig.app.sendBroadcast(new android.content.Intent("com.fadcam.fadrec.ADD_TEXT").setPackage(rig.app.getPackageName()));
        until("the text editor opens", 8000, () -> HoverRig.shown(byId(R.id.btnDone)));
        type("Low");
        tap(byId(R.id.btnDone));
        until("the words are there", 6000, () -> rig.things().size() == 2);
        sleep(1000);
        rig.floorAside(false);
        int was = rig.fellThrough;
        tapAt(rig.w * 0.3f, rig.h * 0.25f);
        assertEquals("LOST: drawing is off, so the app below gets the touches", was + 1, rig.fellThrough);
    }

    @Test @Covers("O12") public void handlesCatchAFingertip() {
        rig.drawingOn();
        ShapeObject a = square();
        pick(a);
        RectF b = new RectF(main(a::getBounds));
        float off = 20 * rig.dp;
        dragCanvas(b.right + off, b.centerY(), b.right + off + 80, b.centerY(), 0);
        assertTrue("LOST: a finger beside the side handle still catches it: " + a.getScale(), a.getScale() > 1.3f);
        float top = b.centerY() - b.height() / 2 * a.getScale() - 30;
        dragCanvas(b.centerX(), top - off, b.centerX() + 250, b.centerY(), 0);
        assertTrue("LOST: a finger above the top handle still catches it: " + a.getRotation(), a.getRotation() > 60);
        assertEquals("and it stayed where it was", b.centerX(), main(a::getBounds).centerX(), 1);
    }

    @Test @Covers("O9") public void pickWhileDrawing() {
        rig.drawingOn();
        ShapeObject a = square();
        rig.press(C.PEN);
        rig.closeMenu();
        RectF b = new RectF(main(a::getBounds));
        dragCanvas(b.centerX(), b.centerY(), b.centerX(), b.centerY() - rig.h * 0.15f, 800);
        RectF m = new RectF(main(a::getBounds));
        assertTrue("LOST: holding a finger on a thing picks it up to move", b.centerY() - m.centerY() > rig.h * 0.08f);
        assertNull("and no line was drawn", only(PathObject.class));
        if (canvas().isSelectionMode()) {
            tapCanvas(rig.w * 0.15f, rig.h * 0.85f);
            sleep(300);
        }
        tapCanvas(m.centerX(), m.centerY());
        until("a tap on it selects it", 4000, () -> canvas().getSelectedObject() == a);
        assertSame(a, canvas().getSelectedObject());
    }

    @Test @Covers("O10") public void snapGuides() {
        assertTrue("LOST: guides are on at first", canvas().isSnapGuidesEnabled());
        rig.drawingOn();
        rig.press(C.SNAP);
        until("the switch turns the guides off", 3000, () -> !canvas().isSnapGuidesEnabled());
        rig.press(C.SNAP);
        until("and on", 3000, () -> canvas().isSnapGuidesEnabled());
        ShapeObject a = square();
        pick(a);
        RectF b = new RectF(main(a::getBounds));
        // hold its corner near the middle line: a guide shows while the finger is still down
        int[] at = new int[2];
        main(() -> { canvas().getLocationOnScreen(at); return null; });
        long t = android.os.SystemClock.uptimeMillis();
        float x = b.centerX() + at[0], y = b.centerY() + at[1];
        HoverRig.event(t, android.view.MotionEvent.ACTION_DOWN, x, y);
        float dx = canvas().getWidth() / 2f - a.getX(), dy = canvas().getHeight() / 2f - a.getY();
        for (int i = 1; i <= 20; i++) {
            HoverRig.event(t, android.view.MotionEvent.ACTION_MOVE, x + dx * i / 20f, y + dy * i / 20f);
            sleep(16);
        }
        rig.shot("37_snap_guides");
        assertEquals("LOST: the middle pulls", canvas().getWidth() / 2f, a.getX(), 15);
        HoverRig.event(t, android.view.MotionEvent.ACTION_UP, x + dx, y + dy);
        sleep(300);
    }
}
