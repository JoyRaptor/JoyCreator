package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.media.FileLine;
import com.fadcam.media.FilmFile;
import com.fadcam.media.OldRecorder;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.library.VideoLengths;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToLongFunction;

import cc.joycreator.film.OldFilmLength;
import cc.joycreator.film.RealFilmLength;

/**
 * CAP-lengthlie: a take that stopped on the first picture of a piece read seconds too short, and Studio cut its clip to that as
 * the project opened. The films are written here by the recorders' own file writers, old and ours. What the newer code alone has
 * is found by name, so that the test also runs, and fails, on the code from before.
 */
@RunWith(AndroidJUnit4.class)
public class FilmEndTest extends EdgeChecks {
    private static final int W = 320, H = 240, FPS = 10, KEY = 25, RATE = 48000;

    private final List<File> files = new ArrayList<>();
    private final List<String> made = new ArrayList<>();
    private ProjectStorage st;
    private boolean saved, was;

    private static final class Sample {
        long us;
        int flags;
        ByteBuffer data;
    }

    private static List<Sample> pictures, sounds;
    private static MediaFormat pictureIs, soundIs;

    @Before public void ready() throws Exception {
        out = Emu.dir("film-end");
        half();
        st = new ProjectStorage(app);
        saved = OldRecorder.saved(app);
        was = OldRecorder.on(app);
        if (pictures == null) encode();
    }

    @After public void tidy() throws Exception {
        second(null);
        if (saved) OldRecorder.set(app, was);
        else OldRecorder.forget(app);
        for (String id : made) st.delete(id);
        for (File f : files) f.delete();
        Assert.assertEquals("checks that failed (see the FAIL lines)", 0, fails);
    }

    // ---- the readers

    @Test public void aTheLengths() {
        for (boolean old : new boolean[]{true, false}) {
            String who = old ? "the old recorder's writer, " : "ours, ";
            step(who + "sound to the end", () -> reads(who + "sound to the end", film(old, 50, 0, 5.1, 0), 5100));
            step(who + "sound that came late", () -> reads(who + "sound that came late", film(old, 50, 0, 5.2, 3.5), 5200));
            step(who + "sound that ended early", () -> reads(who + "sound that ended early", film(old, 50, 0, 2.8, 0), 5000));
            step(who + "silent", () -> reads(who + "silent", film(old, 50, 0, 0, 0), 5000));
            step(who + "several last pictures", () -> reads(who + "several last pictures", film(old, 57, 0, 5.8, 0), 5800));
        }
    }

    private void reads(String what, File f, long really) throws Exception {
        long real = RealFilmLength.of(app, f, Uri.fromFile(f)), android = VideoLengths.probe(app, Uri.fromFile(f));
        long[] ends = ends(f);
        check(Math.abs(Math.max(ends[0], ends[1]) - really) < 150, what + ": the film was made as meant, picture to " + ends[0] + " ms, sound to " + ends[1]);
        int last = lastPiece(f);
        // (with sound to the end the writers close the piece otherwise: that film was never read wrong, it is the one to compare with)
        if (!what.contains("sound to the end")) check(last == 1 == !what.contains("several"), "NOT TRIED unless this passes: the last piece holds " + last + " pictures");
        check(Math.abs(real - really) < 150, what + ": Joy Creator reads " + real + " ms, really " + really);
        Log.i(Emu.TAG, "STANDIN " + what + ": Android's own reader says " + android + " ms, really " + really
                + (Math.abs(android - really) <= 500 ? "" : ", WRONG") + "; FFprobe runs here: " + VideoLengths.ffprobeRuns());
    }

    /** How many pictures the film's last piece holds. The picture's track is the second one here, or the only one. */
    private static int lastPiece(File f) throws Exception {
        ByteBuffer b = ByteBuffer.wrap(java.nio.file.Files.readAllBytes(f.toPath()));
        int pictures = 0;
        for (int at = 0; at + 8 <= b.limit() && b.getInt(at) >= 8; at += b.getInt(at)) {
            if (b.getInt(at + 4) != 0x6D6F6F66) continue;           // moof
            pictures = 0;
            for (int in = at + 8, end = at + b.getInt(at); in < end; in += b.getInt(in)) {
                if (b.getInt(in + 4) != 0x74726166) continue;       // traf
                int track = 0, n = 0;
                for (int k = in + 8, stop = in + b.getInt(in); k < stop; k += b.getInt(k)) {
                    if (b.getInt(k + 4) == 0x74666864) track = b.getInt(k + 12);        // tfhd
                    if (b.getInt(k + 4) == 0x7472756E) n += b.getInt(k + 12);           // trun
                }
                if (track == picture(f)) pictures = n;
            }
        }
        return pictures;
    }

    private static int picture(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(f.getPath());
        int n = 0;
        for (int i = 0; i < x.getTrackCount(); i++) if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith("video")) n = i + 1;
        x.release();
        return n;
    }

    /** The last picture's and the last sound's own times. */
    private static long[] ends(File f) throws Exception {
        long[] end = new long[2];
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(f.getPath());
        for (int i = 0; i < x.getTrackCount(); i++) x.selectTrack(i);
        for (long t; (t = x.getSampleTime()) >= 0; ) {
            int k = String.valueOf(x.getTrackFormat(x.getSampleTrackIndex()).getString(MediaFormat.KEY_MIME)).startsWith("video") ? 0 : 1;
            end[k] = Math.max(end[k], t / 1000);
            if (!x.advance()) break;
        }
        x.release();
        return end;
    }

    // ---- Studio

    /** Opened, closed, opened again: nobody touched the film, so its end is still there. */
    @Test public void bTheEndStays() {
        for (boolean old : new boolean[]{true, false}) step(old ? "the old recorder's" : "ours", () -> {
            File f = film(old, 50, 0, 5.2, 3.5);       // the kind that was read as 4468 ms
            check(lastPiece(f) == 1, "NOT TRIED unless this passes: the film's last piece holds " + lastPiece(f) + " picture");
            FaditorProject p = new FaditorProject("TEST film end " + (old ? "old" : "ours"));
            p.getTimeline().addClip(new Clip(Uri.fromFile(f), 5200));
            String id = keep(p);
            for (int visit = 1; visit <= 2; visit++) {
                FaditorEditorActivity a = editor(id);
                Emu.sleep(5000);
                Clip c = timeline(a).getClip(0);
                check(c.getOutPointMs() == 5200, "visit " + visit + ": the clip ends at " + c.getOutPointMs() + " ms, was 5200");
                shot((old ? "old" : "ours") + "-visit" + visit);
                if (visit == 2) toTheEnd(a);
                close(a);
                check(end(id, 0) == 5200, "visit " + visit + ": the saved project's clip ends at " + end(id, 0) + " ms");
            }
        });
    }

    /** The player on the film in pieces itself: its length, and a jump to its last moments. */
    private void toTheEnd(FaditorEditorActivity a) throws Exception {
        Object m = get(a, "playerManager");
        long lasts = ui(() -> ((androidx.media3.exoplayer.ExoPlayer) call(m, "activeVideoPlayer")).getDuration());
        check(Math.abs(lasts - 5200) < 150, "the player says it lasts " + lasts + " ms");
        ui(() -> { ((androidx.media3.exoplayer.ExoPlayer) call(m, "activeVideoPlayer")).seekTo(4900); return null; });
        Emu.sleep(3000);
        long at = ui(() -> ((androidx.media3.exoplayer.ExoPlayer) call(m, "activeVideoPlayer")).getCurrentPosition());
        check(Math.abs(at - 4900) < 150, "a jump to 4900 ms stands at " + at + " ms");
    }

    /** Clips that do run past their films (a silent take read 2 s too long): all in one go, told in one line, one Undo. */
    @Test public void cReallyShorter() {
        step("really shorter", () -> {
            File silent = film(true, 50, 0, 0, 0), late = film(true, 50, 0, 5.2, 3.5);
            FaditorProject p = new FaditorProject("TEST film end shorter");
            Timeline t = p.getTimeline();
            t.addClip(new Clip(Uri.fromFile(silent), 7000));
            Clip still = new Clip(SolidColourFile.ensure(app, 0xFF2F6FDF, 0f), 3000);
            still.setSourceDurationMs(3_600_000L);
            still.setImageClip(true);
            t.addClip(still);
            t.addClip(new Clip(Uri.fromFile(late), 8200));
            t.addClip(new Clip(still, "TEST-last"));
            TextOverlayItem title = new TextOverlayItem("over the last", 0xFFFFFFFF, 0.5f, 0.5f, 0.08f, 0f);
            title.setTimeRange(18_500, 20_000);
            t.addTextOverlay(title);
            AudioClip sound = new AudioClip(Uri.fromFile(late), 5200);
            sound.setLabel("TEST after");
            sound.setOffsetMs(18_600);
            sound.setLayerId("audio");
            t.addAudioClip(sound, false);
            String id = keep(p);
            second(u -> u.equals(Uri.fromFile(silent)) ? 5000 : u.equals(Uri.fromFile(late)) ? 5200 : 0);
            List<String> said = listen();
            FaditorEditorActivity a = editor(id);
            String says = app.getResources().getIdentifier("studio_film_end_many", "string", app.getPackageName()) == 0 ? "?"
                    : app.getString(app.getResources().getIdentifier("studio_film_end_many", "string", app.getPackageName()), "1, 3", "5 s");
            boolean told = until(60_000, () -> said.contains(says));
            boolean covered = (Boolean) get(a, "openingOverlayPending");
            boolean seen = until(3000, FilmEndTest::stands);        // it grows in for 0.4 s
            shot("shorter-told");
            check(seen, "the sentence stands on the screen, whole");
            check(!covered, "the opening's cover is gone when it says so");
            check(told, "it says: " + says + " (heard: " + said + ")");
            Timeline now = timeline(a);
            check(Math.abs(now.getClip(0).getOutPointMs() - 5000) < 150 && Math.abs(now.getClip(2).getOutPointMs() - 5200) < 150,
                    "both end where their films do: " + now.getClip(0).getOutPointMs() + ", " + now.getClip(2).getOutPointMs());
            long less = 15_200 - now.getClip(0).getOutPointMs() - now.getClip(2).getOutPointMs();
            check(starts(now) == 18_500 - less && now.getAudioClips().get(0).getOffsetMs() == 18_600 - less,
                    "the title and the sound after them went along by " + less + ": " + starts(now) + ", " + now.getAudioClips().get(0).getOffsetMs());
            Emu.sleep(6000);
            // (a true cut may be saved by the clock: it is told, the old project is kept, and one Undo brings it back)
            Log.i(Emu.TAG, "6 s after the cut the file says: " + end(id, 0) + ", " + end(id, 2));
            File[] copies = new File(st.projectDir(id), "backups").listFiles((d, n) -> n.startsWith("replaced-"));
            check(copies != null && copies.length == 1, "a copy of the project was kept: " + (copies == null ? 0 : copies.length));
            Object undo = get(a, "undoManager");
            check(((Number) call(undo, "getUndoCount")).intValue() == 1, "one Undo step: " + call(undo, "getUndoCount"));
            ui(() -> call(a, "performUndo"));
            Emu.sleep(6000);
            check(now.getClip(0).getOutPointMs() == 7000 && now.getClip(2).getOutPointMs() == 8200 && starts(now) == 18_500
                    && now.getAudioClips().get(0).getOffsetMs() == 18_600, "one Undo puts all of it back, and it stays: " + now.getClip(0).getOutPointMs()
                    + ", " + now.getClip(2).getOutPointMs() + ", " + starts(now) + ", " + now.getAudioClips().get(0).getOffsetMs());
            shot("shorter-undone");
            close(a);
        });
    }

    /** What the person does after the cut is saved as ever, also when showing the cut went wrong; and left at once, one Undo still brings it back. */
    @Test public void gSavedAfterTheCut() {
        step("an edit right after the cut", () -> {
            String id = tooLong("TEST film end edit");
            FaditorEditorActivity a = editor(id);
            check(isCut(a), "it is cut");
            check(savesAnEdit(a, id, "one"), "an edit right after the cut is saved by itself");
            boolean thrown = ui(() -> {
                java.lang.reflect.Method m = FaditorEditorActivity.class.getDeclaredMethod("showLayerTimes", Runnable.class);
                m.setAccessible(true);
                try {
                    m.invoke(a, (Runnable) () -> { throw new IllegalStateException("TEST: the refresh went wrong"); });
                    return false;
                } catch (java.lang.reflect.InvocationTargetException e) {
                    return e.getCause() instanceof IllegalStateException;
                }
            });
            check(thrown, "the refresh went wrong");
            check(savesAnEdit(a, id, "two"), "an edit after an error in the refresh is saved by itself");
            close(a);
        });
        step("left right after the cut", () -> {
            String id = tooLong("TEST film end left");
            FaditorEditorActivity a = editor(id);
            check(isCut(a), "it is cut");
            close(a);
            check(end(id, 0) == 5000, "leaving saves it, cut: " + end(id, 0));
            File[] copies = new File(st.projectDir(id), "backups").listFiles((d, n) -> n.startsWith("replaced-"));
            check(copies != null && copies.length == 1, "one copy stands: " + (copies == null ? 0 : copies.length));
            String old = copies == null || copies.length == 0 ? "" : new String(java.nio.file.Files.readAllBytes(copies[0].toPath()), "UTF-8");
            check(old.contains("7000"), "the copy has the length from before the cut");
            FaditorEditorActivity b = editor(id);
            Emu.sleep(4000);
            ui(() -> call(b, "performUndo"));
            Emu.sleep(2000);
            check(timeline(b).getClip(0).getOutPointMs() == 7000, "opened again, one Undo puts it back: " + timeline(b).getClip(0).getOutPointMs());
            close(b);
        });
    }

    /** A project with one clip of 7 s on a film of 5 s, and a second reading that says so. */
    private String tooLong(String name) throws Exception {
        File f = film(true, 50, 0, 0, 0);
        FaditorProject p = new FaditorProject(name);
        p.getTimeline().addClip(new Clip(Uri.fromFile(f), 7000));
        second(u -> 5000);
        return keep(p);
    }

    private boolean isCut(FaditorEditorActivity a) {
        return until(60_000, () -> {
            try { return ui(() -> timeline(a).getClip(0).getOutPointMs() == 5000); } catch (Exception e) { return false; }
        });
    }

    /** A title laid down the way every edit ends; the app's own wait is 3 s. */
    private boolean savesAnEdit(FaditorEditorActivity a, String id, String words) throws Exception {
        int had = timeline(a).getTextOverlays().size();
        ui(() -> {
            TextOverlayItem t = new TextOverlayItem(words, 0xFFFFFFFF, 0.5f, 0.5f, 0.08f, 0f);
            t.setTimeRange(had * 1000L, had * 1000L + 900);
            timeline(a).addTextOverlay(t);
            return call(a, "scheduleAutoSave");
        });
        return until(12_000, () -> new ProjectStorage(app).load(id).getTimeline().getTextOverlays().size() == had + 1);
    }

    /** The banner's card is whole on the screen, and not see-through any more. */
    private static boolean stands() {
        try {
            return ui(() -> {
                android.view.ViewGroup g = com.fadcam.ui.dialogkit.JoyBanner.showing();
                if (g == null || g.getChildCount() == 0) return false;
                android.view.View card = g.getChildAt(0);
                android.graphics.Rect r = new android.graphics.Rect();
                return card.isShown() && card.getAlpha() > .98f && card.getGlobalVisibleRect(r) && r.height() >= card.getHeight() * .9f && r.width() >= card.getWidth() * .9f;
            });
        } catch (Exception e) {
            return false;
        }
    }

    /** A bookmark over the first clip and one over the third; a region over the first cut, one in the second clip, one in the last. */
    private static Object lay(FaditorEditorActivity a, long cut) throws Exception {
        MarkerWorkspace.State s = ((MarkerWorkspace.State) get(a, "markerState")).copy();
        s.points.add(new MarkerWorkspace.Point("first", 1000, 0xFFE0A030));
        s.points.add(new MarkerWorkspace.Point("third", cut + 4500, 0xFFE0A030));
        s.regions.add(new MarkerWorkspace.Region("over the cut", cut - 500, cut + 500, 0xFF30A0E0));
        s.regions.add(new MarkerWorkspace.Region("second", cut + 1000, cut + 2000, 0xFF30A0E0));
        s.regions.add(new MarkerWorkspace.Region("last", cut + 6500, cut + 7500, 0xFF30A0E0));
        java.lang.reflect.Method m = FaditorEditorActivity.class.getDeclaredMethod("applyMarkerState", MarkerWorkspace.State.class);
        m.setAccessible(true);
        return m.invoke(a, s);
    }

    private static String marks(FaditorEditorActivity a) throws Exception {
        MarkerWorkspace.State s = (MarkerWorkspace.State) get(a, "markerState");
        StringBuilder b = new StringBuilder();
        for (MarkerWorkspace.Point p : s.sortedPoints()) b.append(p.name).append(' ').append(p.timeMs).append("; ");
        for (MarkerWorkspace.Region r : s.sortedRegions()) b.append(r.name).append(' ').append(r.inMs).append('-').append(r.outMs).append("; ");
        return b.toString();
    }

    /** What {@link #marks} says when the first clip has {@code one} ms more than it was cut to, and the second {@code two}. */
    private static String at(long one, long two, long cut) {
        long all = one + two;
        return "first 1000; third " + (cut + 4500 + all) + "; over the cut " + (cut - 500) + "-" + (cut + 500 + one) + "; second " + (cut + 1000 + one) + "-" + (cut + 2000 + one)
                + "; last " + (cut + 6500 + all) + "-" + (cut + 7500 + all) + "; ";
    }

    private static long starts(Timeline t) { return t.getTextOverlays().get(0).getStartMs(); }

    /** A film that is really shorter, but the second reader is wrong, silent or late, or the film is being written, or gone; and with no stand-in's word. */
    @Test public void dNothingIsCut() {
        nothing("the second reader says another length", f -> second(u -> 6400), f -> { });
        nothing("the second reader has no answer", f -> second(u -> -1), f -> { });
        nothing("the second reader is late, as on a slow folder", f -> second(u -> { Emu.sleep(16_000); return 5000; }), f -> { });
        nothing("the film is still being written", f -> second(u -> 5000), f -> f.setLastModified(System.currentTimeMillis() + 60_000));
        nothing("the film is gone", f -> second(u -> 5000), File::delete);
        nothing("Android's own reader only", f -> second(null), f -> { });
    }

    private interface On { void film(File f) throws Exception; }

    private void nothing(String what, On reader, On film) {
        step(what, () -> {
            File f = film(true, 50, 0, 0, 0);
            FaditorProject p = new FaditorProject("TEST film end nothing");
            p.getTimeline().addClip(new Clip(Uri.fromFile(f), 7000));
            String id = keep(p);
            reader.film(f);
            film.film(f);
            FaditorEditorActivity a = editor(id);
            Emu.sleep(what.contains("late") ? 22_000 : 6000);
            Clip c = timeline(a).getClip(0);
            check(c.getOutPointMs() == 7000 && c.getSourceDurationMs() == 7000, what + ": the clip stays, " + c.getOutPointMs() + " of " + c.getSourceDurationMs() + " ms");
            close(a);
            second(null);
        });
    }

    // ---- CAP-lengthback: the end that was cut off before the mend

    /** What the app read, before the mend, of a take of 5.2 s that stopped on one picture (emulator run 53055874730). */
    private static final long SHORT = 4468;
    private static final String ASKS = "The end of a film was cut off", BACK = "Put it back", LEAVE = "Leave it";

    /** A project with both faults: one question; closed unanswered it comes again; the ends come back, what follows moves along, one Undo. */
    @Test public void eTheEndComesBack() {
        step("put back", () -> {
            File take = film(true, 50, 0, 5.2, 3.5), other = asset("player/half_silent_4min_in_pieces.mp4");
            long wrong = SHORT, wrong2 = wrong(other), real = RealFilmLength.of(app, take, Uri.fromFile(take)), real2 = really(other);
            check(wrong(take) == SHORT, "the app knows what it once read: " + wrong(take));
            check(real - wrong > 500 && wrong2 > 0 && real2 - wrong2 > 500, "both were read short before: " + wrong + " of " + real + " ms, " + wrong2 + " of " + real2);
            String id = keep(cut(take, wrong, other, wrong2));

            FaditorEditorActivity a = editor(id);
            check(Emu.find(ASKS, 60_000) != null, "it asks");
            shot("back-asks");
            back();
            Emu.sleep(1500);
            check(Emu.find(ASKS, 5000) == null, "it asks once for both");
            close(a);
            Clip c = new ProjectStorage(app).load(id).getTimeline().getClip(0);
            check(c.getSourceDurationMs() == wrong && c.getOutPointMs() == wrong, "opened and saved without an answer, the wrong length is still there to be found: " + c.getSourceDurationMs());

            a = editor(id);
            Timeline t = timeline(a);
            long title = starts(t), one = t.getAudioClips().get(0).getOffsetMs(), two = t.getAudioClips().get(1).getOffsetMs();
            check(Emu.find(ASKS, 60_000) != null, "it asks again");
            FaditorEditorActivity marked = a;
            ui(() -> lay(marked, wrong));
            String laid = ui(() -> marks(marked));
            check(laid.equals(at(0, 0, wrong)), "the marks lie where they were put: " + laid);
            Emu.tapText(BACK, 60_000);
            Emu.sleep(5000);
            shot("back-put");
            long more = real - wrong + real2 - wrong2;
            check(t.getClip(0).getOutPointMs() == real && t.getClip(1).getOutPointMs() == real2, "both end where their films do: " + t.getClip(0).getOutPointMs() + ", " + t.getClip(1).getOutPointMs());
            check(t.getClip(2).getOutPointMs() == 2000, "one trimmed by hand keeps its end: " + t.getClip(2).getOutPointMs());
            String went = ui(() -> marks(marked));
            check(went.equals(at(real - wrong, real2 - wrong2, wrong)), "bookmarks and regions went along with their film: " + laid + " to " + went);
            check(starts(t) == title + more, "the title after them went along by " + more + ": " + title + " to " + starts(t));
            check(t.getAudioClips().size() == 2 && t.getAudioClips().get(0).getOffsetMs() == one + real - wrong && t.getAudioClips().get(1).getOffsetMs() == two + more
                    && t.getAudioClips().get(0).getOffsetMs() + 1500 <= t.getAudioClips().get(1).getOffsetMs(), "the sound laid right after the cut, and the last one, went with their clips: "
                    + t.getAudioClips().get(0).getOffsetMs() + ", " + t.getAudioClips().get(1).getOffsetMs());
            Object undo = get(a, "undoManager");
            check(((Number) call(undo, "getUndoCount")).intValue() == 1, "one Undo step: " + call(undo, "getUndoCount"));
            FaditorEditorActivity on = a;
            ui(() -> call(on, "performUndo"));
            Emu.sleep(3000);
            check(t.getClip(0).getOutPointMs() == wrong && t.getClip(1).getOutPointMs() == wrong2 && starts(t) == title
                    && t.getAudioClips().get(0).getOffsetMs() == one && t.getAudioClips().get(1).getOffsetMs() == two, "one Undo takes it back");
            String again = ui(() -> marks(marked));
            check(again.equals(laid), "and the marks with it: " + again);
            close(a);
        });
    }

    /** "Leave it" is kept in the project's own file: read anew, it does not ask again. */
    @Test public void fLeftIsLeft() {
        step("left", () -> {
            File take = film(false, 50, 0, 5.2, 3.5), other = asset("player/half_silent_4min_in_pieces.mp4");
            long wrong = SHORT, wrong2 = wrong(other);
            String id = keep(cut(take, wrong, other, wrong2));
            FaditorEditorActivity a = editor(id);
            Emu.tapText(LEAVE, 60_000);
            Emu.sleep(2000);
            close(a);
            check(end(id, 0) == wrong && end(id, 1) == wrong2, "left as it was: " + end(id, 0) + ", " + end(id, 1));
            a = editor(id);
            check(Emu.find(ASKS, 25_000) == null, "it does not ask again");
            shot("left");
            check(timeline(a).getClip(0).getOutPointMs() == wrong, "and the end is where it was left: " + timeline(a).getClip(0).getOutPointMs());
            close(a);
        });
    }

    /** A clip that ran past its film's end: cut, put back by Undo, cut again at the next opening. Nothing of the film is missing, so nobody offers to put an end back. */
    @Test public void iNoEndToPutBack() {
        step("no end to put back", () -> {
            File take = film(true, 50, 0, 5.2, 3.5);        // one that was read short before, so the question knows the film
            check(wrong(take) == SHORT, "it was read short before: " + wrong(take));
            FaditorProject p = new FaditorProject("TEST film end none to put back");
            p.getTimeline().addClip(new Clip(Uri.fromFile(take), 8200));
            second(u -> 5200);
            String id = keep(p);
            for (int visit = 1; visit <= 2; visit++) {
                FaditorEditorActivity a = editor(id);
                check(until(60_000, () -> {
                    try { return ui(() -> timeline(a).getClip(0).getOutPointMs() == 5200); } catch (Exception e) { return false; }
                }), "visit " + visit + ": it is cut to its film");
                check(Emu.find(ASKS, 20_000) == null, "visit " + visit + ": nobody offers to put an end back");
                ui(() -> call(a, "performUndo"));
                Emu.sleep(2000);
                close(a);
                check(end(id, 0) == 8200, "visit " + visit + ": Undo is what was saved: " + end(id, 0));
            }
            FaditorEditorActivity a = editor(id);
            check(Emu.find(ASKS, 20_000) == null, "left cut: nobody offers to put an end back");
            close(a);
            FaditorEditorActivity b = editor(id);
            check(Emu.find(ASKS, 20_000) == null, "opened with the cut saved: nobody offers it either");
            check(timeline(b).getClip(0).getOutPointMs() == 5200, "and it ends where its film does: " + timeline(b).getClip(0).getOutPointMs());
            close(b);
            second(null);
        });
    }

    /** A film of an hour, opened when nothing is known of it (as after an update that measures anew) and once more: how long the reading takes is in the app's own line "Index scanned"; here, how long the screen stood still. */
    @Test public void jAnHourMeasuredAnew() {
        step("an hour", () -> {
            File f = hour();
            FaditorProject p = new FaditorProject("TEST film end an hour");
            p.getTimeline().addClip(new Clip(Uri.fromFile(f), 3_600_000));
            String id = keep(p);
            Log.i(Emu.TAG, "HOUR: " + f.length() / 1024 + " KB");
            for (int visit = 1; visit <= 2; visit++) {
                long[] most = {0, android.os.SystemClock.uptimeMillis()};
                android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
                Runnable[] beat = new Runnable[1];
                beat[0] = () -> {
                    long now = android.os.SystemClock.uptimeMillis();
                    most[0] = Math.max(most[0], now - most[1]);
                    most[1] = now;
                    main.postDelayed(beat[0], 20);
                };
                main.post(beat[0]);
                FaditorEditorActivity a = editor(id);
                Emu.sleep(10_000);
                main.removeCallbacks(beat[0]);
                Log.i(Emu.TAG, "HOUR: opening " + visit + ", the longest the screen stood still, the opening and 10 s after it: " + most[0] + " ms");
                check(timeline(a).getClip(0).getOutPointMs() == 3_600_000, "opening " + visit + ": the clip stays whole: " + timeline(a).getClip(0).getOutPointMs());
                close(a);
            }
            long started = android.os.SystemClock.elapsedRealtime(), real = RealFilmLength.of(app, f, Uri.fromFile(f));
            check(Math.abs(real - 3_600_000) < 300, "it is measured right: " + real + " ms, now in " + (android.os.SystemClock.elapsedRealtime() - started) + " ms");
        });
    }

    /** The first 2.5 s of picture and a second of sound, over and over. */
    private File hour() throws Exception {
        File f = new File(app.getFilesDir(), "TEST-film-end-" + files.size() + "-hour.mp4");
        files.add(f);
        noCopy(f);
        OldRecorder.set(app, false);
        FilmFile film = FilmFile.at(f.getPath(), new FileLine());
        int sound = film.addTrack(soundIs), picture = film.addTrack(pictureIs);
        film.start();
        long k = 0;
        for (int i = 0; i < 3600 * FPS; i++) {
            long us = i * 1_000_000L / FPS;
            for (long at; (at = k * 1024 * 1_000_000L / RATE) <= us; k++) write(film, sound, at(sounds.get((int) (k % 47) + 2), at));
            write(film, picture, at(pictures.get(i % KEY), us));
        }
        film.stop();
        film.release();
        f.setLastModified(System.currentTimeMillis() - 600_000);
        return f;
    }

    private static Sample at(Sample s, long us) {
        Sample x = new Sample();
        x.us = us;
        x.flags = s.flags;
        x.data = s.data;
        return x;
    }

    /** Both clips cut by the fault, one of the first film trimmed by hand, and a last one with a title and a sound; a sound stands right after the first cut. */
    private FaditorProject cut(File take, long wrong, File other, long wrong2) {
        FaditorProject p = new FaditorProject("TEST film end back");
        Timeline t = p.getTimeline();
        t.addClip(new Clip(Uri.fromFile(take), wrong));
        t.addClip(new Clip("TEST-other", Uri.fromFile(other), wrong2 - 4000, wrong2, wrong2));
        t.addClip(new Clip("TEST-trimmed", Uri.fromFile(take), 0, 2000, wrong));
        Clip still = new Clip(SolidColourFile.ensure(app, 0xFF2F6FDF, 0f), 3000);
        still.setSourceDurationMs(3_600_000L);
        still.setImageClip(true);
        t.addClip(still);
        TextOverlayItem title = new TextOverlayItem("over the last", 0xFFFFFFFF, 0.5f, 0.5f, 0.08f, 0f);
        title.setTimeRange(wrong + 6300, wrong + 7800);
        t.addTextOverlay(title);
        for (long at : new long[]{wrong, wrong + 6400}) {
            AudioClip s = new AudioClip(Uri.fromFile(take), 1500);
            s.setLabel("TEST " + at);
            s.setOffsetMs(at);
            s.setLayerId("audio");
            t.addAudioClip(s, false);
        }
        return p;
    }

    private File asset(String name) throws Exception {
        File f = new File(app.getFilesDir(), "TEST-film-end-" + files.size() + "-pieces.mp4");
        files.add(f);
        noCopy(f);
        try (java.io.InputStream in = Emu.ins().getContext().getAssets().open(name); java.io.OutputStream o = new java.io.FileOutputStream(f)) {
            byte[] some = new byte[1 << 16];
            for (int n; (n = in.read(some)) > 0; ) o.write(some, 0, n);
        }
        f.setLastModified(System.currentTimeMillis() - 600_000);
        return f;
    }

    /** What the app said of it when it was wrong, 0 when it never was. */
    private long wrong(File f) throws Exception {
        OldFilmLength l = OldFilmLength.of(app, f, Uri.fromFile(f));
        for (long ms = 1; l != null && ms < l.trueMs; ms++) if (l.cut(ms)) return ms + 2;     // it is known to within 2 ms
        return 0;
    }

    private long really(File f) throws Exception {
        OldFilmLength l = OldFilmLength.of(app, f, Uri.fromFile(f));
        return l == null ? 0 : l.trueMs;
    }

    // ---- helpers

    /** What the app's banners say from now on, for two minutes: one stands for a few seconds only. */
    private static List<String> listen() {
        List<String> said = new java.util.concurrent.CopyOnWriteArrayList<>();
        Thread t = new Thread(() -> {
            for (long end = System.currentTimeMillis() + 120_000; System.currentTimeMillis() < end; Emu.sleep(200)) {
                try {
                    ui(() -> {
                        android.view.ViewGroup g = com.fadcam.ui.dialogkit.JoyBanner.showing();
                        if (g != null) find(g, v -> {
                            String s = v instanceof android.widget.TextView ? ((android.widget.TextView) v).getText().toString() : "";
                            if (!s.isEmpty() && !said.contains(s)) said.add(s);
                            return false;
                        });
                        return null;
                    });
                } catch (Exception e) {
                    Log.w(Emu.TAG, "listening", e);
                }
            }
        }, "listen");
        t.setDaemon(true);
        t.start();
        return said;
    }

    /** The second reader, by name; the code from before has none. */
    private void second(ToLongFunction<Uri> says) throws Exception {
        try {
            Field f = Class.forName("cc.joycreator.film.SureFilmLength").getField("secondForTest");
            f.set(null, says);
        } catch (ClassNotFoundException e) {
            Log.w(Emu.TAG, "there is no second reader in this code");
        }
    }

    private FaditorEditorActivity editor(String id) throws Exception {
        FaditorEditorActivity a = open(FaditorEditorActivity.class, new Intent().putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id));
        check(until(60_000, () -> {
            try { return ui(() -> get(a, "project") != null && get(a, "editorTimeline") != null); } catch (Exception e) { return false; }
        }), "the editor has the project");
        return a;
    }

    private void close(FaditorEditorActivity a) throws Exception {
        ui(() -> { a.finish(); return null; });
        check(until(30_000, a::isDestroyed), "the editor is closed");
        Emu.sleep(1500);
    }

    private static Timeline timeline(FaditorEditorActivity a) throws Exception { return ((FaditorProject) get(a, "project")).getTimeline(); }

    private long end(String id, int clip) { return new ProjectStorage(app).load(id).getTimeline().getClip(clip).getOutPointMs(); }

    private String keep(FaditorProject p) {
        Assert.assertTrue(st.save(p));
        made.add(p.getId());
        return p.getId();
    }

    /**
     * A film of pictures 0 to {@code last} (ten a second, a key every 2.5 s: a piece begins at a key picture two seconds or more after the last) with sound from {@code from} to {@code to} seconds, given
     * to the file {@code late} seconds after the pictures of its time, as a slow phone does; no sound when {@code to} is 0.
     */
    private File film(boolean old, int last, double from, double to, double late) throws Exception {
        File f = new File(app.getFilesDir(), "TEST-film-end-" + files.size() + (old ? "-old" : "-ours") + ".mp4");
        files.add(f);
        noCopy(f);
        OldRecorder.set(app, old);
        FilmFile film = FilmFile.at(f.getPath(), new FileLine());
        int sound = to > 0 ? film.addTrack(soundIs) : -1, picture = film.addTrack(pictureIs);
        film.start();
        List<Sample> s = new ArrayList<>();
        for (Sample x : sounds) if (x.us >= from * 1e6 && x.us + 21_334 <= to * 1e6) s.add(x);
        int k = 0;
        for (int i = 0; i <= last; i++) {
            for (; k < s.size() && s.get(k).us + late * 1e6 <= pictures.get(i).us; k++) write(film, sound, s.get(k));
            write(film, picture, pictures.get(i));
        }
        for (; k < s.size() && to > 0; k++) write(film, sound, s.get(k));
        film.stop();
        film.release();
        f.setLastModified(System.currentTimeMillis() - 600_000);
        return f;
    }

    /** Two minutes after the opening the film's flat copy is made, by an FFmpeg this emulator cannot run: it took the app with it. As if it waited already. */
    @SuppressWarnings("unchecked")
    private static void noCopy(File f) throws Exception {
        Field w = Class.forName("cc.joycreator.film.FlatCopies").getDeclaredField("WAITING");
        w.setAccessible(true);
        java.util.Set<String> waiting = (java.util.Set<String>) w.get(null);
        synchronized (waiting) { waiting.add(f.getAbsolutePath()); }
    }

    private static void write(FilmFile film, int track, Sample s) {
        MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
        b.set(0, s.data.remaining(), s.us, s.flags);
        film.writeSampleData(track, s.data.duplicate(), b);
    }

    private static void encode() throws Exception {
        MediaFormat v = MediaFormat.createVideoFormat("video/avc", W, H);
        v.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        v.setInteger(MediaFormat.KEY_BIT_RATE, 400_000);
        v.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
        v.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 100);
        List<Sample> p = new ArrayList<>(), a = new ArrayList<>();
        pictureIs = run(v, 7 * FPS + 1, p);
        MediaFormat s = MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, 1);
        s.setInteger(MediaFormat.KEY_BIT_RATE, 64_000);
        s.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        soundIs = run(s, 7 * RATE / 1024, a);
        for (int i = 0; i < p.size(); i++) {
            boolean key = (p.get(i).flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
            Assert.assertTrue("a key every 2.5 s, and only there: picture " + i, key == (i % KEY == 0));
        }
        sounds = a;
        pictures = p;
    }

    /** {@code n} pictures, or {@code n} blocks of a tone, through Android's encoder. */
    private static MediaFormat run(MediaFormat f, int n, List<Sample> to) throws Exception {
        boolean video = f.getString(MediaFormat.KEY_MIME).startsWith("video");
        MediaCodec c = MediaCodec.createEncoderByType(f.getString(MediaFormat.KEY_MIME));
        c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        c.start();
        MediaFormat is = null;
        MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
        int in = 0;
        while (true) {
            int i = in <= n ? c.dequeueInputBuffer(10_000) : -1;
            if (i >= 0 && in == n) {
                c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                in++;
            } else if (i >= 0 && video) {
                if (in % KEY == 0) {
                    Bundle key = new Bundle();
                    key.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
                    c.setParameters(key);
                }
                Image m = c.getInputImage(i);
                for (int q = 0; q < 3; q++) {
                    Image.Plane pl = m.getPlanes()[q];
                    ByteBuffer d = pl.getBuffer();
                    int w = q == 0 ? W : W / 2, h = q == 0 ? H : H / 2;
                    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                        d.put(y * pl.getRowStride() + x * pl.getPixelStride(), (byte) (q == 0 ? 40 + (x + in * 4) % 160 : 90 + in));
                    }
                }
                c.queueInputBuffer(i, 0, W * H * 3 / 2, in++ * 1_000_000L / FPS, 0);
            } else if (i >= 0) {
                ByteBuffer d = c.getInputBuffer(i).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                d.clear();
                for (int k = 0; k < 1024; k++) d.putShort((short) (8000 * Math.sin(2 * Math.PI * 440 * (in * 1024L + k) / RATE)));
                c.queueInputBuffer(i, 0, 2048, in++ * 1024L * 1_000_000 / RATE, 0);
            }
            int o = c.dequeueOutputBuffer(b, 10_000);
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) is = c.getOutputFormat();
            if (o < 0) continue;
            if (b.size > 0 && (b.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                Sample s = new Sample();
                s.us = b.presentationTimeUs;
                s.flags = b.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME;
                s.data = ByteBuffer.allocateDirect(b.size);
                ByteBuffer d = c.getOutputBuffer(o);
                d.position(b.offset).limit(b.offset + b.size);
                s.data.put(d);
                s.data.flip();
                to.add(s);
            }
            c.releaseOutputBuffer(o, false);
            if ((b.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
        }
        c.stop();
        c.release();
        return is;
    }
}
