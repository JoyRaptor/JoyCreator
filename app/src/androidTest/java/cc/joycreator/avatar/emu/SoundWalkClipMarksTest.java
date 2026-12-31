package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.view.View;
import android.widget.CheckBox;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;
import java.util.function.Function;

/**
 * STATE: the sound tape on Studio's timeline says where a sound goes over the ceiling, by finger and by what the screen shows.
 *
 * <p>"song" is quiet (0.4 of full) to 4 s and loud (0.8) from there. At one and a half its loud half is over the ceiling and its
 * quiet half is not, so red belongs at the very top and bottom of the bar after 4 s and nowhere else. {@link #marks}: with the
 * volume, a fade and keys, undo and redo. {@link #follow}: the tick "Tape follows the volume", off as it comes; on, the bands stand
 * as high as the sound is loud; it is remembered, and the film does not change by it.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkClipMarksTest {
    private static final String TICK = "Tape follows the volume";
    private static final double QUIET = 0.4, LOUD = 0.8;

    @Test public void marks() throws Exception {
        SoundWalkRig w = open("clip-marks");
        Column[] plain = new Column[1];
        w.step("as it comes: nothing over the ceiling", () -> {
            w.pick(w.sound("song"));
            for (double s : new double[]{2, 5, 7}) none(w, "song", s, "at 100 %");
            plain[0] = column(w, "song", 5);
            w.shot("at-100");
        });
        w.step("one and a half: red at the top and bottom of the loud half only", () -> {
            louder(w, 1.5);
            for (double s : new double[]{1, 2, 3.5}) none(w, "song", s, "quiet half at 150 %");
            for (double s : new double[]{4.5, 5, 7}) caps(w, "song", s, "loud half at 150 %");
            Column c = column(w, "song", 5);
            w.check(Math.abs(c.redInside - plain[0].redInside) <= 2, "nothing red was drawn between the two edges: " + plain[0] + " / " + c);
            w.check(Math.abs(c.waveDp - plain[0].waveDp) <= 3, "the wave stands as high as before: " + plain[0] + " / " + c);
            w.shot("at-150");
        });
        w.step("undo and redo", () -> {
            w.undo();
            none(w, "song", 5, "after Undo");
            w.redo();
            caps(w, "song", 5, "after Redo");
        });
        w.step("a fade out of two seconds is counted", () -> {
            w.drawer(w.sound("song"));
            w.set("Fade out", "2");
            w.closeDrawer();
            w.say("INFO  " + w.told());
            caps(w, "song", 5, "before the fade");
            none(w, "song", 7.2, "in the fade");
            none(w, "song", 2, "the quiet half");
            w.shot("faded");
            w.undo();
            caps(w, "song", 7.2, "the fade taken back");
        });
        w.step("keys are counted", () -> {
            w.goTo(5);
            w.drawer(w.sound("song"));
            w.diamond();
            w.closeDrawer();
            w.goTo(6.5);
            w.pick(w.sound("song"));
            Rect r = w.place(w.see("Volume", v -> v.getId() == R.id.tool_mute, 5000));
            float x = r.exactCenterX(), y = r.exactCenterY(), inch = w.app.getResources().getDisplayMetrics().densityDpi;
            Emu.drag(x, y, x, y, 100, 1000);   // held: keys on
            Emu.sleep(1000);
            Emu.drag(x, y, x, y + inch / 2, 400, 300);
            Emu.sleep(1200);
            w.say("INFO  " + w.told());
            w.check(w.sound("song").getVolumeKeyframes().size() == 2 && w.sound("song").gainAtClipMs(6500) < 1.2, "two keys, the later one lower: " + w.told());
            caps(w, "song", 5, "at the first key");
            none(w, "song", 7, "after the second key");
            none(w, "song", 2, "the quiet half");
            w.shot("keyed");
        });
        w.step("a quiet sound turned up shows nothing", () -> {
            w.pick(w.sound("hum"));
            w.volumeBar(1.5);
            w.tap(R.id.volume_drawer_close);
            none(w, "hum", 5, "hum at 150 %");
            w.shot("hum");
        });
        w.end();
    }

    @Test public void follow() throws Exception {
        SoundWalkRig w = open("tape-follows");
        double[] quiet = new double[1], loud = new double[1];
        w.step("the tick is off as it comes, and the tape keeps its size", () -> {
            w.pick(w.sound("song"));
            Column q = column(w, "song", 2), l = column(w, "song", 6);
            quiet[0] = q.waveDp;
            loud[0] = l.waveDp;
            louder(w, 0.5);
            Column q2 = column(w, "song", 2), l2 = column(w, "song", 6);
            w.check(Math.abs(q2.waveDp - q.waveDp) <= 3 && Math.abs(l2.waveDp - l.waveDp) <= 3, "half as loud, the same size: " + q + ", " + l + " / " + q2 + ", " + l2);
            w.undo();
            sheet(w, false, false);
        });
        SoundWalkRig.Film[] was = new SoundWalkRig.Film[1];
        w.step("a film at one and a half, the tick off", () -> {
            louder(w, 1.5);
            was[0] = w.film("tick-off");
        });
        w.step("ticked: over the ceiling it is flat and red", () -> {
            sheet(w, false, true);
            w.pick(w.sound("song"));
            caps(w, "song", 6, "ticked, loud half at 150 %");
            none(w, "song", 2, "ticked, quiet half at 150 %");
            w.shot("follows-150");
        });
        w.step("ticked: the bands go with the volume", () -> {
            Column l15 = column(w, "song", 6);
            double q15 = column(w, "song", 2).waveDp;
            w.undo();
            double q1 = column(w, "song", 2).waveDp, l1 = column(w, "song", 6).waveDp;
            w.shot("follows-100");
            louder(w, 0.5);
            double q05 = column(w, "song", 2).waveDp, l05 = column(w, "song", 6).waveDp;
            w.shot("follows-50");
            String told = String.format(Locale.US, "quiet half %.0f, %.0f, %.0f dp and loud half %.0f, %.0f, %.0f dp at 50, 100 and 150 %%", q05, q1, q15, l05, l1, l15.waveDp);
            w.check(q05 < q1 - 4 && q1 < q15 - 2 && l05 < l1 - 4 && l1 < l15.waveDp - 1, "higher when louder: " + told);
            w.check(q05 < quiet[0] * 0.6 && l05 < loud[0] * 0.6, "far under the size it keeps without the tick (" + quiet[0] + ", " + loud[0] + "): " + told);
            w.undo();
            double back = column(w, "song", 6).waveDp;
            w.redo();
            double again = column(w, "song", 6).waveDp;
            w.check(Math.abs(back - l1) <= 2 && Math.abs(again - l05) <= 2, "Undo and Redo take the bands along: " + back + ", " + again);
        });
        w.step("ticked: a fade slopes", () -> {
            w.undo();
            w.drawer(w.sound("song"));
            w.set("Fade in", "3");
            w.closeDrawer();
            double a = column(w, "song", 0.7).waveDp, b = column(w, "song", 1.7).waveDp, c = column(w, "song", 3.4).waveDp;
            w.shot("follows-fade");
            w.check(a < b - 3 && b < c - 3, String.format(Locale.US, "up along the fade: %.0f, %.0f, %.0f dp", a, b, c));
            w.undo();
        });
        w.step("the film is the same with the tick on", () -> {
            louder(w, 1.5);
            SoundWalkRig.Film now = w.film("tick-on");
            StringBuilder s = new StringBuilder();
            boolean ok = true;
            for (double at : new double[]{0.5, 2, 3.5, 4.5, 6, 7.5}) for (double hz : new double[]{SoundWalkRig.SONG, SoundWalkRig.HUM}) {
                double x = was[0].at(at, hz), y = now.at(at, hz);
                ok &= Math.abs(x - y) < 0.01 && x > 0.05;
                s.append(String.format(Locale.US, " %.1f s %.0f Hz: %.3f %.3f;", at, hz, x, y));
            }
            w.check(ok, "as loud everywhere, tick off and on:" + s);
            w.samePicture(was[0], now, "the tick on");
        });
        w.step("left and opened again: remembered", () -> {
            w.leaveAndReopen();
            w.pick(w.sound("song"));
            louder(w, 0.5);
            double l = column(w, "song", 6).waveDp;
            w.shot("reopened-50");
            w.check(l < loud[0] * 0.6, "the tape still follows the volume: " + l + " dp, " + loud[0] + " without the tick");
            sheet(w, true, true);
        });
        w.step("unticked: its own size again", () -> {
            sheet(w, true, false);
            double l = column(w, "song", 6).waveDp;
            w.check(Math.abs(l - loud[0]) <= 3, "as high as it was at the start: " + l + ", " + loud[0]);
        });
        prefs(w).edit().remove("wave_viz_followVolume").commit();
        w.end();
    }

    // ── by finger ──────────────────────────────────────────────────────────────────────────────────────────────────────

    private static SoundWalkRig open(String walk) throws Exception {
        SoundWalkRig w = new SoundWalkRig(walk);
        prefs(w).edit().remove("wave_viz_followVolume").commit();
        FaditorProject p = w.project();
        for (AudioClip c : p.getTimeline().getAudioClips()) if ("song".equals(c.getLabel())) c.setSourceUri(Uri.fromFile(song(w)));
        w.open(p);
        w.pick(w.sound("hum"));
        w.pick(w.sound("song"));
        Emu.sleep(5000);   // both tapes are read
        w.shot("opened");
        return w;
    }

    private static SharedPreferences prefs(SoundWalkRig w) {
        return w.app.getSharedPreferences(w.app.getPackageName() + "_preferences", Context.MODE_PRIVATE);
    }

    /** 440 Hz, 10 s, on both sides: quiet to 4 s, twice as loud after. */
    private static File song(SoundWalkRig w) throws Exception {
        File f = new File(w.app.getFilesDir(), "TEST_song_two_levels.wav");
        int rate = 44100, n = rate * 10;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 4).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 2)
                .putInt(rate).putInt(rate * 4).putShort((short) 4).putShort((short) 16).put("data".getBytes()).putInt(n * 4);
        for (int i = 0; i < n; i++) {
            short s = (short) Math.round(32767 * (i < 4 * rate ? QUIET : LOUD) * Math.sin(2 * Math.PI * SoundWalkRig.SONG * i / rate));
            b.putShort(s).putShort(s);
        }
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
        return f;
    }

    /** Song's volume by the Volume tool's bar. */
    private static void louder(SoundWalkRig w, double level) throws Exception {
        w.pick(w.sound("song"));
        w.volumeBar(level);
        w.tap(R.id.volume_drawer_close);
        w.check(Math.abs(w.sound("song").getVolumeLevel() - level) < 0.06, "the finger set song to about " + level + ": " + w.told());
    }

    /** Settings, Waveform visualizer: the tick is as said; touched when it is to change; Back out of the sheet. */
    private static void sheet(SoundWalkRig w, boolean is, boolean want) throws Exception {
        w.tap(R.id.tool_settings);
        w.tap("=Waveform visualizer");
        w.see("the sheet", v -> SoundWalkRig.says(v, "=CROSSOVERS"), 5000);
        View tick = w.look(v -> v instanceof CheckBox && SoundWalkRig.says(v, TICK), 5000);
        w.shot("sheet");
        try {
            w.check(tick != null, "the sheet has the tick \"" + TICK + "\"");
            if (tick == null) return;
            w.check(SoundWalkRig.ui(((CheckBox) tick)::isChecked) == is, "the tick is " + (is ? "on" : "off"));
            if (is != want) {
                w.tap(tick);
                w.check(SoundWalkRig.ui(((CheckBox) tick)::isChecked) == want, "a touch turns it " + (want ? "on" : "off"));
                w.shot("sheet-ticked-" + want);
            }
        } finally {
            Emu.shell("input keyevent 4");
            Emu.sleep(1500);
        }
    }

    // ── by eye ─────────────────────────────────────────────────────────────────────────────────────────────────────────

    /** One upright line of a sound's bar as the screen shows it. */
    private static final class Column {
        boolean top, bottom;       // red just inside the upper and the lower edge
        int topDp, bottomDp;       // how far that red reaches in
        int redInside;             // red between the two, in dp
        double waveDp;             // how high the upper bands stand over the middle line
        String at;

        @Override public String toString() {
            return String.format(Locale.US, "[%s: red top %s %d dp, bottom %s %d dp, inside %d dp, wave %.0f dp]", at, top, topDp, bottom, bottomDp, redInside, waveDp);
        }
    }

    private static boolean red(int c) { return Color.red(c) > 200 && Color.green(c) < 100 && Color.blue(c) < 140; }

    private static boolean dark(int c) { return Color.red(c) + Color.green(c) + Color.blue(c) < 80; }

    /** The bar at a moment, a little beside the playhead so that its line is not in the way. */
    @SuppressWarnings("unchecked")
    private static Column column(SoundWalkRig w, String label, double second) throws Exception {
        AudioClip c = w.sound(label);
        w.goTo(second - 0.25);
        w.pick(c);
        Emu.sleep(1200);
        float d = w.app.getResources().getDisplayMetrics().density;
        RectF r = SoundWalkRig.ui(() -> {
            EditorTimelineView t = w.strip();
            RectF b = new RectF(((Function<String, RectF>) SoundWalkRig.get(t, "soundBody")).apply(c.getId()));
            int[] o = new int[2];
            t.getLocationOnScreen(o);
            b.offset(o[0] - (Float) SoundWalkRig.get(t, "scrollOffsetPx"), o[1]);
            return b;
        });
        Bitmap b = Emu.screen();
        int x = Math.round(r.left + (float) (second * 1000 - c.getOffsetMs()) / c.getTrimmedDurationMs() * r.width());
        Column k = new Column();
        k.at = String.format(Locale.US, "%s %.1f s, x %d, y %.0f to %.0f", label, second, x, r.top, r.bottom);
        if (x < 0 || x >= b.getWidth() || r.top < 0 || r.bottom >= b.getHeight()) throw new AssertionError("not in sight: " + k.at);
        float in = 1.9f * d;
        k.top = red(b.getPixel(x, Math.round(r.top + in)));
        k.bottom = red(b.getPixel(x, Math.round(r.bottom - in)));
        int y = Math.round(r.top + in);
        while (y < r.bottom && red(b.getPixel(x, y))) y++;
        k.topDp = k.top ? Math.round((y - r.top) / d) : 0;
        y = Math.round(r.bottom - in);
        while (y > r.top && red(b.getPixel(x, y))) y--;
        k.bottomDp = k.bottom ? Math.round((r.bottom - y) / d) : 0;
        int inside = 0;
        for (y = Math.round(r.top + 6 * d); y < r.bottom - 6 * d; y++) if (red(b.getPixel(x, y))) inside++;
        k.redInside = Math.round(inside / d);
        // The volume's own line crosses the bar: it is thinner than what counts as wave here.
        float base = r.top + Math.round(r.height() * 0.6f);
        int run = 0, need = Math.round(3.5f * d);
        for (y = Math.round(r.top + 3.5f * d); y < base; y++) {
            run = dark(b.getPixel(x, y)) ? 0 : run + 1;
            if (run >= need) break;
        }
        k.waveDp = run >= need ? (base - (y - run + 1)) / d : 0;
        w.say("INFO  " + w.walk + ": " + k);
        return k;
    }

    private static void none(SoundWalkRig w, String label, double second, String when) throws Exception {
        Column c = column(w, label, second);
        w.check(!c.top && !c.bottom, when + ": no red at " + second + " s: " + c);
    }

    private static void caps(SoundWalkRig w, String label, double second, String when) throws Exception {
        Column c = column(w, label, second);
        w.check(c.top && c.bottom && c.topDp <= 5 && c.bottomDp <= 5, when + ": a small red cap at the top and the bottom at " + second + " s: " + c);
    }
}
