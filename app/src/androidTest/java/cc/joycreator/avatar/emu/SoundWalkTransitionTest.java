package cc.joycreator.avatar.emu;

import android.graphics.RectF;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.media3.common.MediaItem;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * STATE: the sound under a transition (rows 100, 321 and 1351), by finger to the exported film. Two film clips that each have a pitch of
 * their own, and "hum" on a lane over the second; a crossfade of 1 s between them. The film is as much shorter, neither clip's sound
 * leaves a hole, hum is where the timeline shows it. Then the first clip turned down and faded out and the second faded in, which must be
 * heard under the blend; then the second muted, undone and redone, the project left and opened again.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkTransitionTest {
    private static final double FIRST = SoundWalkRig.OTHER, SECOND = 2500, AT = SoundWalkRig.OTHER_AT;

    /** The rig's silent film with a pitch of its own all through. */
    static File heard(SoundWalkRig w, String name, double hz) throws Exception {
        File silent = new File(w.app.getFilesDir(), "TEST_walk_film.mp4"), to = new File(w.app.getFilesDir(), "TEST_walk_film_" + name + ".mp4");
        EditedMediaItem picture = new EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(silent))).build();
        EditedMediaItem sound = new EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(w.tone(name, hz, AT, 8)))).build();
        CountDownLatch made = new CountDownLatch(1);
        Exception[] bad = new Exception[1];
        SoundWalkRig.ui(() -> {
            new Transformer.Builder(w.app).addListener(new Transformer.Listener() {
                @Override public void onCompleted(@NonNull Composition c, @NonNull ExportResult r) { made.countDown(); }
                @Override public void onError(@NonNull Composition c, @NonNull ExportResult r, @NonNull ExportException e) { bad[0] = e; made.countDown(); }
            }).build().start(new Composition.Builder(new EditedMediaItemSequence.Builder(picture).build(),
                    new EditedMediaItemSequence.Builder(sound).build()).build(), to.getAbsolutePath());
            return null;
        });
        Assert.assertTrue("the test's film was made", made.await(180, TimeUnit.SECONDS));
        if (bad[0] != null) throw bad[0];
        return to;
    }

    /** The transition's card, by two taps on it in the timeline. */
    private static void openCard(SoundWalkRig w) throws Exception {
        w.goTo((w.timeline().getClipStartMs(1) + w.timeline().getTransitions().get(0).durationMs / 2) / 1000.0);
        Emu.sleep(1500);
        for (int go = 0; go < 2; go++) {
            float[] at = SoundWalkRig.ui(() -> {
                java.lang.reflect.Method m = w.strip().getClass().getDeclaredMethod("getTransitionRect", int.class, float.class);
                m.setAccessible(true);
                RectF r = (RectF) m.invoke(w.strip(), 0, 6 * w.app.getResources().getDisplayMetrics().density);
                int[] on = new int[2];
                w.strip().getLocationOnScreen(on);
                return new float[]{on[0] + r.centerX() - (Float) SoundWalkRig.get(w.strip(), "scrollOffsetPx"),
                        on[1] + ((RectF) ((java.util.List<?>) SoundWalkRig.get(w.strip(), "segRects")).get(0)).centerY()};
            });
            SoundWalkRig.doubleTapAt(at[0], at[1]);
            Emu.sleep(2000);
            if (w.look(v -> v.getId() == R.id.transition_inspector_duration, 3000) != null) return;
        }
        throw new AssertionError("two taps on the transition do not open its card");
    }

    /** A crossfade of 1 s at the cut, by the strip's Transitions and the length on its card. */
    static void crossfade(SoundWalkRig w) throws Exception {
        w.goTo(4);
        w.tap(R.id.tool_transitions);
        Emu.sleep(1000);
        w.tap(R.id.transition_cross_dissolve);
        Emu.sleep(1500);
        openCard(w);
        w.tap(R.id.transition_inspector_duration);
        w.tap("=1 s");
        Emu.sleep(1500);
        w.shot("transition");
        if (SoundWalkRig.ui(() -> w.a.findViewById(R.id.transition_panel_close).isShown())) w.tap(R.id.transition_panel_close);
        long is = SoundWalkRig.ui(() -> w.timeline().getTotalDurationMs());
        w.check(w.timeline().getTransitions().size() == 1 && w.timeline().getTransitions().get(0).durationMs == 1000 && is == 7000,
                "one transition of 1 s, and the film shown as 7 s: " + w.timeline().getTransitions().size() + ", " + is + " ms");
    }

    /** Hum is heard where the timeline shows its bar, and nowhere else. */
    private static void hum(SoundWalkRig w, SoundWalkRig.Film f) throws Exception {
        AudioClip c = w.sound("hum");
        double from = c.getOffsetMs() / 1000.0, to = c.getEndOnTimelineMs() / 1000.0;
        w.level(f, "hum where the timeline shows it, " + from + " to " + to + " s", SoundWalkRig.HUM, SoundWalkRig.HUM_AT,
                new double[]{from - 0.3, from + 0.3, (from + to) / 2, to - 0.3, to + 0.3}, new double[]{0, 1, 1, 1, 0});
    }

    private static void long7(SoundWalkRig w, SoundWalkRig.Film f) {
        w.check(Math.abs(f.lengthMs - 7000) <= SoundWalkRig.LENGTH_TOLERANCE_MS, "the film is 7 s long: " + f.lengthMs + " ms");
    }

    @Test public void underATransition() throws Exception {
        SoundWalkRig w = new SoundWalkRig("transition");
        FaditorProject p = w.project();
        p.getTimeline().getClip(0).setSourceUri(Uri.fromFile(heard(w, "first", FIRST)));
        p.getTimeline().getClip(1).setSourceUri(Uri.fromFile(heard(w, "second", SECOND)));
        for (AudioClip c : new java.util.ArrayList<>(p.getTimeline().getAudioClips())) {
            if ("song".equals(c.getLabel())) p.getTimeline().removeAudioClip(c);
            else { c.setOutPointMs(1600); c.setOffsetMs(5000); }
        }
        w.open(p);
        SoundWalkRig.Film was = w.film("untouched");
        w.level(was, "the first clip's own sound before", FIRST, AT, new double[]{0.5, 2, 3.8, 4.2, 6}, new double[]{1, 1, 1, 0, 0});
        w.level(was, "the second clip's own sound before", SECOND, AT, new double[]{2, 3.8, 4.2, 6, 7.5}, new double[]{0, 0, 1, 1, 1});
        hum(w, was);

        w.step("a crossfade of 1 s", () -> {
            crossfade(w);
            w.say("INFO  " + w.told());
            w.check(Math.abs(w.sound("hum").getOffsetMs() - 4000) <= 40, "hum went with the footage it lies over: " + w.told());
            SoundWalkRig.Film f = w.film("crossfade");
            w.say("INFO  second clip under the blend (3 to 4 s): " + f.at(3.2, SECOND) / AT + ", " + f.at(3.5, SECOND) / AT + ", " + f.at(3.8, SECOND) / AT);
            long7(w, f);
            w.level(f, "the first clip to the end of the blend", FIRST, AT, new double[]{0.5, 2, 2.8, 4.2, 5}, new double[]{1, 1, 1, 0, 0});
            w.level(f, "the second clip from there on", SECOND, AT, new double[]{0.5, 2.5, 4.2, 5, 6.7}, new double[]{0, 0, 1, 1, 1});
            StringBuilder s = new StringBuilder();
            double least = 9;
            for (double at = 2.8; at < 4.25; at += 0.1) {
                double both = Math.hypot(f.at(at, FIRST), f.at(at, SECOND)) / AT;
                least = Math.min(least, both);
                s.append(String.format(java.util.Locale.US, " %.2f", both));
            }
            w.check(least > 0.6, "no hole in the sound under the blend, 2.8 to 4.2 s:" + s);
            hum(w, f);
        });
        w.step("the first clip to half and faded out, the second faded in", () -> {
            w.pickClip(0);
            w.volumeBar(0.5);
            w.set("Fade out", "1");
            w.shot("first-faded");
            w.tap(R.id.volume_drawer_close);
            w.pickClip(1);
            w.tap(R.id.tool_mute);
            Emu.sleep(800);
            w.set("Fade in", "1");
            w.shot("second-faded");
            w.tap(R.id.volume_drawer_close);
            double set = SoundWalkRig.ui(() -> (double) w.timeline().getClip(0).getVolumeLevel());
            w.check(Math.abs(set - 0.5) < 0.05, "the first clip is at about half: " + set);
            SoundWalkRig.Film f = w.film("faded");
            long7(w, f);
            w.level(f, "the first clip at the level set, and its fade under the blend", FIRST, AT,
                    new double[]{0.5, 2, 2.8, 3.25, 3.5, 3.75, 4.2}, new double[]{set, set, set, set * 0.75, set / 2, set / 4, 0});
            w.level(f, "the second clip after the blend", SECOND, AT, 1, 4.2, 5, 6.7);
            w.level(f, "the second clip's fade in under the blend", SECOND, AT, new double[]{3.25, 3.5, 3.75}, new double[]{0.25, 0.5, 0.75});
            hum(w, f);
        });
        w.step("the second clip muted, undone and redone; left and opened again", () -> {
            w.pickClip(1);
            w.tap(R.id.tool_mute);
            w.tap(R.id.volume_drawer_icon);
            w.tap(R.id.volume_drawer_close);
            w.check(muted(w), "muted");
            w.undo();
            w.check(!muted(w), "one Undo gives it its sound back");
            w.redo();
            w.check(muted(w), "Redo mutes it again");
            w.leaveAndReopen();
            w.check(w.timeline().getTransitions().size() == 1 && w.timeline().getTransitions().get(0).durationMs == 1000, "the transition is kept");
            SoundWalkRig.Film f = w.film("muted");
            long7(w, f);
            double set = SoundWalkRig.ui(() -> (double) w.timeline().getClip(0).getVolumeLevel());
            w.level(f, "the first clip as it was", FIRST, AT, new double[]{0.5, 2, 3.5, 4.2}, new double[]{set, set, set / 2, 0});
            w.level(f, "the second clip silent", SECOND, AT, 0, 2, 3.5, 4.2, 5, 6.7);
            hum(w, f);
        });
        w.end();
    }

    private static boolean muted(SoundWalkRig w) throws Exception { return SoundWalkRig.ui(() -> w.timeline().getClip(1).isAudioMuted()); }
}
