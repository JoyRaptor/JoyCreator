package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.C;
import static com.fadcam.fadrec.ui.HoverRig.FLOOR;
import static com.fadcam.fadrec.ui.HoverRig.allById;
import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.drag;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.HoverRig.words;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.os.Environment;
import android.view.View;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.fadrec.ui.annotation.AnnotationLayer;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.util.List;

/** The hover widget's contract: layers, pages and projects. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class HoverPanelsTest extends HoverCase {
    private static final int RED = HoverDrawTest.RED;

    // ---- layers

    private void layers() {
        if (!shown(byId(R.id.btnAddLayer))) rig.press(C.LAYERS);
        until("the Layers panel opens", 5000, () -> shown(byId(R.id.btnAddLayer)));
        if (rig.menuOpen()) rig.closeMenu();
    }

    private static int rows() { return allById(R.id.txtLayerName).size(); }

    private AnnotationLayer active() { return main(() -> rig.state().getActivePage().getActiveLayer()); }

    @Test @Covers({"L1", "L10"}) public void layerPanelFloats() {
        rig.drawingOn();
        layers();
        rig.shot("40_layers");
        Rect r = place(byId(R.id.layerPanelDragHandle));
        drag(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY() + rig.h * 0.15f);
        assertTrue("LOST: the panel drags by its grip", place(byId(R.id.layerPanelDragHandle)).top - r.top > rig.h * 0.08f);
        sideTab(R.id.btnMinimizeLayerPanel, R.id.btnAddLayer, "41_layers_side_tab");
        tap(byId(R.id.btnCloseLayerPanel));
        until("it closes", 4000, () -> !shown(byId(R.id.btnAddLayer)));
    }

    /** Shrinks a panel to its side tab, drags the tab to another edge, and opens the panel from it. */
    private void sideTab(int shrink, int inPanel, String picture) {
        tap(byId(shrink));
        until("the panel shrinks to a side tab", 5000, () -> !shown(byId(inPanel)) && shown(byId(R.id.minimizedButtonContainer)));
        rig.shot(picture);
        Rect t = place(byId(R.id.minimizedButtonContainer));
        assertTrue("LOST: the side tab is on an edge: " + t, t.right >= rig.w - 6 * rig.dp || t.left <= 6 * rig.dp);
        drag(t.exactCenterX(), t.exactCenterY(), rig.w * 0.25f, rig.h * 0.35f);
        sleep(600);
        t = place(byId(R.id.minimizedButtonContainer));
        assertTrue("LOST: the side tab snaps to the nearest edge: " + t, t.left <= 6 * rig.dp);
        tap(byId(R.id.minimizedButtonContainer));
        until("the side tab opens the panel again", 5000, () -> shown(byId(inPanel)));
    }

    @Test @Covers({"L2", "L3", "L4", "L5", "D7"}) public void layerSwitches() {
        rig.drawingOn();
        rig.stroke(0.15f, 0.12f, 0.75f, 0.12f);
        String one = main(() -> active().getId());
        rig.openMenu();
        rig.open(C.LAYERS);
        String said = rig.words(C.LAYERS_N);
        layers();
        int n = rows();
        tap(byId(R.id.btnAddLayer));
        until("a layer is added", 4000, () -> rows() == n + 1);
        String two = main(() -> {
            for (AnnotationLayer l : rig.liveLayers()) if (!l.getId().equals(one)) return l.getId();
            return one;
        });
        assertNotEquals("LOST: a new layer", one, two);
        tap(allById(R.id.txtLayerName).get(rowOf(two)));
        until("a tap on the new layer draws there", 4000, () -> active().getId().equals(two));
        tap(byId(R.id.btnCloseLayerPanel));     // it would lie over the eraser
        rig.press(C.ERASER);
        assertNotEquals("LOST: the menu says which layer", said, rig.words(C.LAYERS_N));
        rig.stroke(0.45f, 0.10f, 0.45f, 0.14f);
        assertTrue("LOST: the eraser leaves other layers alone", rig.colourAt(RED, 0.45f, 0.12f));

        layers();
        int row = rowOf(one);
        tap(allById(R.id.txtLayerName).get(row));
        until("a tap on a layer draws there", 4000, () -> active().getId().equals(one));

        tap(allById(R.id.btnVisibility).get(rowOf(one)));
        assertTrue("LOST: a layer hides", rig.colourAt(FLOOR, 0.45f, 0.12f));
        tap(allById(R.id.btnVisibility).get(rowOf(one)));
        assertTrue("LOST: and shows", rig.colourAt(RED, 0.45f, 0.12f));

        tap(allById(R.id.btnLock).get(rowOf(one)));
        assertTrue("LOST: a layer locks", active().isLocked());
        tap(byId(R.id.btnCloseLayerPanel));
        rig.press(C.PEN);
        String locked = rig.words(C.LAYERS_N);
        int things = rig.things().size();
        rig.stroke(0.15f, 0.16f, 0.75f, 0.16f);
        assertEquals("LOST: nothing draws on a locked layer", things, rig.things().size());
        assertTrue("LOST: the menu shows the lock: " + locked, locked.length() > 2);
        layers();
        tap(allById(R.id.btnLock).get(rowOf(one)));
        assertFalse(active().isLocked());

        tap(allById(R.id.btnPin).get(rowOf(one)));
        tap(byId(R.id.btnCloseLayerPanel));
        rig.press(C.HIDE_CANVAS);
        rig.closeMenu();
        assertTrue("LOST: a pinned layer stays when the drawings are hidden", rig.colourAt(RED, 0.45f, 0.12f));
    }

    private int rowOf(String layerId) {
        String name = null;
        for (AnnotationLayer l : main(() -> rig.liveLayers())) if (l.getId().equals(layerId)) name = l.getName();
        List<View> all = allById(R.id.txtLayerName);
        for (int i = 0; i < all.size(); i++) if (words(all.get(i)).equals(name)) return i;
        throw new AssertionError("LOST: the layer has a row: " + name);
    }

    @Test @Covers({"L6", "L7", "L8", "L9"}) public void layerEdits() {
        rig.drawingOn();
        rig.press(C.EXTRA);
        rig.stroke(0.15f, 0.12f, 0.75f, 0.12f);
        layers();
        Rect s = place(byId(R.id.seekOpacity));
        drag(s.right - 12 * rig.dp, s.centerY(), s.left + s.width() * 0.5f, s.centerY());
        float o = active().getOpacity();
        assertTrue("LOST: the see-through slider: " + o, o > 0.35f && o < 0.65f);
        assertFalse("LOST: the drawing gets see-through", rig.colourAt(RED, 0.45f, 0.12f));
        rig.shot("42_layer_see_through");
        // Half see-through looks half see-through (was fault 1: it was applied twice).
        int p = HoverRig.screen().getPixel((int) (0.45f * rig.w), (int) (0.12f * rig.h));
        int half = Math.round(android.graphics.Color.red(FLOOR) + o * (android.graphics.Color.red(RED) - android.graphics.Color.red(FLOOR)));
        assertEquals("at " + o + " the red shows that much", half, android.graphics.Color.red(p), 14);

        tap(byId(R.id.btnRenameLayer));
        rename("My layer");
        until("a layer is renamed", 5000, () -> words(byId(R.id.txtLayerName)).equals("My layer"));

        assertFalse("LOST: the last layer cannot be deleted", shown(byId(R.id.btnDeleteLayer)));
        tap(byId(R.id.btnAddLayer));
        until("two layers", 4000, () -> rows() == 2);
        String top = words(allById(R.id.txtLayerName).get(0));
        Rect from = place(allById(R.id.btnDragHandle).get(0)), to = place(allById(R.id.btnDragHandle).get(1));
        drag(from.exactCenterX(), from.exactCenterY(), to.exactCenterX(), to.exactCenterY() + 6 * rig.dp, 900);
        until("hold and drag changes the order", 4000, () -> !words(allById(R.id.txtLayerName).get(0)).equals(top));

        tap(allById(R.id.btnDeleteLayer).get(0));
        sleep(500);
        if (shown(byId(android.R.id.button1))) tap(byId(android.R.id.button1));
        until("a layer is deleted", 4000, () -> rows() == 1);
        tap(byId(R.id.btnCloseLayerPanel));
        rig.press(C.UNDO);
        until("undo brings the layer back", 4000, () -> main(() -> rig.liveLayers()).size() == 2);
    }

    private void rename(String to) {
        until("the rename box opens", 5000, () -> shown(byId(R.id.inputName)));
        main(() -> { ((EditText) byIdHere(R.id.inputName)).setText(to); return null; });
        rig.shot("43_rename");
        HoverRig.typable("the rename box", byId(R.id.inputName), byId(android.R.id.button1));
        rig.shot("44_rename_typing");
        rig.readable("the rename box");
        tap(byId(android.R.id.button1));
    }

    private static View byIdHere(int id) {
        for (View w : HoverRig.windows()) if (w.findViewById(id) != null) return w.findViewById(id);
        return null;
    }

    // ---- pages

    private static int tabs() { return allById(R.id.txtPageName).size(); }

    private void pages() {
        if (!shown(byId(R.id.btnAddPage))) rig.press(C.PAGES);
        until("the Pages bar opens", 5000, () -> shown(byId(R.id.btnAddPage)));
        if (rig.menuOpen()) rig.closeMenu();
    }

    @Test @Covers({"P1", "P6"}) public void pageBarFloats() {
        rig.drawingOn();
        pages();
        Rect r = place(byId(R.id.pageTabDragHandle));
        float by = r.centerY() < rig.h / 2f ? rig.h * 0.15f : -rig.h * 0.15f;
        drag(r.exactCenterX(), r.exactCenterY(), r.exactCenterX(), r.exactCenterY() + by);
        assertTrue("LOST: the bar drags", Math.abs(place(byId(R.id.pageTabDragHandle)).top - r.top) > rig.h * 0.08f);
        sideTab(R.id.btnMinimizeTabBar, R.id.btnAddPage, "44_pages_side_tab");
        tap(byId(R.id.btnCloseTabBar));
        until("it closes", 4000, () -> !shown(byId(R.id.btnAddPage)));
    }

    @Test @Covers({"P2", "P3", "P4", "P5"}) public void pageEdits() {
        rig.drawingOn();
        rig.stroke(0.15f, 0.35f, 0.75f, 0.35f);
        rig.openMenu();
        rig.open(C.PAGES_N);
        assertEquals("LOST: the menu says which page", "1/1", rig.words(C.PAGES_N));
        pages();
        assertFalse("LOST: the last page cannot be deleted", shown(byId(R.id.btnDeletePage)));
        tap(byId(R.id.btnAddPage));
        until("a page is added", 4000, () -> tabs() == 2);
        rig.shot("45_pages");
        assertEquals("LOST: a new page is empty", 0, rig.things().size());
        assertTrue(rig.colourAt(FLOOR, 0.45f, 0.35f));
        rig.openMenu();
        assertEquals("2/2", rig.words(C.PAGES_N));
        rig.open(C.UNDO_N);
        assertEquals("LOST: each page has its own undo", "0", rig.words(C.UNDO_N));
        rig.closeMenu();
        tap(allById(R.id.txtPageName).get(0));
        until("a tap goes to the page", 4000, () -> rig.things().size() == 1);
        assertTrue("LOST: with its own drawing", rig.colourAt(RED, 0.45f, 0.35f));

        tap(allById(R.id.btnRenamePage).get(0));
        rename("First");
        until("a page is renamed", 5000, () -> words(allById(R.id.txtPageName).get(0)).equals("First"));

        Rect from = place(allById(R.id.btnDragHandle).get(0)), to = place(allById(R.id.txtPageName).get(1));
        drag(from.exactCenterX(), from.exactCenterY(), to.exactCenterX() + 10 * rig.dp, to.exactCenterY(), 900);
        until("hold and drag changes the order", 4000, () -> words(allById(R.id.txtPageName).get(1)).equals("First"));

        tap(allById(R.id.btnDeletePage).get(0));
        sleep(500);
        if (shown(byId(android.R.id.button1))) tap(byId(android.R.id.button1));
        until("a page is deleted", 4000, () -> tabs() == 1);
        assertEquals("First", words(byId(R.id.txtPageName)));
    }

    // ---- projects

    private static File[] saved() {
        File[] f = drawings().listFiles();
        return f == null ? new File[0] : f;
    }

    @Test @Covers({"S8", "J1"}) public void savesByItself() {
        rig.drawingOn();
        rig.stroke(0.15f, 0.2f, 0.75f, 0.2f);
        until("the drawing is saved in Documents/Joy Creator/Screen drawings", 8000, () -> saved().length == 1);
        assertTrue("LOST: named with the date and time: " + saved()[0].getName(), saved()[0].getName().matches("Screen_drawing_\\d{8}_\\d{6}"));
        rig.stop();
        rig.start();
        assertEquals("LOST: the next start has the drawing", 1, rig.things().size());
        assertTrue(rig.colourAt(RED, 0.45f, 0.2f));
        assertEquals("the same project, not a second one", 1, saved().length);
    }

    @Test @Covers("J2") public void nameAndDescription() {
        rig.press(C.PROJECT_ROW);
        until("the name box opens", 8000, () -> shown(byId(R.id.etProjectName)));
        main(() -> {
            ((EditText) byIdHere(R.id.etProjectName)).setText("TEST lesson");
            ((EditText) byIdHere(R.id.etProjectDescription)).setText("Circles");
            return null;
        });
        rig.readable("the project name box");
        rig.shot("50_project_name");
        tap(byId(android.R.id.button1));
        until("the folder follows the name", 6000, () -> new File(drawings(), "TEST_lesson").isDirectory());
        rig.openMenu();
        rig.open(C.PROJECT_NAME);
        until("the menu shows the name", 4000, () -> rig.words(C.PROJECT_NAME).contains("lesson"));
        until("and the description", 4000, () -> rig.words(C.PROJECT_ABOUT).contains("Circles"));
        rig.shot("51_project_named");
    }

    private void list() {
        rig.press(C.PROJECT_LIST);
        until("the project list opens", 6000, () -> shown(byId(R.id.btnNewProject)));
        sleep(500);
    }

    /** Another drawing is opened: the menu shows that one's board and pen, not the last one's. */
    @Test @Covers("J7") public void toolsFollowTheDrawing() {
        rig.drawingOn();
        rig.press(C.BOARD_BLACK);
        rig.press(C.ERASER);
        rig.press(C.THICK);
        until("saved", 8000, () -> saved().length == 1);
        sleep(1500);
        list();
        tap(byId(R.id.btnNewProject));
        until("a new one", 8000, () -> saved().length == 2);
        tools("the new one", R.id.iconBoardNone, R.id.iconPenTool, R.id.iconBoardBlack, R.id.iconEraserTool);
        list();
        tap(allById(R.id.txtProjectName).get(1));
        until("the older one, on its black board", 6000, () -> HoverRig.firstOf(AnnotationView.class).isBlackboardMode());
        tools("the older one", R.id.iconBoardBlack, HoverRig.firstOf(AnnotationView.class).getState().isEraserMode() ? R.id.iconEraserTool
                : R.id.iconPenTool, R.id.iconBoardNone);
    }

    private void tools(String of, int board, int tool, int... off) {
        sleep(500);
        if (rig.fan) return;                // it reads them from the page itself
        assertTrue("LOST: " + of + ": its board shows as chosen", chosen(board));
        assertTrue("LOST: " + of + ": its tool shows as chosen", chosen(tool));
        for (int o : off) assertTrue("LOST: " + of + ": the other is not chosen", !chosen(o));
    }

    private boolean chosen(int icon) {
        android.graphics.drawable.Drawable d = byId(icon).getBackground();
        return d != null && d.getConstantState() == androidx.core.content.ContextCompat.getDrawable(byId(icon).getContext(),
                R.drawable.annotation_tool_selected_bg).getConstantState();
    }

    @Test @Covers({"J3", "J4", "J5"}) public void projectList() {
        rig.drawingOn();
        rig.stroke(0.15f, 0.2f, 0.75f, 0.2f);
        until("saved", 8000, () -> saved().length == 1);
        sleep(1500);
        list();
        tap(byId(R.id.btnNewProject));
        until("a new project starts empty", 8000, () -> saved().length == 2 && rig.things().isEmpty());
        list();
        rig.shot("52_project_list");
        assertEquals("LOST: both are listed", 2, allById(R.id.txtProjectName).size());
        assertTrue("LOST: with a picture, name, description, size and date", shown(byId(R.id.imgProjectThumbnail))
                && shown(byId(R.id.txtProjectDescription)) && shown(byId(R.id.txtProjectMeta)));
        tap(allById(R.id.txtProjectName).get(1));
        until("a tap opens the older one, with its drawing", 6000, () -> rig.things().size() == 1);

        list();
        tap(allById(R.id.btnDeleteProject).get(1));
        until("it asks before deleting", 5000, () -> shown(byId(android.R.id.button1)));
        rig.readable("the delete question");
        rig.shot("53_delete_question");
        assertEquals("nothing is gone before the yes", 2, saved().length);
        tap(byId(android.R.id.button1));
        until("one is deleted", 6000, () -> saved().length == 1);
        sleep(600);
        if (!shown(byId(R.id.btnDeleteAll))) list();
        tap(byId(R.id.btnDeleteAll));
        until("it asks before deleting all", 5000, () -> shown(byId(android.R.id.button1)));
        rig.readable("the delete all question");
        String old = saved()[0].getName();
        tap(byId(android.R.id.button1));
        until("all gone and a fresh one started", 8000, () -> saved().length <= 1 && rig.things().isEmpty()
                && !new File(drawings(), old + "/project.fadrec").exists());
    }

    @Test @Covers("J6") public void oldFadCamProjectsOpen() {
        rig.drawingOn();
        rig.stroke(0.15f, 0.2f, 0.75f, 0.2f);
        until("saved", 8000, () -> saved().length == 1);
        String was = saved()[0].getName();
        rig.stop();
        File old = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "FadRec/Projects/" + was);
        old.getParentFile().mkdirs();
        assertTrue(saved()[0].renameTo(old));
        try {
            rig.start();
            list();
            int at = -1;
            List<View> names = allById(R.id.txtProjectName);
            for (int i = 0; i < names.size(); i++) if (words(names.get(i)).equals(was)) at = i;
            assertTrue("LOST: a project in FadCam's folder is listed: " + was, at >= 0);
            tap(names.get(at));
            until("and opens with its drawing", 6000, () -> rig.things().size() == 1);
        } finally {
            HoverCase.delete(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "FadRec"));
        }
    }
}
