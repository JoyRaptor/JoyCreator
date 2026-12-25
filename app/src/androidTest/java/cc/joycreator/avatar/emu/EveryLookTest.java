package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.vislab.room.VisLabActivity;
import com.fadcam.vislab.room.VisLabSession;
import com.fadcam.vislab.studio.StudioVis;
import com.fadcam.vislab.studio.StudioWords;
import com.fadcam.vislab.studio.VisControls;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import cc.joycreator.textlab.StudioTextLab;
import cc.joycreator.textlab.TextLabActivity;
import cc.joycreator.textlab.TitleLook;
import cc.joycreator.textlab.TlTitleBack;
import cc.joycreator.textlab.TlTitleEdit;

/**
 * Every look there is, from Studio and back (edge hunt 12-24): each TitleScreen look on a long title, on Hebrew and Arabic, and
 * with a font that is not there, as a film draws it, then opened in its room from the title and handed back; each MusicScape look
 * as a film draws it with long and right-to-left words, then opened in its room from Studio.
 */
@RunWith(AndroidJUnit4.class)
public class EveryLookTest extends ImpatientChecks {
    private static final String LONG = "SUMMER HOLIDAY IN THE MOUNTAINS", RIGHT = "\u05E9\u05DC\u05D5\u05DD \u05E2\u05D5\u05DC\u05DD \u0645\u0631\u062D\u0628\u0627 \u0628\u0627\u0644\u0639\u0627\u0644\u0645";
    private final TitleScreenImpatientTest titles = new TitleScreenImpatientTest();

    /** The share of the points that are not see-through. */
    private static double drawn(Bitmap b, int least) {
        int n = 0, all = 0;
        for (int y = 0; y < b.getHeight(); y += 2) for (int x = 0; x < b.getWidth(); x += 2) {
            if ((b.getPixel(x, y) >>> 24) >= least) n++;
            all++;
        }
        return n / (double) all;
    }

    /** The same thing, whatever order its keys stand in, without the words the room writes in it. */
    private static JsonObject plain(String json) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        o.remove("sample");
        return o;
    }

    @Test
    public void titleLooks() throws Exception {
        out = titles.out = Emu.dir("every-title-look");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        List<String> ids = new ArrayList<>();
        for (String f : app.getAssets().list("textlab/looks")) if (f.endsWith(".text.json")) ids.add(f.substring(0, f.length() - 10));
        check(ids.size() > 40, "0: " + ids.size() + " looks");
        for (String id : ids) for (String kind : new String[]{"long", "right", "font"}) step(id + " " + kind, () -> {
            JSONObject j = titles.look(id);
            if (kind.equals("font")) {
                if (!j.has("font")) j.put("font", new JSONObject());
                j.getJSONObject("font").put("family", "file:Library/Fonts/not there.ttf");
            }
            String words = kind.equals("long") ? LONG : kind.equals("right") ? RIGHT : "Gone font";
            TitleLook look = TitleLook.of("builtin:" + id, j.getString("name"), j.toString());
            long at = look.settledMs(words, 1200);
            StudioTextLab.Frame f = StudioTextLab.get(app).renderForExport("every", look, words, at, 40);
            double d = drawn(f.bitmap, 90);
            Emu.save(f.bitmap, new File(out, id + "-" + kind + ".png"));
            check(d > 0.02, id + ": " + kind + " words are drawn (" + Math.round(d * 1000) / 10.0 + "% of " + f.bitmap.getWidth() + " x " + f.bitmap.getHeight() + ")");
        });

        Activity[] studio = {null};
        Emu.shell("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "
                + app.getPackageManager().getLaunchIntentForPackage(app.getPackageName()).getComponent().flattenToString());
        Assert.assertTrue(until(60_000, () -> (studio[0] = Emu.resumed()) != null));
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i), words = i % 2 == 0 ? LONG : RIGHT;
            boolean gone = i % 3 == 0;
            step(id + " and back", () -> {
                JSONObject j = titles.look(id);
                if (gone) {
                    if (!j.has("font")) j.put("font", new JSONObject());
                    j.getJSONObject("font").put("family", "file:Library/Fonts/not there.ttf");
                }
                TitleLook look = TitleLook.of("builtin:" + id, j.getString("name"), j.toString());
                Object[] came = {null, null, null};
                restShelf();
                ui(() -> {
                    TlTitleEdit.start(studio[0], look, words, (json, key, name) -> {
                        came[0] = json;
                        came[1] = key;
                        came[2] = name;
                    });
                    return null;
                });
                TextLabActivity a = Emu.resumed(TextLabActivity.class, 60_000);
                Assert.assertTrue("the look is on", until(30_000, () -> {
                    try {
                        return ui(() -> get(a, "look") != null);
                    } catch (Exception e) {
                        return false;
                    }
                }));
                Emu.sleep(1500);
                check(words.equals(ui(() -> get(a, "words"))), id + ": its room has the title's words");
                shot(id + "-room");
                ui(() -> call(a, "useOnTitle"));
                until(20_000, () -> came[0] != null && a.isDestroyed());
                check(came[0] != null && plain((String) came[0]).equals(plain(j.toString())), id + ": it comes back to Studio as it went");
                if (came[0] == null) return;
                TitleLook after = TlTitleBack.after(look, (String) came[0], (String) came[1], (String) came[2]);
                check(after.key.equals(look.key) && after.name.equals(look.name), id + ": under its own name (" + after.key + ", " + after.name + ")");
            });
        }
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }

    private static StudioWords words(String... w) {
        Transcript t = new Transcript();
        for (int i = 0; i < w.length; i++) t.words.add(new TranscriptWord(w[i], 700 * i, 700 * i + 650));
        return StudioWords.of(t);
    }

    @Test
    public void musicLooks() throws Exception {
        out = Emu.dir("every-music-look");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        File song = new File(out, "TEST song.wav");
        MusicScapeFilmTest.song(song, 5, new int[]{300, 800, 1300, 1700, 1900, 2500, 3000});
        CountDownLatch baked = new CountDownLatch(1);
        com.fadcam.ui.faditor.waveform.PcmSidecar.bakeAsync(app, Uri.fromFile(song), new com.fadcam.ui.faditor.waveform.PcmSidecar.BakeCallback() {
            @Override public void onBaked(@androidx.annotation.NonNull File file) { baked.countDown(); }
            @Override public void onFailed(@androidx.annotation.NonNull String message) { }
        });
        Assert.assertTrue(baked.await(60, TimeUnit.SECONDS));
        CountDownLatch read = new CountDownLatch(1);
        VisLabSession s = VisLabSession.get(app);
        s.whenLoaded(read::countDown);
        Assert.assertTrue(read.await(300, TimeUnit.SECONDS));
        StudioWords latin = words("SUMMER", "HOLIDAY", "Rindfleischetikettierungsueberwachung", "MOUNTAINS", "TOGETHER", "AGAIN"),
                right = words("\u05E9\u05DC\u05D5\u05DD", "\u05E2\u05D5\u05DC\u05DD", "\u0645\u0631\u062D\u0628\u0627", "\u0628\u0627\u0644\u0639\u0627\u0644\u0645", "\u05E9\u05DC\u05D5\u05DD", "\u0645\u0631\u062D\u0628\u0627");
        List<String> ids = s.lookIds();
        check(ids.size() > 40, "0: " + ids.size() + " looks");
        for (String id : ids) step(id, () -> {
            String json = s.lookJson(id);
            boolean says = json.contains("\"words\"");
            for (String kind : says ? new String[]{"long", "right", "font"} : new String[]{"plain"}) {
                String mine = json;
                if (kind.equals("font")) {
                    JsonObject o = JsonParser.parseString(json).getAsJsonObject();
                    for (com.google.gson.JsonElement l : o.getAsJsonArray("layers")) if (l.getAsJsonObject().get("type").getAsString().equals("words")) l.getAsJsonObject().addProperty("font", "file:/sdcard/not there.ttf");
                    mine = o.toString();
                }
                Bitmap b = StudioVis.get(app).renderBlocking("every-" + id + kind, mine, Uri.fromFile(song), 1750, 1750, 480, 270, new VisControls(1f, 1f, 0f, 1f, 1f),
                        kind.equals("right") ? right : latin, null);
                double d = b == null ? 0 : drawn(b, 40);
                if (b != null) Emu.save(b, new File(out, id + "-" + kind + ".png"));
                check(d > 0.005, id + ": a film draws it, " + kind + " (" + Math.round(d * 1000) / 10.0 + "%)");
            }
        });
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }

    /** What the room answers, however busy the emulator is drawing (its answer is given up after two seconds). */
    private static String patient(java.util.concurrent.Callable<String> c) throws Exception {
        for (int i = 0; ; i++) try {
            return c.call();
        } catch (IllegalStateException e) {
            if (i == 20) throw e;
            Emu.sleep(1000);
        }
    }

    @Test
    public void musicRooms() throws Exception {
        out = Emu.dir("every-music-room");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        Emu.shell("wm size 270x570");        // (drawn in software: a word look at half size starves the whole emulator)
        Emu.shell("wm density 110");
        Emu.sleep(3000);
        CountDownLatch read = new CountDownLatch(1);
        VisLabSession s = VisLabSession.get(app);
        s.whenLoaded(read::countDown);
        Assert.assertTrue(read.await(300, TimeUnit.SECONDS));
        List<String> ids = s.lookIds();
        for (String id : ids) step(id + " in its room", () -> {
            String was = patient(() -> s.lookJson(id));
            VisLabActivity a = open(VisLabActivity.class, new Intent().putExtra(VisLabActivity.EXTRA_LOOK, id).putExtra("vislab_still", true));
            Emu.sleep(1200);
            check(id.equals(new JSONObject(patient(s::currentLookJson)).getString("id")), id + ": Studio's way in opens the look asked for");
            shot(id + "-room");
            ui(() -> { a.finish(); return null; });
            until(60_000, a::isDestroyed);
            check(was.equals(patient(() -> s.lookJson(id))), id + ": looked at and left, it is as it was");
        });
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }
}
