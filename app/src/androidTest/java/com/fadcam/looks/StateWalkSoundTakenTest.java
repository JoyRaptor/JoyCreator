package com.fadcam.looks;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * STATE walk (STU-soundtaken): the phone's sound is taken while a project plays, by a call or by another app. The project pauses and does
 * not begin again by itself; a short tone over it changes nothing; a project paused by hand stays paused; a voice being recorded and a
 * film being made go on. The other way round, a project with a sound takes the sound from another app, and one without leaves it there.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkSoundTakenTest {
    private final AudioManager am = (AudioManager) Look.app().getSystemService(Context.AUDIO_SERVICE);

    /** Somebody else who wants the phone's sound. */
    private final class Other implements AudioManager.OnAudioFocusChangeListener, AutoCloseable {
        final List<Integer> told = Collections.synchronizedList(new ArrayList<>());

        Other(int stream, int how) {
            if (am.requestAudioFocus(this, stream, how) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) throw new AssertionError("NOT TRIED: the other did not get the sound");
        }

        @Override public void onAudioFocusChange(int is) { told.add(is); }
        @Override public void close() { am.abandonAudioFocus(this); }
    }

    private static final int CALL = AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, GOOD = AudioManager.AUDIOFOCUS_GAIN, TONE = AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK;

    private Other other(int how) { return new Other(how == CALL ? AudioManager.STREAM_VOICE_CALL : AudioManager.STREAM_MUSIC, how); }

    // -- the projects -----------------------------------------------------------------------------------------------

    /** The film with a tone that the small-film walks made. */
    private static Uri tone() throws Exception { return StateWalkPipWaitsTest.small(StateWalkPipWaitsTest.still("tone"), 'S', "first", 0.5f, 0, 1000, 1).getSourceUri(); }

    /** Eight seconds of it on the sound's own row, in two pieces. */
    private static void sound(FaditorProject p) throws Exception {
        for (int i = 0; i < 2; i++) {
            AudioClip a = new AudioClip(tone(), StateWalkShapeHand.LONG);
            a.setOffsetMs(i * (long) StateWalkShapeHand.LONG);
            p.getTimeline().addAudioClip(a, false);
        }
    }

    /** "film": two clips with their own sound. "photo": a sound over a photo. "tail": a sound that goes on past the film's end. "silent": a film without a sound.
     * "muted": its clips and a sound beside them are muted. "to-nothing": turned down all the way. "muted-row": a sound on a muted row, over a photo.
     * "small": a small film with a sound, over a photo.
     */
    private static FaditorProject project(String kind) throws Exception {
        FaditorProject p = StateWalkPipWaitsTest.still("taken " + kind);
        if (kind.equals("photo")) sound(p);
        else if (kind.equals("small")) StateWalkPipWaitsTest.small(p, 'S', "first", 0.5f, 0, StateWalkShapeHand.LONG, 1);
        else if (kind.equals("muted-row")) {
            sound(p);
            for (AudioClip a : p.getTimeline().getAudioClips()) a.setLayerId("quiet");
            p.getTimeline().getOrCreateTrackFlags("quiet").muted = true;
        }
        else if (kind.equals("tail")) {
            p.getTimeline().getClip(0).setOutPointMs(1000);
            sound(p);
        } else {
            p.getTimeline().removeClip(0);
            for (int i = 0; i < 2; i++) {
                Clip c = kind.equals("silent") ? StateWalkShapeHand.clip('A', StateWalkShapeHand.LONG) : new Clip(tone(), StateWalkShapeHand.LONG);
                c.setAudioMuted(kind.equals("muted"));
                if (kind.equals("to-nothing")) c.setVolumeLevel(0);
                p.getTimeline().addClip(c);
            }
            if (kind.equals("muted") || kind.equals("to-nothing")) {
                sound(p);
                for (AudioClip a : p.getTimeline().getAudioClips()) if (kind.equals("muted")) a.setMuted(true); else a.setVolumeLevel(0);
            }
        }
        return p;
    }

    // -- what is seen -----------------------------------------------------------------------------------------------

    private static long at(StateWalkMaskHand h) {
        long[] t = new long[1];
        Look.main(() -> t[0] = ((EditorTimelineView) Look.get(h.a, "editorTimeline")).getPlayheadPositionMs());
        return t[0];
    }

    private static String button(StateWalkMaskHand h) {
        String[] s = new String[1];
        Look.main(() -> s[0] = ((TextView) h.a.findViewById(R.id.btn_play_pause)).getText().toString());
        return s[0];
    }

    /** Android lets no test send this word itself: the editor's own ear for it is told. That it listens is seen only with real headphones. */
    private static void unplug(StateWalkMaskHand h) {
        BroadcastReceiver ear = (BroadcastReceiver) Look.get(h.a, "unplugged");
        Look.main(() -> ear.onReceive(h.a, new Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY)));
    }

    private static long moved(StateWalkMaskHand h, long in) {
        long from = at(h);
        Look.sleep(in);
        return at(h) - from;
    }

    /** Opened, and played until the playhead has passed {@code clock}. */
    private static void playing(StateWalkMaskHand h, String kind, long clock) throws Exception {
        h.open(project(kind));
        h.letGo();
        h.playhead(0);
        Look.sleep(2500);
        StateWalkPipWaitsTest.press(h);
        until(h, clock);
    }

    private static void until(StateWalkMaskHand h, long clock) {
        for (long t = SystemClock.uptimeMillis(); SystemClock.uptimeMillis() - t < 20_000; Look.sleep(20)) if (at(h) >= clock) return;
        throw new AssertionError("NOT TRIED: the playhead came only to " + at(h));
    }

    private static void stands(StateWalkMaskHand h, String name, long in) throws Exception {
        long moved = moved(h, in);
        String button = button(h);
        h.look.step(name, () -> {
            h.look.info(name + ": the playhead moved " + moved + " ms in " + in + ", at " + at(h) + "; the button says " + button);
            if (moved != 0) throw new AssertionError("it plays on: " + moved + " ms in " + in);
            if (!button.equals("play_arrow")) throw new AssertionError("the button says " + button);
        });
    }

    private static void goesOn(StateWalkMaskHand h, String name, long in) throws Exception {
        long moved = moved(h, in);
        String button = button(h);
        h.look.step(name, () -> {
            h.look.info(name + ": the playhead moved " + moved + " ms in " + in + "; the button says " + button);
            if (moved < in / 4) throw new AssertionError("it does not play on: " + moved + " ms in " + in);
        });
    }

    // -- the walks --------------------------------------------------------------------------------------------------

    private void taken(String kind, long clock) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-sound-taken-" + kind)) {
            new StateWalkEditHand(h).s.ownFilms();
            playing(h, kind, clock);
            try (Other call = other(CALL)) {
                Look.sleep(700);
                stands(h, kind + "-a-call", 1200);
                h.look.shot(kind + "-a-call");
            }
            Look.sleep(500);
            stands(h, kind + "-after-the-call", 1500);

            playing(h, kind, clock);
            try (Other app = other(GOOD)) {
                Look.sleep(700);
                stands(h, kind + "-another-app", 1200);
            }
            Look.sleep(500);
            stands(h, kind + "-after-the-other-app", 1500);

            playing(h, kind, clock);
            unplug(h);
            Look.sleep(700);
            stands(h, kind + "-headphones-out", 1200);

            playing(h, kind, clock);
            StateWalkPipWaitsTest.press(h);
            Look.sleep(1500);
            StateWalkPipWaitsTest.press(h);
            Look.sleep(1500);
            goesOn(h, kind + "-paused-and-played-by-hand", 800);
            h.end();
        }
    }

    @Test public void overAFilm() throws Exception { taken("film", 800); }

    @Test public void overAPhoto() throws Exception { taken("photo", 800); }

    /** Only the sound still plays, past the film's end. */
    @Test public void pastTheFilmsEnd() throws Exception { taken("tail", 1600); }

    /** A short tone; a project paused by hand before the call. */
    @Test public void whatChangesNothing() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-sound-taken-not")) {
            new StateWalkEditHand(h).s.ownFilms();
            playing(h, "film", 800);
            try (Other tone = other(TONE)) {
                Look.sleep(300);
                goesOn(h, "a-short-tone", 1200);
            }
            goesOn(h, "after-the-tone", 1000);

            playing(h, "film", 800);
            StateWalkPipWaitsTest.press(h);
            Look.sleep(1500);
            try (Other call = other(CALL)) {
                Look.sleep(300);
                stands(h, "paused-by-hand-a-call", 1000);
            }
            Look.sleep(300);
            stands(h, "paused-by-hand-after-the-call", 2000);

            h.end();
        }
    }

    /** What is heard takes the sound from another app; what is not leaves it there, whatever its files hold. */
    @Test public void onlyWhatIsHeardTakesIt() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-sound-taken-heard")) {
            new StateWalkEditHand(h).s.ownFilms();
            for (String kind : new String[]{"film", "small", "photo", "silent", "muted", "to-nothing", "muted-row"}) try (Other music = other(GOOD)) {
                boolean heard = kind.equals("film") || kind.equals("small") || kind.equals("photo");
                playing(h, kind, 800);
                Look.sleep(500);
                h.look.step("another-apps-music-and-the-" + kind, () -> {
                    h.look.info("another app's music, and the " + kind + " plays: the other was told " + music.told);
                    if (heard && music.told.isEmpty()) throw new AssertionError("both play at once: the other app was told nothing");
                    if (!heard && !music.told.isEmpty()) throw new AssertionError("nothing in it is heard, and it stopped the other app's music: " + music.told);
                });
                if (kind.equals("muted")) {
                    Look.main(() -> h.project().getTimeline().getClip(0).setAudioMuted(false));
                    Look.sleep(2000);
                    h.look.step("unmuted-while-it-plays", () -> {
                        h.look.info("its first clip is unmuted, the playhead at " + at(h) + ": the other was told " + music.told);
                        if (at(h) > StateWalkShapeHand.LONG - 200) throw new AssertionError("NOT TRIED: that clip was over");
                        if (music.told.isEmpty()) throw new AssertionError("both play at once: the other app was told nothing");
                    });
                }
                StateWalkPipWaitsTest.press(h);
                Look.sleep(1500);
            }
            h.end();
        }
    }

    /** The voice is recorded while the film plays along: nothing that Studio asks for itself stops it, and a call leaves the take to the microphone. */
    @Test public void aVoiceBeingRecorded() throws Exception {
        Look.ins().getUiAutomation().grantRuntimePermission(Look.app().getPackageName(), Manifest.permission.RECORD_AUDIO);
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-sound-taken-voice")) {
            new StateWalkEditHand(h).s.ownFilms();
            for (String from : new String[]{"at-rest", "while-it-plays"}) {
                playing(h, "film", 300);
                if (from.equals("at-rest")) {
                    StateWalkPipWaitsTest.press(h);
                    Look.sleep(1000);
                }
                View mic = h.a.findViewById(R.id.btn_voiceover);
                Look.main(mic::performClick);
                Look.sleep(3000);
                records(h, "voice-" + from);
                try (Other call = other(CALL)) {
                    Look.sleep(1200);
                    records(h, "voice-" + from + "-a-call");
                }
                unplug(h);
                Look.sleep(700);
                records(h, "voice-" + from + "-headphones-out");
                if (Look.get(h.a, "voiceTake") != null) Look.main(mic::performClick);
                Look.sleep(2000);
                h.look.step("voice-" + from + "-is-there", () -> {
                    int n = h.project().getTimeline().getAudioClips().size();
                    if (n != 1) throw new AssertionError(n + " takes in the project");
                });
            }
            h.end();
        }
    }

    private static void records(StateWalkMaskHand h, String name) throws Exception {
        h.look.step(name, () -> {
            boolean on = Look.get(h.a, "voiceTake") != null;
            h.look.info(name + ": the voice is being recorded: " + on + "; the playhead at " + at(h) + ", the button says " + button(h));
            if (!on) throw new AssertionError("the take was stopped");
        });
    }

    /** A call while the film is made: it is made to its end, as long as the project. */
    @Test public void aFilmBeingMade() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-sound-taken-export")) {
            new StateWalkEditHand(h).s.ownFilms();
            h.open(project("film"));
            h.letGo();
            Look.sleep(2000);
            List<?> films = (List<?>) Look.get(h, "films");
            int had = films.size();
            View export = h.a.findViewById(R.id.btn_export);
            Look.main(export::performClick);
            View now = h.look.want("Export now", 15_000);
            Look.main(now::performClick);
            Look.sleep(1500);
            boolean[] during = {false};
            try (Other call = other(CALL)) {
                Look.sleep(1500);
                during[0] = films.size() == had;
            }
            h.look.waitFor("Export complete", v -> Look.says(v, "Export complete", false), 400_000);
            for (int i = 0; i < 40 && films.size() == had; i++) Look.sleep(250);
            h.look.step("the-film-is-whole", () -> {
                if (films.size() == had) throw new AssertionError("the film was finished, but where it is was not said");
                long is = StateWalkMaskHand.length(String.valueOf(films.get(films.size() - 1))), want = h.project().getTimeline().getTotalDurationMs();
                h.look.info("the film is " + is + " ms, the project " + want + "; the call came while it was being made: " + during[0]);
                if (!during[0]) throw new AssertionError("NOT TRIED: the film was done before the call");
                if (Math.abs(is - want) > 150) throw new AssertionError("the film is " + is + " ms long, the project " + want);
            });
            h.end();
        }
    }
}
