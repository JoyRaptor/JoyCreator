package com.fadcam.looks;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.actions.StudioCtx;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.gif.GifEncoder;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.studio.templates.TemplateLibrary;
import com.fadcam.ui.studio.templates.TemplateMaker;
import com.fadcam.ui.studio.templates.TemplatePlan;
import com.fadcam.ui.studio.templates.TemplateShelf;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * STATE walk, a GIF that is a clip as it is, in a project from before GIFs became films (STU-giftrack), from a template, or damaged:
 * Play runs over it, the film can be exported, as long and as large as with a still picture, and what does not move is named.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifOldTest {
    private static final int[] COLOURS = {0xFFE02020, 0xFF20C040, 0xFF2040E0};
    private static final int EACH = 400;

    private StateWalkMaskHand h;
    private StateWalkEditHand e;
    private volatile String notes = "";

    private static File gif(String name) throws Exception {
        int w = 320, high = 180;
        List<int[]> frames = new ArrayList<>();
        for (int colour : COLOURS) {
            int[] px = new int[w * high];
            Arrays.fill(px, colour);
            frames.add(px);
        }
        File f = new File(Look.app().getCacheDir(), name + ".gif");
        Files.write(f.toPath(), GifEncoder.encode(frames, Arrays.asList(EACH, EACH, EACH), w, high, 0));
        return f;
    }

    /** As the app of 31 December saved a GIF on the film's track. */
    private static Clip asBefore(File gif) {
        Clip c = new Clip(Uri.fromFile(gif), 3_600_000);
        c.setImageClip(true);
        c.setAudioMuted(true);
        c.setOutPointMs(5000);
        return c;
    }

    private static int middle(String film, long ms, int[] size) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            Bitmap b = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
            if (b == null) throw new AssertionError("the exported film has no picture at " + ms);
            size[0] = b.getWidth();
            size[1] = b.getHeight();
            return b.getPixel(b.getWidth() / 2, b.getHeight() / 2);
        } finally { r.release(); }
    }

    private static boolean near(int is, int want) {
        return Math.abs(Color.red(is) - Color.red(want)) + Math.abs(Color.green(is) - Color.green(want)) + Math.abs(Color.blue(is) - Color.blue(want)) < 90;
    }

    /** @param colours what the exported film shows at which moment, {ms, colour}; @param size its width and height, or null */
    private void walk(String group, FaditorProject made, int[][] colours, int[] size, String note) throws Exception {
        BroadcastReceiver said = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { notes = String.valueOf(i.getStringExtra(ExportService.EXTRA_EXPORT_NOTES)); }
        };
        ContextCompat.registerReceiver(Look.app(), said, new IntentFilter(ExportService.ACTION_EXPORT_COMPLETED), ContextCompat.RECEIVER_EXPORTED);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            h.open(made);
            Look.sleep(2000);
            long due = e.s.timeline().getTotalDurationMs();
            h.look.shot("open");
            h.look.info("the project is " + due + " ms; " + e.s.told());
            h.look.step("play-runs-over-it", () -> {
                h.letGo();
                h.playhead(0);
                Look.sleep(1000);
                View play = h.a.findViewById(R.id.btn_play_pause);
                h.look.tap(play);
                Look.sleep(3500);
                long there = e.s.head();
                h.look.shot("playing");
                h.look.tap(play);
                Look.sleep(1500);
                h.look.info("3.5 s after Play the playhead is at " + there);
                if (there < 1500) throw new AssertionError("3.5 s after Play the playhead is at " + there);
            });
            h.look.step("export", () -> {
                String film = e.exportFilm("gif");
                long is = StateWalkMaskHand.length(film);
                StringBuilder wrong = new StringBuilder();
                int[] has = new int[2];
                h.look.info("the exported film is " + is + " ms, the project " + due + "; its notes: " + notes);
                if (Math.abs(is - due) > 150) wrong.append("it is ").append(is).append(" ms long, the project ").append(due).append("; ");
                for (int[] c : colours) {
                    int seen = middle(film, c[0], has);
                    h.look.info("exported at " + c[0] + " ms: #" + Integer.toHexString(seen) + ", due #" + Integer.toHexString(c[1]));
                    if (!near(seen, c[1])) wrong.append("at ").append(c[0]).append(" ms #").append(Integer.toHexString(seen)).append("; ");
                }
                h.look.info("the exported film is " + has[0] + " x " + has[1]);
                if (size != null && !Arrays.equals(size, has)) wrong.append("it is ").append(has[0]).append(" x ").append(has[1]).append("; ");
                if (note == null ? !"null".equals(notes) && !notes.isEmpty() : !notes.contains(note)) wrong.append("its notes: ").append(notes);
                if (wrong.length() > 0) throw new AssertionError(wrong.toString());
            });
            h.end();
        } finally {
            Look.app().unregisterReceiver(said);
        }
    }

    private static int[][] moving() { return new int[][]{{200, COLOURS[0]}, {600, COLOURS[1]}, {1000, COLOURS[2]}, {4200, COLOURS[1]}}; }

    /** In front of a 640 x 360 film: the film decides the size, as ever. */
    @Test public void savedByTheAppBefore() throws Exception {
        FaditorProject p = StateWalkShapeHand.films("gif old", "B2000");
        int[] size = new int[2];
        middle(p.getTimeline().getClip(0).getSourceUri().toString(), 500, size);
        p.getTimeline().addClip(0, asBefore(gif("walk-gif-old")));
        walk("walk-gif-old", p, moving(), size, null);
    }

    /** Nothing but the GIF: as large as a still picture of its size makes the film. */
    @Test public void theOnlyClip() throws Exception {
        FaditorProject p = new FaditorProject("TEST walk gif only");
        p.setTrueLayerOrder(true);
        p.getTimeline().addClip(asBefore(gif("walk-gif-only")));
        walk("walk-gif-only", p, moving(), new int[]{320, 180}, null);
    }

    /** A GIF nothing can be read of: black for its time, and the finished screen names it. */
    @Test public void aBrokenOne() throws Exception {
        File f = new File(Look.app().getCacheDir(), "walk-gif-broken.gif");
        byte[] is = new byte[400];
        Arrays.fill(is, (byte) 0x55);
        System.arraycopy("GIF89a".getBytes("US-ASCII"), 0, is, 0, 6);
        Files.write(f.toPath(), is);
        FaditorProject p = StateWalkShapeHand.films("gif broken", "B2000");
        p.getTimeline().addClip(0, asBefore(f));
        walk("walk-gif-broken", p, new int[][]{{1000, 0xFF000000}, {4000, 0xFF000000}}, null, "L:walk-gif-broken.gif");
    }

    /** The first picture of a template's slideshow. */
    @Test public void fromATemplate() throws Exception {
        TemplateShelf.Item show = null;
        for (TemplateShelf.Item i : TemplateLibrary.load(Look.app())) if ("slideshow".equals(i.spec.id)) show = i;
        if (show == null) throw new AssertionError("the slideshow is gone");
        Map<String, TemplatePlan.Fill> fills = new HashMap<>();
        fills.put("pic1", new TemplatePlan.Fill(Uri.fromFile(gif("walk-gif-template")).toString(), true, "walk-gif-template.gif"));
        TemplatePlan plan = TemplatePlan.of(show.spec, fills, new HashMap<>(), raw -> TemplateLibrary.words(Look.app(), raw));
        String id = TemplateMaker.make(Look.app(), plan, TemplateLibrary.homeOf(Look.app(), show), "TEST walk gif template");
        // after the fade in, and before the blend into the second picture
        walk("walk-gif-template", new ProjectStorage(Look.app()).load(id), new int[][]{{1000, COLOURS[2]}, {1400, COLOURS[0]}, {1800, COLOURS[1]}, {2200, COLOURS[2]}}, null, null);
    }

    /** As Joybot puts a picture from the person's folder in line on the film's track. (Its finding of the file needs such a folder.) */
    @Test public void putThereByJoybot() throws Exception {
        FaditorProject p = StateWalkShapeHand.films("gif joybot", "B2000");
        Constructor<?> ctx = StudioCtx.class.getDeclaredConstructors()[0];
        ctx.setAccessible(true);
        Constructor<?> ears = ctx.getParameterTypes()[3].getDeclaredConstructor(Context.class);
        ears.setAccessible(true);
        Object joybot = ctx.newInstance(Look.app(), p.getId(), p, ears.newInstance(Look.app()), new ProjectStorage(Look.app()).projectDir(p.getId()));
        Uri stored = Uri.fromFile(gif("walk-gif-joybot"));
        for (Method m : Class.forName("com.fadcam.ui.faditor.ai.actions.SourcesActions").getDeclaredMethods()) {
            if (!"lineClip".equals(m.getName())) continue;
            m.setAccessible(true);
            Class<?> item = m.getParameterTypes()[2];
            Constructor<?> file = item.getDeclaredConstructors()[0];
            file.setAccessible(true);
            Object picture = file.getParameterTypes()[0].getEnumConstants()[0];
            m.invoke(null, joybot, stored, file.newInstance(picture, "walk-gif-joybot.gif", -1L, stored.toString(), "here"), 5000L, 0L);
        }
        if (p.getTimeline().getClipCount() != 2) throw new AssertionError("Joybot put nothing there");
        walk("walk-gif-joybot", p, moving(), null, null);
    }
}