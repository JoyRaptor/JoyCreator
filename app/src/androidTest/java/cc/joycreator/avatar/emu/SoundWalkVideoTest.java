package cc.joycreator.avatar.emu;

import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STU-w-vidsound (hands on the Note 9, 12-30): a video's own sound by the screen's own buttons. Its fades in the Volume panel; "Extract
 * audio" once and not twice, the sound called by its film; that sound replaced, and called by its new file; the film clip itself replaced.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkVideoTest {
    @Test public void videosOwnSound() throws Exception {
        SoundWalkRig w = new SoundWalkRig("video");
        FaditorProject p = w.projectWithOwnSound();
        Clip.CaptionBinding shown = new Clip.CaptionBinding();
        shown.transcriptId = p.getTimeline().getClip(0).addTranscript(words()).id;
        p.getTimeline().getClip(0).addCaptionBinding(shown);
        w.open(p);
        SoundWalkRig.Film was = w.film("untouched");
        w.step("a film clip's fades, in the Volume panel", () -> {
            w.pickClip(0);
            w.tap(R.id.tool_mute);
            Emu.sleep(800);
            w.shot("volume-panel");
            w.set("Fade in", "1");
            w.set("Fade out", "1");
            w.shot("volume-panel-faded");
            w.check(keys(w, 0) == 4 && keys(w, 1) == 0, "the first clip has both and the second none: " + keys(w, 0) + ", " + keys(w, 1));
            w.volumeBarHere(0.5);
            w.check(keys(w, 0) == 4 && Math.abs(level(w, 0) - 0.5) < 0.05, "turned down in the same panel it keeps them: " + keys(w, 0) + ", at " + level(w, 0));
            w.tap(R.id.volume_drawer_close);
            for (int i = 0; i < 3; i++) w.undo();
            w.check(keys(w, 0) == 0 && level(w, 0) == 1, "three Undos take all three back: " + keys(w, 0) + ", at " + level(w, 0));
            for (int i = 0; i < 2; i++) w.redo();
            w.check(keys(w, 0) == 4 && level(w, 0) == 1, "two Redos bring the fades back: " + keys(w, 0) + ", at " + level(w, 0));
            SoundWalkRig.Film f = w.film("faded");
            w.level(f, "the first clip fades in and out, the second is as it was", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT,
                    new double[]{0.5, 2, 3.5, 4.5, 6, 7.5}, new double[]{0.5, 1, 0.5, 1, 1, 1});
            w.samePicture(was, f, "a film clip's sound faded");
        });
        w.step("Extract audio, and once more", () -> {
            w.pickClip(1);
            w.tap(R.id.tool_audio);
            w.check(SoundWalkRig.until(60_000, () -> w.timeline().getAudioClips().size() == 2), "a sound of its own is there: " + w.told());
            Emu.sleep(2500);
            w.shot("extracted");
            AudioClip out = extracted(w);
            w.check("TEST_walk_film_heard".equals(out.getLabel()), "it is called by its film: " + out.getLabel());
            String file = out.getSourceUri().getLastPathSegment();
            w.check(file != null && file.startsWith("TEST_walk_film_heard"), "and so is its file, which Your sounds shows: " + file);
            w.pickClip(1);
            Emu.sleep(3000);
            w.tap(R.id.tool_audio);
            boolean said = w.look(v -> SoundWalkRig.says(v, "sound is off"), 3000) != null;
            w.shot("extract-again");
            Emu.sleep(6000);
            w.check(w.timeline().getAudioClips().size() == 2, "a second time adds nothing: " + w.told());
            w.check(said, "and it is said why");
        });
        w.step("the extracted sound replaced", () -> {
            SoundWalkRig.Picker files = new SoundWalkRig.Picker(w.tone("bell", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, 10));
            Emu.ins().addMonitor(files);
            boolean said;
            try {
                AudioClip out = extracted(w);
                SoundWalkRig.ui(() -> out.addTranscript(words()));
                w.pick(out);
                w.tap("=Replace");
                Thread look = new Thread(() -> trace(9000));
                look.start();
                w.tap("=Browse device");
                said = w.look(v -> SoundWalkRig.says(v, "words of the old sound were removed"), 5000) != null;
                w.shot("sound-replaced-said");
            } finally {
                Emu.ins().removeMonitor(files);
            }
            w.shot("sound-replaced");
            w.check(said && extracted(w).getTranscripts().isEmpty(), "its old words are gone, and that is said: " + said + ", " + extracted(w).getTranscripts().size());
            w.check("TEST_bell".equals(extracted(w).getLabel()), "it is called by its new file: " + extracted(w).getLabel());
            w.undo();
            w.check(!"TEST_bell".equals(extracted(w).getLabel()) && extracted(w).getTranscripts().size() == 1, "Undo gives the old name and words back: " + extracted(w).getLabel());
            w.redo();
        });
        w.step("the film clip itself replaced", () -> {
            File other = new File(w.app.getFilesDir(), "TEST_walk_other.mp4");
            MotionFootageTransitionTest.filmBouncing(other, SoundWalkRig.FPS, 8 * SoundWalkRig.FPS, 1, 240 / SoundWalkRig.FPS);
            Uri before = clip(w, 0).getSourceUri();
            SoundWalkRig.Picker files = new SoundWalkRig.Picker(other);
            Emu.ins().addMonitor(files);
            try {
                w.pickClip(0);
                w.tap("=Replace");
                android.view.View way = w.look(v -> SoundWalkRig.says(v, "=Browse device"), 5000);
                w.shot("replace-film");
                w.check(way != null, "Replace asks which film");
                if (way == null) return;
                w.tap(way);
                w.check(SoundWalkRig.until(20_000, () -> !before.equals(w.timeline().getClip(0).getSourceUri())), "the clip has the other film");
                w.check(w.look(v -> SoundWalkRig.says(v, "words of the old film were removed"), 5000) != null, "it is said that the old film's words are gone");
                w.shot("film-replaced-said");
            } finally {
                Emu.ins().removeMonitor(files);
            }
            Emu.sleep(2500);
            w.shot("film-replaced");
            Clip c = clip(w, 0);
            w.check(c.getTranscripts().isEmpty() && c.getCaptionBindings().isEmpty(), "and they are");
            w.check(w.timeline().getClipCount() == 2 && c.getInPointMs() == 0 && c.getOutPointMs() == 4000 && keys(w, 0) == 4,
                    "it keeps its place, its length and its fades: " + c.getInPointMs() + " to " + c.getOutPointMs() + ", " + keys(w, 0) + " keys");
            w.undo();
            w.shot("film-undone");
            w.check(before.equals(clip(w, 0).getSourceUri()) && clip(w, 0).getTranscripts().size() == 1 && clip(w, 0).getCaptionBindings().size() == 1,
                    "one Undo brings the old film and its words back");
            w.redo();
            w.check(!before.equals(clip(w, 0).getSourceUri()), "Redo changes it again");
        });
        w.step("left and opened again, in the film", () -> {
            w.leaveAndReopen();
            SoundWalkRig.Film f = w.film("replaced");
            w.level(f, "the films' own sound is gone: one film is silent, the other's sound was replaced", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, 0, 0.5, 2, 3.5, 4.5, 6, 7.5);
            w.level(f, "the new sound under the second clip", SoundWalkRig.SONG, SoundWalkRig.SONG_AT,
                    new double[]{0.5, 2, 3.5, 4.5, 6, 7.5}, new double[]{0, 0, 0, 1, 1, 1});
            double one = SoundWalkRig.change(was, f, 1), six = SoundWalkRig.change(was, f, 7);
            w.check(Math.abs(f.lengthMs - was.lengthMs) < 100 && one > 3 && six >= 0 && six < 3,
                    "as long as before, other pictures in the first clip and the same in the second: " + f.lengthMs + " ms, " + one + ", " + six);
        });
        w.end();
    }

    private static void trace(long ms) {
        long from = android.os.SystemClock.uptimeMillis();
        String last = "";
        while (android.os.SystemClock.uptimeMillis() - from < ms) {
            try {
                String now = SoundWalkRig.ui(() -> {
                    StringBuilder b = new StringBuilder();
                    java.lang.ref.WeakReference<?> r = (java.lang.ref.WeakReference<?>) field(com.fadcam.ui.dialogkit.JoyBanner.class, null, "showing");
                    android.view.View l = (android.view.View) r.get();
                    if (l == null) b.append("no banner");
                    else b.append("banner ").append(System.identityHashCode(l)).append(" words ").append(((android.widget.TextView) field(l.getClass(), l, "words")).getText())
                            .append(" over ").append(field(l.getClass(), l, "over")).append(" leaving ").append(field(l.getClass(), l, "leaving"))
                            .append(" parent ").append(l.getParent() == null ? "none" : l.getParent().getClass().getSimpleName())
                            .append(" shown ").append(l.isShown()).append(" vis ").append(l.getVisibility()).append(" size ").append(l.getWidth()).append("x").append(l.getHeight());
                    for (android.view.View v : android.view.inspector.WindowInspector.getGlobalWindowViews())
                        b.append(" | ").append(v.getClass().getSimpleName()).append(" att ").append(v.isAttachedToWindow()).append(" vis ").append(v.getVisibility())
                                .append(" win ").append(v.getWindowVisibility()).append(" focus ").append(v.hasWindowFocus()).append(" ").append(v.getWidth()).append("x").append(v.getHeight());
                    return b.toString();
                });
                if (!now.equals(last)) android.util.Log.i("AvatarEmu", "TRACE " + (android.os.SystemClock.uptimeMillis() - from) + " " + now);
                last = now;
            } catch (Exception e) { android.util.Log.i("AvatarEmu", "TRACE " + e); }
            android.os.SystemClock.sleep(40);
        }
    }

    private static Object field(Class<?> c, Object on, String name) throws Exception {
        java.lang.reflect.Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(on);
    }

    private static NamedTranscript words() {
        Transcript t = new Transcript();
        String[] said = {"this", "is", "a", "TEST"};
        for (int i = 0; i < said.length; i++) t.words.add(new TranscriptWord(said[i], 300 + i * 900L, 1000 + i * 900L));
        return new NamedTranscript("TEST", "test", t);
    }

    private static Clip clip(SoundWalkRig w, int i) throws Exception { return SoundWalkRig.ui(() -> w.timeline().getClip(i)); }

    private static int keys(SoundWalkRig w, int i) throws Exception { return clip(w, i).getVolumeKeyframes().size(); }

    private static double level(SoundWalkRig w, int i) throws Exception { return clip(w, i).getVolumeLevel(); }

    private static AudioClip extracted(SoundWalkRig w) throws Exception {
        for (AudioClip c : w.timeline().getAudioClips()) if (!"hum".equals(c.getLabel())) return c;
        throw new AssertionError("no extracted sound");
    }
}
