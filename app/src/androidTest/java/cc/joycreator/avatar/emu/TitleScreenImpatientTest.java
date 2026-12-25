package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.Placement;
import com.fadcam.ui.faditor.ai.actions.StudioActions;
import com.fadcam.ui.faditor.ai.actions.StudioCtx;
import com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import cc.joycreator.textlab.LookExport;
import cc.joycreator.textlab.StudioTextLab;
import cc.joycreator.textlab.TextLabActivity;

/**
 * TitleScreen in a hurry (edge hunt 12-24): long titles, emoji and Hebrew sent to upright and wide films, a font whose file is
 * deleted, twenty titles on the screen at once in a film, and the room cleared away while an export runs.
 */
@RunWith(AndroidJUnit4.class)
public class TitleScreenImpatientTest extends EdgeChecks {
    private static final String HEBREW = "\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD \u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD \u05E9\u05DC\u05D5\u05DD",
            FACES = "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00";

    private byte[] asset(String path) throws Exception {
        try (InputStream in = app.getAssets().open(path)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            return b.toByteArray();
        }
    }

    JSONObject look(String id) throws Exception { return new JSONObject(new String(asset("textlab/looks/" + id + ".text.json"), "UTF-8")); }

    /** A title as a look is brought into a project (the same landing as TitleScreen's Send to Studio). */
    private TextOverlayItem land(FaditorProject p, String look, String words) throws Exception {
        Map<String, Object> args = new HashMap<>();
        args.put("look", look);
        args.put("words", words);
        StudioActions.registry().run(new StudioCtx(app, p.getId(), p), "add_textlab_title", args);
        List<TextOverlayItem> all = p.getTimeline().getTextOverlays();
        return all.get(all.size() - 1);
    }

    private FaditorProject project(String shape, int colour) {
        FaditorProject p = StudioLayerOrder.newProject(app, "TEST titles");
        p.setCanvasPreset(shape);
        String[] wh = shape.split("_");
        Uri u = SolidColourFile.ensure(app, colour, Float.parseFloat(wh[0]) / Float.parseFloat(wh[1]));
        Clip under = new Clip(u, 1000);
        under.setImageClip(true);
        under.setAudioMuted(true);
        p.getTimeline().addClip(under);
        return p;
    }

    /** The words' width and height in a frame {@code h} high, as the film's own drawing has them, in px. */
    private double[] drawn(TextOverlayItem t, int h, String name) throws Exception {
        double em = t.getSizeFraction() * h;
        StudioTextLab.Frame f = StudioTextLab.get(app).renderForExport("impatient-" + name, t.getTextLook(), t.getText(), t.getEndMs() - t.getStartMs() - 100, em);
        Bitmap b = f.bitmap;
        Emu.save(b, new File(out, name.replace(' ', '-') + ".png"));
        int x0 = b.getWidth(), x1 = -1, y0 = b.getHeight(), y1 = -1;
        for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
            if ((b.getPixel(x, y) >>> 24) < 128) continue;
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y);
        }
        return new double[]{(x1 - x0 + 1) * em / f.em, (y1 - y0 + 1) * em / f.em};
    }

    /** A finished picture of {@code words}, as Export makes it: read with everything opened afresh. */
    private Bitmap picture(JSONObject look, String words, String name) throws Exception {
        String[] got = new String[2];
        CountDownLatch done = new CountDownLatch(1);
        ui(() -> LookExport.start(app, new LookExport.Job(look, words, LookExport.Kind.PICTURE, 640, 360, false, 0), new LookExport.Listener() {
            @Override public void progress(float f) { }

            @Override public void done(String where, String problem) {
                got[0] = where;
                got[1] = problem;
                done.countDown();
            }
        }));
        if (!done.await(240, TimeUnit.SECONDS) || got[0] == null) throw new AssertionError(name + ": no picture (" + got[1] + ")");
        byte[] b = folder().readAll(got[0]);
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) { o.write(b); }
        folder().trash(got[0], System.currentTimeMillis());
        return BitmapFactory.decodeByteArray(b, 0, b.length);
    }

    /** The share of the picture that is another colour in the other one. */
    private static double differs(Bitmap a, Bitmap b) {
        int n = 0, all = 0;
        for (int y = 0; y < a.getHeight(); y += 2) for (int x = 0; x < a.getWidth(); x += 2) {
            int p = a.getPixel(x, y), q = b.getPixel(x, y);
            if (Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)) + Math.abs((p >> 16 & 255) - (q >> 16 & 255)) > 120) n++;
            all++;
        }
        return n / (double) all;
    }

    private android.view.View button(int s) {
        String want = app.getString(s);
        android.view.View[] v = new android.view.View[1];
        Emu.ins().runOnMainSync(() -> {
            for (android.view.View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) if (v[0] == null) v[0] = byDesc(w, want::equals);
        });
        return v[0];
    }

    @Test
    public void inAHurry() throws Exception {
        out = Emu.dir("impatient-titles");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();

        String[][] words = {{"SUMMER HOLIDAY IN THE MOUNTAINS", "long"}, {HEBREW, "Hebrew"}, {FACES, "faces"}, {"ONE\nTWO\nTHREE\nFOUR\nFIVE\nSIX\nSEVEN\nEIGHT\nNINE\nTEN\nELEVEN\nTWELVE", "many lines"}, {"HI", "short"}};
        for (String look : new String[]{"Marquee", "Handwritten"}) for (String shape : new String[]{"9_16", "16_9"}) for (String[] w : words) {
            String name = "1 " + look + " " + shape + " " + w[1];
            step(name, () -> {
                TextOverlayItem t = land(project(shape, 0xFF202020), look, w[0]);
                int fw = shape.equals("9_16") ? 360 : 640, fh = shape.equals("9_16") ? 640 : 360;
                double[] d = drawn(t, fh, name);
                check(d[0] > 8 && d[0] <= fw + 1 && d[1] <= fh + 1, name + ": the words are all in the picture (" + Math.round(d[0]) + " x " + Math.round(d[1]) + " of " + fw + " x " + fh + ")");
                if (w[1].equals("short")) check(Math.abs(t.getSizeFraction() - 0.10f) < 0.001f, name + ": short words keep the usual size (" + t.getSizeFraction() + ")");
            });
        }

        step("2: a font that is gone", () -> {
            String rel = folder().addFile(folder().prepareDir(Placement.What.SUPPLY, null, null, FileKind.FONT), "TEST impatient " + System.currentTimeMillis() + ".ttf",
                    new ByteArrayInputStream(asset("textlab/fonts/pacifico.ttf")), null);
            JSONObject mine = look("marquee"), plain = look("marquee");
            mine.getJSONObject("font").put("family", "file:" + rel);
            Bitmap with = picture(mine, "Holiday", "2-with"), other = picture(plain, "Holiday", "2-plain");
            folder().trash(rel, System.currentTimeMillis());
            Bitmap gone = picture(mine, "Holiday", "2-gone");
            check(differs(with, other) > 0.02, "2: the person's own font is seen (" + differs(with, other) + ")");
            check(differs(with, gone) < 0.002, "2: its file deleted, the title is still drawn in it (" + differs(with, gone) + ")");
        });

        step("3: twenty titles at once in a film", () -> {
            FaditorProject p = project("16_9", 0xFF000000);
            p.getExportSettings().setResolution(ExportSettings.Resolution.SD_480P);
            for (int i = 0; i < 20; i++) {
                TextOverlayItem t = land(p, "Marquee", String.valueOf(i + 10));
                t.setCenter(0.1f + 0.2f * (i % 5), 0.14f + 0.24f * (i / 5));
                t.setTimeRange(0, 1000);
            }
            if (!"arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0])) com.fadcam.ui.faditor.audio.LoudnessAnalyzer.disabledForTests = true;
            AtomicReference<String> at = new AtomicReference<>();
            long from = System.currentTimeMillis();
            File f = null;
            for (int go = 1; f == null; go++) try {
                f = AvatarKeyVideoTest.export(app, p, at);
            } catch (Exception e) {                              // the emulator's own encoder gives up when it waits for the slow drawing ("Timed out waiting on input fence")
                if (go == 4 || !String.valueOf(e).contains("Codec exception")) throw e;
                log.append("INFO  the encoder gave up, try ").append(go).append("\n");
            }
            log.append("INFO  the film took ").append((System.currentTimeMillis() - from) / 1000).append(" s\n");
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(f.getAbsolutePath());
                Bitmap b = r.getFrameAtTime(900_000, MediaMetadataRetriever.OPTION_CLOSEST);
                Emu.save(b, new File(out, "3-twenty.png"));
                StringBuilder missing = new StringBuilder();
                for (int i = 0; i < 20; i++) {
                    int cx = (int) ((0.1f + 0.2f * (i % 5)) * b.getWidth()), cy = (int) ((0.14f + 0.24f * (i / 5)) * b.getHeight()), n = 0;
                    for (int y = cy - 20; y < cy + 20; y++) for (int x = cx - 25; x < cx + 25; x++) if ((b.getPixel(x, y) >> 16 & 255) > 110) n++;
                    if (n < 40) missing.append(' ').append(i + 10);
                }
                check(missing.length() == 0, "3: all twenty are in the film (missing:" + missing + ")");
            } finally {
                r.release();
                Emu.trashExported(app, at.get());
            }
        });

        // last: in older code the app closes here
        step("4: the room cleared away while an export runs", () -> {
            TextLabActivity a = open(TextLabActivity.class, new Intent());
            Assert.assertTrue(until(60_000, () -> {
                try {
                    return ui(() -> get(a, "look") != null && get(a, "editing") != null);
                } catch (Exception e) {
                    return false;
                }
            }));
            ui(() -> { a.getSharedPreferences("textlab_export", 0).edit().putInt("type", 2).putInt("size", 0).apply(); return null; });
            String word = "TEST left " + Long.toString(System.nanoTime() / 1000 % 100000000L, 36);
            JSONObject worn = look("marquee");
            ui(() -> { LookExport.ask(a, worn, word); return null; });
            Assert.assertTrue(until(20_000, () -> button(R.string.textlab_export_go_hover) != null));
            android.view.View go = button(R.string.textlab_export_go_hover);
            ui(go::performClick);
            Emu.sleep(600);
            ui(() -> { a.recreate(); return null; });              // (as Android does to a room it cleared away behind other apps)
            check(until(60_000, a::isDestroyed), "4: the room is gone, and another one is there");
            String dir = folder().prepareDir(Placement.What.EXPORT, null, null, null);
            String[] made = {null};
            until(240_000, () -> {
                try {
                    for (com.fadcam.joyfolder.JoyFs.Entry e : folder().fs.list(dir)) if (e.name.contains(word) && !e.name.endsWith(".joytmp")) made[0] = Placement.join(dir, e.name);
                } catch (Exception ignored) {
                }
                return made[0] != null;
            });
            check(made[0] != null, "4: the export is finished all the same (" + made[0] + ")");
            Emu.sleep(5000);
            shot("4-after");
            TextLabActivity b = Emu.resumed(TextLabActivity.class, 20_000);
            check(b != null && b != a, "4: and the app goes on");
            if (made[0] != null) folder().trash(made[0], System.currentTimeMillis());
            ui(() -> {
                field(b.getClass(), "dirty").set(b, false);
                b.finish();
                return null;
            });
        });
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }
}
