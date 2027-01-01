package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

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

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The hand of the walks with a project from before GIFs became films ({@link StateWalkGifOpenedTest}, {@link StateWalkGifOpenedKeepsTest}). */
abstract class StateWalkGifOpenedHand {
    static final int[] COLOURS = {0xFFE02020, 0xFF20C040, 0xFF2040E0};
    static final int EACH = 400;
    static final long[] AT = {200, 600, 1000, 4200};
    /** What becoming a film may change on a clip. */
    static final List<String> ITS_FILM = Arrays.asList("sourceUri", "imageClip", "gif", "inPointMs", "outPointMs", "sourceDurationMs",
            "audioMuted", "loopMode", "loopBeforeMs", "loopAfterMs");

    StateWalkMaskHand h;
    StateWalkFilmHand f;

    interface Walk { void go(FaditorProject made) throws Exception; }

    static File gif(String name, int pictures) throws Exception {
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
    static Clip asBefore(File gif) {
        Clip c = new Clip(Uri.fromFile(gif), 3_600_000);
        c.setImageClip(true);
        c.setAudioMuted(true);
        c.setOutPointMs(5000);
        return c;
    }

    void with(String group, Clip clip, Walk walk) throws Exception { with(group, clip, p -> {}, walk); }

    /** @param before done to the project before it is opened */
    void with(String group, Clip clip, Walk before, Walk walk) throws Exception { with(group, clip, before, 15000, walk); }

    /** @param wait how long it is left alone once it is open */
    void with(String group, Clip clip, Walk before, long wait, Walk walk) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            FaditorProject p = StateWalkShapeHand.films(group, "B3000");
            p.getTimeline().addClip(0, clip);
            before.go(p);
            h.open(p);
            Look.sleep(wait);
            walk.go(p);
            h.end();
        }
    }

    File dir() { return new ProjectStorage(Look.app()).projectDir(h.project().getId()); }

    byte[] saved() throws Exception { return Files.readAllBytes(new File(dir(), ProjectStorage.PROJECT_FILE).toPath()); }

    /** The Joy Creator folder's copy of the project's file; null when this device has no such folder. */
    byte[] inFolder() throws Exception {
        String id = h.project().getId();
        return JoyFolderHome.io().submit(() -> {
            JoyFolder jf = JoyFolderHome.open(Look.app());
            String at = jf == null ? null : StudioMirror.folderPathOf(Look.app(), id);
            return at == null ? null : jf.readAll(at);
        }).get();
    }

    /** The films made of GIFs in the project, and when each was made. */
    Map<String, Long> films() {
        Map<String, Long> all = new TreeMap<>();
        File[] in = new File(dir(), "assets").listFiles((d, n) -> n.endsWith(".mp4"));
        if (in != null) for (File one : in) all.put(one.getName(), one.lastModified());
        return all;
    }

    static JsonObject clip(String project, String id) {
        for (JsonElement c : JsonParser.parseString(project).getAsJsonObject().getAsJsonObject("timeline").getAsJsonArray("clips"))
            if (id.equals(c.getAsJsonObject().get("id").getAsString())) return c.getAsJsonObject();
        throw new AssertionError("the clip is not in the project");
    }

    /** The open project's clip is the saved one's, but for what becoming a film may change. */
    void sameButItsFilm(String id) {
        ProjectStorage s = new ProjectStorage(Look.app());
        JsonObject was = clip(s.toJson(s.load(h.project().getId())), id), now = clip(s.toJson(h.project()), id);
        for (String k : ITS_FILM) { was.remove(k); now.remove(k); }
        if (!was.equals(now)) throw new AssertionError("was " + was + ", is " + now);
    }

    void moves(String when) throws Exception {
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
}
