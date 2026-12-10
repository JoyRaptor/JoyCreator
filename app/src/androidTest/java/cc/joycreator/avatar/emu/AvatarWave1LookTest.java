package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.puppet.PuppetKeys;
import com.fadcam.ui.faditor.puppet.PuppetPin;
import com.fadcam.ui.faditor.puppet.PuppetRig;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Random;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.Behaviours;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.LipCalibrator;
import cc.joycreator.avatar.perform.LipProfile;
import cc.joycreator.avatar.perform.LipProfileStore;
import cc.joycreator.avatar.solve.MeshDetail;
import cc.joycreator.avatar.studio.CharacterLoader;
import cc.joycreator.avatar.studio.RoomExportSheet;
import cc.joycreator.avatar.ui.RoomEdit;

/**
 * Avatar wave 1, the owner's look (12-10): four things built 12-09, each reached by real taps the way a person would, made to do
 * its thing, and photographed for the owner to judge. Fully automatic: no voice, no face, no person. Pictures:
 * files/avatar-emu/wave1/NN-name.png; PASS/FAIL lines under the AvatarEmu tag.
 * <ul>
 * <li>W1-P048 Lip match (Perform): the sheet opens on Ah and Cancel closes it saving nothing. The emulator's microphone cannot be fed a
 * voice, so the made-up voice of the JVM check (LipCalibrationTest) is fed to the same {@link LipCalibrator} and saved as the sheet's
 * learned() saves it; the sheet then offers Standard lips, and that takes it away.</li>
 * <li>W1-P049 Quick moves (Perform): Wave, Jump, Laugh, each tapped and photographed mid-move, the stage's pixels compared with just
 * before. Topps has no button named wave, so his "All fours" button is renamed Wave (one step, undone at the end) for the Wave chip
 * to be offered at all.</li>
 * <li>W1-P050 Mesh detail (Perform): Coarse, then Fine, each saved in settings.meshDetail as one undo step; one Undo goes back.</li>
 * <li>W1-P053 per-key easing (Studio, a puppet pin's key): a rigged picture, two keys dropped by taps on the diamond, the pin moved
 * at the second key (a stand-in for the drag), then the ease pill, Bounce from the picker, Automatic, and one Undo.</li>
 * </ul>
 * Reads the room's and Studio's fields by name, as AvatarFaceMaskTest and AvatarX6PopupTest do: no test hooks in the app.
 */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class AvatarWave1LookTest {
    private final StringBuilder log = new StringBuilder();
    private int fails;

    // the made-up voice of tools/jvm-harness/LipCalibrationTest.java: each sound as {frequency, loudness} pairs
    private static final int SR = 16000;
    private static final double[][] AH = {{900, 0.10}, {1800, 0.14}};
    private static final double[][] EE = {{1900, 0.12}, {3600, 0.10}};
    private static final double[][] OO = {{330, 0.30}};
    private static final double[][] SS = {{4200, 0.10}, {5100, 0.10}, {5900, 0.10}, {6700, 0.10}, {7300, 0.10}};

    /** Topps's button that becomes "Wave" here (his All fours stance: a big, plain move). */
    private static final String WAVE_TRIGGER = "t19tc0";
    private static final String PIN_A = "Holdfast", PIN_B = "Swingend";

    @Test
    public void a_perform_lipMatch_quickMoves_meshDetail() throws Exception {
        File out = Emu.dir("wave1");
        Emu.ins().getUiAutomation().grantRuntimePermission(Emu.ins().getTargetContext().getPackageName(), "android.permission.RECORD_AUDIO");
        Emu.turn();
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            Emu.sleep(4000);
            AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
            LipProfileStore.clear(a);                                    // start on the standard lips
            TextView[] tabs = (TextView[]) field(a, "stageTabs");
            Emu.tap(tabs[3]);                                            // Perform
            Emu.sleep(1800);

            // ── W1-P048 Lip match ────────────────────────────────────────────────────────────────────────────────────
            tapText(a, a.getString(R.string.avatar_lipcal));
            Emu.sleep(1500);
            boolean sheet = Emu.find(a.getString(R.string.avatar_lipcal_step, 1, 4), 5000) != null;
            check(sheet, "Lip match: the chip opens its sheet on \"" + a.getString(R.string.avatar_lipcal_step, 1, 4) + "\"");
            check(sheet && Emu.find("=" + a.getString(R.string.avatar_lipcal_say_0), 1000) != null
                    && Emu.find(a.getString(R.string.avatar_lipcal_like_0), 1000) != null, "...it asks for Ahh, as in father");
            check(sheet && Emu.find("=" + a.getString(R.string.avatar_lipcal_standard), 800) == null,
                    "...no Standard lips button while no calibration is saved");
            shot(out, "01-lipmatch-sheet");
            if (sheet) Emu.tapText("=" + a.getString(android.R.string.cancel), 3000);
            Emu.sleep(1200);
            check(Emu.find(a.getString(R.string.avatar_lipcal_step, 1, 4), 1200) == null && LipProfileStore.load(a) == null,
                    "Cancel closes the sheet and saves nothing");
            shot(out, "02-lipmatch-cancelled");

            // what the sheet learns from a voice, made from the JVM check's made-up voice (the emulator's microphone hears nothing)
            LipCalibrator cal = new LipCalibrator();
            short[] quiet = new short[SR];
            feed(cal, quiet);
            feed(cal, sound(AH, 1.5, 1));
            feed(cal, quiet);
            feed(cal, sound(EE, 1.5, 2));
            feed(cal, quiet);
            feed(cal, sound(OO, 1.5, 3));
            feed(cal, quiet);
            feed(cal, sound(SS, 1.5, 4));
            LipProfile learned = cal.result();
            check(cal.finished() && learned != null, "a made-up Ah, Ee, Oo, Ss on this device: the calibrator learns all four (step " + cal.step() + ")");
            if (learned != null) LipProfileStore.save(a, learned);       // what the sheet's learned() does
            Emu.sleep(500);
            tapText(a, a.getString(R.string.avatar_lipcal));
            Emu.sleep(1500);
            boolean withStd = Emu.find("=" + a.getString(R.string.avatar_lipcal_standard), 5000) != null;
            check(withStd, "with a calibration saved, Lip match offers Standard lips");
            shot(out, "03-lipmatch-standard-lips");
            if (withStd) Emu.tapText("=" + a.getString(R.string.avatar_lipcal_standard), 3000);
            else if (Emu.find(a.getString(R.string.avatar_lipcal_step, 1, 4), 500) != null) Emu.tapText("=" + a.getString(android.R.string.cancel), 3000);
            Emu.sleep(1200);
            check(withStd && LipProfileStore.load(a) == null, "Standard lips takes the calibration away");

            // ── W1-P049 Quick moves ──────────────────────────────────────────────────────────────────────────────────
            CharacterDoc doc = (CharacterDoc) field(a, "character");
            boolean hadWave = Behaviours.waveButton(doc.json) != null;
            log.append(hadWave ? "info  the character has its own Wave button\n"
                    : "info  Topps has no button named wave of his own: his All fours button is renamed Wave for this look\n");
            String oldName = triggerName(doc.json, WAVE_TRIGGER);
            RoomEdit ed = (RoomEdit) field(a, "edit");
            boolean[] renamed = new boolean[1];
            if (!hadWave) Emu.ins().runOnMainSync(() -> renamed[0] = ed.apply("Rename a button", d -> {
                JSONArray ts = d.json.getJSONArray("triggers");
                for (int i = 0; i < ts.length(); i++) {
                    JSONObject t = ts.getJSONObject(i);
                    if (WAVE_TRIGGER.equals(t.optString("id"))) t.put("name", "Wave");
                }
            }));
            Emu.sleep(800);
            Emu.tap(tabs[3]);                                            // Perform again: its card is drawn from the character
            Emu.sleep(1800);
            doc = (CharacterDoc) field(a, "character");
            String waveId = Behaviours.waveButton(doc.json);
            check(hadWave ? waveId != null : renamed[0] && WAVE_TRIGGER.equals(waveId), "the character has a Wave button (" + waveId + ")");
            View waveChip = findDesc(a, a.getString(R.string.avatar_hover_move_wave));
            View jumpChip = findDesc(a, a.getString(R.string.avatar_hover_move_jump));
            View laughChip = findDesc(a, a.getString(R.string.avatar_hover_move_laugh));
            check(find(a, a.getString(R.string.avatar_quick_moves)) != null, "Perform shows the Quick moves row");
            check(waveChip != null, "...with Wave (the character has a Wave button)");
            check(jumpChip != null, "...with Jump (Topps walks, so the joystick can jump)");
            check(laughChip != null, "...with Laugh (always)");
            if (laughChip != null) inSight(laughChip);
            Emu.sleep(600);
            shot(out, "04-quick-moves-row");

            Inputs in = (Inputs) field(a, "inputs");
            Bitmap idle0 = Emu.screen();
            Emu.sleep(500);
            Bitmap idle1 = Emu.screen();
            double idle = stageDiff(a, idle0, idle1);
            log.append(String.format(Locale.ROOT, "info  the stage idling (breath, blinks) changes %.4f of its pixels in 0.5 s%n", idle));

            if (waveChip != null) {
                Bitmap before = Emu.screen();
                Emu.tap(waveChip);
                Emu.sleep(150);
                boolean onNow = in.isOn(waveId);
                Emu.sleep(750);
                Bitmap mid = Emu.screen();
                Emu.save(mid, new File(out, "05-wave-mid.png"));
                double d = stageDiff(a, before, mid);
                check(onNow, "Wave: the Wave button is on for its moment");
                check(moved(d, idle), String.format(Locale.ROOT, "...and the character moves (%.4f of the stage changed, idle %.4f)", d, idle));
                Emu.sleep(Behaviours.WAVE_MS + 800);
                check(!in.isOn(waveId), "...then lets go by itself");
            }
            if (jumpChip != null) {
                Emu.sleep(800);
                Bitmap before = Emu.screen();
                // Stick.run("jump"): the body is pulled up for 230 ms, let go, and falls by itself, so the height comes and goes
                // within about a second: sample the whole of it and keep the frame furthest from standing
                long t0 = android.os.SystemClock.uptimeMillis();
                Emu.tap(jumpChip);
                Bitmap best = null;
                double d = -1;
                long bestAt = 0;
                for (int k = 1; k <= 12; k++) {
                    long due = t0 + k * 100L, now = android.os.SystemClock.uptimeMillis();
                    if (due > now) Emu.sleep(due - now);
                    Bitmap f = Emu.screen();
                    double fd = stageDiff(a, before, f);
                    if (fd > d) { d = fd; best = f; bestAt = android.os.SystemClock.uptimeMillis() - t0; }
                }
                if (best != null) Emu.save(best, new File(out, "06-jump-mid.png"));
                check(moved(d, idle), String.format(Locale.ROOT, "Jump: the character leaves the ground (%.4f of the stage changed at its highest change, %d ms after the tap; idle %.4f)", d, bestAt, idle));
                Emu.sleep(1500);
            }
            if (laughChip != null) {
                String moodBefore = in.moodName();
                Bitmap before = Emu.screen();
                long t0 = android.os.SystemClock.uptimeMillis();
                Emu.tap(laughChip);
                Emu.sleep(450);
                boolean laughing = in.laughing(System.currentTimeMillis());
                String moodMid = in.moodName();
                // the laugh's face comes and goes (a shake, the mouth): sample across it and keep the frame furthest from before,
                // as Jump does; one frame at 450 ms sat at the noise line on one run (0.0066 against idle 0.0047)
                Bitmap mid = null;
                double d = -1;
                for (int k = 3; k <= 12; k++) {
                    long due = t0 + k * 150L, now = android.os.SystemClock.uptimeMillis();
                    if (due > now) Emu.sleep(due - now);
                    if (!in.laughing(System.currentTimeMillis()) && k > 3) break;
                    Bitmap f = Emu.screen();
                    double fd = stageDiff(a, before, f);
                    if (fd > d) { d = fd; mid = f; }
                }
                if (mid != null) Emu.save(mid, new File(out, "07-laugh-mid.png"));
                check(laughing && Behaviours.LAUGH_MOOD.equals(moodMid), "Laugh: laughing, the face goes " + moodMid + " (was " + moodBefore + ")");
                // Not a check: on Topps a laugh changes about as many pixels as idle breathing (runs: 0.0096/0.0045, 0.0066/0.0047,
                // 0.0053/0.0054), so a pixel bar cannot tell them apart. The mood checks prove it laughs; how visible the laugh is
                // goes to the owner's look at 07-laugh-mid.png.
                log.append(String.format(Locale.ROOT, "info  Laugh changes %.4f of the stage at its most (idle %.4f): judge 07-laugh-mid.png by eye%n", d, idle));
                Emu.sleep(Behaviours.LAUGH_MS + 800);
                check(!in.laughing(System.currentTimeMillis()) && moodBefore.equals(in.moodName()), "...then the old mood comes back (" + in.moodName() + ")");
            }

            // ── W1-P050 Mesh detail ──────────────────────────────────────────────────────────────────────────────────
            check(MeshDetail.STANDARD.equals(MeshDetail.of(((CharacterDoc) field(a, "character")).json)), "Mesh detail starts at Standard");
            tapDesc(a, a.getString(R.string.avatar_hover_mesh_coarse));
            Emu.sleep(2000);
            String coarseStep = a.getString(R.string.avatar_step_mesh_detail, a.getString(R.string.avatar_mesh_coarse));
            check(MeshDetail.COARSE.equals(MeshDetail.of(((CharacterDoc) field(a, "character")).json)) && coarseStep.equals(undoName(a)),
                    "Coarse: settings.meshDetail is coarse, one undo step (\"" + undoName(a) + "\")");
            shot(out, "08-mesh-coarse");
            tapDesc(a, a.getString(R.string.avatar_hover_mesh_fine));
            Emu.sleep(2000);
            String fineStep = a.getString(R.string.avatar_step_mesh_detail, a.getString(R.string.avatar_mesh_fine));
            check(MeshDetail.FINE.equals(MeshDetail.of(((CharacterDoc) field(a, "character")).json)) && fineStep.equals(undoName(a)),
                    "Fine: settings.meshDetail is fine, one undo step (\"" + undoName(a) + "\")");
            shot(out, "09-mesh-fine");
            Emu.tap((View) field(a, "undoButton"));
            Emu.sleep(1500);
            check(MeshDetail.COARSE.equals(MeshDetail.of(((CharacterDoc) field(a, "character")).json)), "one Undo goes back to Coarse");
            Emu.tap((View) field(a, "undoButton"));
            Emu.sleep(1500);
            check(MeshDetail.STANDARD.equals(MeshDetail.of(((CharacterDoc) field(a, "character")).json)), "...another, back to Standard");
            if (renamed[0]) {
                Emu.tap((View) field(a, "undoButton"));                  // and the look's rename goes too
                Emu.sleep(1500);
                check(oldName.equals(triggerName(((CharacterDoc) field(a, "character")).json, WAVE_TRIGGER)), "(the Wave rename undone: \"" + oldName + "\" again)");
            }
            assertTrue("the room is still open", !a.isFinishing());
        } finally {
            LipProfileStore.clear(Emu.ins().getTargetContext());
            Log.i(Emu.TAG, "wave1 perform\n" + log);
        }
        assertTrue("checks failed:\n" + log, fails == 0);
    }

    @Test
    public void b_studio_puppetKeyEasing() throws Exception {
        File out = Emu.dir("wave1");
        Intent it = new Intent(Emu.ins().getTargetContext(), FaditorEditorActivity.class)
            .putExtra(RoomExportSheet.EXTRA_DROP_CHARACTER, CharacterLoader.assetRef(CharacterAssets.TOPPS))
            .putExtra(RoomExportSheet.EXTRA_DROP_KEY_COLOUR, 0)
            .putExtra(RoomExportSheet.EXTRA_OPEN_EXPORT, false);
        ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it);
        try {
            // a project with a clip to put a picture on (the way the Avatar tests open Studio: Topps dropped on a blank clip)
            SpriteOverlayItem topps = AvatarX6PopupTest.waitForCharacter();
            assertNotNull("Studio opened with a clip", topps);
            final FaditorEditorActivity[] eds = new FaditorEditorActivity[1];
            sc.onActivity(x -> eds[0] = x);
            final FaditorEditorActivity a = eds[0];
            final File png = new File(a.getCacheDir(), "wave1-puppet.png");
            writePuppetPicture(png);
            onMain(() -> call(a, "seekMarkerPosition", new Class<?>[] {long.class}, 0L));
            Emu.sleep(1000);

            // the picture, as Add image's picker callback puts one in (the system picker is not driven here), rigged with two pins
            final TextOverlayItem[] pic = new TextOverlayItem[1];
            onMain(() -> {
                TextOverlayItem item = TextOverlayItem.createImage(Uri.fromFile(png).toString(), 0.5f, 0.5f, 0.30f);
                call(a, "placeNewOverlayAtPlayhead", new Class<?>[] {TextOverlayItem.class}, item);
                call(a, "fitNewImage", new Class<?>[] {TextOverlayItem.class}, item);
                call(a, "assignTextOverlayToFreeLane", new Class<?>[] {TextOverlayItem.class}, item);
                PuppetRig rig = new PuppetRig();
                rig.addPin(PuppetPin.Type.PIN, 0.5f, 0.28f);
                rig.addPin(PuppetPin.Type.FREE, 0.5f, 0.74f);
                rig.renamePin(0, PIN_A);
                rig.renamePin(1, PIN_B);
                item.setPuppet(rig);
                ((FaditorProject) field(a, "project")).getTimeline().addTextOverlay(item);
                call(a, "refreshAfterOverlayLayerChange", new Class<?>[0]);
                pic[0] = item;
            });
            Emu.sleep(3500);                                             // the picture decodes (the mesh is built from it)
            onMain(() -> call(a, "showImageOverlayDrawer", new Class<?>[] {TextOverlayItem.class}, pic[0]));
            Emu.sleep(2500);

            // pick the swinging pin from the chips, then drop a key at 0 and at 1 s with the diamond
            check(selectPin(a, PIN_B, 1), "the " + PIN_B + " chip picks the moving pin (" + field(a, "puppetSelectedPin") + ")");
            String diamondWords = a.getString(R.string.desc_keyframe_toggle);
            View diamond = findDesc(a, diamondWords);
            assertNotNull("the picked pin's row has the key diamond", diamond);
            tapInSightView(diamond);
            Emu.sleep(1200);
            onMain(() -> call(a, "seekMarkerPosition", new Class<?>[] {long.class}, 1000L));
            Emu.sleep(1200);
            selectPin(a, PIN_B, 1);                                      // (still the moving pin)
            diamond = findDesc(a, diamondWords);
            if (diamond != null) tapInSightView(diamond);
            Emu.sleep(1200);
            MeshWarpSpec spec = pic[0].getMesh();
            long[] keys = PuppetKeys.keyTimes(spec, 1);
            boolean at0 = false, at1 = false;
            for (long k : keys) {
                if (Math.abs(k) <= PuppetKeys.TIME_TOLERANCE_MS) at0 = true;
                if (Math.abs(k - 1000) <= PuppetKeys.TIME_TOLERANCE_MS) at1 = true;
            }
            check(spec != null && at0 && at1, "the diamond drops keys on " + PIN_B + " at 0 and 1 s (" + java.util.Arrays.toString(keys) + ")");
            // the pin moved at the second key: the write a drag of the pin makes there (a key that holds still is not an animation, and
            // the drawer shows the ease row only for a pin that moves)
            if (spec != null && spec.track() != null) {
                final MeshWarpSpec s = spec;
                onMain(() -> {
                    s.track().putComponents(1000, PuppetKeys.componentsOf(1), new float[] {0.12f, -0.06f}, null);
                    call(a, "repaintPuppetPicture", new Class<?>[0]);
                });
            }
            onMain(() -> call(a, "seekMarkerPosition", new Class<?>[] {long.class}, 0L));
            Emu.sleep(1000);
            onMain(() -> call(a, "showImageOverlayDrawer", new Class<?>[] {TextOverlayItem.class}, pic[0]));   // its rows drawn again
            Emu.sleep(2000);
            // reopening the drawer forgets the picked pin (showImageOverlayDrawer sets puppetSelectedPin = -1): pick the moving one again
            check(selectPin(a, PIN_B, 1), "after the drawer reopens, " + PIN_B + " is picked again (" + field(a, "puppetSelectedPin") + ")");
            spec = pic[0].getMesh();
            check(PuppetKeys.displayKeyCount(spec, 1) >= 2, PIN_B + " moves between its keys, so it is an animation (" + PuppetKeys.displayKeyCount(spec, 1) + " keys shown)");
            String auto = PuppetKeys.easingAt(spec, 0);
            check(auto != null && !PuppetKeys.easingOverriddenAt(spec, 0), "the key at 0 eases automatically (" + auto + ")");
            View pill = findStarts(a, a.getString(R.string.puppet_ease_automatic_named, ""));
            check(find(a, a.getString(R.string.puppet_ease_label)) != null && pill != null,
                    "the drawer shows \"" + a.getString(R.string.puppet_ease_label) + "\" with the Automatic pill");
            if (pill != null) inSight(pill);
            Emu.sleep(500);
            shot(out, "10-key-ease-automatic");
            assertNotNull("the ease pill is on screen", pill);

            // the pill opens the ease picker; Bounce
            tapInSightView(pill);
            Emu.sleep(1200);
            boolean picker = Emu.find("=bounce", 4000) != null;
            check(picker, "the pill opens the ease picker");
            shot(out, "11-ease-picker");
            if (picker) Emu.tapText("=bounce", 3000);
            // the picker closes 150 ms after a pick, then animates away; while it is up it takes the next touch (an outside touch only
            // closes it). Wait until its tiles are gone: "stairs 4" is a tile's label and nothing else's (the pill itself now says Bounce)
            long gone = android.os.SystemClock.uptimeMillis() + 2500;
            boolean pickerUp = true;
            while (android.os.SystemClock.uptimeMillis() < gone) {
                if (Emu.find("=stairs 4", 0) == null) { pickerUp = false; break; }
                Emu.sleep(150);
            }
            Emu.sleep(500);
            check(!pickerUp, "the picker closes after the pick");
            spec = pic[0].getMesh();
            check("BOUNCE".equals(PuppetKeys.easingAt(spec, 0)) && PuppetKeys.easingOverriddenAt(spec, 0),
                    "picked: the key eases out with Bounce, picked by hand (" + PuppetKeys.easingAt(spec, 0) + ")");
            check(a.getString(R.string.puppet_ease_undo_pick).equals(undo(a).peekUndoDescription()), "...one undo step (\"" + undo(a).peekUndoDescription() + "\")");
            // the Automatic button is the pill's own neighbour in the ease row (found from the pill, not any "Automatic" words on screen)
            View bouncePill = find(a, "Bounce");
            View autoBtn = bouncePill == null ? null : sibling(bouncePill, a.getString(R.string.puppet_ease_auto));
            check(bouncePill != null && autoBtn != null, "...the pill says Bounce and Automatic appears beside it");
            shot(out, "12-ease-bounce");

            // Automatic: one tap back to the guess
            int stepsBefore = undo(a).getUndoCount();
            if (autoBtn != null) {
                inSight(autoBtn);
                int[] at = new int[2];
                final View ab = autoBtn;
                Emu.ins().runOnMainSync(() -> ab.getLocationOnScreen(at));
                log.append(String.format(Locale.ROOT, "info  tapping %s \"%s\" at %d,%d size %dx%d (clickable %b), undo steps %d%n",
                        ab.getClass().getSimpleName(), ((TextView) ab).getText(), at[0], at[1], ab.getWidth(), ab.getHeight(), ab.isClickable(), stepsBefore));
                Emu.tap(ab);
            }
            Emu.sleep(1500);
            log.append("info  undo steps after the Automatic tap: ").append(undo(a).getUndoCount()).append('\n');
            spec = pic[0].getMesh();
            check(auto != null && auto.equals(PuppetKeys.easingAt(spec, 0)) && !PuppetKeys.easingOverriddenAt(spec, 0),
                    "Automatic: back to the automatic curve (" + PuppetKeys.easingAt(spec, 0) + "), one undo step (\"" + undo(a).peekUndoDescription() + "\")");
            check(a.getString(R.string.puppet_ease_undo_auto).equals(undo(a).peekUndoDescription()), "...named \"" + a.getString(R.string.puppet_ease_undo_auto) + "\"");
            shot(out, "13-ease-automatic-again");

            // one Undo (Studio's own button) puts the picked Bounce back
            Emu.tap((View) field(a, "btnUndo"));
            Emu.sleep(1800);
            spec = pic[0].getMesh();
            check("BOUNCE".equals(PuppetKeys.easingAt(spec, 0)) && PuppetKeys.easingOverriddenAt(spec, 0),
                    "one Undo brings the picked Bounce back (" + PuppetKeys.easingAt(spec, 0) + ")");
            shot(out, "14-ease-after-undo");
        } finally {
            Log.i(Emu.TAG, "wave1 studio\n" + log);
            Emu.closeSoon(sc, 15000);
        }
        assertTrue("checks failed:\n" + log, fails == 0);
    }

    // ── checks and pictures ──────────────────────────────────────────────────────────────────────────────────────────

    private void check(boolean ok, String what) {
        if (!ok) fails++;
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
    }

    private static void shot(File out, String name) {
        try { Emu.save(Emu.screen(), new File(out, name + ".png")); } catch (Exception e) { Log.w(Emu.TAG, "no screenshot " + name, e); }
    }

    /** A move is seen: clearly more of the stage changed than idling does in the same time. */
    private static boolean moved(double d, double idle) {
        return d > 0.002 && d > idle * 1.5;
    }

    /** The share of the stage's pixels (every third) that changed clearly between two screenshots. */
    private static double stageDiff(AvatarRoomActivity a, Bitmap x, Bitmap y) throws Exception {
        View st = (View) field(a, "glStage");
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> st.getLocationOnScreen(at));
        int x0 = Math.max(0, at[0]), y0 = Math.max(0, at[1]);
        int x1 = Math.min(Math.min(x.getWidth(), y.getWidth()), at[0] + st.getWidth());
        int y1 = Math.min(Math.min(x.getHeight(), y.getHeight()), at[1] + st.getHeight());
        if (x1 - x0 < 10 || y1 - y0 < 10) return 0;
        int w = x1 - x0, h = y1 - y0;
        int[] p = new int[w * h], q = new int[w * h];
        x.getPixels(p, 0, w, x0, y0, w, h);
        y.getPixels(q, 0, w, x0, y0, w, h);
        long seen = 0, changed = 0;
        for (int j = 0; j < h; j += 3) {
            for (int i = 0; i < w; i += 3) {
                int u = p[j * w + i], v = q[j * w + i];
                int dr = Math.abs(Color.red(u) - Color.red(v)), dg = Math.abs(Color.green(u) - Color.green(v)), db = Math.abs(Color.blue(u) - Color.blue(v));
                seen++;
                if (Math.max(dr, Math.max(dg, db)) > 48) changed++;
            }
        }
        return seen == 0 ? 0 : changed / (double) seen;
    }

    private static String triggerName(JSONObject character, String id) {
        JSONArray ts = character.optJSONArray("triggers");
        for (int i = 0; ts != null && i < ts.length(); i++) {
            JSONObject t = ts.optJSONObject(i);
            if (t != null && id.equals(t.optString("id"))) return t.optString("name");
        }
        return "";
    }

    private static String undoName(AvatarRoomActivity a) throws Exception {
        RoomEdit ed = (RoomEdit) field(a, "edit");
        String[] top = new String[1];
        Emu.ins().runOnMainSync(() -> top[0] = ed.undoName());
        return top[0];
    }

    private static UndoManager undo(FaditorEditorActivity a) throws Exception {
        return (UndoManager) field(a, "undoManager");
    }

    // ── the made-up voice ────────────────────────────────────────────────────────────────────────────────────────────

    private static short[] sound(double[][] parts, double seconds, long seed) {
        int n = (int) (seconds * SR);
        short[] s = new short[n];
        Random r = new Random(seed);
        for (int i = 0; i < n; i++) {
            double v = 0;
            for (double[] p : parts) v += p[1] * Math.sin(2 * Math.PI * p[0] * i / SR);
            v += (r.nextDouble() - 0.5) * 0.004;
            s[i] = (short) Math.round(Math.max(-1, Math.min(1, v)) * 32767);
        }
        return s;
    }

    private static void feed(LipCalibrator c, short[] s) {
        short[] chunk = new short[512];
        for (int i = 0; i < s.length; i += 512) {
            int n = Math.min(512, s.length - i);
            System.arraycopy(s, i, chunk, 0, n);
            c.push(chunk, n, SR);
        }
    }

    /** A plain shape to rig: a warm rounded bar on a clear ground, a stripe across so a bend shows. */
    private static void writePuppetPicture(File f) throws Exception {
        Bitmap b = Bitmap.createBitmap(360, 520, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFE8833A);
        c.drawRoundRect(110, 30, 250, 490, 70, 70, p);
        p.setColor(0xFF2B2B2B);
        for (int y = 90; y < 470; y += 70) c.drawRect(110, y, 250, y + 16, p);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    // ── finding and tapping (as AvatarFaceMaskTest) ──────────────────────────────────────────────────────────────────

    private static View find(Activity a, String txt) {
        View[] hit = new View[1];
        Emu.ins().runOnMainSync(() -> hit[0] = find(a.getWindow().getDecorView(), txt, false));
        return hit[0];
    }

    private static View findStarts(Activity a, String txt) {
        View[] hit = new View[1];
        Emu.ins().runOnMainSync(() -> hit[0] = find(a.getWindow().getDecorView(), txt, true));
        return hit[0];
    }

    private static View find(View v, String txt, boolean starts) {
        if (v instanceof TextView && v.isShown()) {
            String t = ((TextView) v).getText().toString();
            if (starts ? t.startsWith(txt) : t.equals(txt)) return v;
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View r = find(((ViewGroup) v).getChildAt(i), txt, starts);
            if (r != null) return r;
        }
        return null;
    }

    private static View findDesc(Activity a, String hover) {
        View[] hit = new View[1];
        Emu.ins().runOnMainSync(() -> hit[0] = findDesc(a.getWindow().getDecorView(), hover));
        return hit[0];
    }

    private static View findDesc(View v, String hover) {
        if (v.isShown() && v.getContentDescription() != null && hover.contentEquals(v.getContentDescription())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View r = findDesc(((ViewGroup) v).getChildAt(i), hover);
            if (r != null) return r;
        }
        return null;
    }

    /**
     * Picks the puppet pin named {@code name} (index {@code index}) by a tap on its chip in the Puppet tab, unless it is picked already;
     * a second tap if the first did not take. True when Studio's picked pin is that one.
     */
    private static boolean selectPin(FaditorEditorActivity a, String name, int index) throws Exception {
        for (int tries = 0; tries < 2; tries++) {
            if ((Integer) field(a, "puppetSelectedPin") == index) return true;
            View[] hit = new View[1];
            Emu.ins().runOnMainSync(() -> hit[0] = findChip(a.getWindow().getDecorView(), name));
            assertNotNull("the Puppet tab shows the pin chip " + name, hit[0]);
            tapInSightView(hit[0]);
            Emu.sleep(1500);
        }
        return (Integer) field(a, "puppetSelectedPin") == index;
    }

    /** The shown TextView saying exactly {@code txt} in the same row as {@code v}, or null. */
    private static View sibling(View v, String txt) {
        View[] hit = new View[1];
        Emu.ins().runOnMainSync(() -> {
            if (!(v.getParent() instanceof ViewGroup)) return;
            ViewGroup row = (ViewGroup) v.getParent();
            for (int i = 0; i < row.getChildCount(); i++) {
                View c = row.getChildAt(i);
                if (c != v && c instanceof TextView && c.isShown() && txt.equals(((TextView) c).getText().toString())) hit[0] = c;
            }
        });
        return hit[0];
    }

    /** A chip's words: a TextView saying exactly {@code txt} that is not the picked pin's name box (an EditText). */
    private static View findChip(View v, String txt) {
        if (v instanceof TextView && !(v instanceof android.widget.EditText) && v.isShown() && txt.equals(((TextView) v).getText().toString())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View r = findChip(((ViewGroup) v).getChildAt(i), txt);
            if (r != null) return r;
        }
        return null;
    }

    private static void tapDesc(Activity a, String hover) {
        View v = findDesc(a, hover);
        assertNotNull("no chip on screen has the hover label \"" + hover + "\"", v);
        tapInSightView(v);
    }

    private static void tapText(Activity a, String txt) {
        View v = find(a, txt);
        assertNotNull("nothing on screen says \"" + txt + "\"", v);
        tapInSightView(v);
    }

    private static void inSight(View v) {
        Emu.ins().runOnMainSync(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        Emu.sleep(300);
    }

    private static void tapInSightView(View v) {
        inSight(v);
        Emu.tap(v);
    }

    // ── reading and calling by name (no hooks in the app) ────────────────────────────────────────────────────────────

    private interface Job {
        void run() throws Exception;
    }

    private static void onMain(Job j) {
        Throwable[] err = new Throwable[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                j.run();
            } catch (Throwable t) {
                err[0] = t;
            }
        });
        if (err[0] != null) throw new AssertionError("on the main thread: " + err[0], err[0]);
    }

    private static Object call(Object o, String name, Class<?>[] types, Object... args) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, types);
                m.setAccessible(true);
                return m.invoke(o, args);
            } catch (NoSuchMethodException ignored) {
            }
        }
        throw new NoSuchMethodException(name);
    }

    private static Object field(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }
}
