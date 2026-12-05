package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.net.Uri;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteOverlayView;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetRenderer;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.studio.CharacterLoader;
import cc.joycreator.avatar.studio.CharacterPosers;
import cc.joycreator.avatar.studio.RoomExportSheet;
import cc.joycreator.avatar.studio.SolverPoser;
import cc.joycreator.avatar.studio.StudioCharacter;

/**
 * The Codex X6 slice 2 audit's lost-work and wrong-picture findings for a character inside Video Studio
 * (tasks/audits/codex/Avatar_Studio_X6_Slice2_20261129.md), each shown failing on the code before its fix:
 * <ul>
 *   <li>C7 (not confirmed on the old code, kept as a guard): a character first drawn part-way through its item matches the export;</li>
 *   <li>C6: a new take at the same paused moment is drawn, not the old take's kept picture;</li>
 *   <li>C8: Send to Studio's character still arrives when the screen is rebuilt while it is being made ready;</li>
 *   <li>C12 (cheap part): the dropped item carries its character's ref, uid and take, on one colour clip;</li>
 *   <li>C9 / Claude M17: dropping the character again leaves the first picture file as it was, and Undo gives the
 *   shared sheet its old picture back;</li>
 *   <li>C2: Take back in one character's pop-up never takes back another character's pass;</li>
 *   <li>C3: Clear with no take makes no take and no undo step.</li>
 * </ul>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarStudioSolidTest {
    private static final int W = 720, H = 720;
    private static final long T = 7 * 1000L / 30;   // the eighth frame

    @After
    public void putBack() {
        CharacterPosers.install(SolverPoser::new);
    }

    @Test
    public void aCharacterIsDrawnAsItExportsWhereverItIsFirstSeen() throws Exception {
        Context app = Emu.ins().getTargetContext();
        File out = Emu.dir("solid");
        File assets = new File(app.getCacheDir(), "avatar-emu-solid");
        assets.mkdirs();
        StringBuilder log = new StringBuilder("studio solid draw\n");
        List<String> failed = new ArrayList<>();
        StudioCharacter.Prepared p = StudioCharacter.prepareNow(app, CharacterLoader.assetRef(CharacterAssets.TOPPS), assets);
        SpriteSheet sheet = new SpriteSheet(p.sheetId(), p.name, Uri.fromFile(p.picture).toString());
        sheet.setGrid(1, 1);
        String moving = StudioCharacter.json(AvatarStudioDrawTest.take(true));

        Bitmap exported = AvatarStudioDrawTest.export(app, AvatarStudioDrawTest.item(p, sheet, AvatarStudioDrawTest.take(true)), sheet);

        // C7: the preview's first picture of this item is at T (a scrub there, or the item scrolled into view)
        SpriteOverlayItem a = AvatarStudioDrawTest.item(p, sheet, AvatarStudioDrawTest.take(true));
        Bitmap first = drawn(app, a, sheet, new long[] {T}, null);
        double c7 = AvatarStudioDrawTest.share(first, exported, 32);
        log.append(String.format(Locale.ROOT, "C7 first drawn at %d ms vs export played to it: %.3f%% apart\n", T, c7 * 100));
        if (c7 >= 0.005) failed.add("C7");

        // C6: paused at T with a still take, then the take changes (a pass ended) and the same moment is drawn again
        SpriteOverlayItem b = AvatarStudioDrawTest.item(p, sheet, AvatarStudioDrawTest.take(false));
        long[] times = new long[9];
        for (int i = 0; i < 8; i++) times[i] = i * 1000L / 30;
        times[8] = T;
        Bitmap after = drawn(app, b, sheet, times, moving);
        Bitmap stillPic = drawn(app, AvatarStudioDrawTest.item(p, sheet, AvatarStudioDrawTest.take(false)), sheet, new long[] {0, T}, null);
        double c6 = AvatarStudioDrawTest.share(after, exported, 32), c6old = AvatarStudioDrawTest.share(after, stillPic, 32);
        log.append(String.format(Locale.ROOT, "C6 redrawn at %d ms after the take changed: %.3f%% apart from the new take's export, %.3f%% from the old take\n",
            T, c6 * 100, c6old * 100));
        if (c6 >= 0.005 || c6old < 0.01) failed.add("C6");

        Emu.save(exported, new File(out, "export-T.png"));
        Emu.save(first, new File(out, "c7-first-at-T.png"));
        Emu.save(after, new File(out, "c6-new-take-at-T.png"));
        Log.i(Emu.TAG, log.toString());
        try (FileOutputStream f = new FileOutputStream(new File(out, "draw.txt"))) { f.write(log.toString().getBytes("UTF-8")); }
        assertTrue("a character is drawn as it exports: " + failed + "\n" + log, failed.isEmpty());
    }

    @Test
    public void studioKeepsTheDropAndUndoesOnlyItsOwnSteps() throws Exception {
        StringBuilder log = new StringBuilder("studio solid drop\n");
        List<String> failed = new ArrayList<>();
        String ref = CharacterLoader.assetRef(CharacterAssets.TOPPS);
        Intent it = new Intent(Emu.ins().getTargetContext(), FaditorEditorActivity.class)
            .putExtra(RoomExportSheet.EXTRA_DROP_CHARACTER, ref)
            .putExtra(RoomExportSheet.EXTRA_DROP_KEY_COLOUR, 0)
            .putExtra(RoomExportSheet.EXTRA_OPEN_EXPORT, false);
        ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it);
        ActivityScenario<FaditorEditorActivity> lost = null;
        try {
            // C8: the screen is rebuilt (as unfolding or dark mode does) while the character is being made ready
            int before = characters().size();
            sc.recreate();
            SpriteOverlayItem item = AvatarX6PopupTest.waitForCharacter();
            List<SpriteOverlayItem> chars = characters();
            log.append("C8: characters before the rebuild ").append(before).append(", after ").append(chars.size()).append('\n');
            if (chars.size() != 1) failed.add("C8 drop kept through a rebuild, once");
            if (item == null) {
                // the drop was lost (the old code): a fresh Studio without a rebuild, so the checks after this one still run
                lost = sc;
                sc = ActivityScenario.launch(new Intent(it));
                item = AvatarX6PopupTest.waitForCharacter();
                log.append("C8: the drop was lost; the rest runs on a fresh Studio\n");
            }
            assertNotNull("Studio has the character " + failed + "\n" + log, item);
            final SpriteOverlayItem first = item;
            final FaditorEditorActivity[] ed = new FaditorEditorActivity[1];
            sc.onActivity(x -> ed[0] = x);

            // C12 (cheap): what the drop carries
            int clips = onMain(() -> project(ed[0]).getTimeline().getClipCount());
            boolean carries = ref.equals(first.getCharacterRef()) && first.getCharacterUid() != null && !first.getCharacterUid().isEmpty()
                && first.getCharacterTake() != null && first.getCharacterTakeOffsetMs() == 0;
            log.append("C12: ref/uid/take carried ").append(carries).append(", colour clips ").append(clips).append('\n');
            if (!carries || clips != 1) failed.add("C12 drop carries");

            // C9 / M17: the same character dropped again
            // the sheet is read from Studio's project each time (the project object can be replaced while it loads)
            final String sheetId = first.getSheetId();
            String oldUri = onMain(() -> project(ed[0]).spriteSheetById(sheetId).getSheetUri());
            File oldPic = new File(Uri.parse(oldUri).getPath());
            long oldTime = oldPic.lastModified(), oldSize = oldPic.length();
            Emu.sleep(1500);
            int stepsBeforeDrop = AvatarX6PopupTest.undoCount(ed[0]);
            // the same character (its uid, as a saved character keeps it) dropped again: the asset copy gets a new uid on
            // every load, so the drop is made ready here with the first item's uid, then put in as Studio's own drop does
            CharacterLoader.Loaded loaded = CharacterLoader.load(Emu.ins().getTargetContext(), ref);
            final StudioCharacter.Prepared again = StudioCharacter.prepareLoaded(Emu.ins().getTargetContext(), ref, loaded,
                AvatarStudioDrawTest.take(false), null, first.getCharacterUid(), oldPic.getParentFile());
            assertNotNull("the second drop made ready", again);
            log.append("second drop sheet ").append(again.sheetId()).append(" (first item's ").append(sheetId).append(")\n");
            sc.onActivity(x -> call(x, "insertStudioCharacter", new Class<?>[] {StudioCharacter.Prepared.class, long.class}, again, 0L));
            long end = System.currentTimeMillis() + 30000;
            while (System.currentTimeMillis() < end && characters().size() < 2) Emu.sleep(500);
            String newUri = onMain(() -> project(ed[0]).spriteSheetById(sheetId).getSheetUri());
            boolean oldKept = oldPic.exists() && oldPic.lastModified() == oldTime && oldPic.length() == oldSize;
            log.append("M17/C9: second drop ").append(characters().size() == 2).append(", first picture file untouched ").append(oldKept)
                .append(" (").append(oldUri).append(" -> ").append(newUri).append(")\n");
            if (!oldKept) failed.add("M17 picture rewritten outside undo");
            if (newUri.equals(oldUri)) failed.add("M17 the second drop's picture is not a step of its own");
            if (AvatarX6PopupTest.undoCount(ed[0]) == stepsBeforeDrop + 1) {
                Emu.ins().runOnMainSync(() -> undo(ed[0]));
                Emu.sleep(800);
                String undone = onMain(() -> project(ed[0]).spriteSheetById(sheetId).getSheetUri());
                boolean back = oldUri.equals(undone) && characters().size() == 1;
                log.append("C9: Undo of the second drop gives the sheet its old picture ").append(back).append('\n');
                if (!back) failed.add("C9 undo of a reused sheet");
                Emu.ins().runOnMainSync(() -> redo(ed[0]));
                Emu.sleep(800);
            } else {
                failed.add("C9 the second drop is not one step");
            }
            List<SpriteOverlayItem> two = characters();
            SpriteOverlayItem other = null;
            for (SpriteOverlayItem c : two) if (c != first) other = c;
            if (other == null) throw new AssertionError("the second character is not there " + failed + "\n" + log);

            // C2: a pass on the first character, then Take back in the second character's pop-up
            AvatarX6PopupTest.open(sc, first);
            Emu.tapText("Record a pass", 5000);
            Emu.sleep(600);
            AvatarX6PopupTest.dragAHand();
            Emu.tapText("Record a pass", 5000);
            Emu.sleep(1200);
            String afterPass = first.getCharacterTake();
            Emu.tapText("Close the pop-up", 5000);
            Emu.sleep(1500);
            AvatarX6PopupTest.open(sc, other);
            int steps = AvatarX6PopupTest.undoCount(ed[0]);
            Emu.tapText("Take back the last pass", 5000);
            Emu.sleep(1200);
            boolean firstKept = String.valueOf(afterPass).equals(String.valueOf(first.getCharacterTake()))
                && AvatarX6PopupTest.undoCount(ed[0]) == steps;
            log.append("C2: Take back in the other pop-up left the first character's pass ").append(firstKept)
                .append(" (steps ").append(steps).append(" -> ").append(AvatarX6PopupTest.undoCount(ed[0])).append(")\n");
            if (!firstKept) failed.add("C2 take back undid another character's pass");

            // C3: Clear with no take at all
            final SpriteOverlayItem fo = other;
            Emu.ins().runOnMainSync(() -> fo.setCharacterTake(null));
            int stepsC = AvatarX6PopupTest.undoCount(ed[0]);
            Emu.tapText("Throw this take away", 5000);
            Emu.sleep(1000);
            boolean nothing = AvatarX6PopupTest.undoCount(ed[0]) == stepsC && fo.getCharacterTake() == null;
            log.append("C3: Clear with no take made no step and no take ").append(nothing).append('\n');
            if (!nothing) failed.add("C3 clear with no take");
            Emu.tapText("Close the pop-up", 5000);
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (FileOutputStream f = new FileOutputStream(new File(Emu.dir("solid"), "drop.txt"))) { f.write(log.toString().getBytes("UTF-8")); }
            if (lost != null) Emu.closeSoon(lost, 1000);
            Emu.closeSoon(sc, 15000);
        }
        assertTrue("Studio keeps the drop and undoes only its own steps: " + failed + "\n" + log, failed.isEmpty());
    }

    /**
     * Studio's preview layer drawn at each of {@code times} in turn; with {@code takeBeforeLast}, the item's take is
     * changed just before the last time is drawn. The last picture.
     */
    private static Bitmap drawn(Context app, SpriteOverlayItem item, SpriteSheet sheet, long[] times, @Nullable String takeBeforeLast) {
        Bitmap[] result = new Bitmap[1];
        Emu.ins().runOnMainSync(() -> {
            SpriteSheetRenderer r = SpriteSheetRenderer.load(app, sheet, 1024);
            SpriteOverlayView v = new SpriteOverlayView(app);
            v.setInteractive(false);
            v.setData(Collections.singletonList(item), callback(sheet, r));
            v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, W, H);
            Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            for (int i = 0; i < times.length; i++) {
                if (takeBeforeLast != null && i == times.length - 1) item.setCharacterTake(takeBeforeLast);
                b.eraseColor(Color.TRANSPARENT);
                v.setPlayheadMs(times[i]);
                v.draw(c);
            }
            v.setData(Collections.emptyList(), callback(null, null));   // releases the character's puppet
            result[0] = b;
        });
        return result[0];
    }

    private static SpriteOverlayView.Callback callback(@Nullable SpriteSheet sheet, @Nullable SpriteSheetRenderer r) {
        return new SpriteOverlayView.Callback() {
            @NonNull @Override public RectF getVideoContentRect() { return new RectF(0, 0, W, H); }
            @Nullable @Override public SpriteSheet lookupSheet(@NonNull String id) { return sheet; }
            @Nullable @Override public SpriteSheetRenderer lookupRenderer(@NonNull String id) { return r; }
            @Override public void onSpriteChanged() { }
        };
    }

    private static List<SpriteOverlayItem> characters() throws Exception {
        List<SpriteOverlayItem> out = new ArrayList<>();
        Activity a = Emu.resumed();
        if (a == null) return out;
        for (SpriteOverlayView sv : AvatarX6PopupTest.find(a.getWindow().getDecorView(), SpriteOverlayView.class)) {
            for (SpriteOverlayItem i : AvatarX6PopupTest.items(sv)) if (i.isCharacter() && !out.contains(i)) out.add(i);
        }
        return out;
    }

    private static FaditorProject project(FaditorEditorActivity a) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField("project");
            f.setAccessible(true);
            return (FaditorProject) f.get(a);
        } catch (Exception e) {
            throw new AssertionError("cannot read Studio's project", e);
        }
    }

    private static Object undoManager(FaditorEditorActivity a) throws Exception {
        Field f = FaditorEditorActivity.class.getDeclaredField("undoManager");
        f.setAccessible(true);
        return f.get(a);
    }

    private static void undo(FaditorEditorActivity a) {
        try { Object um = undoManager(a); um.getClass().getMethod("undo").invoke(um); } catch (Exception e) { throw new AssertionError("cannot undo", e); }
    }

    private static void redo(FaditorEditorActivity a) {
        try { Object um = undoManager(a); um.getClass().getMethod("redo").invoke(um); } catch (Exception e) { throw new AssertionError("cannot redo", e); }
    }

    private static void call(Object o, String name, Class<?>[] types, Object... args) {
        try {
            Method m = o.getClass().getDeclaredMethod(name, types);
            m.setAccessible(true);
            m.invoke(o, args);
        } catch (Exception e) {
            throw new AssertionError(o.getClass().getSimpleName() + "." + name + " is gone; update this test", e);
        }
    }

    private interface Get<V> { V get(); }

    private static <V> V onMain(Get<V> g) {
        Object[] r = new Object[1];
        Emu.ins().runOnMainSync(() -> r[0] = g.get());
        @SuppressWarnings("unchecked") V v = (V) r[0];
        return v;
    }
}
