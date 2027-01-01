package com.fadcam.looks;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.ui.faditor.ai.actions.StudioActions;
import com.fadcam.ui.faditor.ai.actions.StudioCtx;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.utils.RecordingStoragePaths;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

/**
 * STATE walk, what is added at the film's very end is in the exported film (STU-endadd). A small video makes the film grow by its
 * own length, a sprite of one picture by a new picture's; one Undo takes back both. A sprite put down in the middle still stays to
 * the end, and a saved project whose small video reaches past its film opens as long as it was.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkEndAddedFilmTest {
    private StateWalkMaskHand h;
    private StateWalkEditHand e;

    private void walk(String group, Look.Body body) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            body.run();
            h.end();
        }
    }

    private long total() { return e.s.timeline().getTotalDurationMs(); }

    private void lasts(String when, long ms) {
        h.look.info(when + ": the film is " + total() + " ms, due " + ms + "; " + e.s.told());
        if (Math.abs(total() - ms) > 50) throw new AssertionError(when + " the film is " + total() + " ms long, not " + ms);
    }

    private void at(long ms) {
        h.letGo();
        h.playhead(ms);
        Look.sleep(1500);
        if (e.s.head() != ms) throw new AssertionError("the playhead is at " + e.s.head() + ", not " + ms);
    }

    /** The exported film's picture at this moment. */
    private Bitmap inTheFilm(String film, long ms, String name) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            Bitmap b = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
            if (b == null) throw new AssertionError("the exported film has no picture at " + ms);
            e.save(b, name);
            return b;
        } finally { r.release(); }
    }

    private void filmLasts(String film, long ms) throws Exception {
        long is = StateWalkMaskHand.length(film);
        h.look.info("the exported film is " + is + " ms, due " + ms);
        if (Math.abs(is - ms) > 150) throw new AssertionError("the exported film is " + is + " ms long, not " + ms);
    }

    /** One Undo: the thing and the time it brought are gone; Redo brings back both. */
    private void oneUndo(int steps, long with) {
        if (h.steps() != steps + 1) throw new AssertionError("adding it took " + (h.steps() - steps) + " steps, not one");
        h.letGo();
        h.undoTo(steps);
        Look.sleep(1500);
        lasts("after Undo", 2000);
        if (!e.s.timeline().getOverlayClips().isEmpty() || !e.s.timeline().getSpriteOverlays().isEmpty()) throw new AssertionError("Undo left it there");
        h.redoTo(steps + 1);
        Look.sleep(1500);
        lasts("after Redo", with);
    }

    // ---- a small video

    /** By the person's own way: Add, Video overlay, Browse device, the film of 3 s, with the playhead at the end of a film of 2 s. */
    @Test public void aSmallVideo() throws Exception {
        StateWalkOwnChooserTest phone = new StateWalkOwnChooserTest();
        phone.things();
        try {
            walk("walk-endadd-video", () -> {
                h.open(StateWalkShapeHand.films("endadd video", "B2000"));
                at(2000);
                int steps = h.steps();
                h.tool("Add");
                h.press(h.look.want("Video overlay", 6000));
                h.press(h.look.want("Browse device", 10_000));
                h.press(h.look.wantPart("TEST walk overlay", 15_000));
                h.look.tap(Look.resumed().findViewById(R.id.file_pick_add));
                for (int i = 0; i < 60 && e.s.timeline().getOverlayClips().isEmpty(); i++) Look.sleep(500);
                if (e.s.timeline().getOverlayClips().isEmpty()) throw new AssertionError("the small video was not added");
                Look.sleep(3000);
                h.look.shot("added");
                Clip o = e.s.timeline().getOverlayClips().get(0);
                long longIs = o.getTrimmedDurationMs(), due = 2000 + longIs;
                h.look.info("the small video starts at " + o.getOverlayStartMs() + " and is " + longIs + " ms long");
                h.look.step("starts-at-the-end", () -> { if (o.getOverlayStartMs() != 2000) throw new AssertionError("it starts at " + o.getOverlayStartMs()); });
                h.look.step("the-film-grows", () -> lasts("with the small video", due));
                h.look.step("one-undo", () -> oneUndo(steps, due));
                h.look.step("on-the-screen", () -> {
                    at(3500);
                    isItsPicture("screen", e.s.now("screen-3500"), 1500);
                });
                String film = e.exportFilm("video");
                h.look.step("the-export-is-as-long", () -> filmLasts(film, due));
                for (long ms : new long[]{2500, 3500, 4500}) h.look.step("in-the-export-" + ms, () -> isItsPicture("export", inTheFilm(film, ms, "film-" + ms), ms - 2000));
                h.look.step("opened-again", () -> {
                    h.leaveAndReopen();
                    lasts("opened again", due);
                });
                h.look.step("deleted", () -> {
                    Look.main(() -> e.s.strip().selectLayerItemById(e.s.timeline().getOverlayClips().get(0).getId()));
                    Look.sleep(900);
                    h.tool("Delete");
                    h.look.tap(h.look.want("Remove", 8000));   // it asks first
                    Look.sleep(1500);
                    lasts("with the small video deleted", 2000);
                });
            });
        } finally {
            phone.tidy();
        }
    }

    /** The small video is the orange block's film, as large as the whole picture. */
    private void isItsPicture(String where, Bitmap b, long into) {
        StateWalkShapeHand.Frame is = StateWalkShapeHand.read(b), due = new StateWalkShapeHand.Frame('A', into * StateWalkShapeHand.FPS / 1000.0);
        String line = where + ", " + into + " ms into the small video: " + is + ", due " + due;
        h.look.info(line);
        if (!is.is(due, 2)) throw new AssertionError(line);
    }

    /** A film of the orange block, of this many pictures, as a picked file. */
    private static Uri file(int frames) throws Exception {
        File f = new File(Look.app().getCacheDir(), "TEST-endadd-" + frames + ".mp4");
        StateWalkFilmMaker.make(f, StateWalkShapeHand.FPS, frames, false);
        return Uri.fromFile(f);
    }

    /** As the chooser hands it over; the chooser itself is walked in aSmallVideo. */
    private Clip picked(int frames) throws Exception {
        int had = e.s.timeline().getOverlayClips().size();
        Uri f = file(frames);
        Look.call(h.a, "onOverlayVideoPicked", f);
        for (int i = 0; i < 40 && e.s.timeline().getOverlayClips().size() == had; i++) Look.sleep(250);
        if (e.s.timeline().getOverlayClips().size() != had + 1) throw new AssertionError("the small video was not added");
        Look.sleep(2000);
        return e.s.timeline().getOverlayClips().get(had);
    }

    private static long end(Clip o) { return o.getOverlayStartMs() + o.getTrimmedDurationMs(); }

    /** The film ends with this small video, or with its own last clip when the small video ends sooner. */
    private void follows(String when, Clip o) {
        h.look.info(when + ": the small video stands from " + o.getOverlayStartMs() + " to " + end(o));
        lasts(when, Math.max(2000, end(o)));
    }

    /** A finger on the small video's bar: on its right end, or held on its middle, and drawn along by this much time. */
    private void drag(Clip o, boolean byItsEnd, long ms) {
        Look.main(() -> e.s.strip().selectLayerItemById(o.getId()));
        Look.sleep(1200);
        RectF[] bar = {null};
        int[] at = new int[2];
        Look.main(() -> {
            e.s.strip().revealLayerRowForItem(o.getId());
            bar[0] = e.s.strip().layerItemRectInView(o.getId());
            e.s.strip().getLocationOnScreen(at);
        });
        if (bar[0] == null) throw new AssertionError("the small video has no bar");
        h.look.info("its bar is " + bar[0]);
        float perMs = bar[0].width() / o.getTrimmedDurationMs(), y = at[1] + bar[0].centerY();
        float x = at[0] + (byItsEnd ? bar[0].right - 3 * StateWalkShapeHand.dp() : bar[0].left + Math.min(bar[0].width() / 2, 40 * StateWalkShapeHand.dp()));
        long t = SystemClock.uptimeMillis();
        Look.touch(t, MotionEvent.ACTION_DOWN, x, y);
        Look.sleep(byItsEnd ? 60 : 900);
        for (int i = 1; i <= 20; i++) {
            Look.touch(t, MotionEvent.ACTION_MOVE, x + ms * perMs * i / 20, y);
            Look.sleep(30);
        }
        Look.sleep(300);
        Look.touch(t, MotionEvent.ACTION_UP, x + ms * perMs, y);
        Look.sleep(1500);
    }

    /** What is done with it later: cut shorter, drawn into the middle, another film in its place. The black under it follows and goes. */
    @Test public void theFilmFollowsIt() throws Exception {
        walk("walk-endadd-follows", () -> {
            h.open(StateWalkShapeHand.films("endadd follows", "B2000"));
            at(2000);
            Clip o = picked(90);
            follows("added", o);
            h.look.step("another-film-in-its-place", () -> {
                int steps = h.steps();
                Uri other = file(60);
                Look.call(h.a, "replaceFilm", o.getId(), other);
                for (int i = 0; i < 40 && h.steps() == steps; i++) Look.sleep(250);
                Look.sleep(1500);
                Clip now = e.s.timeline().getOverlayClips().get(0);
                if (now.getTrimmedDurationMs() > 2100) throw new AssertionError("the other film is " + now.getTrimmedDurationMs() + " ms long");
                follows("with another film", now);
                h.letGo();
                h.undoTo(steps);
                Look.sleep(1000);
                follows("with the first film again", e.s.timeline().getOverlayClips().get(0));
            });
            Clip it = e.s.timeline().getOverlayClips().get(0);
            h.look.step("cut-shorter", () -> {
                long was = it.getTrimmedDurationMs();
                drag(it, true, -1800);
                h.look.shot("shorter");
                if (it.getTrimmedDurationMs() > was - 1000) throw new AssertionError("it was not cut shorter: " + it.getTrimmedDurationMs());
                follows("cut shorter", it);
            });
            h.look.step("into-the-middle", () -> {
                int steps = h.steps();
                drag(it, false, -1700);
                h.look.shot("middle");
                if (end(it) > 2000) throw new AssertionError("it was not drawn into the middle: " + it.getOverlayStartMs() + " to " + end(it));
                follows("in the middle", it);
                if (e.s.timeline().getClipCount() != 1) throw new AssertionError("the black is still there: " + e.s.told());
                h.letGo();
                h.undoTo(steps);
                Look.sleep(1000);
                follows("at the end again", it);
            });
        });
    }

    /** A second one at the new end starts after the first, and the film grows again. */
    @Test public void aSecondOne() throws Exception {
        walk("walk-endadd-second", () -> {
            h.open(StateWalkShapeHand.films("endadd second", "B2000"));
            at(2000);
            Clip one = picked(90);
            long first = end(one);
            h.look.step("the-first", () -> lasts("with one", first));
            at(total());
            int steps = h.steps();
            Clip two = picked(60);
            h.look.shot("two");
            h.look.step("the-second", () -> {
                h.look.info("the second starts at " + two.getOverlayStartMs() + ", the first ends at " + first);
                if (Math.abs(two.getOverlayStartMs() - first) > 50) throw new AssertionError("the second starts at " + two.getOverlayStartMs() + ", not " + first);
                lasts("with two", end(two));
            });
            h.look.step("undo-takes-the-second", () -> {
                h.letGo();
                h.undoTo(steps);
                Look.sleep(1000);
                lasts("with one again", first);
            });
        });
    }

    /** Saved before this, with its small video running past the film: it opens and is exported as long as it was. */
    @Test public void aSavedProject() throws Exception {
        walk("walk-endadd-saved", () -> {
            FaditorProject p = StateWalkShapeHand.films("endadd saved", "B2000");
            Clip o = StateWalkShapeHand.clip('A', 3000);
            o.setLayerId("video");
            o.setOverlayStartMs(2000);
            p.getTimeline().addOverlayClip(o);
            h.open(p);
            h.look.step("as-long-as-it-was", () -> lasts("opened", 2000));
            String film = e.exportFilm("saved");
            h.look.step("the-export-too", () -> filmLasts(film, 2000));
        });
    }

    // ---- Joybot's own adds

    /** One of Joybot's tools, on a project that is not open. */
    public static void joybot(FaditorProject p, String tool, Object... args) throws Exception {
        java.lang.reflect.Constructor<?> k = StudioCtx.class.getDeclaredConstructors()[0];
        k.setAccessible(true);
        java.lang.reflect.Constructor<?> ears = k.getParameterTypes()[3].getDeclaredConstructor(Context.class);
        ears.setAccessible(true);
        Map<String, Object> with = new HashMap<>();
        for (int i = 0; i < args.length; i += 2) with.put((String) args[i], args[i + 1]);
        File dir = new ProjectStorage(Look.app()).projectDir(p.getId());
        StudioActions.registry().run((StudioCtx) k.newInstance(Look.app(), p.getId(), p, ears.newInstance(Look.app()), dir), tool, with);
    }

    /** A film among the app's own recordings, where Joybot finds it by its name. */
    public static File recorded(File film, String name) throws Exception {
        File there = new File(RecordingStoragePaths.getInternalCategoryDir(Look.app(), RecordingStoragePaths.Category.SCREEN, true), name + ".mp4");
        Files.copy(film.toPath(), there.toPath(), StandardCopyOption.REPLACE_EXISTING);
        VideoIndexRepository index = VideoIndexRepository.getInstance(Look.app());
        index.invalidateIndex();
        // FFmpeg's ARM code ends the app on this emulator: the lengths are known beforehand (as FilmSheetTest)
        for (cc.joycreator.takes.TakeFile f : index.getVideos(SharedPreferencesManager.getInstance(Look.app()))) {
            if (index.getCachedDuration(f.uri.toString()) <= 0) index.persistDurationToDb(f.uri.toString(), 3000);
        }
        return there;
    }

    public static void forget(File recorded) {
        recorded.delete();
        VideoIndexRepository.getInstance(Look.app()).invalidateIndex();
    }

    @Test public void joybotsVideo() throws Exception {
        File made = new File(Look.app().getCacheDir(), "TEST-endadd-bot.mp4");
        StateWalkFilmMaker.make(made, 30, 90, false);
        File film = recorded(made, "TEST endadd bot");
        try {
            walk("walk-endadd-bot-video", () -> {
                FaditorProject p = StateWalkShapeHand.films("endadd bot video", "B2000");
                joybot(p, "add_media", "file", "TEST endadd bot", "as", "layer", "atMs", 2000);
                h.open(p);
                h.look.step("the-film-grows", () -> lasts("with Joybot's small video", 5000));
            });
        } finally {
            forget(film);
        }
    }
    @Test public void joybotsSprite() throws Exception {
        walk("walk-endadd-bot-sprite", () -> {
            FaditorProject p = StateWalkShapeHand.films("endadd bot sprite", "B2000");
            SpriteSheet sheet = sheet();
            p.getSpriteSheets().add(sheet);
            joybot(p, "place_sprite", "sheet", sheet.getId(), "startMs", 2000);
            h.open(p);
            h.look.step("the-film-grows", () -> lasts("with Joybot's sprite", 7000));
        });
    }
    // ---- a sprite of one picture

    private SpriteOverlayItem place(SpriteSheet sheet) {
        Look.main(() -> {
            try {
                java.lang.reflect.Method m = h.a.getClass().getDeclaredMethod("showSpriteSheetActions", SpriteSheet.class);
                m.setAccessible(true);
                m.invoke(h.a, sheet);
            } catch (ReflectiveOperationException no) { throw new AssertionError(no); }
        });
        View place = h.look.want(Look.app().getString(R.string.sprite_sheet_action_place), 6000);
        Look.sleep(600);
        h.look.tap(place);
        for (int i = 0; i < 20 && e.s.timeline().getSpriteOverlays().isEmpty(); i++) Look.sleep(250);
        if (e.s.timeline().getSpriteOverlays().isEmpty()) throw new AssertionError("the sprite was not placed");
        Look.sleep(2000);
        return e.s.timeline().getSpriteOverlays().get(0);
    }

    private static SpriteSheet sheet() throws Exception {
        SpriteSheet sheet = SpriteSheet.create("TEST yellow", Uri.fromFile(StateWalkMaskHand.flat("endadd-sprite", StateWalkMaskHand.YELLOW)).toString());
        sheet.setGrid(1, 1);
        return sheet;
    }

    private SpriteSheet open(String name) throws Exception {
        FaditorProject p = StateWalkShapeHand.films("endadd " + name, "B2000");
        SpriteSheet sheet = sheet();
        p.getSpriteSheets().add(sheet);
        h.open(p);
        return h.project().spriteSheetById(sheet.getId());
    }

    private void yellow(String where, Bitmap b) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
            int c = b.getPixel(x, y), w = StateWalkMaskHand.YELLOW;
            if (Math.abs(Color.red(c) - Color.red(w)) < 50 && Math.abs(Color.green(c) - Color.green(w)) < 50 && Math.abs(Color.blue(c) - Color.blue(w)) < 50) n++;
        }
        double share = n / (double) (b.getWidth() * b.getHeight());
        h.look.info(where + ": the sprite is on " + StateWalkEditHand.pct(share) + " of the picture");
        if (share < 0.01) throw new AssertionError(where + ": the sprite is not there, " + StateWalkEditHand.pct(share));
    }

    @Test public void aSprite() throws Exception {
        walk("walk-endadd-sprite", () -> {
            SpriteSheet sheet = open("sprite");
            at(2000);
            int steps = h.steps();
            SpriteOverlayItem o = place(sheet);
            h.look.shot("added");
            h.look.info("the sprite stands from " + o.getStartMs() + " to " + (o.getEndMs() == Long.MAX_VALUE ? "the end" : o.getEndMs()));
            h.look.step("a-pictures-length", () -> { if (o.getStartMs() != 2000 || o.getEndMs() != 7000) throw new AssertionError("it stands from " + o.getStartMs() + " to " + o.getEndMs()); });
            h.look.step("the-film-grows", () -> lasts("with the sprite", 7000));
            h.look.step("one-undo", () -> oneUndo(steps, 7000));
            h.look.step("on-the-screen", () -> { at(5000); yellow("screen at 5000", e.s.now("screen-5000")); });
            String film = e.exportFilm("sprite");
            h.look.step("the-export-is-as-long", () -> filmLasts(film, 7000));
            for (long ms : new long[]{2500, 5000, 6800}) h.look.step("in-the-export-" + ms, () -> yellow("export at " + ms, inTheFilm(film, ms, "film-" + ms)));
        });
    }

    /** Anywhere else such a sprite stays to the end, and the film is as long as it was. */
    @Test public void aSpriteInTheMiddle() throws Exception {
        walk("walk-endadd-middle", () -> {
            SpriteSheet sheet = open("middle");
            at(1000);
            SpriteOverlayItem o = place(sheet);
            h.look.step("to-the-end", () -> { if (o.getStartMs() != 1000 || o.getEndMs() != Long.MAX_VALUE) throw new AssertionError("it stands from " + o.getStartMs() + " to " + o.getEndMs()); });
            h.look.step("as-long-as-it-was", () -> lasts("with the sprite", 2000));
        });
    }
}
