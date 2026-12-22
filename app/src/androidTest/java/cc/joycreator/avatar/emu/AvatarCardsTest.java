package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;

/**
 * Every card of the room opened and photographed (AVA-1 slice 1): a card nobody has looked at is not done. Topps is opened, a part
 * is put in hand for each card (an eye, the mouth, the head, the body), a stance is edited, reshape is switched on, Motion is scrolled
 * through, the joystick and its gestures are opened, the menu, and the two full-screen doors (the pin wizard and the sheet cutter) are
 * shown over the room with a made-up picture. The room must survive each step and a picture is saved: the pictures are the
 * evidence (pictures/cards/*.png in the run's artifact). Since 11-28 it also checks what the lead found in those pictures: the
 * take bar's words show whole, the head's picture shows the drawing, and Perform's chips have room.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarCardsTest {
    private static final String TAG = Emu.TAG;
    private File out;
    private AvatarRoomActivity room;
    private final StringBuilder log = new StringBuilder();
    /** What the checks along the way found wrong (all of them run; the test fails at the end if any did). */
    private final StringBuilder problems = new StringBuilder();

    @Test
    public void everyCardOpensAndIsPhotographed() throws Exception {
        out = Emu.dir("cards");
        Emu.watchMainThread();                                       // (a frozen screen says where it is stuck)
        try {                                                        // a Joy folder, as AvatarSaveTest: the export sheet needs a saved character
            AvatarSendToStudioTest.chooseFolder(Emu.ins().getTargetContext(), out, log);   // (before the turn: sideways, its button is off screen)
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        Emu.turn();
        // started by its intent, not ActivityScenario.launch: launch waits for an idle screen, and on the tablet the room (drawing
        // every frame) never gives one, so the 12-05 tablet run sat 25 minutes in launch and took no picture
        Emu.ins().getTargetContext().startActivity(new android.content.Intent(Emu.ins().getTargetContext(), AvatarRoomActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);         // (not onActivity: it waits for an idle screen)
            TextView[] tabs = (TextView[]) field(room, "stageTabs");
            look = new LookSweep(room.getResources().getDisplayMetrics().density, room.getWindow().getDecorView().getWidth());
            waitForTheStage();

            // Set up: the parts
            stage(tabs, 0);
            Emu.sleep(1200);
            bodyMapWorks();
            part("eyeL", "setup-eye");
            scrollTo(1f);
            shot("setup-eye-lower");
            scrollTo(0f);
            part("mouth", "setup-mouth");
            scrollTo(0.3f);
            shot("setup-mouth-middle");
            scrollTo(1f);
            shot("setup-mouth-lower");
            scrollTo(0f);
            part("head", "setup-head");
            pinNamesApart("setup-head");
            oneNeckDot("setup-head");
            descriptionsAreStudiosSize("setup-head");
            firstDrawingTileShowsTheDrawing();
            headAnglesWork();
            part("browL", "setup-brow");
            part("jaw", "setup-jaw");
            part("nose", "setup-nose");
            shapesWork();
            part("armL", "setup-arm");

            // Arrange: a part, a stance, in front or behind, reshape
            stage(tabs, 1);
            Emu.sleep(1200);
            part("torso", "arrange-body");
            scrollTo(0.5f);
            shot("arrange-body-lower");
            scrollTo(0f);
            part("head", "arrange-head");
            String pose = firstPose();
            if (pose != null) {
                ui(() -> room.editStance(pose));
                Emu.sleep(1200);
                shot("arrange-stance");
                scrollTo(1f);
                shot("arrange-stance-lower");
                scrollTo(0f);
                ui(() -> room.editStance(null));
            }
            part("face", "arrange-face");
            ui(() -> room.reshape(true));
            Emu.sleep(1500);
            shot("arrange-reshape");
            scrollTo(1f);
            shot("arrange-reshape-lower");
            ui(() -> room.reshape(false));

            // Motion: scrolled through
            stage(tabs, 2);
            Emu.sleep(1500);
            shot("motion-top");
            descriptionsAreStudiosSize("motion-top");
            scrollTo(0.4f);
            shot("motion-walk");
            scrollTo(0.8f);
            shot("motion-walk-more");
            scrollTo(1f);
            shot("motion-bottom");

            // Perform: with the joystick open, its gestures, the menu
            ui(() -> room.setStickOpen(true));
            stage(tabs, 3);
            Emu.sleep(1500);
            shot("perform-joystick");
            takeBarWordsShowWhole();
            performChipsHaveRoom();
            holdButtonsOnOneLine();
            performShowsOnlyTheCharacter();
            ui(() -> room.inHand((String) get("inHand")));              // put the part in hand away: its outline hides the picture
            Emu.sleep(800);
            shot("perform-joystick-clear");
            ui(() -> room.openStickGestures());
            Emu.sleep(1000);
            shot("perform-gestures-sheet");
            back();
            Emu.sleep(600);
            // the face's settings sheet. It lives behind the Face settings chip, which shows only while the face is on, and it
            // closes itself at the next paint when the face is off (PerformPanel: "the camera let go"); the 12-05 run opened it in
            // code with the face off, so it shut at once. Now: the face on as the Face chip does (minus the camera, as
            // AvatarCameraTest), then a real tap on the chip.
            ui(() -> ((cc.joycreator.avatar.perform.Inputs) get("inputs")).face(true));
            Emu.sleep(1200);
            View faceChip = shownText(room.getWindow().getDecorView(), room.getString(com.fadcam.R.string.avatar_face_settings));
            if (faceChip != null) tapInSight(faceChip);
            boolean faceShows = waitForWindowText(room.getString(com.fadcam.R.string.avatar_face_sheet), 6000);
            log.append("face sheet: ").append(faceChip == null ? "no Face settings chip with the face on" : faceShows ? "showing" : "not showing").append('\n');
            if (!faceShows) problems.append("the face settings sheet did not open from its chip with the face on\n");
            Emu.sleep(800);                                              // (a bottom sheet slides up slowly on the software GPU)
            ui(() -> {                                                   // a proper sheet: the whole width, so no strip of the room shows beside it
                try {
                    android.app.Dialog dl = (android.app.Dialog) field(field(field(room, "performPanel"), "faceSheet"), "dialog");
                    View sh = dl == null ? null : dl.findViewById(com.google.android.material.R.id.design_bottom_sheet);
                    int sw = room.getWindow().getDecorView().getWidth();
                    if (sh != null) {
                        log.append("face sheet width: ").append(sh.getWidth()).append(" of ").append(sw).append(" px\n");
                        if (sh.getWidth() < sw - Math.round(2 * room.getResources().getDisplayMetrics().density))
                            problems.append("the face sheet is ").append(sh.getWidth()).append(" px wide on a ").append(sw).append(" px screen: the room shows beside it\n");
                    }
                } catch (Exception e) {
                    log.append("(face sheet width not read: ").append(e).append(")\n");
                }
            });
            shot("perform-face-sheet");
            ui(() -> {                                                   // (closed in code: a back key into a sheet still sliding up was refused)
                try {
                    Object dl = field(field(field(room, "performPanel"), "faceSheet"), "dialog");
                    if (dl != null) ((android.app.Dialog) dl).dismiss();
                } catch (Exception e) {
                    log.append("(face sheet not closed: ").append(e).append(")\n");
                }
            });
            Emu.sleep(600);
            ui(() -> ((cc.joycreator.avatar.perform.Inputs) get("inputs")).face(false));
            Emu.sleep(400);
            ui(() -> room.setStickOpen(false));
            ui(() -> call("openMenu"));
            Emu.sleep(1000);
            shot("menu");
            back();
            Emu.sleep(600);
            layersEyesAreStudios();
            takeBarWordsAreOffTheLaneBars();
            holdGoesToSetUp();
            menuDoorsWork();
            parityCards(tabs);

            // the two doors that need a picture, with a made-up one
            Bitmap pic = made();
            ui(() -> call("openPinWizard", pic));
            Emu.sleep(800);
            shot("door-pin-wizard");
            ui(() -> removeLast());
            Emu.sleep(300);
            Bitmap sheetPic = madeSheet();                               // the sheet cutter (look part 2: never photographed before)
            int[] px = new int[sheetPic.getWidth() * sheetPic.getHeight()];
            sheetPic.getPixels(px, 0, sheetPic.getWidth(), 0, 0, sheetPic.getWidth(), sheetPic.getHeight());
            cc.joycreator.avatar.intake.SheetCutter.Sheet sheet = cc.joycreator.avatar.intake.SheetCutter.read(px, sheetPic.getWidth(), sheetPic.getHeight());
            ui(() -> call("openCutter", sheet, sheetPic));
            Emu.sleep(1200);
            shot("door-sheet-cutter");
            ui(() -> removeLast());
            Emu.sleep(300);
            ui(() -> call("openExport"));                                // the export sheet: it saves the character first (the Joy folder above)
            boolean exportShows = waitForWindowText(room.getString(com.fadcam.R.string.ava_export_title), 10_000);
            log.append("export sheet: ").append(exportShows ? "showing" : "not showing").append('\n');
            if (!exportShows) problems.append("the export sheet did not open (the character could not be saved?)\n");
            Emu.sleep(800);
            shot("door-export-sheet");
            back();
            Emu.sleep(600);
            blankDoor();                                             // (last: it puts a different character on the stage)
            assertFalse("the room closed", room.isFinishing());
            Log.i(TAG, "cards\n" + log);
            String lookSaid = look.report();
            Log.i(TAG, "look sweep\n" + (lookSaid.isEmpty() ? "  all on Studio's look\n" : lookSaid));
            String lookOpen = look.openReport();
            if (!lookOpen.isEmpty()) Log.w(TAG, "look sweep, OPEN (not failing yet, see LookSweep.open)\n" + lookOpen);
            if (!lookSaid.isEmpty()) problems.append("Not on Studio's look (").append(look.found.size()).append("):\n").append(lookSaid);
            org.junit.Assert.assertEquals("the cards' checks", "", problems.toString());
        } finally {
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    // ── the menu's Add pictures, One long card per part and Create new avatar (parity rows 39, 40) ──

    /**
     * Hold this pose (parity row 28, as the pilot's {@code stages.hold}): from Perform it freezes the character and goes straight to
     * Set up with the pose held and the Held pose chip showing; the chip lets it go.
     */
    private void holdGoesToSetUp() throws Exception {
        Emu.sleep(500);
        ui(() -> call("toggleHold"));
        Emu.sleep(1200);
        int stageNow = (Integer) get("stageIndex");
        boolean held = get("heldPose") != null;
        View chip = (View) get("heldChip");
        boolean chipShown = chip != null && chip.getVisibility() == View.VISIBLE;
        shot("setup-pose-held");
        log.append("hold: stage ").append(stageNow).append(", held ").append(held).append(", chip ").append(chipShown).append('\n');
        if (stageNow != 0) problems.append("Hold this pose from Perform did not go to Set up (stage ").append(stageNow).append(")\n");
        if (!held || !chipShown) problems.append("Hold this pose: held ").append(held).append(", chip shown ").append(chipShown).append('\n');
        if (held) heldPinsSitOnThePicture();
        ui(() -> call("toggleHold"));
        Emu.sleep(600);
        if (get("heldPose") != null) problems.append("the Held pose chip did not let the pose go\n");
    }

    /**
     * Set up's pins on a held pose sit where the part is drawn, not where it was painted (the pilot's {@code pinsNow} puts every pin
     * through its drawing's matrix). The held pose is pushed 90 px aside so the drawn body is far from its painted place; the body's
     * pins must move with it. On the old code (pins on the rest pose) every pin stayed where it was painted.
     */
    private void heldPinsSitOnThePicture() throws Exception {
        ui(() -> {
            try {
                // a new held pose 90 px aside, not the same one changed in place: a still stage handed the same pose object again
                // draws nothing new (SolverStage.frame, item 43), so an in-place change never reached the picture (12-11)
                cc.joycreator.avatar.solve.Signals s = cc.joycreator.avatar.ui.StageAids.hold((cc.joycreator.avatar.solve.Signals) get("heldPose"));
                s.rootX += 90;
                java.lang.reflect.Field f = room.getClass().getDeclaredField("heldPose");
                f.setAccessible(true);
                f.set(room, s);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        part("torso", "setup-pins-held-pose");
        float[] most = {0, -1, 0};                                     // how far the pins sit from where they were painted; how many; how far from drawn
        ui(() -> {
            try {
                Object layer = get("pins");
                @SuppressWarnings("unchecked")
                List<cc.joycreator.avatar.ui.StageView.Dot> dots = (List<cc.joycreator.avatar.ui.StageView.Dot>) layer.getClass().getMethod("dots").invoke(layer);
                CharacterDoc doc = (CharacterDoc) get("character");
                CharacterDoc.Node head = doc.find((String) get("inHand"));
                most[1] = dots.size();
                for (cc.joycreator.avatar.ui.StageView.Dot d : dots) {
                    if (d.small) continue;
                    float best = Float.MAX_VALUE, drawnOff = Float.MAX_VALUE;
                    List<CharacterDoc.Node> owners = new ArrayList<>(head.kids);
                    owners.add(0, head);
                    for (CharacterDoc.Node k : owners) {
                        org.json.JSONObject pv = k.json.optJSONObject("pivot");
                        if (pv == null) continue;
                        float px = (float) pv.optDouble("x"), py = (float) pv.optDouble("y");
                        best = Math.min(best, (float) Math.hypot(d.x - px, d.y - py));
                        double[] m = room.matrix(k.id);
                        if (m != null) drawnOff = Math.min(drawnOff, (float) Math.hypot(d.x - (m[0] * px + m[2] * py + m[4]), d.y - (m[1] * px + m[3] * py + m[5])));
                    }
                    if (best != Float.MAX_VALUE) { most[0] = Math.max(most[0], best); most[2] = drawnOff; break; }
                }
                Object s = get("heldPose");                                // (what the stage was given, for the log)
                log.append("      held rootX ").append(s == null ? "none" : String.valueOf(s.getClass().getField("rootX").getDouble(s)));
                double[] m = room.matrix(head.id);
                log.append(", matrix of ").append(head.id).append(' ').append(m == null ? "none" : java.util.Arrays.toString(m)).append('\n');
                for (cc.joycreator.avatar.ui.StageView.Dot d : dots) log.append("      dot ").append(d.label).append(' ').append(d.x).append(',').append(d.y).append('\n');
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        log.append("held pins: ").append((int) most[1]).append(" dots, the turning pin ").append(most[0]).append(" px from where painted, ").append(most[2]).append(" from where drawn\n");
        if (most[1] < 1) problems.append("held pose: the body in hand shows no pins\n");
        else if (most[0] < 45 || most[2] > 3) problems.append("held pose: the body's turning pin is ").append(most[0]).append(" px from where it was painted and ").append(most[2]).append(" from where it is drawn (the pose is 90 px aside)\n");
    }

    /** The view inside {@code v} whose content description starts with {@code text}, or null. */
    private static View withDescription(View v, String text) {
        CharSequence cd = v.getContentDescription();
        if (cd != null && cd.toString().startsWith(text)) return v;
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View t = withDescription(((ViewGroup) v).getChildAt(i), text);
                if (t != null) return t;
            }
        return null;
    }

    /** How many drawings the part in hand holds. */
    private int kidsInHand() throws Exception {
        int[] n = {-1};
        ui(() -> {
            CharacterDoc d = (CharacterDoc) get("character");
            CharacterDoc.Node h = d.find((String) get("inHand"));
            n[0] = h == null ? -1 : h.kids.size();
        });
        return n[0];
    }

    private void undoOnce() {
        ui(() -> {
            try {
                Object edit = field(room, "edit");
                edit.getClass().getMethod("undo").invoke(edit);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    /**
     * Set up's head angles (parity row 6, the pilot's headCard): the head's card shows "Its angles" with the pad; Copy this angle adds
     * one drawing to the head as ONE undo step; Tip the whole angle tips the angle on show (one step); Mirror / Remove are photographed.
     * On the old code there is no "Its angles" and nothing is copied.
     */
    private void headAnglesWork() throws Exception {
        View parts = (View) get("parts");
        TextView lab = withText(parts, "Its angles");
        if (lab == null) {
            problems.append("the head's Set up card has no Its angles pad\n");
            return;
        }
        ui(() -> {
            ScrollView sv = findScroll((View) get("panelBody"));
            if (sv != null) {
                int[] a = new int[2], b = new int[2];
                lab.getLocationOnScreen(a);
                sv.getLocationOnScreen(b);
                sv.scrollBy(0, a[1] - b[1] - 20);
            }
        });
        Emu.sleep(600);
        shot("setup-head-angles");
        int before = kidsInHand();
        ui(() -> {
            TextView copy = withText(parts, "Copy this angle");
            if (copy != null) copy.performClick();
        });
        Emu.sleep(1200);
        int after = kidsInHand();
        ui(() -> {
            TextView l2 = withText((View) get("parts"), "Its angles");
            ScrollView sv = findScroll((View) get("panelBody"));
            if (l2 != null && sv != null) {
                int[] a = new int[2], b = new int[2];
                l2.getLocationOnScreen(a);
                sv.getLocationOnScreen(b);
                sv.scrollBy(0, a[1] - b[1] - 20);
            }
        });
        Emu.sleep(600);
        shot("setup-head-angle-copied");
        undoOnce();
        Emu.sleep(800);
        int undone = kidsInHand();
        log.append("head angles: ").append(before).append(" -> copy ").append(after).append(" -> undo ").append(undone).append('\n');
        if (after != before + 1) problems.append("Copy this angle: the head went from ").append(before).append(" to ").append(after).append(" drawings\n");
        if (undone != before) problems.append("Copy this angle: one undo left ").append(undone).append(" drawings, not ").append(before).append('\n');
        ui(() -> {
            View tip = withDescription((View) get("parts"), "Tip the whole angle");
            android.widget.SeekBar sb = tip instanceof ViewGroup ? findSeek((ViewGroup) tip) : null;
            if (sb == null) return;
            float x = sb.getPaddingLeft() + (sb.getWidth() - sb.getPaddingLeft() - sb.getPaddingRight()) * 0.75f, y = sb.getHeight() / 2f;   // +30 degrees
            long t = android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent dn = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
            android.view.MotionEvent upE = android.view.MotionEvent.obtain(t, t + 50, android.view.MotionEvent.ACTION_UP, x, y, 0);
            sb.dispatchTouchEvent(dn);
            sb.dispatchTouchEvent(upE);                                  // a tap on the track: start, move there, stop (the commit)
            dn.recycle();
            upE.recycle();
        });
        Emu.sleep(1000);
        double[] rot = {Double.NaN};
        ui(() -> {
            CharacterDoc d = (CharacterDoc) get("character");
            CharacterDoc.Node h = d.find((String) get("inHand"));
            for (CharacterDoc.Node k : h.kids) if (k.json.has("rot") && k.json.optDouble("rot") != 0) rot[0] = k.json.optDouble("rot");
        });
        shot("setup-head-angle-tipped");
        log.append("head angles: tipped ").append(rot[0]).append('\n');
        if (!(Math.abs(rot[0] - 30) < 1.5)) problems.append("Tip the whole angle: no angle tipped 30 degrees (").append(rot[0]).append(")\n");
        undoOnce();
        Emu.sleep(600);
    }

    private static View firstOf(View v, Class<?> type) {
        if (type.isInstance(v) && v.isShown()) return v;
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = firstOf(((ViewGroup) v).getChildAt(i), type);
                if (f != null) return f;
            }
        return null;
    }

    private String roleInHand() throws Exception {
        String[] r = {null};
        ui(() -> {
            CharacterDoc d = (CharacterDoc) get("character");
            String id = (String) get("inHand");
            CharacterDoc.Node h = id == null ? null : d.find(id);
            r[0] = h == null ? null : h.role;
        });
        return r[0];
    }

    /**
     * The labelled body map and its path tabs (parity row 24, the pilot's bodyMap and crumbs): a tap on the map's left arm (on YOUR right)
     * puts the left arm in hand; the path then reads the character and Left arm; a tap on the character's tab puts the part away. On the
     * old code there is no map (the card had a row of chips).
     */
    private void bodyMapWorks() throws Exception {
        View parts = (View) get("parts");
        View map = firstOf(room.findViewById(android.R.id.content), cc.joycreator.avatar.ui.BodyMap.class);     // (in the panel's head)
        if (map == null) {
            problems.append("Set up has no body map\n");
            return;
        }
        // the shipped Topps stands on all fours (settings.map "four", TOPPS-1): his map is side on, and the arm is the front left leg
        org.json.JSONObject st = ((CharacterDoc) get("character")).json.optJSONObject("settings");
        boolean four = st != null && "four".equals(st.optString("map"));
        int armName = four ? com.fadcam.R.string.avatar_map_front_left : com.fadcam.R.string.avatar_map_arm_left;
        ui(() -> {
            float x = (four ? 48f : 74.5f) * map.getWidth() / 104f, y = (four ? 90f : 63f) * map.getHeight() / 124f;     // the middle of the left arm's line
            long t = android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent dn = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
            android.view.MotionEvent upE = android.view.MotionEvent.obtain(t, t + 40, android.view.MotionEvent.ACTION_UP, x, y, 0);
            map.dispatchTouchEvent(dn);
            map.dispatchTouchEvent(upE);
            dn.recycle();
            upE.recycle();
        });
        Emu.sleep(1200);
        String role = roleInHand();
        // the path is MapHeader's slanted tabs in the panel's head (ba88364fc, parity items 17-18, the pilot's crumbs), not words on the
        // card: each tab is a clickable row (picture + name) described "<name>: where you are" / "Back out to <name>"
        boolean[] tabSeen = {false};
        ui(() -> {
            View here = withDescription(room.findViewById(android.R.id.content), room.getString(com.fadcam.R.string.avatar_hover_path_here, room.getString(armName)));
            tabSeen[0] = here != null && here.isShown();
        });
        boolean tab = tabSeen[0];
        shot("setup-body-map");
        CharacterDoc doc = (CharacterDoc) get("character");
        String cname = doc.name;
        ui(() -> {                                                   // the character's own tab: back out to the whole character
            View t = withDescription(room.findViewById(android.R.id.content), room.getString(com.fadcam.R.string.avatar_hover_path_back, cname));
            if (t != null && t.isShown()) t.performClick();
            else log.append("(no shown path tab backs out to ").append(cname).append(")\n");
        });
        Emu.sleep(1000);                                             // (the deeper tabs fold away, .15 s, then the character is chosen)
        String after = roleInHand();
        shot("setup-body-map-character");
        log.append("body map: tapped the left arm -> ").append(role).append(", path tab Left arm ").append(tab).append(", the character's tab -> ").append(after).append('\n');
        if (!"armL".equals(role)) problems.append("the body map's left arm put ").append(role).append(" in hand\n");
        if (!tab) problems.append("the path tabs do not show " + room.getString(armName) + "\n");
        if (after != null) problems.append("the character's path tab left ").append(after).append(" in hand\n");
    }

    /** Scrolls the card so the line {@code text} is near its top; false when the card has no such line. */
    private boolean scrollToText(String text) throws Exception {
        boolean[] found = {false};
        ui(() -> {
            TextView l = withText((View) get("parts"), text);
            ScrollView sv = findScroll((View) get("panelBody"));
            if (l == null || sv == null) return;
            found[0] = true;
            int[] a = new int[2], b = new int[2];
            l.getLocationOnScreen(a);
            sv.getLocationOnScreen(b);
            sv.scrollBy(0, a[1] - b[1] - 20);
        });
        Emu.sleep(600);
        return found[0];
    }

    private void click(String text) {
        ui(() -> {
            TextView t = withText((View) get("parts"), text);
            if (t != null && t.isClickable()) t.performClick();
            else if (t != null && t.getParent() instanceof View) ((View) t.getParent()).performClick();     // (a tick box: the row takes the tap)
            else log.append("(no ").append(text).append(" to tap)\n");
        });
    }

    // ── built PARITY rows with no card of their own (look part 2): each photographed under its row's number ──

    /** What each parity step found on screen (read by a person with the pictures; the status column follows it). */
    private final StringBuilder parity = new StringBuilder();

    /**
     * Rows 4, 5, 13, 15, 17, 27, 30, 32, 34, 37, 38 of tasks/avatar/PARITY.md: built, but no card step had photographed them. Each
     * is scrolled into sight and saved as parity-NN-*.png, and the pilot's words for it are looked for on the card (logged, not
     * failing: Topps may not have the part a row needs). The look sweep runs on every one of these pictures.
     */
    private void parityCards(TextView[] tabs) throws Exception {
        stage(tabs, 0);
        Emu.sleep(1000);
        part("mouth", "parity-04-mouth");                           // row 4: the mouth's shapes, This is the sound, Try a sound
        toText("This is the sound");
        shot("parity-04-mouth-sound");
        has(4, "This is the sound", "Try a sound", "How it talks");
        part("browL", "parity-05-brow");                             // row 5: Lift, Drops, the face stretches, Depth
        toText("Lift");
        shot("parity-05-brow-lift");
        has(5, "Lift");
        part("jaw", "parity-05-jaw");
        toText("Drops");
        shot("parity-05-jaw-drops");
        has(5, "Drops");
        part("nose", "parity-05-nose");
        toText("Depth");
        shot("parity-05-nose-depth");
        has(5, "Depth");

        stage(tabs, 2);                                              // Motion
        Emu.sleep(1200);
        part("torso", "parity-13-motion-body");                      // row 13: ground and walking
        toText("Stride");
        shot("parity-13-walking");
        has(13, "Stride", "Jumps", "Drops to all fours");
        toText("Which way it faces");                                // row 32: which way it faces
        shot("parity-32-facing");
        has(32, "Drawn facing left", "Drawn facing right", "Turn around by itself");
        toText("Add a follow");                                      // row 17: follows
        shot("parity-17-follows");
        has(17, "Add a follow");
        View add = shownText((View) get("panelBody"), "Add a follow");
        if (add != null) {
            Emu.tap(add);
            boolean pick = waitForWindowText(room.getString(com.fadcam.R.string.avatar_follow_how), 4000);
            parity.append("row 17: the follow picker ").append(pick ? "opened" : "did NOT open").append('\n');
            Emu.sleep(500);
            shot("parity-17-follow-pick");
            back();
            Emu.sleep(600);
        }
        String swinger = idOfRole("tail") != null ? "tail" : "armL";  // row 30: make it move by itself
        part(swinger, "parity-30-" + swinger);
        toText("Make it move by itself");
        shot("parity-30-swing-offer");
        View bendy = shownText((View) get("panelBody"), "Bendy");
        if (bendy != null && shownText((View) get("panelBody"), "Make it move by itself") != null) {
            Emu.tap(bendy);
            Emu.sleep(1200);
            toText("Springiness");
            shot("parity-30-swing-made");
            has(30, "Springiness", "Settle", "Rattle room");
            undoOnce();                                              // (the test's swing taken back: one step)
            Emu.sleep(600);
        }

        // row 27: a coach line per stage. Since 5a46175a5 (12-05, audit item 7) the line is the room's frosted pill (hintPill, its
        // words chosen per stage and part by StageHint), not the StageView's own hintText, which now only carries the plain
        // "Standing." of the rest pose (it read that on all four stages). The pill must show on each stage, with its own words.
        String[] hints = new String[4];
        for (int i = 0; i < 4; i++) {
            stage(tabs, i);
            Emu.sleep(600);
            int k = i;
            ui(() -> {
                TextView pill = (TextView) get("hintPill");
                hints[k] = pill == null ? "(no coach pill)" : !pill.isShown() ? "(coach pill hidden)" : pill.getText().toString();
            });
        }
        shot("parity-27-hint-perform");
        java.util.Set<String> distinct = new java.util.HashSet<>(java.util.Arrays.asList(hints));
        parity.append("row 27: hints ").append(java.util.Arrays.toString(hints)).append(distinct.size() == 4 ? " (four lines)" : " (NOT four different lines)").append('\n');
        if (distinct.size() != 4) problems.append("the stage's coach line is not one per stage: ").append(java.util.Arrays.toString(hints)).append('\n');

        // Perform (the last stage chosen above)
        toText(room.getString(com.fadcam.R.string.avatar_voice_file));      // row 34: Voice file
        shot("parity-34-voice-file");
        has(34, room.getString(com.fadcam.R.string.avatar_voice_file));
        toText(room.getString(com.fadcam.R.string.avatar_moods));          // row 37: Mood and Weather with its readout
        shot("parity-37-mood");
        has(37, room.getString(com.fadcam.R.string.avatar_moods), room.getString(com.fadcam.R.string.avatar_breeze));
        View walk = shownText((View) get("panelBody"), room.getString(com.fadcam.R.string.avatar_walk_settings));
        if (walk != null) {                                                 // row 15: the walk settings under the pads
            tapInSight(walk);
            Emu.sleep(1000);
            toText("Stride");
            shot("parity-15-walk-settings");
            has(15, "Stride");
            walk = shownText((View) get("panelBody"), room.getString(com.fadcam.R.string.avatar_walk_settings));
            if (walk != null) tapInSight(walk);
            Emu.sleep(600);
        } else parity.append("row 15: no Walk settings chip\n");
        Log.i(TAG, "parity cards\n" + parity);
    }

    /** Logs which of the pilot's words for a row the card shows now. */
    private void has(int row, String... words) {
        StringBuilder b = new StringBuilder("row " + row + ":");
        for (String w : words) b.append(' ').append(shownText((View) get("panelBody"), w) != null || startsWithShown(w) ? "has" : "MISSING").append(" \"").append(w).append('"');
        parity.append(b).append('\n');
    }

    private boolean startsWithShown(String w) {
        boolean[] hit = {false};
        Emu.ins().runOnMainSync(() -> hit[0] = startsIn((View) get("panelBody"), w) != null);
        return hit[0];
    }

    private static View startsIn(View v, String w) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().startsWith(w)) return v;
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View t = startsIn(((ViewGroup) v).getChildAt(i), w);
                if (t != null) return t;
            }
        return null;
    }

    /** Scrolls the card so the first view whose words start with {@code w} sits near its top (logged when there is none). */
    private void toText(String w) {
        ui(() -> {
            View panelBody = (View) get("panelBody");
            ScrollView sv = findScroll(panelBody);
            View t = sv == null ? null : startsIn(sv, w);
            if (t == null) {
                log.append("(nothing on the card says \"").append(w).append("\")\n");
                return;
            }
            int top = 0;
            for (View v = t; v != null && v != sv; v = v.getParent() instanceof View ? (View) v.getParent() : null) top += v.getTop();
            sv.scrollTo(0, Math.max(0, top - Math.round(24 * room.getResources().getDisplayMetrics().density)));
        });
        Emu.sleep(500);
    }

    private org.json.JSONObject inHandJson() throws Exception {
        org.json.JSONObject[] j = {null};
        ui(() -> {
            CharacterDoc d = (CharacterDoc) get("character");
            CharacterDoc.Node h = d.find((String) get("inHand"));
            j[0] = h == null ? null : h.json;
        });
        return j[0];
    }

    /**
     * Set up's Shapes (parity row 16, the pilot's shapesSection): the body (no pins) offers Add pins around it, which gives nine pins as ONE
     * undo step; the face's "Talking" shape is posed (its pins on the picture, How far and Bouncy shown); Bouncy is one undo step; Done posing
     * puts the Set up pins back. On the old code there is no Shapes section.
     */
    private void shapesWork() throws Exception {
        part("torso", "setup-body-for-shapes");
        if (!scrollToText("Shapes")) {
            problems.append("the body's Set up card has no Shapes section\n");
            return;
        }
        shot("setup-shapes-none");
        click("Add pins around it");
        Emu.sleep(900);
        org.json.JSONObject j = inHandJson();
        int pins = j == null || j.optJSONObject("mesh") == null ? 0 : j.optJSONObject("mesh").optJSONArray("pins").length();
        scrollToText("Shapes");
        shot("setup-shapes-pins-added");
        undoOnce();
        Emu.sleep(700);
        j = inHandJson();
        boolean gone = j == null || j.optJSONObject("mesh") == null || j.optJSONObject("mesh").optJSONArray("pins") == null || j.optJSONObject("mesh").optJSONArray("pins").length() == 0;
        log.append("shapes: pins around it ").append(pins).append(", undone ").append(gone).append('\n');
        if (pins != 9 || !gone) problems.append("Add pins around it: ").append(pins).append(" pins (9 wanted), one undo took them away: ").append(gone).append('\n');

        part("face", "setup-face-for-shapes");
        if (!scrollToText("Shapes")) {
            problems.append("the face's Set up card has no Shapes section\n");
            return;
        }
        click("Talking");
        Emu.sleep(1000);
        Object posing = null;
        try {
            posing = room.getClass().getMethod("posingShape").invoke(room);
        } catch (Exception e) {
            log.append("(posingShape: ").append(e).append(")\n");
        }
        boolean howFar = withText((View) get("parts"), "How far") != null;
        scrollToText("Shapes");
        shot("setup-shape-posing");
        click("Bouncy");
        Emu.sleep(800);
        j = inHandJson();
        boolean bouncy = false;
        for (int i = 0; j != null && j.optJSONArray("shapes") != null && i < j.optJSONArray("shapes").length(); i++)
            if ("Talking".equals(j.optJSONArray("shapes").optJSONObject(i).optString("name"))) bouncy = j.optJSONArray("shapes").optJSONObject(i).optBoolean("bounce");
        undoOnce();
        Emu.sleep(600);
        click("Done posing");
        Emu.sleep(600);
        Object after = null;
        try {
            after = room.getClass().getMethod("posingShape").invoke(room);
        } catch (Exception e) {
            log.append("(posingShape: ").append(e).append(")\n");
        }
        log.append("shapes: posing ").append(posing).append(", How far shown ").append(howFar).append(", bouncy ").append(bouncy).append(", after Done ").append(after).append('\n');
        if (posing == null || !howFar) problems.append("Talking: tapping it did not pose it (posing ").append(posing).append(", How far shown ").append(howFar).append(")\n");
        if (!bouncy) problems.append("Bouncy did not make the Talking shape bouncy\n");
        if (after != null) problems.append("Done posing left the shape posed\n");
    }

    private static android.widget.SeekBar findSeek(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View k = g.getChildAt(i);
            if (k instanceof android.widget.SeekBar) return (android.widget.SeekBar) k;
            if (k instanceof ViewGroup) {
                android.widget.SeekBar s = findSeek((ViewGroup) k);
                if (s != null) return s;
            }
        }
        return null;
    }

    /** How many drawings sit in the character's Extras group now. */
    private int extrasCount() throws Exception {
        int[] n = {-1};
        ui(() -> {
            CharacterDoc d = (CharacterDoc) get("character");
            d.walk((q, depth, p) -> {
                if ("Extras".equals(q.name)) n[0] = q.kids.size();
            });
        });
        return Math.max(0, n[0]);                                 // (a character with no Extras group yet has none)
    }

    private java.util.ArrayList<android.net.Uri> madeFiles(int n) throws Exception {
        java.util.ArrayList<android.net.Uri> l = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            Bitmap b = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888);
            b.eraseColor(i == 0 ? 0xFFCC3344 : 0xFF3399DD);
            File f = new File(room.getCacheDir(), "added-" + i + ".png");
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
            l.add(android.net.Uri.fromFile(f));
        }
        return l;
    }

    /**
     * Add pictures brings two made-up files into the open character as ONE undo step (planted fault {@code rest}: the pictures are never
     * handed over, so nothing comes in); One long card per part puts Motion's card (its "Breathing and blinking") on Set up, and off puts it away.
     */
    private void menuDoorsWork() throws Exception {
        int before = extrasCount();
        if (!"rest".equals(Emu.fault())) {
            java.util.ArrayList<android.net.Uri> files = madeFiles(2);
            ui(() -> call("addPicturesDoor", files));
        }
        long end = android.os.SystemClock.uptimeMillis() + 8000;
        while (extrasCount() < before + 2 && android.os.SystemClock.uptimeMillis() < end) Emu.sleep(300);
        int after = extrasCount();
        log.append("add pictures: ").append(before).append(" -> ").append(after).append('\n');
        if (after != before + 2) problems.append("Add pictures: two pictures did not come into Extras (").append(before).append(" -> ").append(after).append(")\n");
        ui(() -> {
            try {
                Object edit = field(room, "edit");
                edit.getClass().getMethod("undo").invoke(edit);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        Emu.sleep(400);
        int undone = extrasCount();
        if (undone != before) problems.append("Add pictures: one undo press left ").append(undone).append(" in Extras, not ").append(before).append('\n');

        TextView[] tabs = (TextView[]) field(room, "stageTabs");
        stage(tabs, 0);
        Emu.sleep(1000);
        ui(() -> call("setLayersShown", false));                  // (Add pictures left the Layers list up: the Parts card is the one to photograph)
        Emu.sleep(600);
        part("torso", "setup-torso-for-long-card");               // a part must be in hand for its cards
        String word = "Breathing and blinking";
        View parts = (View) get("parts");
        boolean offBefore = withText(parts, word) == null;
        ui(() -> room.setLongCard(true));
        Emu.sleep(800);
        boolean onNow = withText(parts, word) != null;
        scrollTo(1f);
        shot("setup-long-card-bottom");
        ui(() -> room.setLongCard(false));
        Emu.sleep(600);
        boolean offAgain = withText(parts, word) == null;
        log.append("long card: off ").append(offBefore).append(", on ").append(onNow).append(", off again ").append(offAgain).append('\n');
        if (!offBefore || !onNow || !offAgain) problems.append("One long card: Motion's card on Set up should be off, on, off (was ").append(offBefore).append(", ").append(onNow).append(", ").append(offAgain).append(")\n");
        ui(() -> call("openMenu"));
        Emu.sleep(1200);
        shot("door-menu-doors");
        if (Emu.find("Create new avatar", 3000) == null) problems.append("the menu has no Create new avatar card\n");
        if (Emu.find("Add pictures", 3000) == null) problems.append("the menu has no Add pictures row\n");
        back();
        Emu.sleep(500);
    }

    /** Create new avatar: a blank page on the stage, then pictures into it land on a grid and the page grows. */
    private void blankDoor() throws Exception {
        ui(() -> room.newBlank());
        Emu.sleep(1500);
        CharacterDoc d = (CharacterDoc) get("character");
        boolean[] art = {false};
        ui(() -> d.walk((q, depth, p) -> {
            if ("art".equals(q.type)) art[0] = true;
        }));
        shot("door-blank-new");
        if (art[0] || !"New character".equals(d.name)) problems.append("Create new avatar: not a blank character (art ").append(art[0]).append(", name ").append(d.name).append(")\n");
        ui(() -> call("addPicturesDoor", madeFiles0()));
        long end = android.os.SystemClock.uptimeMillis() + 8000;
        while (extrasCount() < 2 && android.os.SystemClock.uptimeMillis() < end) Emu.sleep(300);
        Emu.sleep(800);
        shot("door-blank-pictures");
        if (extrasCount() != 2) problems.append("Add pictures into a blank page: ").append(extrasCount()).append(" in Extras, not 2\n");
    }

    private java.util.ArrayList<android.net.Uri> madeFiles0() {
        try {
            return madeFiles(2);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ── helpers ───────────────────────────────────────────────────────────────────────────────────

    /**
     * The head's drawing shows on its card as that drawing, not a blank box (the lead, 11-28: setup-head showed a white box, the
     * drawing's first piece, its upper lid): at most half of what the picture draws is near white. Since 5ade9c5d1 (12-06, audit items
     * 22-25, the pilot's headCard) the head's card has no "Its drawings" strip, its drawings are the angle pad's dots; the head's
     * picture on its card is now its path tab's (MapHeader, Thumbs.ofDrawing as the strip's tiles were), so that is the one read.
     */
    private void firstDrawingTileShowsTheDrawing() throws Exception {
        String[] said = {null};
        double[] white = {-1};
        Emu.ins().runOnMainSync(() -> {
            try {
                View here = withDescription(room.findViewById(android.R.id.content), room.getString(com.fadcam.R.string.avatar_hover_path_here, room.getString(com.fadcam.R.string.avatar_map_head)));
                android.widget.ImageView iv = here instanceof ViewGroup && here.isShown() ? (android.widget.ImageView) firstOf(here, android.widget.ImageView.class) : null;
                if (iv == null) {
                    said[0] = "no picture on the head's path tab";
                    return;
                }
                android.graphics.drawable.Drawable d = iv.getDrawable();
                if (!(d instanceof android.graphics.drawable.BitmapDrawable)) {
                    said[0] = "the first tile has no picture";
                    return;
                }
                Bitmap b = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
                int shown = 0, near = 0;
                for (int y = 0; y < b.getHeight(); y++)
                    for (int x = 0; x < b.getWidth(); x++) {
                        int c = b.getPixel(x, y);
                        if ((c >>> 24) < 128) continue;
                        shown++;
                        if (((c >> 16) & 255) > 220 && ((c >> 8) & 255) > 220 && (c & 255) > 220) near++;
                    }
                white[0] = shown == 0 ? 1 : near / (double) shown;
                said[0] = b.getWidth() + " x " + b.getHeight() + ", " + shown + " pixels shown, " + Math.round(white[0] * 100) + "% near white";
            } catch (Exception e) {
                said[0] = "(could not read the tile: " + e + ")";
            }
        });
        log.append("head's picture: ").append(said[0]).append('\n');
        if (white[0] < 0 || white[0] > 0.5) problems.append("the head's first drawing shows a blank box: ").append(said[0]).append('\n');
    }

    /**
     * Perform with the joystick open (the lead, 11-28): Mic, Face and the joystick's chip no longer squeeze against the stick pad
     * (none of them reaches within 4 dp of it), and Walk settings is not alone on a row of its own: in their row, or (since 12-05)
     * under its own Walking / Floating title.
     */
    private void performChipsHaveRoom() throws Exception {
        StringBuilder wrong = new StringBuilder();
        Emu.ins().runOnMainSync(() -> {
            try {
                Object panel = field(room, "performPanel");
                View mic = (View) field(panel, "micChip"), pad = (View) field(panel, "stickPad");
                if (pad == null) {
                    wrong.append("the stick pad is not open");
                    return;
                }
                android.graphics.Rect pr = onScreen(pad);
                pr.inset(-Math.round(4 * room.getResources().getDisplayMetrics().density), 0);
                ViewGroup chips = (ViewGroup) mic.getParent();
                for (int i = 0; i < chips.getChildCount(); i++) {
                    View ch = chips.getChildAt(i);
                    if (ch.getVisibility() == View.VISIBLE && android.graphics.Rect.intersects(onScreen(ch), pr))
                        wrong.append(" a chip (").append(ch.getContentDescription()).append(") squeezes against the stick pad;");
                }
                // Walk settings: since 295513269 (12-05, audit items 30-33, "sections in the pilot's order") it is its own section, the
                // chip under the Walking / Floating title (PARITY row 15: the pilot's "Walking / Floating label and the walk settings"),
                // not in the Mic row. What the lead saw on 11-28 was the chip alone on a row with no title: that still fails.
                TextView walk = withText((View) panel, room.getString(com.fadcam.R.string.avatar_walk_settings));
                if (walk != null && walk.getParent() != chips) {
                    ViewGroup row = (ViewGroup) walk.getParent();
                    ViewGroup col = row.getParent() instanceof ViewGroup ? (ViewGroup) row.getParent() : null;
                    int at = col == null ? -1 : col.indexOfChild(row);
                    View title = at > 0 ? col.getChildAt(at - 1) : null;
                    boolean titled = title instanceof TextView && title.getVisibility() == View.VISIBLE
                            && (room.getString(com.fadcam.R.string.avatar_walking).contentEquals(((TextView) title).getText())
                            || room.getString(com.fadcam.R.string.avatar_floating).contentEquals(((TextView) title).getText()));
                    if (!titled) wrong.append(" Walk settings is on a row of its own, under no Walking title;");
                }
            } catch (Exception e) {
                wrong.append("(could not read Perform: ").append(e).append(')');
            }
        });
        log.append("perform chips: ").append(wrong.length() == 0 ? "room" : wrong).append('\n');
        if (wrong.length() > 0) problems.append("Perform is crowded:").append(wrong).append('\n');
    }

    /**
     * Perform shows only the character (the lead, 11-28: a cyan box and Spotlight sat round Topps' face, the head left in hand from
     * Set up; everything else dimmed, the face not): the stage does not draw the part in hand in Perform, and the mood row, which
     * scrolls sideways, fades at its edge instead of cutting a word ("Chee", "Sad").
     */
    private void performShowsOnlyTheCharacter() throws Exception {
        StringBuilder wrong = new StringBuilder();
        Emu.ins().runOnMainSync(() -> {
            try {
                Object stage = field(room, "stage");
                boolean shown = true;                                    // (a stage that has no such switch draws it)
                try {
                    shown = (Boolean) field(stage, "selectionShown");
                } catch (NoSuchFieldException none) {
                }
                if (field(room, "inHand") == null) wrong.append(" no part was in hand to check with;");
                else if (shown) wrong.append(" the part in hand is drawn in Perform;");
                TextView neutral = withText((View) field(room, "performPanel"), "Neutral");
                android.view.ViewParent row = neutral == null ? null : neutral.getParent();
                android.view.ViewParent scroller = row == null ? null : row.getParent();
                if (!(scroller instanceof android.widget.HorizontalScrollView)) wrong.append(" no mood row;");
                else if (!((android.widget.HorizontalScrollView) scroller).isHorizontalFadingEdgeEnabled())
                    wrong.append(" the mood row is cut off at its edge, not faded;");
            } catch (Exception e) {
                wrong.append(" (could not read Perform: ").append(e).append(')');
            }
        });
        log.append("perform clean: ").append(wrong.length() == 0 ? "ok" : wrong).append('\n');
        if (wrong.length() > 0) problems.append("Perform is not clean:").append(wrong).append('\n');
    }

    /**
     * The cards' running description text is Studio's description size, 12 sp ({@code SheetKit.DESC_SP}), not 13 (AVA look, sizes
     * card by card): no sentence-length text on the card is drawn at 13 sp.
     */
    private void descriptionsAreStudiosSize(String card) throws Exception {
        StringBuilder wrong = new StringBuilder();
        Emu.ins().runOnMainSync(() -> {
            try {
                float sp = room.getResources().getDisplayMetrics().scaledDensity;
                scanSizes((View) field(room, "panelBody"), sp, wrong);
            } catch (Exception e) {
                wrong.append(" (could not read the card: ").append(e).append(')');
            }
        });
        log.append("sizes ").append(card).append(": ").append(wrong.length() == 0 ? "ok" : wrong).append('\n');
        if (wrong.length() > 0) problems.append("Description text is not Studio's size on ").append(card).append(':').append(wrong).append('\n');
    }

    private static void scanSizes(View v, float scaledDensity, StringBuilder wrong) {
        if (v instanceof TextView && v.getVisibility() == View.VISIBLE) {
            TextView t = (TextView) v;
            if (t.getText().length() > 40 && Math.abs(t.getTextSize() / scaledDensity - 13f) < 0.2f)
                wrong.append(" \"").append(t.getText().subSequence(0, 24)).append("...\" is 13 sp;");
        }
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) scanSizes(((ViewGroup) v).getChildAt(i), scaledDensity, wrong);
    }

    /**
     * While a pass is recording, the take bar's words ("1.4 / 1.4 s", "writing: Mouth, Mood") have their own line above the lane bars
     * (the lead, 11-29: the pink words were drawn on the top pink bar and read as struck through): the top 20 dp of the strip holds no
     * pink, and the bars below it do (so the check is not empty). The pass is recorded by moving the head pad and holding Hold to talk.
     */
    private void takeBarWordsAreOffTheLaneBars() throws Exception {
        Object inputs = get("inputs");
        Method head = inputs.getClass().getMethod("head", double.class, double.class);
        Method talk = inputs.getClass().getMethod("talk", boolean.class);
        ui(() -> call("toggleRecord"));
        Emu.sleep(300);
        ui(() -> {
            try {
                head.invoke(inputs, 0.6, 0.2);
                talk.invoke(inputs, true);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        Emu.sleep(1800);
        Bitmap shotNow = Emu.screen();
        assertNotNull("no screenshot", shotNow);
        Emu.save(shotNow, new File(out, "perform-recording.png"));
        Emu.save(shotNow, new File(out, "parity-38-take-strip.png"));       // (row 38: lane bars and "writing: ...")
        int[] r = new int[4];
        float[] dp = new float[1];
        ui(() -> {
            try {
                View strip = (View) field(field(room, "performPanel"), "strip");
                int[] at = new int[2];
                strip.getLocationOnScreen(at);
                r[0] = at[0];
                r[1] = at[1];
                r[2] = at[0] + strip.getWidth();
                r[3] = at[1] + strip.getHeight();
                dp[0] = room.getResources().getDisplayMetrics().density;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        int words = 0, bars = 0;
        int band = Math.round(20 * dp[0]);
        for (int y = r[1]; y < r[3]; y++)
            for (int x = r[0]; x < r[2]; x++) {
                int c = shotNow.getPixel(x, y);
                boolean pink = Math.abs(((c >> 16) & 255) - 0xF4) < 40 && Math.abs(((c >> 8) & 255) - 0x3F) < 40 && Math.abs((c & 255) - 0x8E) < 40;
                if (!pink) continue;
                if (y < r[1] + band) words++;
                else bars++;
            }
        shotNow.recycle();
        ui(() -> {
            try {
                talk.invoke(inputs, false);
                inputs.getClass().getMethod("releaseHead").invoke(inputs);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            call("toggleRecord");
        });
        log.append("take bar recording: pink in the words band ").append(words).append(", in the lane bars ").append(bars).append('\n');
        if (words > 0) problems.append("The take bar's words line has pink under it (").append(words).append(" pixels): the lane bars run through the words\n");
        if (bars < 50) problems.append("The take bar shows no lane bars while recording (").append(bars).append(" pink pixels)\n");
    }

    private static android.graphics.Rect onScreen(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return new android.graphics.Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
    }

    private static TextView withText(View v, String text) {
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return (TextView) v;
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                TextView t = withText(((ViewGroup) v).getChildAt(i), text);
                if (t != null) return t;
            }
        return null;
    }

    /** A shown view saying {@code text} under {@code root} (read on the main thread), or null. */
    private static View shownText(View root, String text) {
        View[] hit = {null};
        Emu.ins().runOnMainSync(() -> hit[0] = shownIn(root, text));
        return hit[0];
    }

    private static View shownIn(View v, String text) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText()) && v.isShown()) return v;
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View t = shownIn(((ViewGroup) v).getChildAt(i), text);
                if (t != null) return t;
            }
        return null;
    }

    /** Waits until some window of the app (a sheet, a dialog) shows {@code text}; false after {@code ms}. */
    private static boolean waitForWindowText(String text, long ms) {
        long until = System.currentTimeMillis() + ms;
        do {
            boolean[] seen = {false};
            Emu.ins().runOnMainSync(() -> {
                for (View r : android.view.inspector.WindowInspector.getGlobalWindowViews())
                    if (r.isAttachedToWindow() && shownIn(r, text) != null) seen[0] = true;
            });
            if (seen[0]) return true;
            Emu.sleep(300);
        } while (System.currentTimeMillis() < until);
        return false;
    }

    /**
     * Hold to talk on one line (look part 2: with the joystick open the middle column narrows, and on a sideways phone the words
     * wrapped to two lines). Blink and Puff too.
     */
    private void holdButtonsOnOneLine() {
        StringBuilder wrong = new StringBuilder();
        Emu.ins().runOnMainSync(() -> {
            try {
                View panel = (View) field(room, "performPanel");
                for (int s : new int[]{com.fadcam.R.string.avatar_hold_to_talk, com.fadcam.R.string.avatar_hold_to_talk_short, com.fadcam.R.string.avatar_blink}) {
                    TextView t = withText(panel, room.getString(s));
                    if (t == null || t.getLayout() == null) continue;
                    android.text.Layout l = t.getLayout();
                    if (l.getLineCount() > 1 || l.getEllipsisCount(0) > 0)
                        wrong.append(" \"").append(t.getText()).append("\" takes ").append(l.getLineCount()).append(" lines in ")
                                .append(Math.round(t.getWidth() / room.getResources().getDisplayMetrics().density)).append(" dp;");
                }
            } catch (Exception e) {
                wrong.append("(could not read Perform: ").append(e).append(')');
            }
        });
        log.append("hold buttons: ").append(wrong.length() == 0 ? "one line" : wrong).append('\n');
        if (wrong.length() > 0) problems.append("a hold button's words wrap:").append(wrong).append('\n');
    }

    /**
     * The take bar's "No take yet" line shows whole (the lead, 11-28: "No take yet. Tap the red dot, then pe" was cut off on the
     * phone): the lines the strip draws, at its own width and paint, say every word with no ellipsis.
     */
    private void takeBarWordsShowWhole() throws Exception {
        String[] said = new String[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Object panel = field(room, "performPanel");
                View strip = (View) field(panel, "strip");
                android.graphics.Paint p = (android.graphics.Paint) field(strip, "p");
                float dp = room.getResources().getDisplayMetrics().density;
                Method lines = null;
                try {
                    lines = panel.getClass().getDeclaredMethod("lines", String.class, android.graphics.Paint.class, float.class);
                    lines.setAccessible(true);
                } catch (NoSuchMethodException old) {                       // a panel from before 11-28: it drew one line
                }
                String t = room.getString(com.fadcam.R.string.avatar_no_take);
                float width = strip.getWidth() - 20 * dp;
                said[0] = lines != null ? String.join(" ", (String[]) lines.invoke(null, t, p, width))
                        : android.text.TextUtils.ellipsize(t, new android.text.TextPaint(p), width, android.text.TextUtils.TruncateAt.END).toString();
            } catch (Exception e) {
                said[0] = "(could not read the strip: " + e + ")";
            }
        });
        log.append("take bar: ").append(said[0]).append('\n');
        if (!room.getString(com.fadcam.R.string.avatar_no_take).equals(said[0])) problems.append("the take bar's words are cut off: ").append(said[0]).append('\n');
    }

    private void part(String role, String name) throws Exception {
        String id = idOfRole(role);
        if (id == null) {
            log.append(name).append(": no part with role ").append(role).append('\n');
            return;
        }
        ui(() -> {
            String now = (String) get("inHand");
            if (id.equals(now)) room.inHand(id);                      // a tap on the part in hand puts it away: put it in hand again
            room.inHand(id);
        });
        Emu.sleep(1200);
        shot(name);
    }

    private String idOfRole(String role) throws Exception {
        CharacterDoc doc = (CharacterDoc) get("character");
        List<String> found = new ArrayList<>();
        ui(() -> doc.walk((n, d, p) -> {
            if (role.equals(n.role) && found.isEmpty()) found.add(n.id);
        }));
        return found.isEmpty() ? null : found.get(0);
    }

    private String firstPose() throws Exception {
        CharacterDoc doc = (CharacterDoc) get("character");
        org.json.JSONArray p = doc.json.optJSONArray("poses");
        return p == null || p.length() == 0 ? null : p.optJSONObject(0).optString("id");
    }

    /** Scrolls the card (the panel body's ScrollView) to a share of its length. */
    private void scrollTo(float share) throws Exception {
        ui(() -> {
            View panelBody = (View) get("panelBody");
            ScrollView sv = findScroll(panelBody);
            if (sv != null && sv.getChildCount() > 0) {
                int max = Math.max(0, sv.getChildAt(0).getHeight() - sv.getHeight());
                sv.scrollTo(0, Math.round(max * share));
            }
        });
        Emu.sleep(500);
    }

    private static ScrollView findScroll(View v) {
        if (v instanceof ScrollView && v.getVisibility() == View.VISIBLE && v.getHeight() > 0) return (ScrollView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                ScrollView s = findScroll(g.getChildAt(i));
                if (s != null) return s;
            }
        }
        return null;
    }

    /**
     * A tap on the stage's tab; if the room is not on that stage after it (12-05: the first tap after the room is started by its
     * intent went nowhere and every Set up picture showed Perform), the stage is chosen in code and the log says so.
     */
    private void stage(TextView[] tabs, int idx) {
        Emu.tap(tabs[idx]);
        Emu.sleep(400);
        if ((Integer) get("stageIndex") != idx) {
            log.append("(the tap on stage ").append(idx).append(" went nowhere: chosen in code)\n");
            ui(() -> call("selectStage", idx));
        }
    }

    /**
     * A real tap on a view of a scrolling card, scrolled into sight first. The f51d8cd54 run tapped Face settings where it lay, below
     * Perform's scrolled controls: the point was the system bar's Home button, the room went behind the home screen and every step
     * after it (the face sheet, the menu, Layers, the take bar, Hold this pose, the coach lines) read a room nobody could see. A point
     * still outside its scrolling parent is not tapped: the step fails instead.
     */
    private void tapInSight(View v) {
        ui(() -> v.requestRectangleOnScreen(new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), true));
        Emu.sleep(500);
        boolean[] inside = {true};
        ui(() -> {
            android.graphics.Rect r = onScreen(v);
            for (android.view.ViewParent p = v.getParent(); p instanceof View; p = p.getParent())
                if (p instanceof ScrollView) {
                    inside[0] = onScreen((View) p).contains(r.centerX(), r.centerY());
                    break;
                }
        });
        if (!inside[0]) {
            problems.append("a control could not be scrolled into sight to tap (").append(v instanceof TextView ? ((TextView) v).getText() : v.getContentDescription()).append(")\n");
            return;
        }
        Emu.tap(v);
    }

    private void back() {
        for (int i = 0; i < 3; i++) {
            try {
                Emu.ins().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
                return;
            } catch (SecurityException notOurs) {                     // (no window of ours had the focus yet: a sheet still opening)
                log.append("(back key refused, again in 0.8 s)\n");
                Emu.sleep(800);
            }
        }
        Emu.shell("input keyevent 4");                                 // (the shell's back key: no window check)
    }

    private Bitmap made() {
        Bitmap b = Bitmap.createBitmap(300, 420, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint();
        p.setColor(0xFF3366CC);
        c.drawOval(new android.graphics.RectF(60, 20, 240, 200), p);          // a head
        p.setColor(0xFF33AA66);
        c.drawRect(90, 200, 210, 340, p);                                    // a body
        p.setColor(0xFFCC6633);
        c.drawRect(60, 340, 140, 410, p);                                    // feet
        c.drawRect(160, 340, 240, 410, p);
        return b;
    }

    /** A made-up sheet of six drawings on white, two rows of three, for the sheet cutter. */
    private static Bitmap madeSheet() {
        Bitmap b = Bitmap.createBitmap(600, 420, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        c.drawColor(0xFFFFFFFF);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        int[] cols = {0xFF3366CC, 0xFF33AA66, 0xFFCC6633, 0xFF9933CC, 0xFFCC3366, 0xFF339999};
        for (int i = 0; i < 6; i++) {
            p.setColor(cols[i]);
            float x = 40 + (i % 3) * 190, y = 40 + (i / 3) * 200;
            if (i % 2 == 0) c.drawOval(new android.graphics.RectF(x, y, x + 130, y + 140), p);
            else c.drawRoundRect(new android.graphics.RectF(x, y + 10, x + 120, y + 130), 20, 20, p);
        }
        return b;
    }

    private void removeLast() {
        ViewGroup content = room.findViewById(android.R.id.content);
        if (content.getChildCount() > 1) content.removeViewAt(content.getChildCount() - 1);
    }

    /** The most the stage showed in any picture so far (pixels that are not its near-black ground, every fourth on a side). */
    private int mostDrawn;
    /** The same, per framing of the stage (the room's focusSig). */
    private final java.util.Map<String, Integer> mostAtFraming = new java.util.HashMap<>();

    /**
     * Before the first picture: the screen is read until the stage shows the character (look part 2: the tablet's first picture was
     * all black, the room not drawn yet, 4 s after the start on the software GPU). Up to 60 s; how long it took is logged.
     */
    private void waitForTheStage() throws Exception {
        long t0 = System.currentTimeMillis();
        int drawn = 0;
        while (System.currentTimeMillis() - t0 < 60_000) {
            Bitmap s = Emu.screen();
            if (s != null) {
                drawn = stagePixels(s);
                s.recycle();
                if (drawn >= 1000) break;
            }
            Emu.sleep(500);
        }
        log.append("the stage drew the character after ").append(System.currentTimeMillis() - t0).append(" ms (").append(drawn).append(" pixels)\n");
    }

    /** What the stage shows in a screenshot: pixels inside the stage that are not its near-black ground (every fourth on a side). */
    private int stagePixels(Bitmap s) {
        int[] r = new int[4];
        ui(() -> {
            View gl = (View) get("glStage");
            int[] at = new int[2];
            gl.getLocationOnScreen(at);
            r[0] = at[0];
            r[1] = at[1];
            r[2] = at[0] + gl.getWidth();
            r[3] = at[1] + gl.getHeight();
        });
        int drawn = 0;
        for (int y = Math.max(0, r[1]); y < Math.min(s.getHeight(), r[3]); y += 4)
            for (int x = Math.max(0, r[0]); x < Math.min(s.getWidth(), r[2]); x += 4) {
                int c = s.getPixel(x, y);
                if (((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255) > 90) drawn++;
            }
        return drawn;
    }

    /**
     * The pins' names on the picture never run together (PARITY row 26: the head in hand showed four "Neck" pins, their words printed
     * over each other): the pills the stage drew on the last frame do not overlap.
     */
    /**
     * The head in hand shows ONE Neck dot, as the pilot ({@code al-cards.js}: the head's own pivot); it showed one per drawing it
     * holds, all at the same spot (look part 3). Counts the dots the stage is asked to draw, by their words.
     */
    private void oneNeckDot(String card) {
        int[] count = {0, 0};
        Emu.ins().runOnMainSync(() -> {
            try {
                Object stage = get("stage");
                Field mf = stage.getClass().getDeclaredField("marks");
                mf.setAccessible(true);
                Object marks = mf.get(stage);
                if (marks == null) return;
                for (Object d : (List<?>) marks.getClass().getMethod("dots").invoke(marks)) {
                    count[1]++;
                    if ("Neck".equals(d.getClass().getField("label").get(d))) count[0]++;
                }
            } catch (Exception e) {
                log.append("(could not count the Neck dots: ").append(e).append(")\n");
                count[0] = -1;
            }
        });
        log.append("neck dots at ").append(card).append(": ").append(count[0]).append(" of ").append(count[1]).append(" dots\n");
        if (count[0] != 1 && count[0] >= 0) problems.append("the head in hand shows ").append(count[0]).append(" Neck dots at ").append(card).append(" (the pilot shows one)\n");
    }

    private void pinNamesApart(String card) {
        StringBuilder wrong = new StringBuilder();
        int[] count = {0};
        Emu.ins().runOnMainSync(() -> {
            try {
                @SuppressWarnings("unchecked")
                List<float[]> pills = new ArrayList<>((List<float[]>) field(get("stage"), "namePills"));
                count[0] = pills.size();
                for (int i = 0; i < pills.size(); i++)
                    for (int j = i + 1; j < pills.size(); j++) {
                        float[] a = pills.get(i), b = pills.get(j);
                        if (a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]) wrong.append(" names ").append(i).append(" and ").append(j).append(" overlap;");
                    }
            } catch (Exception e) {
                wrong.append("(could not read the stage's pin names: ").append(e).append(')');
            }
        });
        log.append("pin names at ").append(card).append(": ").append(count[0]).append(wrong.length() == 0 ? ", apart" : wrong).append('\n');
        if (wrong.length() > 0) problems.append("pin names run together at ").append(card).append(':').append(wrong).append('\n');
    }

    /**
     * Topps went missing from the stage in one cards run in six (11-28: from Motion on, the selection box still drawn) and not in
     * the others, so every picture now counts what the stage shows and, when under half of the most it has shown, fails the test
     * with the walker's numbers and any not-a-number, instead of leaving it to a person looking at the pictures.
     */
    private void watchCharacter(Bitmap s, String name) throws Exception {
        int[] r = new int[4];
        ui(() -> {
            View gl = (View) get("glStage");
            int[] at = new int[2];
            gl.getLocationOnScreen(at);
            r[0] = at[0];
            r[1] = at[1];
            r[2] = at[0] + gl.getWidth();
            r[3] = at[1] + gl.getHeight();
        });
        int drawn = 0;
        for (int y = Math.max(0, r[1]); y < Math.min(s.getHeight(), r[3]); y += 4)
            for (int x = Math.max(0, r[0]); x < Math.min(s.getWidth(), r[2]); x += 4) {
                int c = s.getPixel(x, y);
                if (((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255) > 90) drawn++;
            }
        if (mostDrawn == 0 && drawn < 1000) {                       // (look part 2: the tablet's first picture was all black)
            String b = "the first picture (" + name + ") was taken before the stage drew the character: " + drawn + " pixels";
            Log.w(TAG, b);
            problems.append(b).append('\n');
        }
        mostDrawn = Math.max(mostDrawn, drawn);
        // compared only with pictures at the same framing: since 5a46175a5 (12-05, audit item 7, the pilot's focusSel) the stage closes
        // in on the part in hand on Set up and Arrange, so a brow fills the stage (33700) and the whole figure on Arrange shows 4500;
        // against the most of ANY picture every whole-figure shot after a close-up read as "left the stage" (f51d8cd54 run, Topps in
        // every picture). The room's own framing signature (focusSig: the part framed, the stage, the look) is the key.
        String[] fk = {null};
        ui(() -> {
            Object sig = get("focusSig");
            fk[0] = sig == null ? "stage " + get("stageIndex") : String.valueOf(sig);
        });
        int most = Math.max(drawn, mostAtFraming.containsKey(fk[0]) ? mostAtFraming.get(fk[0]) : 0);
        mostAtFraming.put(fk[0], most);
        log.append("      stage shows ").append(drawn).append(" (most at this framing ").append(most).append(", any ").append(mostDrawn).append(")\n");
        if (most > 1000 && drawn < most / 2) {
            StringBuilder b = new StringBuilder("the character left the stage at " + name + ": " + drawn + " of " + most + " pixels at the same framing;");
            ui(() -> {
                try {
                    Object w = get("walker");
                    for (String f : new String[]{"x", "y", "tx", "ty", "baseY"})
                        b.append(' ').append(f).append('=').append(w.getClass().getField(f).getDouble(w));
                    b.append(" stageIndex=").append(get("stageIndex"));
                    b.append(" glStage visible=").append(((View) get("glStage")).getVisibility());
                } catch (Exception e) {
                    b.append(" (could not read: ").append(e).append(')');
                }
            });
            b.append(" ").append(Emu.notANumber(room));
            Log.w(TAG, b.toString());
            problems.append(b).append('\n');
        }
    }

    /** Studio's look, measured at every picture (12-05). */
    private LookSweep look;

    private void shot(String name) throws Exception {
        Bitmap s = Emu.screen();
        assertNotNull("no screenshot", s);
        ui(() -> look.views(name));
        ui(() -> {                                                      // a heading must not end the left column with its rows in the right (look part 3: EYELIDS)
            View b = (View) get("panelBody");
            String alone = b.isShown() ? headingLeftAlone(b) : null;
            if (alone != null) problems.append("a heading ends the left column with nothing under it: \"").append(alone).append("\" at ").append(name).append('\n');
        });
        if (!name.startsWith("door-") && !name.equals("menu") && !name.contains("sheet") && !name.contains("pick")) {
            android.graphics.Rect[] pr = {null};
            ui(() -> {
                View b = (View) get("panelBody");
                if (b.isShown()) pr[0] = onScreen(b);
            });
            if (pr[0] != null) look.rightHalf(s, pr[0], com.fadcam.ui.faditor.Studio.SURFACE, name);
        }
        if (!name.startsWith("door-") && !name.equals("menu") && !name.contains("sheet") && !name.contains("pick")) watchCharacter(s, name);   // (those cover the stage)
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
        log.append(name).append('\n');
        String nan = Emu.notANumber(room);                             // (the character vanishing for good: say where a NaN is)
        if (!nan.isEmpty()) {
            log.append("      NOT A NUMBER at ").append(name).append(": ").append(nan).append('\n');
            Log.i(Emu.TAG, "NOT A NUMBER at " + name + ": " + nan);
        }
    }

    /**
     * The words of a section label that ends the left column of a two-column card with nothing under it (its section stands in the
     * right column), or null. Reads the card's private {@code where} (0 full width, 1 left, 2 right), so it also runs on the old room.
     */
    /**
     * The Layers list's eyes are Studio's: a plain eye icon (dimmed and crossed when hidden), no box behind it. The 12-05 tablet
     * picture showed every visible layer's eye as a solid cyan square. Photographed as "layers-list" (phone: after the Layers tab).
     */
    private void layersEyesAreStudios() throws Exception {
        // (Perform has no Layers list: applyPanels turns it straight back off there, 12-09. Read on Set up, then back to Perform)
        int was = (Integer) get("stageIndex");
        if (was == 3) {
            ui(() -> call("selectStage", 0));
            Emu.sleep(900);
        }
        ui(() -> call("setLayersShown", true));
        Emu.sleep(900);
        shot("layers-list");
        int[] n = {0, 0};
        StringBuilder boxed = new StringBuilder();
        ui(() -> eyes(room.getWindow().getDecorView(), n, boxed));
        log.append("layer eyes: ").append(n[0]).append(" shown, ").append(n[1]).append(" crossed\n");
        if (n[0] + n[1] == 0) problems.append("the Layers list shows no eyes\n");
        if (boxed.length() > 0) problems.append("a layer's eye has a box behind it (Studio's is a plain icon):").append(boxed).append('\n');
        ui(() -> call("setLayersShown", false));
        Emu.sleep(400);
        if (was == 3) {
            ui(() -> call("selectStage", 3));
            Emu.sleep(900);
        }
    }

    private static void eyes(View v, int[] n, StringBuilder boxed) {
        if (v instanceof TextView && v.isShown()) {
            CharSequence t = ((TextView) v).getText();
            boolean on = "visibility".contentEquals(t), off = "visibility_off".contentEquals(t);
            if (on || off) {
                n[on ? 0 : 1]++;
                if (v.getBackground() != null && boxed.indexOf(" " + t) < 0) boxed.append(' ').append(t).append(" (").append(v.getBackground().getClass().getSimpleName()).append(')');
            }
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) eyes(((ViewGroup) v).getChildAt(i), n, boxed);
    }

    private static String headingLeftAlone(View v) {
        if (v instanceof LinearLayout && v.getClass().getSimpleName().equals("CardColumns")) {
            try {
                Field f = v.getClass().getDeclaredField("where");
                f.setAccessible(true);
                int[] at = (int[]) f.get(v);
                ViewGroup g = (ViewGroup) v;
                if (at != null && at.length == g.getChildCount())
                    for (int i = 0; i + 1 < at.length; i++)
                        if (at[i] == 1 && at[i + 1] != 1 && g.getChildAt(i).getVisibility() == View.VISIBLE
                                && Boolean.TRUE.equals(g.getChildAt(i).getTag(com.fadcam.R.id.avatar_section_start)))
                            return g.getChildAt(i) instanceof TextView ? ((TextView) g.getChildAt(i)).getText().toString() : "(a section)";
            } catch (Exception e) {
                return null;
            }
        }
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                String s = headingLeftAlone(((ViewGroup) v).getChildAt(i));
                if (s != null) return s;
            }
        return null;
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(() -> {
            try {
                r.run();
            } catch (RuntimeException e) {
                log.append("(a step failed: ").append(e).append(")\n");
                Log.w(TAG, "a card step failed", e);
            }
        });
    }

    private Object get(String field) {
        try {
            return field(room, field);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void call(String method, Object... args) {
        try {
            for (Method m : room.getClass().getDeclaredMethods()) {
                if (m.getName().equals(method) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    m.invoke(room, args);
                    return;
                }
            }
            log.append("(no method ").append(method).append(")\n");
        } catch (Exception e) {
            log.append("(").append(method).append(" failed: ").append(e).append(")\n");
        }
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
}
