package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

import cc.joycreator.avatar.AvatarRoom;
import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.TakeVoiceFile;
import cc.joycreator.avatar.perform.TakeVoicePlayer;
import cc.joycreator.avatar.perform.Wav;

/**
 * Avatar Studio when something comes in between: a call while a take talks, while a voice file talks and while the person records; the
 * room left while a voice file is still being read; a pass recorded over a voice file; and a shape being posed when Undo takes it away
 * (as after rigging by talking). Pictures: pictures/avatar-calls.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarCallsTest extends ImpatientChecks {
    private AvatarRoomActivity a;
    private AudioManager am;
    private final AudioManager.OnAudioFocusChangeListener other = c -> { };

    private Inputs in() throws Exception { return (Inputs) get(a, "inputs"); }

    private JSONObject doc() throws Exception { return ((CharacterDoc) get(a, "character")).json; }

    private boolean talks() {
        try {
            return ((TakeVoicePlayer) get(a, "takeVoicePlayer")).sounding();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private boolean fileTalks() {
        try {
            return ui(() -> {
                android.media.MediaPlayer p = (android.media.MediaPlayer) get(a, "voicePlayer");
                return p != null && p.isPlaying();
            });
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void stage(int i) throws Exception {
        ui(() -> call(a, "selectStage", i));
        Emu.sleep(1500);
    }

    /** Speech-like: bursts of a tone, so the lip reading finds a mouth. */
    private static float[] bursts(int rate, double seconds) {
        float[] f = new float[(int) (rate * seconds)];
        for (int i = 0; i < f.length; i++) {
            double t = i / (double) rate;
            f[i] = t % 0.7 < 0.35 ? (float) (0.6 * Math.sin(2 * Math.PI * 220 * t) + 0.25 * Math.sin(2 * Math.PI * 660 * t)) : 0f;
        }
        return f;
    }

    private Uri file(String name, double seconds) throws Exception {
        File w = new File(app.getCacheDir(), name + System.nanoTime() + ".wav");     // (a new name each time: its reading is not kept from before)
        try (FileOutputStream o = new FileOutputStream(w)) {
            o.write(Wav.encode(bursts(22050, seconds), 22050));
        }
        return Uri.fromFile(w);
    }

    /** The loudest sound in the take's voice; -1 without one. */
    private double loudest() throws Exception {
        return ui(() -> {
            JSONObject t = doc().optJSONObject("take");
            Wav.Pcm p = TakeVoiceFile.read(t == null ? null : t.optJSONObject("voice"));
            if (p == null) return -1.0;
            double m = 0;
            for (float x : p.d) m = Math.max(m, Math.abs(x));
            return m;
        });
    }

    private void record(boolean on) throws Exception {
        if (ui(() -> in().recorder.recording()) != on) ui(() -> { a.toggleRecord(); return null; });
    }

    @Test
    public void somethingComesInBetween() throws Exception {
        out = Emu.dir("avatar-calls");
        am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        Emu.ins().getUiAutomation().grantRuntimePermission(app.getPackageName(), android.Manifest.permission.RECORD_AUDIO);
        ActivityScenario.launch(AvatarRoomActivity.class);
        Emu.sleep(4000);
        a = Emu.resumed(AvatarRoomActivity.class, 60_000);
        try {
            step("1: posing a shape, and Undo", this::posing);
            step("2: a call while a take talks", this::takeTalks);
            step("3: a call while a voice file talks", this::voiceFileTalks);
            step("4: a pass over a voice file", this::passOverFile);
            step("5: a call while you record", this::callWhileRecording);
            step("6: left while the voice file is read", this::leftWhileRead);
        } finally {
            am.setMode(AudioManager.MODE_NORMAL);
            am.abandonAudioFocus(other);
        }
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals("checks that failed (see the FAIL lines)", 0, fails);
    }

    private void posing() throws Exception {
        stage(0);
        AvatarRoom.pinAdd("torso", "left shoulder", null);
        AvatarRoom.pinAdd("torso", "bottom", null);
        AvatarRoom.pinsFollow("torso", "1", "my shoulders", 100, null, false);
        String body = byRole(doc().getJSONObject("root"), "torso").getString("id");
        org.json.JSONArray made = byRole(doc().getJSONObject("root"), "torso").getJSONArray("shapes");      // (the first is the standing one: that stays)
        String shape = made.getJSONObject(made.length() - 1).getString("id");
        check(!"fix".equals(shape), "1: Joybot made a shape (" + shape + ")");
        ui(() -> {
            if (!body.equals(get(a, "inHand"))) a.inHand(body);
            a.poseShape(shape);
            return null;
        });
        Emu.sleep(800);
        shot("1-posing");
        check(shape.equals(ui(a::posingShape)), "1: the shape Joybot made is being posed");
        ui(() -> call(get(a, "edit"), "undo"));
        Emu.sleep(800);
        shot("2-undone");
        check(ui(a::posingShape) == null, "1: Undo took the shape: nothing is being posed (" + ui(a::posingShape) + ")");
        check(ui(a::poseId) == null, "1: and a pin dragged now moves the drawing, not a shape that is gone");
        ui(() -> call(get(a, "edit"), "redo"));
        Emu.sleep(500);
        check(ui(a::posingShape) == null && doc().toString().contains(shape), "1: Redo brings the shape back, at rest");
        ui(() -> { call(get(a, "edit"), "undo"); call(get(a, "edit"), "undo"); return call(get(a, "edit"), "undo"); });
    }

    private void takeTalks() throws Exception {
        stage(3);
        record(true);
        Emu.sleep(8000);
        record(false);
        Emu.sleep(500);
        double secs = in().recorder.take().seconds();
        ui(() -> doc().getJSONObject("take").put("voice", TakeVoiceFile.write(new Wav.Pcm(24000, bursts(24000, secs)))));
        ui(() -> { a.togglePlay(); return null; });
        check(until(8000, this::talks), "2: the take talks");
        am.requestAudioFocus(other, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
        Emu.sleep(1500);
        check(!talks() && !in().recorder.playing(), "2: a call comes: the take waits");
        am.abandonAudioFocus(other);
        check(until(8000, this::talks), "2: the call ends: it goes on");
        am.requestAudioFocus(other, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        Emu.sleep(1500);
        check(!talks() && !in().recorder.playing(), "2: another player starts: the take stops");
        am.abandonAudioFocus(other);
        Emu.sleep(1500);
        check(!talks(), "2: and stays stopped until Play");
        ui(() -> { a.togglePlay(); return null; });
        check(until(8000, this::talks), "2: Play talks again");
        ui(() -> { a.togglePlay(); return null; });
        Emu.sleep(500);
    }

    private void voiceFileTalks() throws Exception {
        Uri u = file("call", 30);
        ui(() -> call(a, "startVoice", u));
        check(until(60_000, this::fileTalks), "3: the voice file talks");
        am.requestAudioFocus(other, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
        Emu.sleep(1500);
        check(!fileTalks() && get(a, "voicePlayer") != null, "3: a call comes: the file waits");
        am.abandonAudioFocus(other);
        check(until(8000, this::fileTalks), "3: the call ends: it goes on");
        ui(() -> call(a, "stopVoice"));
    }

    private void passOverFile() throws Exception {
        ui(() -> ((cc.joycreator.avatar.ui.RoomEdit) get(a, "edit")).apply("TEST no take", d -> d.json.remove("take")));      // (the voice step 2 left on it was loud too)
        check(in().recorder.take() == null && !doc().has("take"), "4: nothing recorded yet");
        Uri u = file("pass", 30);
        ui(() -> call(a, "startVoice", u));
        check(until(60_000, this::fileTalks), "4: the voice file talks");
        record(true);
        Emu.sleep(4000);
        record(false);
        Emu.sleep(500);
        double l = loudest();
        check(l > 0.3, "4: the pass keeps the file's sound as the take's voice (loudest " + l + "; 0 is silence)");
        ui(() -> call(a, "stopVoice"));
        ui(() -> call(get(a, "edit"), "undo"));
        ui(() -> call(get(a, "edit"), "undo"));
    }

    private void callWhileRecording() throws Exception {
        ui(() -> { if (!in().micOn()) a.toggleMic(); return null; });
        record(true);
        Emu.sleep(3000);
        String before = ui(() -> (String) call(get(a, "edit"), "undoName"));
        am.setMode(AudioManager.MODE_IN_COMMUNICATION);
        until(8000, () -> { try { return !in().recorder.recording(); } catch (Exception e) { return false; } });
        shot("3-call");
        check(!in().recorder.recording(), "5: a call takes the microphone: the pass ends there, not on into silence");
        check(!in().micOn(), "5: and Mic says off");
        check(a.getString(com.fadcam.R.string.avatar_step_record).equals(ui(() -> (String) call(get(a, "edit"), "undoName"))) && in().recorder.take().seconds() > 1.5,
                "5: what was recorded is kept, one Undo step (" + before + ")");
        am.setMode(AudioManager.MODE_NORMAL);
        record(false);
        Emu.sleep(500);
    }

    private void leftWhileRead() throws Exception {
        Uri u = file("left", 90);
        ui(() -> call(a, "startVoice", u));
        ui(() -> {
            a.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return null;
        });
        boolean spoke = false;
        for (int i = 0; i < 60; i++) {                                    // (as long as the reading took above, and more)
            Emu.sleep(500);
            spoke |= get(a, "voicePlayer") != null;
        }
        check(!spoke, "6: left while the file was still read: nothing starts to talk over the home screen");
        ui(() -> call(a, "stopVoice"));
    }
}
