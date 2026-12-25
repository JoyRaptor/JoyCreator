package cc.joycreator.avatar.emu;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.view.View;
import android.widget.CheckBox;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.ai.actions.StudioActions;
import com.fadcam.ui.faditor.ai.actions.StudioCtx;
import com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.util.AudioExtractor;
import com.fadcam.ui.faditor.waveform.PcmSidecar;
import com.fadcam.ui.faditor.waveform.WaveformExtractor;
import com.fadcam.vislab.room.VisLabSession;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import cc.joycreator.textlab.TextLabActivity;
import cc.joycreator.textlab.TitleLook;

/**
 * What the hurried round of 12-24 had left as it was: what an earlier version kept of a song it read wrongly is made again (and only
 * that), MusicScape's brand colours go along to Studio and into its film, and a short title video lasts as long as its look writes.
 */
@RunWith(AndroidJUnit4.class)
public class RoomLeftoversTest extends EdgeChecks {
    private static final String BLUE = "#1010E0";
    private final MusicScapeImpatientTest music = new MusicScapeImpatientTest();
    private String look;

    @Test
    public void nothingIsLeft() throws Exception {
        out = Emu.dir("leftovers");
        music.out = out;
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        ((AudioManager) app.getSystemService(Context.AUDIO_SERVICE)).setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        step("a song once misread", () -> song(MusicScapeImpatientTest.wav(new File(out, "TEST 24-bit.wav"), 48000, 24, MusicScapeImpatientTest.PCM, 4, t -> t < 2 ? 0.5 : 0), true));
        step("an HE-AAC song once misread", () -> song(MusicScapeImpatientTest.heAac(new File(out, "TEST he-aac.m4a"), 4, t -> t < 2 ? 0.5 : 0), true));
        step("a song always read right", () -> {
            File f = new File(out, "TEST ordinary.m4a");
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(asset("vislab/demo/vislab_demo.m4a")); }
            song(f, false);
        });
        step("brand colours", this::brand);
        step("slow titles", this::titles);
        Emu.sleep(3000);
        ui(() -> {
            if (look != null) VisLabSession.get(app).deleteLook(look, "test", null);
            VisLabSession.get(app).setBrand(null);
            VisLabSession.get(app).flush();
            return null;
        });
        folderDone();
        Assert.assertEquals(log.toString() + music.log, 0, fails);
    }

    private byte[] asset(String path) throws Exception {
        try (InputStream in = app.getAssets().open(path)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            return b.toByteArray();
        }
    }

    // ---- songs ---------------------------------------------------------------------------------------

    private interface Read { void now() throws Exception; }

    /** What was kept in {@code f} is swapped for a wrong one of an earlier version ({@code at}: where its version stands), then the song is asked for again. */
    private void again(File f, File old, int at, int was, boolean misread, String what, Read read) throws Exception {
        byte[] good = Files.readAllBytes(f.toPath()), wrong = good.clone();
        Arrays.fill(wrong, good.length / 2, good.length, (byte) 0);
        for (int i = good.length / 2; i < good.length - 4; i += 4) ByteBuffer.wrap(wrong).putFloat(i, 0.25f);
        ByteBuffer.wrap(wrong).putInt(at, was);
        Assert.assertTrue(f.delete());
        Files.write(old.toPath(), wrong);
        read.now();
        byte[] now = Files.readAllBytes(f.toPath());
        ByteBuffer.wrap(wrong).putInt(at, ByteBuffer.wrap(good).getInt(at));
        if (misread) check(Arrays.equals(now, good), what + ": the wrong one an earlier version kept is made again");
        else check(Arrays.equals(now, wrong), what + ": what was read right is kept, not read once more");
    }

    private void song(File f, boolean misread) throws Exception {
        Uri u = Uri.fromFile(f);
        String n = f.getName();
        WaveformExtractor w = new WaveformExtractor(app);
        w.extractCached(u, 8);
        File drawn = (File) call(w, "cacheFile", u, 8, 0L, WaveformExtractor.FULL_END, 60, true);
        again(drawn, drawn, 0, 3, misread, n + ", as a look hears it", () -> w.extractCached(u, 8));

        int[] bins = line(u);
        if (misread) {
            double loud = 0, quiet = 0;
            for (int i = 25; i < 75; i++) loud += bins[i] / 50.0;
            for (int i = Math.min(125, bins.length - 1); i < Math.min(175, bins.length); i++) quiet += bins[i] / 50.0;
            check(Math.abs(bins.length - 200) < 12 && loud > 40 && quiet < loud / 5, n + ": drawn on its timeline row as it sounds (" + bins.length + " of 200 steps, " + Math.round(loud) + " then " + Math.round(quiet) + ")");
        }
        AudioExtractor x = new AudioExtractor(app);
        File row = (File) call(x, "waveformCacheFile", u);
        until(5000, () -> row.length() > 100);
        again(row, row, 0, 1, misread, n + ", on its timeline row", () -> line(u));

        Assert.assertNotNull(music.copy(f, 60_000));
        Method at = PcmSidecar.class.getDeclaredMethod("cacheFile", Context.class, Uri.class);
        at.setAccessible(true);
        File copy = (File) at.invoke(null, app, u), old = new File(copy.getPath().replaceAll("_v\\d+\\.pcm$", "_v1.pcm"));
        again(copy, old, 4, 1, misread, n + ", Studio's copy", () -> Assert.assertNotNull(music.copy(f, 60_000)));
        PcmSidecar.forget(app, u);
    }

    private int[] line(Uri u) throws Exception {
        int[][] got = {null};
        CountDownLatch done = new CountDownLatch(1);
        new AudioExtractor(app).generateWaveform(u, new AudioExtractor.WaveformCallback() {
            @Override public void onWaveformReady(@NonNull int[] waveform) { got[0] = waveform; done.countDown(); }
            @Override public void onError(@NonNull Exception error) { done.countDown(); }
        });
        if (!done.await(60, TimeUnit.SECONDS) || got[0] == null) throw new AssertionError("no drawing of " + u);
        return got[0];
    }

    // ---- titles --------------------------------------------------------------------------------------

    private void titles() throws Throwable {
        String words = "Light in the first line of a letter";
        JSONObject slow = null;
        double most = 0;
        int quick = 0, all = 0, cut = 0, longer = 0;
        Class<?> card = Class.forName("cc.joycreator.textlab.LookExportDialog");
        Method lasts = null;
        for (Method m : card.getDeclaredMethods()) if (m.getName().equals("lasts")) lasts = m;
        if (lasts != null) lasts.setAccessible(true);
        for (String f : app.getAssets().list("textlab/looks")) {
            if (!f.endsWith(".text.json")) continue;
            JSONObject l = new JSONObject(new String(asset("textlab/looks/" + f), "UTF-8"));
            double needs = TitleLook.of(l.optString("id"), l.optString("name"), l.toString()).settledMs(words, 0) / 1000.0;
            if (needs > most) {
                most = needs;
                slow = l;
            }
            for (double chosen : new double[]{3, 5, 10}) {
                double runs = lasts == null ? chosen : (Double) lasts.invoke(null, l, words, chosen);
                all++;
                if (runs < needs) cut++;
                if (needs <= chosen && runs != chosen) longer++;
                if (needs <= chosen) quick++;
            }
        }
        check(most > 3 && quick > 0, "of " + all + " videos " + quick + " have time enough; the slowest look needs " + most + " s (" + slow.optString("id") + ")");
        check(cut == 0, "no title video ends before its look has written the words (" + cut + " did)");
        check(longer == 0, "and the others are as long as chosen (" + longer + " were not)");

        TextLabActivity a = open(TextLabActivity.class, new Intent());
        Emu.sleep(20000);                                                     // (closing waits for the first picture, slow on the emulator's software graphics)
        app.getSharedPreferences("textlab_export", Context.MODE_PRIVATE).edit().putInt("type", 1).putInt("length", 0).commit();
        Method show = card.getDeclaredMethod("show", android.app.Activity.class, JSONObject.class, String.class, Runnable.class, Runnable.class);
        show.setAccessible(true);
        final JSONObject l = slow;
        ui(() -> {
            try {
                return show.invoke(null, a, l, words, (Runnable) () -> { }, (Runnable) () -> { });
            } catch (InvocationTargetException e) {
                throw new Exception(e.getCause());
            }
        });
        android.view.accessibility.AccessibilityNodeInfo n = Emu.find("MP4 video", 30000);
        check(n != null && n.getText() != null && n.getText().toString().contains("to show them all"), "and the card says so before the video is made");
        shot("title-card");
        back();
        Emu.sleep(800);
        ui(() -> { a.finish(); return null; });
    }

    // ---- brand colours -------------------------------------------------------------------------------

    private static String worn(WaveformOverlayInstance w) throws Exception { return (String) call(w, "getVisBrand"); }

    /** The look brought into the project as Joybot brings it (the same landing as Use in Studio, without the flight). */
    private WaveformOverlayInstance land(FaditorProject p) throws Exception {
        java.lang.reflect.Constructor<?> k = StudioCtx.class.getDeclaredConstructors()[0];
        k.setAccessible(true);
        java.lang.reflect.Constructor<?> ears = k.getParameterTypes()[3].getDeclaredConstructor(Context.class);
        ears.setAccessible(true);
        Map<String, Object> args = new HashMap<>();
        args.put("look", look);
        StudioActions.registry().run((StudioCtx) k.newInstance(app, p.getId(), p, ears.newInstance(app), out), "add_vislab_look", args);
        java.util.List<WaveformOverlayInstance> all = p.getTimeline().getWaveformOverlays();
        return all.get(all.size() - 1);
    }

    private static void brand(VisLabSession s, String[] colours) throws Exception { ui(() -> { s.setBrand(colours); return null; }); }

    private void brand() throws Throwable {
        VisLabSession s = ui(() -> VisLabSession.get(app));
        CountDownLatch read = new CountDownLatch(1);
        s.whenLoaded(read::countDown);
        Assert.assertTrue(read.await(300, TimeUnit.SECONDS));
        look = "leftover-" + Long.toString(System.nanoTime() / 1000 % 100000000L, 36);
        // red bars, whose own layer says so too
        String json = MusicScapeImpatientTest.look(look, "#E01010").replace("{\"type\":\"spectrum\",", "{\"type\":\"spectrum\",\"palette\":[\"#E01010\",\"#E01010\",\"#E01010\",\"#E01010\",\"#E01010\"],");
        music.wearJson(json);
        File song = MusicScapeImpatientTest.wav(new File(out, "TEST three.wav"), 44100, 16, MusicScapeImpatientTest.PCM, 3, t -> 0.5);
        String[] five = {BLUE, BLUE, BLUE, BLUE, BLUE};

        WaveformOverlayInstance[] sent = {null};
        music.change = p -> {
            java.util.List<WaveformOverlayInstance> had = new java.util.ArrayList<>(p.getTimeline().getWaveformOverlays());
            brand(s, five);
            sent[0] = land(p);
            brand(s, null);                                                   // (what is sent stays as it was sent)
            for (WaveformOverlayInstance w : had) p.getTimeline().removeWaveformOverlay(w);
        };
        String one = music.film(look, song, "brand-on", null);
        check(one.equals("blue"), "a look sent while the brand colours are on is in them in Studio's film (" + one + ")");
        check(String.join(",", five).equals(worn(sent[0])), "the project keeps them, whatever the room does after (" + worn(sent[0]) + ")");
        music.change = p -> {
            java.util.List<WaveformOverlayInstance> had = new java.util.ArrayList<>(p.getTimeline().getWaveformOverlays());
            land(p);
            for (WaveformOverlayInstance w : had) p.getTimeline().removeWaveformOverlay(w);
        };
        String two = music.film(look, song, "brand-off", null);
        check(two.equals("red"), "sent with them off, it has its own (" + two + ")");

        // in Studio: kept in the file, and a tick box on its Style tab
        brand(s, five);
        FaditorProject p = StudioLayerOrder.newProject(app, "TEST brand");
        Clip under = new Clip(com.fadcam.ui.faditor.model.SolidColourFile.ensure(app, 0xFF202020, 16 / 9f), 3000);
        under.setImageClip(true);
        under.setAudioMuted(true);
        p.getTimeline().addClip(under);
        p.getTimeline().addAudioClip(new AudioClip(Uri.fromFile(song), 3000));
        String id = land(p).getId();
        brand(s, null);
        ProjectStorage store = new ProjectStorage(app);
        Assert.assertTrue(store.save(p));
        try {
            FaditorEditorActivity st = open(FaditorEditorActivity.class, new Intent().putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()));
            Emu.sleep(5000);
            WaveformOverlayInstance w = null;
            for (WaveformOverlayInstance x : ((FaditorProject) get(st, "project")).getTimeline().getWaveformOverlays()) if (x.getId().equals(id)) w = x;
            check(w != null && String.join(",", five).equals(worn(w)), "opened again, the project still has them");
            shot("studio-brand");
            final WaveformOverlayInstance on = w;
            Dialog[] d = {null};
            View tab = ui(() -> {
                View v = (View) call(st, "buildVisualizerStyleTab", on);
                android.widget.ScrollView sc = new android.widget.ScrollView(st);
                sc.addView(v);
                d[0] = new Dialog(st);
                d[0].setContentView(sc);
                d[0].show();
                return v;
            });
            Emu.sleep(2500);
            CheckBox tick = (CheckBox) find(tab, v -> v instanceof CheckBox && ((CheckBox) v).getText().toString().equals("Brand colours"));
            check(tick != null && ui(tick::isChecked), "its Style tab has a tick box for them, ticked");
            shot("style-tab");
            if (tick != null) {
                ui(tick::performClick);
                Emu.sleep(1500);
                check(worn(on) == null && !ui(tick::isChecked), "ticked off, the look has its own colours");
                shot("style-tab-off");
                ui(() -> call(get(st, "undoManager"), "undo"));
                Emu.sleep(500);
                check(worn(on) != null, "one Undo brings them back");
            }
            ui(() -> { d[0].dismiss(); st.finish(); return null; });
            Emu.sleep(2000);
        } finally {
            store.delete(p.getId());
        }
    }
}
