package cc.joycreator.avatar.emu;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.export.ExportSheetParts;
import com.fadcam.ui.faditor.fx.FxMusic;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.WaveformData;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.waveform.PcmSidecar;
import com.fadcam.ui.faditor.waveform.WaveformExtractor;
import com.fadcam.vislab.room.VisLabActivity;
import com.fadcam.vislab.room.VisLabSession;
import com.fadcam.vislab.studio.StudioEars;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * MusicScape in a hurry (edge hunt 12-24): every kind of sound file as Studio and its films hear it, a two-hour song, a broken
 * one, a look changed between two films and while one is being made, looks flicked through, the phone turned and the app left
 * while a song plays. (It turns the emulator: never run it on somebody's phone.)
 */
@RunWith(AndroidJUnit4.class)
public class MusicScapeImpatientTest extends EdgeChecks {
    static final int PCM = 1, FLOAT = 3;

    interface Loud { double at(double t); }

    /** A mono WAV of a 440 Hz tone, as loud as {@code loud} says second by second. */
    static File wav(File f, int rate, int bits, int kind, int seconds, Loud loud) throws Exception {
        long bytes = (long) rate * seconds * bits / 8;
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f), 1 << 16))) {
            o.writeBytes("RIFF");
            le(o, 36 + bytes, 4);
            o.writeBytes("WAVEfmt ");
            le(o, 16, 4); le(o, kind, 2); le(o, 1, 2); le(o, rate, 4); le(o, rate * bits / 8, 4); le(o, bits / 8, 2); le(o, bits, 2);
            o.writeBytes("data");
            le(o, bytes, 4);
            double was = -1;
            byte[] second = null;                                  // (440 whole waves: the same second again while it is as loud)
            for (int s = 0; s < seconds; s++) {
                double level = loud.at(s);
                if (level != was) {
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    DataOutputStream d = new DataOutputStream(b);
                    for (int i = 0; i < rate; i++) {
                        double v = level * Math.sin(2 * Math.PI * 440 * i / rate);
                        if (kind == FLOAT) le(d, Float.floatToIntBits((float) v), 4);
                        else le(d, Math.round(v * ((1L << (bits - 1)) - 1)), bits / 8);
                    }
                    second = b.toByteArray();
                    was = level;
                }
                o.write(second);
            }
        }
        return f;
    }

    private static void le(DataOutputStream o, long v, int bytes) throws Exception {
        for (int i = 0; i < bytes; i++) o.write((int) (v >> (8 * i)));
    }

    /** The same tone as an HE-AAC song, the kind whose real rate is twice the one its decoder starts from. */
    static File heAac(File f, int seconds, Loud loud) throws Exception {
        int rate = 44100;
        MediaFormat fmt = MediaFormat.createAudioFormat("audio/mp4a-latm", rate, 1);
        fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectHE);
        fmt.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectHE);        // (the emulator's encoder hears only this one)
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 48000);
        MediaCodec c = MediaCodec.createEncoderByType("audio/mp4a-latm");
        MediaMuxer m = new MediaMuxer(f.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            c.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            c.start();
            long n = 0, all = (long) rate * seconds;
            int track = -1;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            for (boolean fed = false; ; ) {
                int in = fed ? -1 : c.dequeueInputBuffer(5000);
                if (in >= 0) {
                    ByteBuffer b = c.getInputBuffer(in);
                    long from = n;
                    while (b.remaining() >= 2 && n < all) {
                        double t = n++ / (double) rate;
                        int v = (int) (32000 * loud.at((int) t) * Math.sin(2 * Math.PI * 440 * t));
                        b.put((byte) v).put((byte) (v >> 8));
                    }
                    fed = n >= all;
                    c.queueInputBuffer(in, 0, b.position(), from * 1_000_000 / rate, fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                }
                int o = c.dequeueOutputBuffer(info, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat made = c.getOutputFormat();
                    int kind = (made.getByteBuffer("csd-0").get(0) & 0xff) >> 3;
                    if (kind != 5 && kind != 29 && made.getInteger(MediaFormat.KEY_SAMPLE_RATE) > 24000) throw new AssertionError("this encoder made no HE-AAC (" + made + ")");
                    track = m.addTrack(made);
                    m.start();
                } else if (o >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) m.writeSampleData(track, c.getOutputBuffer(o), info);
                    c.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
        } finally {
            c.release();
            m.release();
        }
        return f;
    }

    /** Studio's copy of a sound; null when it cannot be made, or read. */
    @Nullable
    PcmSidecar.Handle copy(File f, long ms) throws Exception {
        Uri u = Uri.fromFile(f);
        CountDownLatch done = new CountDownLatch(1);
        String[] bad = {null};
        PcmSidecar.bakeAsync(app, u, new PcmSidecar.BakeCallback() {
            @Override public void onBaked(@NonNull File file) { done.countDown(); }

            @Override public void onFailed(@NonNull String message) {
                bad[0] = message;
                done.countDown();
            }
        });
        if (!done.await(ms, TimeUnit.MILLISECONDS)) throw new AssertionError("no copy after " + ms + " ms");
        if (bad[0] != null) log.append("INFO  ").append(f.getName()).append(": ").append(bad[0]).append('\n');
        return bad[0] != null ? null : PcmSidecar.open(app, u);
    }

    /** Height and waves a second of the copy, between two moments. */
    static double[] tone(PcmSidecar.Handle h, double from, double to) {
        int a = (int) (from * PcmSidecar.RATE), b = (int) (to * PcmSidecar.RATE), up = 0;
        double sum = 0;
        for (int i = a; i < b; i++) {
            float v = h.frameAt(i);
            sum += v * v;
            if (h.frameAt(i - 1) <= 0 && v > 0) up++;
        }
        return new double[]{Math.sqrt(2 * sum / (b - a)), up / (to - from)};
    }

    private double level(Timeline t, long ms, String who) {
        FxMusic.Ears e = StudioEars.at(app, t, ms, who);
        return e == null ? -1 : e.get("level");
    }

    private static Timeline with(File f, long ms) {
        Timeline t = new Timeline();
        t.addAudioClip(new AudioClip(Uri.fromFile(f), ms));
        return t;
    }

    // ---- films ---------------------------------------------------------------------------------------

    /** Eight broad bars of one colour on grey, the fourth of them on the 440 Hz of {@link #wav} ({@code freqHi}; with the usual one the note falls
     *  between two bars and all stay flat): light to draw, and a film says at a glance which look it was made with. */
    static String look(String id, String colour) {
        return "{\"format\":\"joy.vis/1\",\"id\":\"" + id + "\",\"name\":\"" + id + "\",\"family\":\"Mine\",\"description\":\"\",\"palette\":[\"" + colour + "\",\""
                + colour + "\",\"" + colour + "\",\"" + colour + "\",\"" + colour + "\"],\"background\":\"#808080\",\"layers\":[{\"type\":\"spectrum\",\"name\":\"Bars\",\"p\":{\"mode\":0,"
                + "\"count\":8,\"freqHi\":0.978,\"y\":-0.3,\"size\":0.9,\"height\":0.9,\"fill\":0.9,\"glow\":0,\"core\":1,\"peaks\":0,\"colorMode\":0,\"brightness\":1,\"gain\":2}}],"
                + "\"post\":{\"p\":{\"bloom\":0,\"vignette\":0,\"grain\":0}}}";
    }

    interface Change { void to(FaditorProject p) throws Exception; }

    /** What another test does to the film's project before it is made. */
    @Nullable Change change;

    private int corner;   // the last film's top left corner

    void wear(String id, String colour) throws Exception { wearJson(look(id, colour)); }

    void wearJson(String json) throws Exception {
        VisLabSession.ApplyResult r = VisLabSession.get(app).apply(json, "test");
        Assert.assertTrue(String.valueOf(r.warnings), r.ok);
        VisLabSession.get(app).flush();
        folderDone();
        Emu.sleep(1000);
    }

    /** The film Share a video asks the export's own process for, small: its middle's colour. {@code meanwhile} runs once it has begun. */
    String film(String id, File song, String name, @Nullable Step meanwhile) throws Throwable {
        AudioClip music = new AudioClip(Uri.fromFile(song), 3000);
        Class<?> share = Class.forName("com.fadcam.vislab.room.ShareVideo");
        FaditorProject p = null;
        for (Method m : share.getDeclaredMethods()) if (m.getName().equals("film")) {
            m.setAccessible(true);
            p = (FaditorProject) (m.getParameterTypes().length == 5 ? m.invoke(null, app, music, id, name, "16_9") : m.invoke(null, app, music, id, name, "16_9",
                    Class.forName("com.fadcam.vislab.studio.LooksCarried").getMethod("backdrop", String.class).invoke(null, VisLabSession.get(app).lookJson(id))));
        }
        if (change != null) change.to(p);
        p.getExportSettings().setResolution(ExportSettings.Resolution.SD_480P);
        String json = new ProjectStorage(app).toJson(p);
        try {                                                      // (as every export of the app writes it; none of it in older code)
            json = (String) Class.forName("com.fadcam.vislab.studio.LooksCarried").getMethod("into", Context.class, Timeline.class, String.class).invoke(null, app, p.getTimeline(), json);
        } catch (ClassNotFoundException ignored) {
        }
        File snap = new File(app.getFilesDir(), "faditor/export_snapshot_" + java.util.UUID.randomUUID() + ".json");
        snap.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(snap)) { o.write(json.getBytes(StandardCharsets.UTF_8)); }
        String[] at = {null, null};
        CountDownLatch begun = new CountDownLatch(1), done = new CountDownLatch(1);
        BroadcastReceiver ears = ExportSheetParts.receiver(new ExportSheetParts.Events() {
            @Override public void onStarted() { begun.countDown(); }
            @Override public void onProgress(float v, int item, int items, long bytes, long etaMs, @Nullable String phase) { begun.countDown(); }
            @Override public void onFinalizing() { }
            @Override public void onCompleted(@Nullable String output, boolean audioOnly, boolean copyToFolderFailed) { at[0] = output; done.countDown(); }
            @Override public void onError(@Nullable String message, @Nullable String errorClass) { at[1] = message; done.countDown(); }
            @Override public void onCancelled() { at[1] = "cancelled"; done.countDown(); }
        });
        ui(() -> { ExportSheetParts.listen(app, ears); return null; });
        try {
            app.startForegroundService(new Intent(app, ExportService.class).setAction(ExportService.ACTION_START_EXPORT)
                    .putExtra(ExportService.EXTRA_PROJECT_SNAPSHOT_PATH, snap.getAbsolutePath()).putExtra(ExportService.EXTRA_AUDIO_ONLY, false)
                    .putExtra(ExportService.EXTRA_OUTPUT_FILE_NAME, name).putExtra("extra_loudness_target", "OFF"));
            if (meanwhile != null) meanwhile.run();
            if (!done.await(420, TimeUnit.SECONDS)) throw new AssertionError("no film after seven minutes");
        } finally {
            app.unregisterReceiver(ears);
        }
        if (at[0] == null) throw new AssertionError("no film: " + at[1]);
        Emu.sleep(2500);
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(Emu.exportedFile(app, at[0], "film.mp4").getAbsolutePath());
            Bitmap b = r.getFrameAtTime(1_500_000, MediaMetadataRetriever.OPTION_CLOSEST);
            Emu.save(b, new File(out, name + ".png"));
            corner = b.getPixel(12, 12);
            int red = 0, green = 0, blue = 0;                       // (points that are plainly one colour)
            for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
                int c = b.getPixel(x, y), cr = c >> 16 & 255, cg = c >> 8 & 255, cb = c & 255;
                if (cr > Math.max(cg, cb) + 50) red++;
                else if (cg > Math.max(cr, cb) + 50) green++;
                else if (cb > Math.max(cr, cg) + 50) blue++;
            }
            log.append(String.format("INFO  %s: %d red, %d green, %d blue points, corner #%06X, %s ms%n", name, red, green, blue, corner & 0xFFFFFF, r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)));
            int most = Math.max(red, Math.max(green, blue));
            return most < 200 ? "neither" : most == red ? "red" : most == green ? "green" : "blue";
        } finally {
            r.release();
            Emu.trashExported(app, at[0]);
        }
    }

    // ---- the room --------------------------------------------------------------------------------------

    private int source(VisLabActivity a) {
        try {
            return ui(() -> get(a, "source") == null ? -1 : (Integer) get(a, "sourceKind"));
        } catch (Exception e) {
            return -2;
        }
    }

    @Test
    public void inAHurry() throws Exception {
        out = Emu.dir("impatient-music");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        ((AudioManager) app.getSystemService(Context.AUDIO_SERVICE)).setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        Loud half = t -> t < 2 ? 0.5 : 0;                          // two seconds of tone, two of nothing

        Object[][] kinds = {{"16-bit", 44100, 16, PCM}, {"24-bit", 48000, 24, PCM}, {"32-bit", 48000, 32, PCM}, {"float", 48000, 32, FLOAT}, {"telephone", 8000, 16, PCM},
                {"dictation", 16000, 16, PCM}, {"studio", 96000, 24, PCM}, {"HE-AAC", 0, 0, 0}};
        for (Object[] k : kinds) step("1: " + k[0], () -> {
            File f = new File(out, "TEST " + k[0] + (k[0].equals("HE-AAC") ? ".m4a" : ".wav"));
            if (k[0].equals("HE-AAC")) heAac(f, 4, half);
            else wav(f, (Integer) k[1], (Integer) k[2], (Integer) k[3], 4, half);
            PcmSidecar.Handle h = copy(f, 60_000);
            if (h == null) throw new AssertionError("Studio cannot read it");
            double[] on = tone(h, 0.5, 1.5), off = tone(h, 2.5, 3.5);
            check(Math.abs(h.durationMs() - 4000) < 150, "1: a " + k[0] + " song is as long in Studio as it is (" + h.durationMs() + " ms of 4000)");
            check(Math.abs(on[0] - 0.5) < 0.06 && Math.abs(on[1] - 440) < 8 && off[0] < 0.02, "1: a " + k[0] + " song is heard there as it is (height "
                    + Math.round(on[0] * 100) + " of 50, " + Math.round(on[1]) + " waves of 440, then " + Math.round(off[0] * 100) + ")");
            WaveformData w = new WaveformExtractor(app).extractCached(Uri.fromFile(f), 8);
            check(w.amplitudeAt(1000) > 0.1 && w.amplitudeAt(3000) < w.amplitudeAt(1000) / 5 && Math.abs(w.durationMs - 4000) < 150,
                    "1: and drawn on the timeline as it is (" + w.amplitudeAt(1000) + " at 1 s, " + w.amplitudeAt(3000) + " at 3 s, " + w.durationMs + " ms)");
        });

        step("2: three seconds, and silence", () -> {
            Timeline three = with(wav(new File(out, "TEST three.wav"), 44100, 16, PCM, 3, t -> 0.5), 3000), none = with(wav(new File(out, "TEST silent.wav"), 44100, 16, PCM, 3, t -> 0), 3000);
            copy(new File(out, "TEST three.wav"), 60_000);
            copy(new File(out, "TEST silent.wav"), 60_000);
            double a = level(three, 2900, "three"), b = level(none, 1500, "none"), c = level(three, 3100, "three");
            check(a > 0.1 && b >= 0 && b < 0.02 && c < 0, "2: a look hears a three-second song to its end, silence as silence, and nothing after (" + a + ", " + b + ", " + c + ")");
        });

        step("3: a broken song", () -> {
            File f = new File(out, "TEST broken.mp3");
            byte[] junk = new byte[200_000];
            new java.util.Random(5).nextBytes(junk);
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(junk); }
            PcmSidecar.Handle broken = copy(f, 60_000), gone = copy(new File(out, "TEST not there.wav"), 60_000);
            check(broken == null && gone == null, "3: a broken song and one that is gone say so at once");
        });

        step("4: two hours", () -> {
            File f = wav(new File(out, "TEST two hours.wav"), 8000, 16, PCM, 7200, t -> t >= 7100 && t < 7110 ? 0.5 : 0);
            long t = System.currentTimeMillis();
            PcmSidecar.Handle h = copy(f, 600_000);
            log.append("INFO  the copy took ").append((System.currentTimeMillis() - t) / 1000).append(" s\n");
            check(h != null && Math.abs(h.durationMs() - 7_200_000) < 1500, "4: Studio reads a two-hour song (" + (h == null ? "not at all" : h.durationMs() + " ms") + ")");
            Timeline two = with(f, 7_200_000);
            double before = level(two, 7_090_000, "two"), in = level(two, 7_105_000, "two"), after = level(two, 7_190_000, "two");
            check(in > 0.1 && before < 0.02 && after < 0.02, "4: a look hears the note near its end when it is played (" + before + ", " + in + ", " + after + ")");
            f.delete();
            PcmSidecar.forget(app, Uri.fromFile(f));
        });

        String id = "impatient-" + Long.toString(System.nanoTime() / 1000 % 100000000L, 36);
        File three = new File(out, "TEST three.wav");
        step("5: a look changed between two films", () -> {
            CountDownLatch read = new CountDownLatch(1);
            VisLabSession.get(app).whenLoaded(read::countDown);
            Assert.assertTrue(read.await(300, TimeUnit.SECONDS));
            wear(id, "#E01010");
            String one = film(id, three, "5-first", null);
            wear(id, "#10C010");
            String two = film(id, three, "5-second", null);
            check(one.equals("red") && two.equals("green"), "5: each film has the look as it was when asked for (" + one + ", then " + two + ")");
            check(Math.abs((corner >> 8 & 255) - 0x80) < 16, String.format("5: on the backdrop it has in the room (#%06X of #808080)", corner & 0xFFFFFF));
        });
        step("6: a look changed while its film is made", () -> {
            wear(id, "#10C010");
            String got = film(id, three, "6-changed", () -> wear(id, "#1010E0"));
            check(got.equals("green"), "6: the film has the look it was asked for, not the one after (" + got + ")");
        });

        VisLabActivity a = open(VisLabActivity.class, new Intent());
        step("7: in the room", () -> {
            Emu.sleep(2500);
            File four = wav(new File(out, "TEST four.wav"), 44100, 16, PCM, 4, t -> 0.5);
            ui(() -> call(a, "useSource", 2, Uri.fromFile(four)));
            check(until(20_000, () -> source(a) == 2), "7: the song plays");
            java.util.List<String> ids = VisLabSession.get(app).lookIds();
            for (int i = 0; i < 12; i++) {
                String to = ids.get(i * 3 % ids.size());
                VisLabSession.get(app).pickLook(to, "test");
                Emu.sleep(120);
            }
            VisLabSession.get(app).pickLook(id, "test");
            Emu.sleep(4000);
            check(source(a) == 2, "7: twelve looks in a second and a half: the song plays on");
            check(id.equals(new org.json.JSONObject(VisLabSession.get(app).currentLookJson()).getString("id")), "7: and the last one tapped is the one worn");
            Emu.sleep(8000);
            shot("7-flicked");
            try {
                Emu.ins().getUiAutomation().setRotation(Surface.ROTATION_90);
                Emu.sleep(700);
                Emu.ins().getUiAutomation().setRotation(Surface.ROTATION_0);
                Emu.sleep(4000);
            } finally {
                Emu.ins().getUiAutomation().setRotation(android.app.UiAutomation.ROTATION_UNFREEZE);
            }
            VisLabActivity now = Emu.resumed(VisLabActivity.class, 20_000);
            check(source(now) == 2, "7: turned and turned back, the song plays on (" + source(now) + ")");
            Emu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
            Emu.sleep(4000);
            int task = ui(now::getTaskId);
            Emu.ins().getUiAutomation().adoptShellPermissionIdentity();      // (as its icon does; an app may not bring itself up)
            try {
                app.getSystemService(android.app.ActivityManager.class).moveTaskToFront(task, 0);
            } finally {
                Emu.ins().getUiAutomation().dropShellPermissionIdentity();
            }
            Emu.sleep(3000);
            VisLabActivity back = Emu.resumed(VisLabActivity.class, 60_000);
            Emu.sleep(4000);
            check(source(back) == 2 && id.equals(new org.json.JSONObject(VisLabSession.get(app).currentLookJson()).getString("id")), "7: left and opened again: the same song and look (" + source(back) + ")");
            shot("7-back");
            four.delete();                                         // the song goes while it is on
            Emu.sleep(6000);
            check(source(back) >= 0, "7: its file deleted, the room goes on (" + source(back) + ")");
            ui(() -> { back.finish(); return null; });
        });
        VisLabSession.get(app).deleteLook(id, "test", null);
        VisLabSession.get(app).flush();
        folderDone();
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }
}
