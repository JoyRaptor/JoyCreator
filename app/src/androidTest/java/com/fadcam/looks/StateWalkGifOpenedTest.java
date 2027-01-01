package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.StudioMirror;
import com.fadcam.ui.faditor.gif.GifEncoder;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * STATE walk, a project from before GIFs became films, with a GIF on the film's track: opened, the GIF moves in the preview as it does in
 * the finished film. Only looking changes nothing on disk, and the film made for it is found again the next time. What was set on the clip
 * stays; a GIF that cannot move is left as it is; a made film that is gone is made again.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifOpenedTest {
    private static final int[] COLOURS = {0xFFE02020, 0xFF20C040, 0xFF2040E0};
    private static final int EACH = 400;
    private static final long[] AT = {200, 600, 1000, 4200};
    /** What becoming a film may change on a clip. */
    private static final List<String> ITS_FILM = Arrays.asList("sourceUri", "imageClip", "gif", "inPointMs", "outPointMs", "sourceDurationMs",
            "audioMuted", "loopMode", "loopBeforeMs", "loopAfterMs");

    private StateWalkMaskHand h;
    private StateWalkFilmHand f;

    private interface Walk { void go(FaditorProject made) throws Exception; }

    private static File gif(String name, int pictures) throws Exception {
        int w = 320, high = 180;
        List<int[]> frames = new ArrayList<>();
        List<Integer> each = new ArrayList<>();
        for (int i = 0; i < pictures; i++) {
            int[] px = new int[w * high];
            Arrays.fill(px, COLOURS[i]);
            frames.add(px);
            each.add(EACH);
        }
        File out = new File(Look.app().getCacheDir(), name + ".gif");
        Files.write(out.toPath(), GifEncoder.encode(frames, each, w, high, 0));
        return out;
    }

    /** As the app of 31 December saved a GIF on the film's track. */
    private static Clip asBefore(File gif) {
        Clip c = new Clip(Uri.fromFile(gif), 3_600_000);
        c.setImageClip(true);
        c.setAudioMuted(true);
        c.setOutPointMs(5000);
        return c;
    }

    private void with(String group, Clip clip, Walk walk) throws Exception { with(group, clip, p -> {}, walk); }

    /** @param before done to the project before it is opened */
    private void with(String group, Clip clip, Walk before, Walk walk) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            FaditorProject p = StateWalkShapeHand.films(group, "B3000");
            p.getTimeline().addClip(0, clip);
            before.go(p);
            h.open(p);
            Look.sleep(15000);
            walk.go(p);
            h.end();
        }
    }

    private File dir() { return new ProjectStorage(Look.app()).projectDir(h.project().getId()); }

    private byte[] saved() throws Exception { return Files.readAllBytes(new File(dir(), ProjectStorage.PROJECT_FILE).toPath()); }

    /** The Joy Creator folder's copy of the project's file; null when this device has no such folder. */
    private byte[] inFolder() throws Exception {
        String id = h.project().getId();
        return JoyFolderHome.io().submit(() -> {
            JoyFolder jf = JoyFolderHome.open(Look.app());
            String at = jf == null ? null : StudioMirror.folderPathOf(Look.app(), id);
            return at == null ? null : jf.readAll(at);
        }).get();
    }

    /** The films made of GIFs in the project, and when each was made. */
    private Map<String, Long> films() {
        Map<String, Long> all = new TreeMap<>();
        File[] in = new File(dir(), "assets").listFiles((d, n) -> n.endsWith(".mp4"));
        if (in != null) for (File one : in) all.put(one.getName(), one.lastModified());
        return all;
    }

    private static JsonObject clip(String project, String id) {
        for (JsonElement c : JsonParser.parseString(project).getAsJsonObject().getAsJsonObject("timeline").getAsJsonArray("clips"))
            if (id.equals(c.getAsJsonObject().get("id").getAsString())) return c.getAsJsonObject();
        throw new AssertionError("the clip is not in the project");
    }

    /** The open project's clip is the saved one's, but for what becoming a film may change. */
    private void sameButItsFilm(String id) {
        ProjectStorage s = new ProjectStorage(Look.app());
        JsonObject was = clip(s.toJson(s.load(h.project().getId())), id), now = clip(s.toJson(h.project()), id);
        for (String k : ITS_FILM) { was.remove(k); now.remove(k); }
        if (!was.equals(now)) throw new AssertionError("was " + was + ", is " + now);
    }

    private void moves(String when) throws Exception {
        StringBuilder wrong = new StringBuilder();
        for (long at : AT) {
            int want = COLOURS[(int) (at / EACH % 3)];
            Bitmap b = h.preview(at, when);
            int is = b.getPixel(b.getWidth() / 2, b.getHeight() / 2);
            h.look.info(when + " at " + at + " ms: #" + Integer.toHexString(is) + ", due #" + Integer.toHexString(want));
            if (Math.abs(Color.red(is) - Color.red(want)) + Math.abs(Color.green(is) - Color.green(want)) + Math.abs(Color.blue(is) - Color.blue(want)) >= 90)
                wrong.append("at ").append(at).append(" ms #").append(Integer.toHexString(is)).append("; ");
        }
        if (wrong.length() > 0) throw new AssertionError(when + " the GIF does not move: " + wrong);
    }

    /** Seen three times, never touched: it moves each time, the file on disk keeps every byte, and one film is made once. */
    @Test public void lookingShowsItMoveAndWritesNothing() throws Exception {
        with("walk-gif-opened", asBefore(gif("walk-gif-opened", 3)), p -> {
            String id = p.getTimeline().getClip(0).getId();
            byte[] first = saved(), folder = inFolder();
            h.look.info(folder == null ? "NOT COVERED: this device has no Joy Creator folder, so its copy of the project is not compared" : "the folder has a copy of the project");
            h.look.step("moves", () -> {
                moves("opened");
                if (p.getTimeline().getTotalDurationMs() != h.project().getTimeline().getTotalDurationMs()) throw new AssertionError("the film became " + h.project().getTimeline().getTotalDurationMs() + " ms long");
                if (h.steps() != 0) throw new AssertionError("there is something to undo");
            });
            h.look.step("on-disk-as-before", () -> {
                if (!clip(new String(first, StandardCharsets.UTF_8), id).get("imageClip").getAsBoolean()) throw new AssertionError("the file on disk was changed by looking");
                Map<String, Long> made = films();
                h.look.info("made: " + made);
                for (int i = 0; i < 2; i++) {
                    h.leaveAndReopen();
                    Look.sleep(12000);
                    if (!Arrays.equals(first, saved())) throw new AssertionError("visit " + (i + 2) + " changed the project's file");
                    if (!Arrays.equals(folder, inFolder())) throw new AssertionError("visit " + (i + 2) + " changed the folder's copy");
                    if (!made.equals(films())) throw new AssertionError("visit " + (i + 2) + ": the films are " + films() + ", they were " + made);
                }
                if (made.size() != 1) throw new AssertionError(made.size() + " films were made");
                moves("third visit");
            });
            h.look.step("finished-film", () -> h.filmIsThePreview(h.export(), "opened", AT, h.previews("opened", AT)));
        });
    }

    /** A change of the person's own: then the film is saved with the project, the GIF stays known, and its film is made again when it is gone. */
    @Test public void savedWithTheNextChange() throws Exception {
        with("walk-gif-opened-saved", asBefore(gif("walk-gif-opened-saved", 3)), p -> {
            String id = p.getTimeline().getClip(0).getId();
            h.look.step("changed", () -> {
                f.split(6500, 1);
                h.leaveAndReopen();
                Look.sleep(8000);
                JsonObject c = clip(new String(saved(), StandardCharsets.UTF_8), id);
                h.look.info("saved: " + c.get("sourceUri") + ", gif " + c.get("gif"));
                if (c.get("imageClip").getAsBoolean() || !c.has("gif")) throw new AssertionError("the clip was saved as " + c);
                moves("after the change");
            });
            h.look.step("its-film-is-gone", () -> {
                byte[] before = saved();
                File film = new File(h.project().getTimeline().getClip(0).getSourceUri().getPath());
                if (!film.delete()) throw new AssertionError("no film to take away: " + film);
                h.leaveAndReopen();
                Look.sleep(15000);
                h.look.shot("film-gone");
                moves("made again");
                if (!Arrays.equals(before, saved())) throw new AssertionError("making it again changed the project's file");
            });
        });
    }

    /** Turned over, half as long, at twice the speed, with a fade, a crop and a name: all that stays, and so does its length. */
    @Test public void whatWasSetStays() throws Exception {
        Clip c = asBefore(gif("walk-gif-opened-set", 3));
        c.setFlipHorizontal(true);
        c.setInPointMs(1000);
        c.setSpeedMultiplier(2f);
        c.setMasterFadeInMs(300);
        c.setName("Mine");
        c.setCustomCropBounds(0.1f, 0.1f, 0.9f, 0.9f);
        with("walk-gif-opened-set", c, p -> h.look.step("kept", () -> {
            Clip is = h.project().getTimeline().getClip(0);
            sameButItsFilm(c.getId());
            h.look.info("it is " + (is.isImageClip() ? "a picture" : "a film") + " of " + is.getVisualDurationMs() + " ms, it was " + c.getVisualDurationMs() + " ms");
            if (Math.abs(is.getVisualDurationMs() - c.getVisualDurationMs()) > 2) throw new AssertionError("it lasts " + is.getVisualDurationMs());
            if (is.isImageClip()) throw new AssertionError("it still is a still picture");
        }));
    }

    /** With its sight keyed and a picture that goes along with it: the keys stay at their times and the picture stays its own, whether it moves or not. */
    @Test public void keysAndWhatHangsOnItStay() throws Exception {
        Clip c = asBefore(gif("walk-gif-opened-keys", 3));
        c.addOrUpdateOpacityKeyframe(0, 1f);
        c.addOrUpdateOpacityKeyframe(1200, 0.4f);
        with("walk-gif-opened-keys", c, p -> StateWalkMaskHand.picture(p, "rider", StateWalkMaskHand.YELLOW, 0.12f, 0.5f, 0.14f, 1, 500, 2500).setHostAnchor(c.getId(), 500),
                p -> h.look.step("kept", () -> {
                    Clip is = h.project().getTimeline().getClip(0);
                    h.look.info("it is " + (is.isImageClip() ? "a picture" : "a film") + " with " + is.getOpacityKeyframes().size() + " keys");
                    sameButItsFilm(c.getId());
                    if (is.getOpacityKeyframes().size() != 2) throw new AssertionError("it has " + is.getOpacityKeyframes().size() + " keys");
                    com.fadcam.ui.faditor.model.TextOverlayItem rider = h.item("rider");
                    if (!c.getId().equals(rider.getHostClipId()) || rider.getStartMs() != 500 || rider.getEndMs() != 2500) throw new AssertionError("the picture on it: host " + rider.getHostClipId() + ", " + rider.getStartMs() + " to " + rider.getEndMs());
                }));
    }

    /** No film can be written into the project (here a file stands where its folder should be, as a full phone would refuse it): it stands still as it did, and nothing is changed. */
    @Test public void whenNoFilmCanBeWrittenItStaysAsItWas() throws Exception {
        with("walk-gif-opened-full", asBefore(gif("walk-gif-opened-full", 3)), p -> {
            File dir = new ProjectStorage(Look.app()).projectDir(p.getId());
            if (!dir.isDirectory() && !dir.mkdirs()) throw new AssertionError("no folder for the project");
            Files.write(new File(dir, "assets").toPath(), new byte[]{1});
        }, p -> h.look.step("as-it-was", () -> {
            byte[] first = saved();
            h.look.shot("open");
            Clip is = h.project().getTimeline().getClip(0);
            if (!is.isImageClip() || !p.getTimeline().getClip(0).getSourceUri().equals(is.getSourceUri())) throw new AssertionError("it became " + is.getSourceUri());
            h.leaveAndReopen();
            Look.sleep(8000);
            if (!Arrays.equals(first, saved())) throw new AssertionError("the project's file was changed");
        }));
    }

    /** A step from before, kept with the project, holds the GIF as it was saved then: it moves at opening all the same, and that step still goes back and forth. */
    @Test public void anOldStepStillUndoes() throws Exception {
        with("walk-gif-opened-undo", asBefore(gif("walk-gif-opened-undo", 3)), p -> {
            ProjectStorage s = new ProjectStorage(Look.app());
            p.getTimeline().getClip(0).setName("Before");
            String was = s.toJson(p);
            p.getTimeline().getClip(0).setName("After");
            if (!s.save(p) || !s.saveUndoHistory(p.getId(), Arrays.asList("Name"), Arrays.asList(was))) throw new AssertionError("the old step was not kept");
        }, p -> h.look.step("old-step", () -> {
            if (h.steps() != 1) throw new AssertionError("the project opened with " + h.steps() + " steps to undo");
            moves("opened with a step");
            h.undoTo(0);
            Look.sleep(8000);
            h.look.shot("undone");
            Clip is = h.project().getTimeline().getClip(0);
            if (!"Before".equals(is.getName())) throw new AssertionError("undone, its name is " + is.getName());
            moves("undone");
            h.redoTo(1);
            Look.sleep(3000);
            if (!"After".equals(h.project().getTimeline().getClip(0).getName())) throw new AssertionError("done again, its name is " + h.project().getTimeline().getClip(0).getName());
            moves("done again");
        }));
    }

    /** One that has a single picture, and one nothing can be read of: nothing is said, nothing is changed. */
    @Test public void oneThatCannotMoveIsLeftAlone() throws Exception {
        File broken = gif("walk-gif-opened-broken", 3);
        byte[] half = new byte[400];
        Arrays.fill(half, (byte) 0x55);
        System.arraycopy("GIF89a".getBytes(StandardCharsets.US_ASCII), 0, half, 0, 6);
        Files.write(broken.toPath(), half);
        for (File one : new File[]{gif("walk-gif-opened-one", 1), broken}) {
            with(one.getName().replace(".gif", ""), asBefore(one), p -> h.look.step("left-alone", () -> {
                Clip is = h.project().getTimeline().getClip(0);
                h.look.shot("open");
                if (!is.isImageClip() || !p.getTimeline().getClip(0).getSourceUri().equals(is.getSourceUri())) throw new AssertionError("it became " + is.getSourceUri());
                if (!films().isEmpty()) throw new AssertionError("films are left: " + films());
            }));
        }
    }
}