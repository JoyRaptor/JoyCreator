package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportRange;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.markers.MarkerWorkspaceStore;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

/**
 * STATE walk (STU-regioncut): bookmarks and regions go with their footage. Film A is cut in two; its first piece is thrown away, then
 * its second, the last film is carried in between, the first piece runs twice as fast, and the first is thrown away in gap mode. Each
 * time the regions and the bookmark must be where their film is, one Undo puts all back and one Redo does it again. A region whose
 * film is all gone goes too: the line says so beside "Leave them", which brings it back. Then out of Studio and in again, and the
 * export's Range row. A word struck out is a jump and moves nothing. The region's own film is for a phone (StateWalkRegionTest).
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkRegionCutTest {
    /** Film A is 0-4000, cut at 2000; film B 4000-7000. */
    private static final String MADE = "Intro 500-1500; Long 1000-5500; Across 1500-2600; Verse 2500-3500; End 4500-5500; bookmark 3000";
    private static final String WENT = "Region \u201CIntro\u201D went with its film";

    private StateWalkMaskHand h;
    private StateWalkFilmHand f;

    private MarkerWorkspace.State marks() { return (MarkerWorkspace.State) Look.get(h.a, "markerState"); }

    private String told() {
        StringBuilder b = new StringBuilder();
        Look.main(() -> {
            for (MarkerWorkspace.Region r : marks().sortedRegions()) b.append(r.name).append(' ').append(r.inMs).append('-').append(r.outMs).append("; ");
            for (MarkerWorkspace.Point p : marks().sortedPoints()) b.append("bookmark ").append(p.timeMs);
        });
        return b.toString();
    }

    private MarkerWorkspace.Region region(String name) {
        for (MarkerWorkspace.Region r : marks().sortedRegions()) if (name.equals(r.name)) return r;
        throw new AssertionError("no region " + name + ": " + told());
    }

    /** The marks are these, each time within two frames: a finger and the film's own frames are no finer. */
    private void are(String when, String want) {
        String is = told();
        h.look.info(when + ": " + is + "; " + f.told());
        String[] a = is.split("; "), b = want.split("; ");
        boolean ok = a.length == b.length;
        for (int i = 0; ok && i < a.length; i++) {
            String[] x = a[i].split("[ -]"), y = b[i].split("[ -]");
            ok = x.length == y.length && x[0].equals(y[0]);
            for (int k = 1; ok && k < x.length; k++) ok = Math.abs(Long.parseLong(x[k]) - Long.parseLong(y[k])) <= 67;
        }
        if (!ok) throw new AssertionError(when + ": " + is + "; it should be " + want);
    }

    private static MarkerWorkspace.Region region(String name, long in, long out, int colour) { return new MarkerWorkspace.Region(name, in, out, colour); }

    /** The marks, as the Marks drawer puts them in: one step. */
    private void make() {
        MarkerWorkspace.State s = marks().copy();
        s.regions.add(region("Intro", 500, 1500, 1));
        s.regions.add(region("Long", 1000, 5500, 0));
        s.regions.add(region("Across", 1500, 2600, 0));
        s.regions.add(region("Verse", 2500, 3500, 2));
        s.regions.add(region("End", 4500, 5500, 3));
        s.points.add(new MarkerWorkspace.Point("here", 3000, 1));
        Look.call(h.a, "changeMarkerState", s, "TEST marks");
        Look.sleep(1000);
    }

    private static boolean shown(String words) {
        View[] v = {null};
        Look.main(() -> v[0] = Look.first(x -> Look.says(x, words, true)));
        return v[0] != null;
    }

    /** The film's own picture there: the strip at the bottom made black, where two layers lie that began before the cut and so stay. */
    private Bitmap film(String name, long ms) throws Exception {
        Bitmap b = f.preview(name, 1, ms).copy(Bitmap.Config.ARGB_8888, true);
        for (int y = b.getHeight() * 3 / 4; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) b.setPixel(x, y, 0xFF000000);
        return b;
    }

    private interface Edit { void run() throws Exception; }

    /** The edit, what the marks then are, one Undo, one Redo, and Undo again. */
    private void walk(String name, String want, Edit edit) {
        int before = h.steps();
        h.look.step(name, () -> {
            edit.run();
            Look.sleep(1200);
            h.look.shot(name);
            are(name, want);
            if (h.steps() != before + 1) throw new AssertionError((h.steps() - before) + " steps");
        });
        h.look.step(name + "-one-undo-one-redo", () -> {
            h.undoTo(before);
            are(name + " undone", MADE);
            h.redoTo(before + 1);
            are(name + " done again", want);
        });
        h.undoTo(before);
    }

    private void delete(int clip) {
        f.tapClip(clip, StateWalkFilmHand.length(f.timeline().getClip(clip)) / 2);
        h.tool("Delete");
    }

    private String line(String part) { return ((TextView) h.look.wantPart(part, 5000)).getText().toString(); }

    @Test public void marksGoWithTheirFilm() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-region-cut")) {
            h = hand;
            f = new StateWalkFilmHand(h);
            FaditorProject p = StateWalkFilmHand.project("region cut");
            StateWalkMaskHand.picture(p, "later", StateWalkMaskHand.RED, 0.85f, 0.88f, 0.12f, 5, 4500, 5500);
            h.open(p);
            make();
            h.look.step("0-made", () -> are("made", MADE));
            f.split(2000, 0);
            h.look.step("1-a-cut-takes-nothing-away", () -> are("cut in two", MADE));
            Bitmap verse = film("0-verse-starts", region("Verse").inMs);
            Bitmap ends = film("0-end-starts", region("End").inMs);

            String gone = "Across 0-600; Long 0-3500; Verse 500-1500; End 2500-3500; bookmark 1000";
            String[] said = {null, null};
            walk("2-the-film-before-them-deleted", gone, () -> {
                delete(0);
                said[0] = line("with the clips");
                h.look.want("Leave them", 3000);
                h.look.shot("2-the-line");
            });
            h.look.step("2-the-line-names-the-region", () -> {
                h.look.info("the line: " + said[0]);
                if (said[0] == null || !said[0].endsWith(WENT)) throw new AssertionError("the line says \"" + said[0] + "\"");
            });

            int before = h.steps();
            h.look.step("3-left-where-they-stood", () -> {
                delete(0);
                h.look.tap(h.look.want("Leave them", 5000));
                said[1] = line("at its time");
                h.look.shot("3-left");
                are("left", MADE);
                if (said[1].contains("went with")) throw new AssertionError("after Leave them the line says \"" + said[1] + "\"");
                if (h.steps() != before + 1) throw new AssertionError((h.steps() - before) + " steps");
            });
            h.look.step("3-left-one-undo-one-redo", () -> {
                h.undoTo(before);
                are("left, undone", MADE);
                h.redoTo(before + 1);
                are("left, done again", MADE);
            });
            h.undoTo(before);

            walk("4-film-inside-and-across-deleted", "Intro 500-1500; Long 1000-3500; Across 1500-2000; End 2500-3500; bookmark 2000", () -> delete(1));
            walk("5-carried-in-between", "Intro 500-1500; Long 1000-5500; Across 1500-2600; End 2500-3500; Verse 5500-6500; bookmark 6000", () -> f.carry(2, 1));
            walk("6-twice-as-fast", "Intro 250-750; Long 500-4500; Across 750-1600; Verse 1500-2500; End 3500-4500; bookmark 2000", () -> f.speed(0, "2x", 2f));

            Look.main(() -> f.timeline().setRippleMode("gap"));
            walk("7-gap-mode", MADE, () -> delete(0));
            Look.main(() -> f.timeline().setRippleMode("ripple"));

            delete(0);
            Look.sleep(7000);
            h.look.step("8-the-same-picture-where-they-start", () -> {
                are("deleted again", gone);
                h.same("Verse starts", film("8-verse-starts", region("Verse").inMs), verse);
                h.same("End starts", film("8-end-starts", region("End").inMs), ends);
            });
            h.look.step("9-reopened", () -> {
                h.leaveAndReopen();
                are("reopened", gone);
                h.same("Verse starts, reopened", film("9-verse-starts", region("Verse").inMs), verse);
            });
            h.look.step("10-the-export-is-handed-the-moved-region", () -> inTheSheet(verse));
            for (int i = 0; i < 4 && shown("Export now"); i++) { Look.back(); Look.sleep(1200); }
            h.end();
        }
    }

    /** The Range row has the region and not the one that went; what it hands over starts on the same picture. */
    private void inTheSheet(Bitmap verse) throws Exception {
        MarkerWorkspace.Region r = region("Verse");
        ExportRange.Result range = ExportRange.resolve(ExportRange.Mode.REGION, 0, f.timeline().getTotalDurationMs(), r.inMs, r.outMs, null, null);
        h.look.info("the region hands over " + range.startMs + "-" + range.endMs);
        h.same("the range starts", film("10-range-starts", range.startMs), verse);
        h.letGo();
        h.look.tap(h.a.findViewById(R.id.btn_export));
        h.look.want("Export now", 15_000);
        if (shown("Region: Intro")) throw new AssertionError("the sheet still offers the region that went");
        View chip = h.look.want("Region: Verse", 6000);
        Look.main(() -> chip.requestRectangleOnScreen(new Rect(0, 0, chip.getWidth(), chip.getHeight()), true));
        Look.sleep(900);
        Rect row = Look.placeNow((View) chip.getParent().getParent());
        for (int i = 0; i < 5 && Look.placeNow(chip).right > row.right; i++) {
            Look.swipe(row.right - 0.15f * row.width(), row.exactCenterY(), row.left + 0.15f * row.width(), row.exactCenterY(), 500);
            Look.sleep(900);
        }
        h.look.tap(chip);
        Look.sleep(1000);
        h.look.shot("10-range");
        h.look.want("Exports 00:01", 5000);
    }

    /** Nothing lies after the clip, so no line comes: the region is named on its own once "Clip deleted" has gone. */
    @Test public void namedOnItsOwn() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-region-cut-alone")) {
            h = hand;
            f = new StateWalkFilmHand(h);
            FaditorProject p = StateWalkFilmHand.project("region cut alone");
            for (TextOverlayItem o : new ArrayList<>(p.getTimeline().getTextOverlays())) p.getTimeline().removeTextOverlay(o);
            h.open(p);
            MarkerWorkspace.State s = marks().copy();
            s.regions.add(region("Intro", 500, 1500, 1));
            s.regions.add(region("Chorus", 1000, 3000, 1));
            Look.call(h.a, "changeMarkerState", s, "TEST marks");
            Look.sleep(1000);
            h.look.step("1-both-named", () -> {
                delete(0);
                String line = ((TextView) h.look.wantPart("went with", 9000)).getText().toString();
                h.look.shot("1-named");
                h.look.info("said: " + line);
                if (!line.equals("2 regions went with their film: \u201CIntro\u201D, \u201CChorus\u201D")) throw new AssertionError(line);
                if (!marks().regions.isEmpty()) throw new AssertionError(told());
            });
            h.look.step("2-undo-says-nothing-of-it", () -> {
                int now = h.steps();
                h.undoTo(now - 1);
                are("undone", "Intro 500-1500; Chorus 1000-3000");
                h.redoTo(now);
                Look.sleep(4000);
                if (shown("2 regions went with their film: \u201CIntro\u201D, \u201CChorus\u201D")) throw new AssertionError("Redo told it again");
                if (!marks().regions.isEmpty()) throw new AssertionError("done again: " + told());
            });
            h.end();
        }
    }

    // ── on the disk ──────────────────────────────────────────────────────

    private File dir() { return new ProjectStorage(Look.app()).projectDir(h.project().getId()); }

    private static byte[] bytes(File f) throws Exception { return f.exists() ? Files.readAllBytes(f.toPath()) : new byte[0]; }

    private static int filmsIn(String project) {
        int n = 0;
        Timeline t = new ProjectStorage(Look.app()).load(project).getTimeline();
        for (int i = 0; i < t.getClipCount(); i++) if (String.valueOf(t.getClip(i).getSourceUri()).contains("TEST_walk_film")) n++;
        return n;
    }

    private static String told(MarkerWorkspace.State s) {
        StringBuilder b = new StringBuilder();
        for (MarkerWorkspace.Region r : s.sortedRegions()) b.append(r.name).append(' ').append(r.inMs).append('-').append(r.outMs).append("; ");
        for (MarkerWorkspace.Point k : s.sortedPoints()) b.append("bookmark ").append(k.timeMs);
        return b.toString();
    }

    /** What the timeline itself draws. */
    private String drawn() {
        String[] s = {null};
        Look.main(() -> s[0] = told((MarkerWorkspace.State) Look.get(Look.get(h.a, "editorTimeline"), "markerWorkspace")));
        return s[0];
    }

    /** The chip over the timeline counts the marks as they are now: a region's two ends and the bookmark, each place once. */
    private void chipSays(String words) {
        String[] s = {null};
        Look.main(() -> s[0] = String.valueOf(((TextView) Look.get(h.a, "regionChipLabel")).getText()));
        if (!words.equals(s[0])) throw new AssertionError("the chip says " + s[0] + ", not " + words);
    }

    private static void copy(File from, File to) throws Exception {
        if (from.isDirectory()) {
            if (!to.isDirectory() && !to.mkdirs()) throw new AssertionError("no folder " + to);
            for (String n : from.list()) if (!n.endsWith(".tmp") && !n.endsWith(".new")) copy(new File(from, n), new File(to, n));
        } else if (from.exists()) Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    private static void empty(File d) {
        File[] l = d.listFiles();
        if (l != null) for (File f : l) { if (f.isDirectory()) empty(f); f.delete(); }
    }

    private void openById(String project) throws Exception {
        Method m = StateWalkMaskHand.class.getDeclaredMethod("open", String.class);
        m.setAccessible(true);
        m.invoke(h, project);
    }

    private void leave() {
        FaditorEditorActivity was = h.a;
        Look.main(was::finish);
        for (int i = 0; i < 100 && !was.isDestroyed(); i++) Look.sleep(100);
        if (!was.isDestroyed()) throw new AssertionError("Studio did not close");
        Look.sleep(1500);
    }

    /** What both tests cut: film A with the marks over it. */
    private static final String REST = "Long 0-1500; End 500-1500; bookmark 0";

    /** The marks and the film they went with reach the disk together: an app that ends a moment after the cut opens with both, not with one. */
    @Test public void savedTogether() throws Exception { saved("walk-region-saved", () -> delete(0), REST, 1, 3000, 3500); }

    /** The same for an edit that leaves its saving to the clock, as one tap on a silence does: the clock waits 3 s. */
    @Test public void savedTogetherWhenTheClockSaves() throws Exception {
        saved("walk-region-clock", () -> {
            Clip first = f.timeline().getClip(0);
            Look.call(h.a, "timingEdit", "silenceTap", "TEST shorter", (Runnable) () -> first.setOutPointMs(first.getOutPointMs() - 1000));
        }, null, 2, 6000, 6000);
    }

    /** {@code rest}: the marks after the edit, null for as they stood before the app ended; the film then has so many pieces and ms. */
    private void saved(String walk, Edit edit, String rest, int pieces, long least, long most) throws Exception {
        File kept = new File(Look.app().getCacheDir(), "TEST-walk-ended-here");
        try (StateWalkMaskHand hand = new StateWalkMaskHand(walk)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            h.open(StateWalkFilmHand.project("region saved"));
            make();
            Look.sleep(7000);                                       // what came before is saved by the clock
            String id = h.project().getId();
            File dir = dir(), marks = MarkerWorkspaceStore.fileFor(dir), film = new File(dir, ProjectStorage.PROJECT_FILE);
            byte[] marksWere = bytes(marks), filmWas = bytes(film);
            long[] at = {0, 0};
            int[] writes = {0};
            String[] wrong = {null};
            Thread eye = new Thread(() -> {
                try {
                    byte[] last = filmWas;
                    for (long end = System.currentTimeMillis() + 60_000; System.currentTimeMillis() < end; Look.sleep(20)) {
                        long now = System.currentTimeMillis();
                        if (at[0] == 0 && !Arrays.equals(bytes(marks), marksWere)) at[0] = now;
                        byte[] is = bytes(film);
                        if (is.length > 0 && !Arrays.equals(is, last)) { last = is; writes[0]++; if (at[1] == 0) at[1] = now; }
                        if (at[0] != 0 && !kept.isDirectory() && now - at[0] >= 2000) copy(dir, kept);       // the app ends here
                        if (at[0] != 0 && now - at[0] > 9000) return;
                    }
                } catch (Throwable t) { wrong[0] = String.valueOf(t); }
            });
            empty(kept);
            kept.delete();
            eye.start();
            edit.run();
            eye.join(70_000);
            String stood = told();
            h.look.step("1-the-film-follows-at-once", () -> {
                h.look.info("the marks were written, the film " + (at[1] - at[0]) + " ms after them; the film was written " + writes[0] + " times in 9 s");
                if (wrong[0] != null) throw new AssertionError(wrong[0]);
                if (at[0] == 0 || at[1] == 0) throw new AssertionError("marks written: " + (at[0] != 0) + ", film written: " + (at[1] != 0));
                if (at[1] - at[0] > 2000) throw new AssertionError("for " + (at[1] - at[0]) + " ms the disk held the old film and the moved marks");
            });
            h.look.step("1-written-once", () -> { if (writes[0] != 1) throw new AssertionError("one cut, " + writes[0] + " saves of the film"); });
            leave();
            empty(dir);
            copy(kept, dir);
            openById(id);
            h.look.step("2-ended-then-opened-they-fit", () -> {
                h.look.shot("2-opened");
                int films = filmsIn(id);
                h.look.info("opened as it was 2 s after the cut: " + films + " films, " + told());
                long ms = new ProjectStorage(Look.app()).load(id).getTimeline().getTotalDurationMs();
                if (stood.equals(MADE)) throw new AssertionError("the edit moved no mark");
                if (films != pieces || ms < least - 67 || ms > most + 67) throw new AssertionError("the film is uncut, " + ms + " ms, and the marks are " + told());
                are("opened", rest == null ? stood : rest);
            });
            h.look.step("3-undo-from-disk-brings-both", () -> {
                h.undoTo(h.steps() - 1);
                Look.sleep(1500);
                are("undone from disk", MADE);
                if (f.clips() != 2) throw new AssertionError(f.clips() + " clips");
                Look.sleep(5000);
                String onDisk = told(MarkerWorkspaceStore.load(dir(), new ArrayList<>()));
                if (filmsIn(id) != 2 || !onDisk.equals(told())) throw new AssertionError("on the disk " + filmsIn(id) + " films and " + onDisk);
            });
            h.end();
        } finally {
            empty(kept);
            kept.delete();
        }
    }

    /** A newer app's project is not saved here: cut in it, the marks go with the film on the screen and stay in their file as they were. */
    @Test public void aNewerAppsMarksStayInTheirFile() throws Exception {
        ProjectStorage storage = new ProjectStorage(Look.app());
        FaditorProject p = StateWalkFilmHand.project("region newer");
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-region-newer")) {
            h = hand;
            f = new StateWalkFilmHand(h);
            h.open(p);
            make();
            Look.sleep(5000);
            leave();
            String id = p.getId();
            File film = new File(storage.projectDir(id), ProjectStorage.PROJECT_FILE), marks = MarkerWorkspaceStore.fileFor(storage.projectDir(id));
            JSONObject json = new JSONObject(new String(bytes(film), StandardCharsets.UTF_8)).put("schemaVersion", 9999);
            Files.write(film.toPath(), json.toString().getBytes(StandardCharsets.UTF_8));
            for (int visit = 1; visit <= 2; visit++) {
                String at = visit + "-";
                openById(id);
                if (!h.project().isLoadedFromNewerVersion()) throw new AssertionError("NOT TRIED: the project did not open as a newer app's");
                h.look.tap(h.look.want("Got it", 10_000));
                Look.sleep(1500);
                byte[] marksWere = bytes(marks), filmWas = bytes(film);
                h.look.step(at + "opened", () -> are("opened", MADE));
                h.look.step(at + "on-the-screen-with-the-film", () -> {
                    delete(0);
                    Look.sleep(5000);
                    h.look.shot(at + "cut");
                    are("cut", REST);
                    if (!drawn().equals(told())) throw new AssertionError("the timeline draws " + drawn() + ", the marks are " + told());
                    chipSays("3 marks");
                });
                h.look.step(at + "their-file-stays", () -> {
                    if (!Arrays.equals(bytes(film), filmWas)) throw new AssertionError("the newer app's project was written");
                    if (!Arrays.equals(bytes(marks), marksWere)) throw new AssertionError("the film is not saved, the marks are: " + told(MarkerWorkspaceStore.load(storage.projectDir(id), new ArrayList<>())));
                });
                h.look.step(at + "one-undo", () -> {
                    h.undoTo(h.steps() - 1);
                    are("undone", MADE);
                    if (!drawn().equals(told())) throw new AssertionError("the timeline draws " + drawn());
                    chipSays("9 marks");
                    h.redoTo(h.steps() + 1);
                    are("done again", REST);
                });
                leave();
            }
            h.end();
        }
    }
    /** A struck word is skipped, not taken out of the clip: nothing on the timeline moves, the marks no more than the layers. */
    @Test public void aStruckWordMovesNothing() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-region-word")) {
            h = hand;
            f = new StateWalkFilmHand(h);
            FaditorProject p = StateWalkFilmHand.project("region word");
            Clip c = p.getTimeline().getClip(0);
            Transcript t = new Transcript();
            String[] words = {"we", "went", "along", "the", "river", "home"};
            for (int i = 0; i < words.length; i++) t.words.add(new TranscriptWord(words[i], 200 + i * 400, 580 + i * 400));
            c.addTranscript(new NamedTranscript("words", "vosk", t));
            h.open(p);
            make();
            f.tapClip(0, 800);
            h.look.tap(tool());
            Look.sleep(1500);
            int before = h.steps();
            h.look.step("1-struck", () -> {
                Object open = Look.get(h.a, "currentTranscript");
                if (open == null) throw new AssertionError("the words did not open");
                Look.call(h.a, "strikeWords", open, Collections.singletonList(1));
                Look.sleep(1500);
                h.look.shot("1-struck");
                are("struck", MADE);
                if (h.steps() != before + 1) throw new AssertionError((h.steps() - before) + " steps");
                h.undoTo(before);
                are("undone", MADE);
                h.redoTo(before + 1);
                are("done again", MADE);
            });
            h.end();
        }
    }

    private View tool() {
        View v = h.a.findViewById(R.id.tool_transcript);
        Look.sleep(1500);
        Look.main(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        Look.sleep(900);
        return v;
    }
}
