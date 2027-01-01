package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.view.View;
import android.widget.SeekBar;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * STATE: a sound's tape on Studio's timeline shows what one hears, through its cards, by finger and by what the screen shows.
 *
 * <p>"song" is silent but for half a second of a tone at 2 s and at 5 s. An Echo card (every 0.3 s) fills some of the silence after
 * each, and nothing before it; off, the silence is back. At one and a half the tone alone stays under the ceiling and goes over it
 * where the first repeat falls on it, so the red caps come from the sound after its cards.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkHeardTapeTest {
    private static final double LEVEL = 0.6;
    /** In silence the resting line and the volume's own still stand this high, in dp: a sound's bar, and the film's shelf. */
    private static final double RESTS = 10, SHELF_RESTS = 8;

    @Test public void echo() throws Exception {
        SoundWalkRig w = new SoundWalkRig("heard-tape");
        SoundWalkClipMarksTest.prefs(w).edit().remove("wave_viz_followVolume").commit();
        FaditorProject p = w.project();
        for (AudioClip c : p.getTimeline().getAudioClips()) if ("song".equals(c.getLabel())) c.setSourceUri(Uri.fromFile(beats(w, "TEST_song_beats.wav", 10)));
        w.open(p);
        w.pick(w.sound("song"));
        Emu.sleep(4000);
        w.step("as it comes: a tone and silence", () -> {
            double full = wave(w, 5.25);
            w.check(full > 10, "the tone stands: " + full);
            for (double s : new double[]{1, 4, 5.65}) silent(w, s, "without a card");
            w.shot("dry");
        });
        w.step("Echo: its repeats are in the tape", () -> {
            w.effects(w.sound("song"));
            w.addEffect("Echo");
            w.leaveEffects();
            for (double s : new double[]{2.65, 5.65}) sounds(w, s, "behind the tone, with Echo");
            for (double s : new double[]{1, 4.5}) silent(w, s, "before a tone, with Echo");
            w.shot("echo");
        });
        w.step("off the silence is back, on the repeats are, at once", () -> {
            w.effects(w.sound("song"));
            w.tap("Echo on or off");
            w.check(!w.cards("song").get(0).enabled, "the card is off");
            w.leaveEffects();
            silent(w, 5.65, "Echo off");
            w.effects(w.sound("song"));
            w.tap("Echo on or off");
            w.leaveEffects();
            sounds(w, 5.65, "Echo on again");
            AudioClip c = w.sound("song");
            Object[] twice = SoundWalkRig.ui(() -> {   // the same drawing: no reading in between
                Object on = w.strip().getTape(c);
                c.getAudioFx().setEnabled(0, false);
                Object off = w.strip().getTape(c);
                c.getAudioFx().setEnabled(0, true);
                return new Object[]{on, off, w.strip().getTape(c)};
            });
            w.check(twice[0] == twice[2] && twice[0] != twice[1], "off and on compare with nothing read in between");
        });
        w.step("a knob dragged: the tape follows, and once more when the finger lifts", () -> {
            double before = wave(w, 5.65);
            w.effects(w.sound("song"));
            View bar = w.see("the slider Mix", v -> v instanceof SeekBar && SoundWalkRig.says(v, "Mix"), 5000);
            Rect r = w.place(bar);
            int l = r.left + bar.getPaddingLeft(), room = r.width() - bar.getPaddingLeft() - bar.getPaddingRight();
            Emu.drag(l + 0.35f * room, r.exactCenterY(), l + 0.97f * room, r.exactCenterY(), 2500, 300);
            Emu.sleep(900);
            w.say("INFO  " + w.cardsTold("song"));
            w.leaveEffects();
            double now = wave(w, 5.65);
            w.check(w.cards("song").get(0).get("mix") > 0.85 && now > before + 2, "more of the repeats, a higher tape there: " + before + " then " + now + " dp");
            w.shot("mix-up");
            w.undo();
            double back = wave(w, 5.65);
            w.check(Math.abs(back - before) <= 1.5, "one Undo and it is as before: " + back + " dp");
        });
        w.step("the red caps are of the sound behind its cards", () -> {
            SoundWalkClipMarksTest.louder(w, 1.5);
            SoundWalkClipMarksTest.none(w, "song", 5.12, "the tone alone at 150 %");
            SoundWalkClipMarksTest.caps(w, "song", 5.42, "the tone and its first repeat at 150 %");
            SoundWalkClipMarksTest.none(w, "song", 5.65, "the repeat alone at 150 %");
            w.shot("caps");
            w.effects(w.sound("song"));
            w.tap("Echo on or off");
            w.leaveEffects();
            SoundWalkClipMarksTest.none(w, "song", 5.42, "without Echo at 150 %");
        });
        w.end();
    }

    /** Another kind of card: an EQ that turns a very high tone down by some 18 dB, by finger, and how much lower it stands in the tape. */
    @Test public void eq() throws Exception {
        SoundWalkRig w = new SoundWalkRig("heard-tape-eq");
        SoundWalkClipMarksTest.prefs(w).edit().remove("wave_viz_followVolume").commit();
        FaditorProject p = w.project();
        for (AudioClip c : p.getTimeline().getAudioClips()) if ("song".equals(c.getLabel())) c.setSourceUri(Uri.fromFile(beats(w, "TEST_song_high.wav", 10, 9000)));
        w.open(p);
        w.pick(w.sound("song"));
        Emu.sleep(4000);
        double[] full = {0};
        w.step("the very high tone stands", () -> {
            sounds(w, 5.25, "without a card");
            full[0] = wave(w, 5.25);
            w.shot("dry");
        });
        w.step("EQ, Phone call: it stands lower in the tape", () -> {
            w.effects(w.sound("song"));
            w.addEffect("EQ");
            w.tap("Phone call");
            w.say("INFO  " + w.cardsTold("song"));
            w.leaveEffects();
            for (double s : new double[]{5.25, 2.25}) lower(w, s, full[0], "with Phone call");
            w.shot("phone-call");
        });
        w.step("off it is back, on it is lower", () -> {
            w.effects(w.sound("song"));
            w.tap("EQ on or off");
            w.check(!w.cards("song").get(0).enabled, "the card is off");
            w.leaveEffects();
            double off = wave(w, 5.25);
            w.check(Math.abs(off - full[0]) <= 1.5, "EQ off, as high as before: " + off + " dp");
            w.effects(w.sound("song"));
            w.tap("EQ on or off");
            w.leaveEffects();
            lower(w, 5.25, full[0], "EQ on again");
        });
        w.end();
    }

    /** The film's own sound, in the shelf under its clip. The card is put on without a finger: this looks at the tape alone. */
    @Test public void film() throws Exception {
        SoundWalkRig w = new SoundWalkRig("heard-tape-film");
        SoundWalkClipMarksTest.prefs(w).edit().remove("wave_viz_followVolume").commit();
        w.open(w.projectWithOwnSound(beats(w, "TEST_own_beats.wav", 8)));
        w.goTo(1.5);
        SoundWalkRig.ui(() -> {
            Method m = EditorTimelineView.class.getDeclaredMethod("toggleClipAudioDrawer", String.class);
            m.setAccessible(true);
            m.invoke(w.strip(), w.timeline().getClip(0).getId());
            return null;
        });
        Emu.sleep(5000);
        w.step("the shelf under the film", () -> {
            w.shot("dry");
            w.check(shelf(w, 2.25) > SHELF_RESTS + 3, "the tone stands in the film's shelf");
            w.check(shelf(w, 2.65) < SHELF_RESTS, "and silence behind it");
            SoundWalkRig.ui(() -> {
                Clip c = w.timeline().getClip(0);
                c.getOrCreateAudioFx().add(AudioFxTypes.ECHO);
                w.strip().invalidate();
                return null;
            });
            long asked = android.os.SystemClock.uptimeMillis();   // a cloud machine may take 20 s for these 8 s of the film's sound
            double repeat = 0;
            while (repeat <= SHELF_RESTS + 1 && android.os.SystemClock.uptimeMillis() - asked < 120_000) {
                Emu.sleep(2000);
                repeat = shelf(w, 2.65);
            }
            w.say("MEASURED  " + w.walk + ": looked at for " + (android.os.SystemClock.uptimeMillis() - asked) + " ms");
            w.shot("echo");
            w.check(repeat > SHELF_RESTS + 1, "with Echo its repeat stands there: " + repeat + " dp");
            w.check(shelf(w, 1) < SHELF_RESTS, "and nothing before the tone");
        });
        w.end();
    }

    /** How high the upper bands stand over the middle line of the first film clip's shelf at a moment, in dp. */
    @SuppressWarnings("unchecked")
    private static double shelf(SoundWalkRig w, double second) throws Exception {
        float d = w.app.getResources().getDisplayMetrics().density;
        float[] at = SoundWalkRig.ui(() -> {
            EditorTimelineView t = w.strip();
            RectF s = ((List<RectF>) SoundWalkRig.get(t, "segRects")).get(0);
            float top = call(t, "masterBotPx") + call(t, "transcriptReservePx");
            int[] o = new int[2];
            t.getLocationOnScreen(o);
            return new float[]{o[0] + s.left - (Float) SoundWalkRig.get(t, "scrollOffsetPx") + (float) (second / 4) * s.width(), o[1] + top};
        });
        float all = constant("CLIP_AUDIO_DRAWER_HEIGHT_DP") - constant("CLIP_DRAWER_WORD_BAND_DP"), base = at[1] + Math.round(all * d * 0.6f);
        Bitmap b = Emu.screen();
        int run = 0, need = Math.round(3 * d);
        for (int y = Math.round(at[1] + 3 * d); y < base; y++) {
            run = SoundWalkClipMarksTest.dark(b.getPixel(Math.round(at[0]), y)) ? 0 : run + 1;
            if (run >= need) {
                double high = (base - (y - run + 1)) / d;
                w.say("INFO  " + w.walk + ": the shelf at " + second + " s: " + high + " dp");
                return high;
            }
        }
        w.say("INFO  " + w.walk + ": the shelf at " + second + " s: nothing, x " + at[0] + ", y " + at[1] + " to " + base);
        return 0;
    }

    private static float call(EditorTimelineView t, String name) throws Exception {
        Method m = EditorTimelineView.class.getDeclaredMethod(name);
        m.setAccessible(true);
        return ((Number) m.invoke(t)).floatValue();
    }

    private static float constant(String name) throws Exception {
        java.lang.reflect.Field f = EditorTimelineView.class.getDeclaredField(name);
        f.setAccessible(true);
        return ((Number) f.get(null)).floatValue();
    }

    private static double wave(SoundWalkRig w, double second) throws Exception { return SoundWalkClipMarksTest.column(w, "song", second).waveDp; }

    private static void lower(SoundWalkRig w, double second, double full, String when) throws Exception {
        double dp = wave(w, second);
        w.check(dp < full - 6 && dp > RESTS + 3, when + ": lower, not gone, at " + second + " s: " + full + " then " + dp + " dp");
    }

    private static void silent(SoundWalkRig w, double second, String when) throws Exception {
        double dp = wave(w, second);
        w.check(dp < RESTS, when + ": silence at " + second + " s: " + dp + " dp");
    }

    private static void sounds(SoundWalkRig w, double second, String when) throws Exception {
        double dp = wave(w, second);
        w.check(dp > RESTS + 3, when + ": a wave at " + second + " s: " + dp + " dp");
    }

    private static File beats(SoundWalkRig w, String name, int seconds) throws Exception { return beats(w, name, seconds, 440); }

    /** A tone for half a second at 2 s and at 5 s, silence else, on both sides. */
    private static File beats(SoundWalkRig w, String name, int seconds, double hz) throws Exception {
        File f = new File(w.app.getFilesDir(), name);
        int rate = 44100, n = rate * seconds;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 4).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 2)
                .putInt(rate).putInt(rate * 4).putShort((short) 4).putShort((short) 16).put("data".getBytes()).putInt(n * 4);
        for (int i = 0; i < n; i++) {
            double t = i / (double) rate;
            boolean on = t >= 2 && t < 2.5 || t >= 5 && t < 5.5;
            short s = (short) Math.round(on ? 32767 * LEVEL * Math.sin(2 * Math.PI * hz * t) : 0);
            b.putShort(s).putShort(s);
        }
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
        return f;
    }
}
