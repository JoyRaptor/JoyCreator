package com.fadcam.ui.faditor.util;

import android.net.Uri;

import com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.nio.file.Files;
import java.util.function.Consumer;

/** STU-giflift: a GIF just added may become a sprite; one with anything a sprite does not know stays a film. Real model and storage. */
public class GifCarriedTest {
    static int fails, passes;
    static ProjectStorage storage;

    static void check(boolean ok, String what) {
        if (ok) { passes++; System.out.println("PASS " + what); }
        else { fails++; System.out.println("FAIL " + what); }
    }

    /** As GifFilm.Made.clip makes it. */
    static Clip gif() {
        Clip c = new Clip(Uri.parse("file:///data/gif-1.mp4"), 6000);
        c.setAudioMuted(true);
        c.setGif(Uri.parse("file:///data/a.gif"));
        c.setDisplayName("a.gif");
        return c;
    }

    static FaditorProject film(Clip first) {
        FaditorProject p = StudioLayerOrder.roomFilm("GIF");
        p.getTimeline().addClip(first);
        p.getTimeline().addClip(new Clip(Uri.parse("file:///data/b.mp4"), 4000));
        return p;
    }

    static boolean is(FaditorProject p, Consumer<JsonObject> saved) {
        JsonObject all = JsonParser.parseString(storage.toCompactJson(p)).getAsJsonObject();
        saved.accept(all);
        return GifCarried.is(p, 0, all, storage);
    }

    static boolean with(Consumer<Clip> set) {
        Clip c = gif();
        set.accept(c);
        return is(film(c), all -> { });
    }

    static JsonObject row(JsonObject all) {
        JsonArray items = all.getAsJsonObject("timeline").getAsJsonObject("layers").getAsJsonObject("masterTrack").getAsJsonArray("items");
        return items.get(0).getAsJsonObject();
    }

    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("gif-carried").toFile();
        storage = new ProjectStorage(new android.content.Context() {
            @Override public File getFilesDir() { return root; }
        });

        check(with(c -> { }), "a GIF just added");
        check(with(c -> { c.setSpeedMultiplier(2f); c.setInPointMs(1000); c.setName("Mine"); }), "one with a speed, a cut and a name");
        check(!with(c -> c.setRotationDegrees(90)), "not one that is turned");
        check(!with(c -> c.setFlipHorizontal(true)), "not a mirrored one");

        // the same GIF twice, and another clip tied to it
        FaditorProject two = film(gif());
        two.getTimeline().addClip(gif());
        check(is(two, all -> { }), "one of two");
        FaditorProject tied = film(gif());
        tied.getTimeline().getClip(1).setLinkedClipId(tied.getTimeline().getClip(0).getId());
        check(!is(tied, all -> { }) , "not one another clip is tied to");

        // the clip's own place in the list of rows says nothing, unless it says more than where it lies
        check(!is(film(gif()), all -> row(all).addProperty("blendMode", "MULTIPLY")), "not one that is blended in its row");
        check(!is(film(gif()), all -> row(all).addProperty("zHint", 2)), "not one raised in its row");
        check(!is(film(gif()), all -> row(all).addProperty("new", 1)), "not one whose row says something unknown");

        System.out.println(passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
