package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Another clip takes the place of the selected one: put in front of it, moved there, or left there by a delete. The
 * preview shows the one that is there now, and the playhead stays. The same clip picked again loads nothing.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioClipInFrontTest {
    private static final String RED = "red", GREEN = "green", BLUE = "blue", GREY = "grey";
    private static final long HEAD = 300;

    private FaditorProject p;
    private FaditorEditorActivity a;
    private EditorTimelineView t;
    private String name;
    private final List<String> wrong = new ArrayList<>();

    private interface Walk { void go() throws Exception; }

    @Test public void aCardBeforeAVideo() throws Exception { on("card-video", new String[]{GREY}, () -> { inFront(GREY, GREEN, 0, this::card); cardPlays(); }); }
    @Test public void aCardBeforeAPicture() throws Exception { on("card-picture", new String[]{RED}, () -> inFront(RED, GREEN, 0, this::card)); }
    @Test public void aPictureBeforeAVideo() throws Exception { on("picture-video", new String[]{GREY, RED}, () -> inFront(GREY, BLUE, this::picture)); }
    @Test public void aPictureBeforeAPicture() throws Exception { on("picture-picture", new String[]{RED}, () -> inFront(RED, BLUE, this::picture)); }
    @Test public void aVideoLayerIntoTheFilm() throws Exception {
        on("layer-in", new String[]{RED, BLUE}, () -> inFront(RED, GREY, () -> {
            t.selectLayerItemById(timeline(a).getOverlayClips().get(0).getId());
            invoke(a, "moveSelectedItemToMainTrack", new Class<?>[]{int.class}, 0);
        }));
    }
    @Test public void theFirstOneDeleted() throws Exception {
        on("delete", new String[]{RED, BLUE, GREY}, () -> inFront(RED, BLUE, () -> invoke(a, "deleteSelectedSegment", new Class<?>[0])));
    }
    @Test public void aVideoLeftInItsPlace() throws Exception {
        on("delete-video", new String[]{RED, GREY, BLUE}, () -> inFront(RED, GREY, () -> invoke(a, "deleteSelectedSegment", new Class<?>[0])));
    }
    @Test public void anotherDraggedThere() throws Exception {
        on("reorder", new String[]{RED, GREY, BLUE}, () -> inFront(RED, BLUE,
                () -> ((EditorTimelineView.OnSegmentActionListener) field(t, "listener")).onSegmentReordered(2, 0)));
    }

    /** Joybot, or another screen, puts a clip in front: the film in the player is the new one, and Undo brings the old one back. */
    @Test public void aVideoPutInFrontElsewhere() throws Exception {
        on("elsewhere", new String[]{RED, BLUE}, () -> inFront(RED, GREY, () -> {
            try {
                ProjectStorage s = (ProjectStorage) field(a, "projectStorage");
                FaditorProject other = s.fromJson(s.toJson((FaditorProject) field(a, "project")));
                other.getTimeline().addClip(0, clip(GREY));
                boolean taken = ((com.fadcam.ui.faditor.ai.AIChatState.LiveEditor) field(a, "joybotLive")).adopt(s.toJson(other), "Add a clip", "test");
                check("the change is taken in", taken, "refused");
            } catch (Exception e) { throw new AssertionError(e); }
        }));
    }

    /** The editor's own save, while it asks whether someone else changed the file. */
    @Test public void itsOwnSaveIsNotSomeoneElses() throws Exception {
        name = "own-save";
        p = new FaditorProject("TEST-front-" + name);
        p.getTimeline().addClip(clip(RED));
        ProjectStorage s = new ProjectStorage(MotionEmu.ins().getTargetContext());
        s.save(p);
        int took = 0, asked = 0;
        for (int i = 0; i < 300; i++) {
            p.setName("TEST-front-" + (i % 2 == 0 ? "own-save" : "own-save-longer"));
            s.saveAsync(p);
            for (long end = android.os.SystemClock.uptimeMillis() + 12; android.os.SystemClock.uptimeMillis() < end; asked++) {
                if (s.changedOutside(p.getId())) took++;
            }
        }
        check("none of its saves is taken for someone else's", took == 0, took + " of " + asked);
        assertTrue(name + ": " + wrong, wrong.isEmpty());
    }

    /** The same clip picked again, and a cut: the first half is the clip that is shown already. */
    @Test public void theSameOneAgain() throws Exception {
        on("again", new String[]{GREY, BLUE}, () -> {
            for (long at : new long[]{1200, 2100}) {
                seek(at);
                onMain(() -> invoke(a, "selectSegment", new Class<?>[]{int.class}, 0));
                Thread.sleep(700);
                stays("picked again at " + at, at, GREY);
            }
            seek(1500);
            onMain(() -> invoke(a, "splitAtPlayhead", new Class<?>[0]));
            Thread.sleep(1500);
            check("it is cut", timeline(a).getClipCount() == 3, timeline(a).getClipCount() + " clips");
            stays("cut", 1500, GREY);
            undo("performUndo");
            check("Undo joins it", timeline(a).getClipCount() == 2, timeline(a).getClipCount() + " clips");
            stays("joined again", 1500, GREY);
            onMain(() -> invoke(a, "selectSegment", new Class<?>[]{int.class}, 0));
            Thread.sleep(700);
            stays("picked after Undo", 1500, GREY);
        });
    }

    // ── what is asked of each ────────────────────────────────────────────────

    private void inFront(String before, String after, Runnable edit) throws Exception { inFront(before, after, HEAD, edit); }

    /** @param then where the playhead is after it: an added card is gone to, so it is at its start */
    private void inFront(String before, String after, long then, Runnable edit) throws Exception {
        seek(HEAD);
        onMain(() -> invoke(a, "selectSegment", new Class<?>[]{int.class}, 0));
        Thread.sleep(700);
        stays("before", HEAD, before);
        onMain(edit);
        Thread.sleep(2500);
        stays("at once", then, after);
        shot("at-once");
        Thread.sleep(9000);           // a card's own film is made meanwhile
        stays("a while later", then, after);
        undo("performUndo");
        stays("Undo", then, before);
        undo("performRedo");
        stays("Redo", then, after);
        int[] held = {0, 0};
        onMain(() -> {
            androidx.media3.common.Player at = ((androidx.media3.ui.PlayerView) field(a, "playerView")).getPlayer();
            held[0] = at == null ? 0 : at.getMediaItemCount();
            held[1] = p(a).getTimeline().getClipCount();
        });
        if (p(a).getTimeline().getTransitions().isEmpty()) {   // a film with a transition is played clip by clip
            check("Redo: one player has the whole film again", held[0] == held[1], held[0] + " of " + held[1] + " clips");
        }
        shot("redone");
        onMain(() -> invoke(a, "selectSegment", new Class<?>[]{int.class}, 0));
        Thread.sleep(900);
        stays("picked again", then, after);
    }

    /** A card goes into the film before its own film is made: the player waits for it, and then has it. */
    private void cardPlays() throws Exception {
        String[] got = {null, null};
        onMain(() -> {
            check("the player never tried a film that isn't there", ((java.util.Map<?, ?>) field(a, "unpoisonedRecoveryFailures")).isEmpty(),
                    String.valueOf(field(a, "unpoisonedRecoveryFailures")));
            Clip card = p(a).getTimeline().getClip(0);
            if (Build.SUPPORTED_ABIS[0].startsWith("arm")) return;
            File film = new File(card.getSourceUri().getPath());
            film.getParentFile().mkdirs();
            try { java.nio.file.Files.copy(new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_front.mp4").toPath(), film.toPath()); }
            catch (java.io.IOException e) { throw new AssertionError(e); }
            invoke(a, "cardsDrawn", new Class<?>[]{java.util.List.class}, java.util.Collections.singletonList(card));
        });
        Thread.sleep(3000);
        onMain(() -> {
            Clip card = p(a).getTimeline().getClip(0);
            got[0] = card.getSourceUri().toString();
            androidx.media3.common.Player at = ((androidx.media3.ui.PlayerView) field(a, "playerView")).getPlayer();
            for (int i = 0; at != null && i < at.getMediaItemCount(); i++) {
                if (card.getId().equals(at.getMediaItemAt(i).mediaId)) got[1] = String.valueOf(at.getMediaItemAt(i).localConfiguration.uri);
            }
        });
        check("once it is made, the player has the card's own film", got[0].equals(got[1]), got[1] + ", not " + got[0]);
        stays("with its film", 0, GREEN);
        if (Build.SUPPORTED_ABIS[0].startsWith("arm")) return;
        // Its page changed, and Undo before the new film is made: the player has the first film again.
        onMain(() -> {
            Clip card = p(a).getTimeline().getClip(0);
            String old = com.fadcam.ui.faditor.slides.SlideHtmlReader.read(new File(Uri.parse(card.getGeneratedSource().htmlUri).getPath()));
            invoke(a, "applySlideCodeEdit", new Class<?>[]{Clip.class, String.class, String.class, boolean.class}, card, old, old.replace("HELLO", "OTHER"), true);
        });
        Thread.sleep(2500);
        onMain(() -> { got[1] = inPlayer(); });
        check("a changed page has no film yet, and the player waits", !got[0].equals(got[1]), "" + got[1]);
        undo("performUndo");
        onMain(() -> { got[1] = inPlayer(); });
        check("Undo of its page: the player has the first film", got[0].equals(got[1]), got[1] + ", not " + got[0]);
    }

    /** What the player holds in the place of the first clip. */
    private String inPlayer() {
        Clip first = p(a).getTimeline().getClip(0);
        androidx.media3.common.Player at = ((androidx.media3.ui.PlayerView) field(a, "playerView")).getPlayer();
        for (int i = 0; at != null && i < at.getMediaItemCount(); i++) {
            if (first.getId().equals(at.getMediaItemAt(i).mediaId)) return String.valueOf(at.getMediaItemAt(i).localConfiguration.uri);
        }
        return null;
    }

    private static FaditorProject p(FaditorEditorActivity a) { return (FaditorProject) field(a, "project"); }

    private void undo(String which) throws Exception {
        onMain(() -> invoke(a, which, new Class<?>[0]));
        Thread.sleep(2500);
    }

    private void stays(String when, long head, String colour) throws Exception {
        long[] at = {0};
        onMain(() -> at[0] = t.getPlayheadPositionMs());
        check(when + ": the playhead stays", Math.abs(at[0] - head) <= 40, at[0] + " ms, not " + head);
        // The picture before it stays (or the view is black) while the new one is decoded, which takes a slow emulator seconds.
        String seen = seen();
        long since = android.os.SystemClock.uptimeMillis(), late = 0;
        while (!seen.startsWith(colour) && late < 6000) {
            Thread.sleep(250);
            seen = seen();
            late = android.os.SystemClock.uptimeMillis() - since;
        }
        if (late > 0) MotionEmu.log("INFO  " + when + ": the picture came " + late + " ms late");
        if (seen.startsWith("black")) {
            onMain(() -> MotionEmu.log("INFO  black: " + state()));
            // One thing after another, the least first: what brings it says what was missing.
            String[] tries = {"a seek", "the view given again", "loaded again", "played for a second"};
            for (int i = 0; i < tries.length; i++) {
                final int which = i;
                onMain(() -> {
                    androidx.media3.ui.PlayerView v = (androidx.media3.ui.PlayerView) field(a, "playerView");
                    androidx.media3.exoplayer.ExoPlayer pl = (androidx.media3.exoplayer.ExoPlayer) v.getPlayer();
                    long now = pl.getCurrentPosition();
                    if (which == 0) { pl.seekTo(now + 40); pl.seekTo(now); }
                    if (which == 1) { pl.clearVideoTextureView((android.view.TextureView) v.getVideoSurfaceView()); pl.setVideoTextureView((android.view.TextureView) v.getVideoSurfaceView()); }
                    if (which == 2) { pl.stop(); pl.prepare(); }
                    if (which == 3) pl.play();
                });
                Thread.sleep(which == 3 ? 1000 : 2500);
                String then = seen();
                onMain(() -> { if (which == 3) ((androidx.media3.ui.PlayerView) field(a, "playerView")).getPlayer().pause(); MotionEmu.log("INFO  black, after " + tries[which] + ": " + then + "; " + state()); });
                if (!then.startsWith("black")) break;
            }
        }
        check(when + ": the preview is " + colour, seen.startsWith(colour), seen);
    }

    /** Why a picture may be missing: is a frame drawn, is it on the view, and does something lie over it? */
    private String state() {
        androidx.media3.ui.PlayerView v = (androidx.media3.ui.PlayerView) field(a, "playerView");
        androidx.media3.exoplayer.ExoPlayer pl = (androidx.media3.exoplayer.ExoPlayer) v.getPlayer();
        android.view.TextureView tv = (android.view.TextureView) v.getVideoSurfaceView();
        View cover = v.findViewById(androidx.media3.ui.R.id.exo_shutter);
        Bitmap b = tv.getBitmap();
        androidx.media3.exoplayer.DecoderCounters c = pl.getVideoDecoderCounters();
        if (c != null) c.ensureUpdated();
        return "frame of " + (tv.getSurfaceTexture() == null ? "no texture" : "" + tv.getSurfaceTexture().getTimestamp() / 1_000_000) + " now " + System.nanoTime() / 1_000_000 + ", its own player " + (pl == ((com.fadcam.ui.faditor.player.FaditorPlayerManager) field(a, "playerManager")).activeVideoPlayer())
                + ", state " + pl.getPlaybackState() + " at " + pl.getCurrentPosition() + ", view " + v.getVisibility() + "/" + v.getAlpha() + ", cover "
                + cover.getVisibility() + ", texture " + tv.isAvailable() + "/" + tv.getAlpha() + " " + (b == null ? "none" : Integer.toHexString(b.getPixel(b.getWidth() / 2, b.getHeight() / 2)))
                + ", drawn " + (c == null ? "?" : c.renderedOutputBufferCount + " skipped " + c.skippedOutputBufferCount + " queued " + c.queuedInputBufferCount)
                + ", tracks " + pl.getCurrentTracks().getGroups().size() + ", size " + pl.getVideoSize().width;
    }

    /** Undo and Redo again and again: the picture is there each time. */
    @Test public void undoneAndRedoneCard() throws Exception {
        on("card-again", new String[]{GREY}, () -> { inFront(GREY, GREEN, 0, this::card); again(GREEN); });
    }
    @Test public void undoneAndRedoneDelete() throws Exception {
        on("delete-again", new String[]{RED, GREY, BLUE}, () -> {
            inFront(RED, GREY, () -> invoke(a, "deleteSelectedSegment", new Class<?>[0]));
            again(GREY);
        });
    }
    private void again(String after) throws Exception {
        String before = after.equals(GREEN) ? GREY : RED;
        for (int i = 0; i < 5; i++) {
            undo("performUndo");
            stays("Undo " + i, after.equals(GREEN) ? 0 : HEAD, before);
            undo("performRedo");
            stays("Redo " + i, after.equals(GREEN) ? 0 : HEAD, after);
        }
    }

    /** The colour around the middle of the preview, as it is on the screen. */
    private String seen() throws Exception {
        int[] m = new int[2];
        onMain(() -> {
            View v = (View) field(a, "playerView");
            v.getLocationOnScreen(m);
            m[0] += v.getWidth() / 2;
            m[1] += v.getHeight() / 2;
        });
        Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
        if (b == null) return "no picture";
        Bitmap soft = b.copy(Bitmap.Config.ARGB_8888, false);
        long r = 0, g = 0, bl = 0, n = 0;
        for (int y = -60; y <= 60; y += 4) for (int x = -60; x <= 60; x += 4) {
            int c = soft.getPixel(Math.max(0, Math.min(soft.getWidth() - 1, m[0] + x)), Math.max(0, Math.min(soft.getHeight() - 1, m[1] + y)));
            r += Color.red(c); g += Color.green(c); bl += Color.blue(c); n++;
        }
        int R = (int) (r / n), G = (int) (g / n), B = (int) (bl / n);
        int most = Math.max(R, Math.max(G, B)), least = Math.min(R, Math.min(G, B));
        String c = most < 24 ? "black" : most - least < 45 ? GREY : most == R ? RED : most == G ? GREEN : BLUE;
        return c + " (" + R + " " + G + " " + B + ")";
    }

    // ── the pieces ───────────────────────────────────────────────────────────

    private void on(String called, String[] film, Walk walk) throws Exception {
        name = called;
        p = new FaditorProject("TEST-front-" + called);
        Timeline tl = p.getTimeline();
        for (String c : film) tl.addClip(clip(c));
        if (film.length > 2) tl.addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 400, 1));   // the player that takes one clip at a time
        if (called.equals("layer-in")) {
            Clip over = clip(GREY);
            over.setLayerId(tl.createLayerTrack(TrackKind.LAYER, "Layer"));
            over.setOverlayStartMs(3500);
            tl.addOverlayClip(over);
        }
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            t = (EditorTimelineView) field(a, "editorTimeline");
            Thread.sleep(6000);
            walk.go();
        }
        MotionEmu.log("INFO  " + name + ": " + wrong.size() + " wrong");
        assertTrue(name + ": " + wrong, wrong.isEmpty());
    }

    private static Clip clip(String colour) throws Exception {
        File dir = MotionEmu.ins().getTargetContext().getCacheDir();
        if (colour.equals(GREY)) {
            File shot = new File(dir, "TEST_front.mp4");
            if (!shot.isFile()) MotionFootageTransitionTest.film(shot, 640, 360, 105, true);
            pictures(shot);
            // From half a second in: an emulator's encoder may leave a film's very first picture black, whatever plays it.
            Clip c = new Clip(Uri.fromFile(shot), 3500);
            c.setInPointMs(500);
            c.setOutPointMs(3500);
            return c;
        }
        Clip c = new Clip(still(colour), 3_600_000);
        c.setImageClip(true);
        c.setOutPointMs(3000);
        return c;
    }

    /** What the grey film itself holds, read without the player: a black preview over a black picture is no fault of the app's. */
    private static void pictures(File film) throws Exception {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(film.getPath());
            for (long at : new long[]{0, 500}) {
                Bitmap b = r.getFrameAtTime(at * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST);
                MotionEmu.log("INFO  the grey film's own picture at " + at + ": " + (b == null ? "none" : Integer.toHexString(b.getPixel(b.getWidth() / 2, b.getHeight() / 2))));
            }
        } finally { r.release(); }
    }

    private static Uri still(String colour) throws Exception {
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_front_" + colour + ".png");
        Bitmap b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour.equals(RED) ? 0xFFC81E1E : 0xFF1E1EC8);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        return Uri.fromFile(f);
    }

    private void picture() {
        try {
            invoke(a, "insertStillClipAfterSelected", new Class<?>[]{Uri.class, String.class, long.class, String.class, String.class},
                    still(BLUE), "blue", 2000L, "insert", "Add blue");
        } catch (Exception e) { throw new AssertionError(e); }
    }

    private void card() { card(a); }

    static void card(FaditorEditorActivity a) {
        String html = "<!doctype html><!-- faditor-slide-contract v1 --><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;background:#1ec81e;color:#fff}"
                + "#stage{width:1920px;height:1080px;position:relative;overflow:hidden;background:#1ec81e}#label{font-size:60px}</style></head><body><div id=\"stage\">"
                + "<div id=\"label\">HELLO</div></div><script src=\"gsap.min.js\"></script><script src=\"faditor_runtime.js\"></script><script>"
                + "const tl = gsap.timeline({ paused: true });tl.to('#label', { x: 40, duration: 1 });Faditor.register(tl, 1000);</script></body></html>";
        if (!Build.SUPPORTED_ABIS[0].startsWith("arm")) noFilms(a);
        invoke(a, "importSlideHtml", new Class<?>[]{String.class, String.class, boolean.class}, html, "test", false);
    }

    /** A card's own film is made on a real phone only: FFmpeg's ARM code crashes this kind of emulator. */
    private static void noFilms(FaditorEditorActivity a) {
        try {
            java.lang.reflect.Field f = FaditorEditorActivity.class.getDeclaredField("slideRenderExecutor");
            f.setAccessible(true);
            f.set(a, new java.util.concurrent.ThreadPoolExecutor(1, 1, 1, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingQueue<>()) {
                @Override public void execute(Runnable r) { }
            });
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void seek(long ms) throws Exception {
        onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, ms));
        Thread.sleep(900);
    }

    private void check(String what, boolean ok, String got) {
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + name + ": " + what + (ok ? "" : " [" + got + "]"));
        if (!ok) { wrong.add(what + " [" + got + "]"); shot("wrong-" + wrong.size()); }
    }

    private void shot(String called) {
        try {
            Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
            if (b != null) MotionEmu.save(b, new File(MotionEmu.dir(p.getName()), called + ".png"));
        } catch (Exception e) { MotionEmu.log("INFO  no picture: " + e); }
    }
}
