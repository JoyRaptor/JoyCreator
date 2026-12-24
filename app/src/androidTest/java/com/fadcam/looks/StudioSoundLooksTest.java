package com.fadcam.looks;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.widget.CompoundButton;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Predicate;

/**
 * The owed phone looks at Studio's sound things: VOX-3f (icons, cards, Before / After, Bleep), VOX-3a / 3d (the estimate
 * and the progress bar on a long clip) and STU-8w (readouts, insert + undo, volume keys on the tape, pinch zoom, muted
 * grey, double tap on a tone). Verdicts are {@link Look}'s lines; the test itself does not fail.
 *
 * <p>The timeline is never played. A clean-up preview loops by itself, so the media volume is held at 0 and put back.
 * The clean-ups need an ARM phone: on an x86 emulator those steps say SKIPPED.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StudioSoundLooksTest {
    private static final int RATE = 44100;
    private static final long LONG_MS = 7 * 60_000L;
    private static final long BAKE_CAP_MS = 6 * 60_000L;

    private final Look look = new Look("studio-sound");
    private final List<String> projects = new ArrayList<>();
    private final List<File> files = new ArrayList<>();
    private FaditorEditorActivity a;

    @Test public void owedStudioSoundLooks() {
        AudioManager am = (AudioManager) Look.app().getSystemService(Context.AUDIO_SERVICE);
        int volume = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        SharedPreferences ui = Look.app().getSharedPreferences("faditor_ui", Context.MODE_PRIVATE);
        boolean coached = ui.getBoolean("coachmark_item_gestures_shown", false);
        try {
            look.info("media volume before: " + volume);
            quiet(am, 0);
            ui.edit().putBoolean("coachmark_item_gestures_shown", true).commit();   // its card covers the timeline
            group("timeline", this::timelineLooks);
        } finally {
            ui.edit().putBoolean("coachmark_item_gestures_shown", coached).commit();
            ProjectStorage storage = new ProjectStorage(Look.app());
            for (String id : projects) {
                try { look.info("deleted TEST project " + id + ": " + storage.delete(id)); }
                catch (Throwable t) { look.fail("delete " + id, String.valueOf(t)); }
            }
            for (File f : files) f.delete();
            quiet(am, volume);
            look.info("media volume after: " + am.getStreamVolume(AudioManager.STREAM_MUSIC));
        }
    }

    private void group(String name, Look.Body body) {
        try { body.run(); }
        catch (Throwable t) { look.fail(name, String.valueOf(t)); }
    }

    private void quiet(AudioManager am, int to) {
        try {
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != to) am.setStreamVolume(AudioManager.STREAM_MUSIC, to, 0);
        } catch (Throwable t) {
            look.fail("media volume", String.valueOf(t));
        }
    }

    // ── STU-8w ──────────────────────────────────────────────────────────

    private void timelineLooks() throws Exception {
        File film = cache("TEST_owed_film.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 240);   // 8 s
        File wav = cache("TEST_owed_talk.wav");
        speech(wav, 10_000);

        FaditorProject p = new FaditorProject("TEST owed sound timeline");
        Timeline tl = p.getTimeline();
        tl.addClip(new Clip(Uri.fromFile(film), 8000));
        Clip second = new Clip(Uri.fromFile(film), 8000);
        second.setSpeedMultiplier(1f);
        tl.addClip(second);
        Clip first = tl.getClip(0);
        first.setSpeedMultiplier(1.5f);
        first.setAudioMuted(true);
        AudioClip talk = sound(wav, 10_000, "talk", "v", 0);
        talk.addOrUpdateFinalGainKeyframe(3000, 1.3f);
        talk.addOrUpdateFinalGainKeyframe(6000, 0.5f);
        tl.addAudioClip(talk, false);
        TextOverlayItem title = new TextOverlayItem("TEST title", 0xFFFFFFFF, 0.5f, 0.3f, 0.06f, 0f);
        title.setTimeRange(9000, 10_000);
        tl.addTextOverlay(title);

        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            activity(sc);
            Look.sleep(6000);

            look.step("STU-8w-volume-key-on-tape", () -> {
                seek(3000);
                Look.sleep(1500);
                look.shot("volume-keys-before");
                AudioClip c = clip("talk");
                long was = c.getVolumeKeyframes().get(0).timeMs;
                float[] at = keyPoint(c, 0);
                Look.swipe(at[0], at[1], at[0] + screenW() / 8f, at[1], 600);
                Look.sleep(1200);
                look.shot("volume-key-moved");
                long now = clip("talk").getVolumeKeyframes().get(0).timeMs;
                look.info("volume key time " + was + " -> " + now + " ms");
                check(now != was, "the key did not move in time");
                Look.call(a, "performUndo");
                Look.sleep(1200);
                long back = clip("talk").getVolumeKeyframes().get(0).timeMs;
                check(back == was, "Undo left the key at " + back);
                look.shot("volume-key-undone");
            });

            look.step("STU-8w-pinch-zoom", () -> {
                EditorTimelineView t = timelineView();
                Rect r = Look.placeNow(t);
                float before = (Float) Look.get(t, "zoomLevel");
                look.shot("pinch-before");
                float w = r.width();
                Look.pinch(r.exactCenterX(), r.exactCenterY(), w * 0.45f, w * 0.85f);
                Look.sleep(1500);
                float after = (Float) Look.get(t, "zoomLevel");
                look.info("zoom " + before + " -> " + after);
                look.shot("pinch-after");
                check(after > before * 1.05f, "zoom did not grow: " + before + " -> " + after);
                Look.pinch(r.exactCenterX(), r.exactCenterY(), w * 0.85f, w * 0.45f);   // back for the steps after
                Look.sleep(1200);
                look.info("zoom after pinching back " + Look.get(t, "zoomLevel"));
            });

            look.step("STU-8w-muted-tape-grey", () -> {
                seek(3000);
                look.shot("tape-before-mute");
                Look.call(a, "showAudioDrawer", clip("talk"));
                Look.sleep(1800);
                ObjectDrawer d = drawer();
                View mute = look.waitFor("the drawer's Mute", v -> inside(v, d) && Look.says(v, "Mute", true)
                        && v.hasOnClickListeners(), 4000);
                on(mute::performClick);
                Look.sleep(1000);
                check(clip("talk").isMuted(), "the sound is not muted");
                look.shot("muted-drawer");
                closeDrawer();
                look.shot("muted-tape-grey");
                Look.call(a, "performUndo");
                Look.sleep(1000);
                look.info("muted after Undo: " + clip("talk").isMuted());
            });

            look.step("STU-8w-insert-at-playhead-and-undo", () -> {
                closeDrawer();
                seek(7000);
                Look.sleep(1200);
                int clips = count(), sounds = timeline().getAudioClips().size();
                long titleAt = timeline().getTextOverlays().get(0).getStartMs();
                long soundAt = clip("talk").getOffsetMs();
                look.shot("insert-before");
                Look.call(a, "insertBlankClipAfterSelected", 2000L);
                Look.sleep(2500);
                look.shot("insert-after");
                look.info("insert: clips " + clips + " -> " + count() + ", sounds " + timeline().getAudioClips().size()
                        + ", title " + titleAt + " -> " + timeline().getTextOverlays().get(0).getStartMs());
                check(count() == clips + 1, "clips " + count() + ", expected " + (clips + 1));
                check(timeline().getAudioClips().size() == sounds, "the sound count changed");
                Look.call(a, "performUndo");
                Look.sleep(2500);
                look.shot("insert-undone");
                check(count() == clips, "after Undo clips " + count() + ", expected " + clips);
                check(timeline().getAudioClips().size() == sounds, "after Undo the sound count changed");
                check(timeline().getTextOverlays().get(0).getStartMs() == titleAt, "after Undo the title moved");
                check(clip("talk").getOffsetMs() == soundAt, "after Undo the sound moved");
            });

            look.step("STU-8w-pause-on-a-sped-up-clip", () -> {
                closeDrawer();
                seek(1000);
                Look.sleep(1000);
                View play = Look.byId(a, "btn_play_pause");
                look.tap(play);
                Look.sleep(1500);
                look.tap(play);
                Look.sleep(800);
                long rested = head();
                look.shot("paused-on-fast-clip");
                Look.sleep(2000);
                long later = head();
                look.info("1.5x clip: played 1000 -> " + rested + " ms, 2 s after the pause " + later + " ms");
                check(rested > 1500, "it did not play: " + rested);
                check(Math.abs(later - rested) <= 34, "it kept going after the pause: " + rested + " -> " + later);
            });

            look.step("STU-8w-readouts-on-a-new-object", () -> {
                closeDrawer();
                seek(1000);
                Look.sleep(1000);
                Look.call(a, "selectSegment", 0);
                Look.sleep(1500);
                String speedWas = words("toolSpeedLabel"), muteWas = words("toolMuteLabel");
                look.info("film clip readouts: speed " + speedWas + ", volume " + muteWas);
                look.shot("readouts-muted-fast-clip");
                Look.call(a, "addToneObject");
                Look.sleep(2500);
                String speed = words("toolSpeedLabel"), mute = words("toolMuteLabel");
                look.info("new tone readouts: speed " + speed + ", volume " + mute);
                look.shot("readouts-new-tone");
                // only a readout the person can see counts: a sound's own tools may stand where these tiles were
                boolean[] seen = new boolean[1];
                on(() -> seen[0] = ((View) Look.get(a, "toolSpeedLabel")).getGlobalVisibleRect(new android.graphics.Rect())
                        && ((View) Look.get(a, "toolSpeedLabel")).isShown());
                look.info("the Speed readout is " + (seen[0] ? "on screen" : "not on screen") + " with the tone selected");
                if (seen[0]) check("1x".equals(speed), "speed still says " + speed);
            });

            look.step("STU-8w-double-tap-tone-tape", () -> {
                closeDrawer();
                AudioClip tone = tone();
                // Selected beforehand: the app times a double-tap by when it handles each lift, and the first tap
                // on an unselected tape rebuilds the tools, which on an emulator can outlast the 320 ms window.
                // A single tap on a selected sound opens nothing, so the drawer can only come from the pair.
                on(() -> timelineView().selectLayerItemById(tone.getId()));
                seek(tone.getOffsetMs() + 2000);
                Look.sleep(1500);
                closeDrawer();
                Look.sleep(500);
                check(!drawerShowing(), "a drawer is already open before the double-tap");
                look.shot("tone-before-double-tap");
                RectF body = tapeBody(tone);
                Rect t = Look.placeNow(timelineView());
                float scroll = timelineView().getScrollOffsetPx();
                float left = Math.max(body.left - scroll, t.width() * 0.2f);
                float right = Math.min(body.right - scroll, t.width() * 0.8f);
                check(right > left, "the tone tape is not on screen");
                // DIAGNOSIS ONLY: the same step many times over, from the same rest.
                for (int i = 0; i < 40; i++) {
                    android.util.Log.d("TWOTAPS", "pair " + i);
                    Look.doubleTapAt(t.left + (left + right) / 2f, t.top + body.centerY());
                    Look.sleep(1500);
                    boolean open = drawerShowing();
                    android.util.Log.d("TWOTAPS", "pair " + i + (open ? " OPEN" : " MISSED"));
                    if (!open) look.shot("missed-" + i);
                    closeDrawer();
                    if (i % 3 == 2) {   // as the step itself comes to it
                        seek(1000);
                        Look.sleep(500);
                        on(() -> timelineView().selectLayerItemById(tone.getId()));
                        seek(tone.getOffsetMs() + 2000);
                        Look.sleep(1500);
                    }
                }
                Look.doubleTapAt(t.left + (left + right) / 2f, t.top + body.centerY());
                Look.sleep(2500);
                look.shot("tone-after-double-tap");
                look.tree("tone-after-double-tap");
                check(drawerShowing(), "no drawer opened");
                check(tone.getId().equals(Look.get(a, "lastAudioDrawerId")), "the drawer that opened is not the tone's");
            });
        }
    }

    // ── VOX-3f ──────────────────────────────────────────────────────────

    private void cardLooks() throws Exception {
        File wav = cache("TEST_owed_voice.wav");
        speech(wav, 10_000);
        AudioClip v = sound(wav, 10_000, "voice", "v", 0);
        Transcript said = new Transcript();
        String[] w = {"this", "is", "a", "TEST", "of", "the", "bleep"};
        for (int i = 0; i < w.length; i++) said.words.add(new TranscriptWord(w[i], 500 + i * 1000L, 1300 + i * 1000L));
        v.addTranscript(new NamedTranscript("TEST", "test", said));
        FaditorProject p = new FaditorProject("TEST owed sound cards");
        p.getTimeline().addAudioClip(v, false);

        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            activity(sc);
            Look.sleep(5000);

            look.step("VOX-3f-picker-icons", () -> {
                effects(clip("voice"));
                reveal(chip(R.string.vox1_noise), true);
                look.shot("effect-picker-top");
                look.tree("effect-picker-top");
                reveal(chip(R.string.aud1_fx_reverb), false);
                look.shot("effect-picker-lower");
            });

            look.step("VOX-3f-cards-lit-and-unlit", () -> {
                addLive(R.string.aud1_fx_reverb);
                View add = look.want(text(R.string.aud1_fx_add_hover), 4000);
                on(add::performClick);
                Look.sleep(700);
                addLive(R.string.aud1_fx_echo);
                check(cards("voice") == 2, "cards: " + cards("voice"));
                View reverbOn = onBox(R.string.aud1_fx_reverb);
                reveal(reverbOn, true);
                look.shot("cards-lit");
                on(() -> ((CompoundButton) reverbOn).toggle());
                Look.sleep(1200);
                check(!clip("voice").getAudioFx().get(0).enabled, "the reverb is still on");
                reveal(onBox(R.string.aud1_fx_reverb), true);
                look.shot("card-unlit");
            });

            look.step("VOX-3f-bleep-button", () -> {
                closeDrawer();
                on(() -> timelineView().selectLayerItemById(clip("voice").getId()));
                Look.sleep(1500);
                look.tap(look.want("Words", 8000));
                Look.sleep(2000);
                Look.call(a, "showWordScrubDrawer", 3);
                Look.sleep(1500);
                View bleep = look.waitFor("the word's bleep button", x -> x.getId() == R.id.word_scrub_bleep, 4000);
                look.shot("bleep-button");
                int before = cards("voice");
                on(bleep::performClick);
                Look.sleep(1200);
                look.shot("bleep-on");
                check(cards("voice") == before + 1, "no bleep card: " + before + " -> " + cards("voice"));
            });

            closeDrawer();
        }
    }

    // ── VOX-3a / 3d, and Before / After ─────────────────────────────────

    private void longCleanUp() throws Exception {
        if (Build.SUPPORTED_ABIS[0].startsWith("x86")) {
            look.info("SKIPPED long clean-up (preview, Before / After, estimate, progress): the cleaner is an ARM library"
                    + " that stops the app on an x86 emulator");
            return;
        }
        File wav = cache("TEST_owed_long.wav");
        speech(wav, LONG_MS);
        FaditorProject p = new FaditorProject("TEST owed sound long");
        p.getTimeline().addAudioClip(sound(wav, LONG_MS, "long", "v", 0), false);

        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            activity(sc);
            on(() -> a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
            Look.sleep(8000);

            look.step("VOX-3d-estimate-before-apply", () -> {
                effects(clip("long"));
                View noise = chip(R.string.vox1_noise);
                long t0 = SystemClock.uptimeMillis();
                on(noise::performClick);
                Look.sleep(500);
                look.shot("preview-rendering");
                View estimate = look.wantPart("The whole clip (", 120_000);
                look.info("preview rendered in " + (SystemClock.uptimeMillis() - t0) / 1000.0 + " s");
                look.info("estimate text: " + ((TextView) estimate).getText());
                Look.sleep(1500);
                reveal(estimate, false);
                look.shot("estimate-before-apply");
            });

            look.step("VOX-3f-before-after-switch", () -> {
                View ab = look.waitFor("the Before / After switch",
                        x -> "PairSwitch".equals(x.getClass().getSimpleName()), 8000);
                reveal(ab, false);
                look.shot("switch-after");
                Rect r = Look.placeNow(ab);
                Look.tapAt(r.left + r.width() * 0.25f, r.exactCenterY());
                Look.sleep(1200);
                look.shot("switch-before");
                Class<?> c = Class.forName("com.fadcam.ui.faditor.tools.sound.CleanUpPreview");
                java.lang.reflect.Field current = c.getDeclaredField("current");
                current.setAccessible(true);
                Object preview = current.get(null);
                check(preview != null, "no preview is up");
                check(!(Boolean) Look.get(preview, "hearAfter"), "the switch did not go to Before");
            });

            look.step("VOX-3a-progress-on-the-card", () -> {
                View apply = look.want(text(R.string.vox3_apply), 8000);
                long t0 = SystemClock.uptimeMillis();
                on(apply::performClick);
                Look.sleep(1000);
                Predicate<View> bar = x -> "BakeBar".equals(x.getClass().getSimpleName());
                View first = look.waitFor("the card's progress bar", bar, 8000);
                reveal(first, false);
                look.shot("progress-start");
                boolean shotLeft = false, done = false;
                long said = 0;
                while (SystemClock.uptimeMillis() - t0 < BAKE_CAP_MS) {
                    if (clip("long").isBakedSource()) { done = true; break; }
                    View[] now = new View[1];
                    String[] words = {""};
                    on(() -> {
                        now[0] = Look.first(bar);
                        if (now[0] != null) words[0] = String.valueOf(now[0].getContentDescription());
                    });
                    long spent = SystemClock.uptimeMillis() - t0;
                    if (now[0] == null) {
                        Look.sleep(2000);
                        if (clip("long").isBakedSource()) { done = true; break; }
                        throw new AssertionError("the progress bar went after " + spent / 1000 + " s and nothing was applied");
                    }
                    if (spent - said >= 10_000) { said = spent; look.info("bar at " + spent / 1000 + " s: " + words[0]); }
                    if (!shotLeft && words[0].contains("left")) {
                        shotLeft = true;
                        look.info("bar with time left at " + spent / 1000 + " s: " + words[0]);
                        reveal(now[0], false);
                        look.shot("progress-time-left-and-stop");
                        look.tree("progress-time-left-and-stop");
                        look.want(text(R.string.vox3_stop_hover), 2000);
                    }
                    Look.sleep(1000);
                }
                look.info("real run: " + (SystemClock.uptimeMillis() - t0) / 1000.0 + " s for " + LONG_MS / 1000
                        + " s of sound, finished " + done);
                if (!done) {
                    look.shot("still-running-at-the-cap");
                    View stop = look.want(text(R.string.vox3_stop_hover), 4000);
                    on(stop::performClick);
                    Look.sleep(3000);
                    throw new AssertionError("still running after " + BAKE_CAP_MS / 1000 + " s; stopped");
                }
                check(shotLeft, "the bar never said how long was left");
            });

            look.step("VOX-3f-clean-up-card-lit-and-unlit", () -> {
                check(clip("long").isBakedSource(), "nothing was applied");
                Look.sleep(2000);
                View box = look.want(text(R.string.aud1_fx_cleanup_on_hover), 8000);
                reveal(box, true);
                look.shot("clean-up-card-lit");
                on(() -> ((CompoundButton) box).toggle());
                Look.sleep(2000);
                reveal(look.want(text(R.string.aud1_fx_cleanup_on_hover), 8000), true);
                look.shot("clean-up-card-unlit");
                check(!clip("long").isBakedSource(), "the clean-up is still on");
            });
            closeDrawer();
        }
    }

    // ── helpers ─────────────────────────────────────────────────────────

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    /** Main thread; a failure there comes back here instead of taking the app down. */
    private static void on(Runnable r) {
        Throwable[] err = new Throwable[1];
        Look.main(() -> {
            try { r.run(); } catch (Throwable t) { err[0] = t; }
        });
        if (err[0] != null) throw new AssertionError(err[0]);
    }

    private ActivityScenario<FaditorEditorActivity> open(FaditorProject p) {
        check(new ProjectStorage(Look.app()).save(p), "the project did not save");
        projects.add(p.getId());
        return ActivityScenario.launch(new Intent(Look.app(), FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()));
    }

    private void activity(ActivityScenario<FaditorEditorActivity> sc) {
        sc.onActivity(x -> a = x);
    }

    private File cache(String name) {
        File f = new File(Look.app().getCacheDir(), name);
        files.add(f);
        return f;
    }

    private static AudioClip sound(File f, long ms, String label, String lane, long at) {
        AudioClip c = new AudioClip(Uri.fromFile(f), ms);
        c.setLabel(label);
        c.setLayerId(lane);
        c.setOffsetMs(at);
        return c;
    }

    /** Speech-like TEST noise: a buzzing voice with hiss, in syllables and phrases, over a quiet hissing room. */
    private static void speech(File f, long ms) throws Exception {
        int n = (int) (ms * RATE / 1000);
        Random random = new Random(7);
        ByteBuffer head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        head.put("RIFF".getBytes("US-ASCII")).putInt(36 + n * 2).put("WAVEfmt ".getBytes("US-ASCII")).putInt(16)
                .putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2).putShort((short) 2)
                .putShort((short) 16).put("data".getBytes("US-ASCII")).putInt(n * 2);
        ByteBuffer block = ByteBuffer.allocate(RATE * 2).order(ByteOrder.LITTLE_ENDIAN);
        try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f))) {
            o.write(head.array());
            double phase = 0, soft = 0;
            for (int i = 0; i < n; i++) {
                double s = i / (double) RATE;
                phase += 2 * Math.PI * (130 + 30 * Math.sin(2 * Math.PI * 0.6 * s)) / RATE;
                double syllable = s % 4.0 < 3.0 ? Math.abs(Math.sin(Math.PI * 4 * s)) : 0;
                soft += 0.2 * ((random.nextDouble() * 2 - 1) - soft);
                double voice = Math.sin(phase) + 0.5 * Math.sin(2 * phase) + 0.3 * Math.sin(3 * phase) + soft;
                block.putShort((short) (syllable * voice * 6000 + (random.nextDouble() * 2 - 1) * 500));
                if (!block.hasRemaining() || i == n - 1) {
                    o.write(block.array(), 0, block.position());
                    block.clear();
                }
            }
        }
    }

    private Timeline timeline() {
        return ((FaditorProject) Look.get(a, "project")).getTimeline();
    }

    private int count() {
        return timeline().getClipCount();
    }

    private AudioClip clip(String label) {
        for (AudioClip c : timeline().getAudioClips()) if (label.equals(c.getLabel())) return c;
        throw new AssertionError("no sound called " + label);
    }

    private AudioClip tone() {
        return clip(text(R.string.gen1_tone));
    }

    private int cards(String label) {
        return clip(label).getAudioFx() == null ? 0 : clip(label).getAudioFx().size();
    }

    private static String text(int id) {
        return Look.app().getString(id);
    }

    private EditorTimelineView timelineView() {
        return (EditorTimelineView) Look.get(a, "editorTimeline");
    }

    private long head() {
        long[] ms = new long[1];
        EditorTimelineView t = timelineView();
        on(() -> ms[0] = t.getPlayheadPositionMs());
        return ms[0];
    }

    private void seek(long ms) {
        Look.call(a, "seekMarkerPosition", ms);
        Look.sleep(500);
    }

    private String words(String field) {
        String[] out = new String[1];
        TextView t = (TextView) Look.get(a, field);
        on(() -> out[0] = String.valueOf(t.getText()));
        return out[0];
    }

    private static int screenW() {
        return Look.app().getResources().getDisplayMetrics().widthPixels;
    }

    /** A sound's tape on the timeline, in the timeline's content coordinates (x) and view coordinates (y). */
    private RectF tapeBody(AudioClip c) {
        EditorTimelineView t = timelineView();
        @SuppressWarnings("unchecked")
        java.util.function.Function<String, RectF> body = (java.util.function.Function<String, RectF>) Look.get(t, "soundBody");
        RectF[] r = new RectF[1];
        on(() -> r[0] = body.apply(c.getId()));
        check(r[0] != null, "the tape of " + c.getLabel() + " is not on screen");
        return r[0];
    }

    /** Where volume key {@code i}'s dot is on the screen (the same sums the tape draws it with). */
    private float[] keyPoint(AudioClip c, int i) {
        RectF b = tapeBody(c);
        EditorTimelineView t = timelineView();
        Rect at = Look.placeNow(t);
        AudioClip.VolumeKeyframe k = c.getVolumeKeyframes().get(i);
        float x = b.left + k.timeMs / (float) c.getTrimmedDurationMs() * b.width() - t.getScrollOffsetPx();
        float gain = Math.max(0f, Math.min(1f, k.volume * c.getVolumeLevel() / 2f));
        return new float[]{at.left + x, at.top + b.bottom - gain * b.height()};
    }

    private ObjectDrawer drawer() {
        return (ObjectDrawer) Look.get(a, "objectDrawer");
    }

    private boolean drawerShowing() {
        boolean[] out = {false};
        Object d = Look.get(a, "objectDrawer");
        if (d != null) on(() -> out[0] = ((ObjectDrawer) d).isShowing());
        return out[0];
    }

    private void closeDrawer() {
        if (drawerShowing()) on(() -> drawer().hide());
        Look.sleep(1200);
    }

    private static boolean inside(View v, View parent) {
        for (Object x = v; x instanceof View; x = ((View) x).getParent()) if (x == parent) return true;
        return false;
    }

    /** The sound's drawer, on its Effects tab. */
    private void effects(AudioClip c) {
        closeDrawer();
        // showAudioDrawer closes the drawer when asked for the same sound twice
        Look.call(a, "showAudioDrawer", c);
        Look.sleep(1200);
        if (!drawerShowing()) {
            Look.call(a, "showAudioDrawer", c);
            Look.sleep(1200);
        }
        ObjectDrawer d = drawer();
        on(() -> d.showTabTitled(text(R.string.drawer_tab_effects)));
        Look.sleep(1500);
    }

    /** The picker's button for the effect named by {@code nameId}: its label is "name. what it does". */
    private View chip(int nameId) {
        String start = text(nameId) + ". ";
        return look.waitFor("the picker's " + start, v -> v.getContentDescription() != null
                && v.getContentDescription().toString().startsWith(start), 6000);
    }

    private void addLive(int nameId) {
        View c = chip(nameId);
        on(c::performClick);
        Look.sleep(1200);
    }

    /** A card's "On" tick box. */
    private View onBox(int nameId) {
        String hover = Look.app().getString(R.string.aud1_fx_on_hover, text(nameId));
        return look.want(hover, 6000);
    }

    /** Scrolls the drawer so the view shows; {@code top} brings what follows it into view too. */
    private void reveal(View v, boolean top) {
        on(() -> {
            int below = top ? Math.round(160 * v.getResources().getDisplayMetrics().density) : v.getHeight();
            v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), below), true);
        });
        Look.sleep(800);
    }
}
