package cc.joycreator.avatar.emu;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.capture.prompter.PrompterView;
import com.fadcam.ui.capture.voice.VoiceEngine;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;

import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.Map;

/**
 * Joybot in Capture (R-CA1 to R-CA4), with the emulator's two cameras and its microphone: each thing done by his own tool, seen
 * in Capture, then a finger on the button that names it in his chat, and everything must be as before. No AI is asked.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotCaptureTest extends JoybotRoomChecks {
    private SharedPreferencesManager p;

    /** What Capture keeps, but for what it counts by itself. */
    private Map<String, Object> kept() {
        Map<String, Object> m = new HashMap<>();
        for (Map.Entry<String, ?> e : p.sharedPreferences.getAll().entrySet()) {
            if (!e.getKey().matches(".*(hint|recording|torch|time|launch|opened|count|seen|capture_ui).*")) m.put(e.getKey(), e.getValue());
        }
        m.putAll(prompter());
        return m;
    }

    private Map<String, Object> prompter() {
        Map<String, Object> m = new HashMap<>();
        for (Map.Entry<String, ?> e : app.getSharedPreferences("capture_prompter", 0).getAll().entrySet()) {
            if (!e.getKey().startsWith("place:")) m.put("prompter " + e.getKey(), e.getValue());
        }
        return m;
    }

    private static String apart(Map<String, Object> a, Map<String, Object> b) {
        StringBuilder s = new StringBuilder();
        java.util.TreeSet<String> all = new java.util.TreeSet<>(a.keySet());
        all.addAll(b.keySet());
        for (String k : all) if (!java.util.Objects.equals(a.get(k), b.get(k)) && !settled(k, a.get(k), b.get(k))) s.append(k).append(": ").append(a.get(k)).append(" -> ").append(b.get(k)).append("; ");
        return s.toString();
    }

    /** Never set before, and now written down as what it was all along: Capture does that by itself when it shows its camera. */
    private static boolean settled(String k, Object was, Object now) {
        if (was != null || now == null) return false;
        if (k.endsWith("shape") && now.equals("column")) return true;                     // the teleprompter's own first shape
        if (k.matches("pref_exposure_comp_(min|max|step)")) return true;               // what this camera can do
        if (k.startsWith("zoom_ratio")) return now.equals(1f);
        return now.equals(false) || now.equals(0) || now.equals(0f) || k.equals(Constants.PREF_CAMERA_SELECTION) && now.equals(CameraType.BACK.toString());
    }

    private JSONObject with(Object... pairs) throws Exception {
        JSONObject o = new JSONObject();
        for (int i = 0; i < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]);
        return o;
    }

    /** Does it, looks, and takes it back with a finger. */
    private void there(String tool, String undo, java.util.concurrent.Callable<Boolean> so, Object... args) throws Exception {
        Map<String, Object> was = kept();
        String r = he(tool, with(args));
        check(!r.startsWith("Error") && so.call(), tool + " " + with(args) + " is done (" + r + ")");
        if (r.startsWith("Error")) { AppUndo.takeWaiting(); return; }
        press("LOBBY", "Undo Joybot's " + undo);
        check(apart(was, kept()).isEmpty(), "Undo Joybot's " + undo + ": as before (" + apart(was, kept()) + ")");
    }

    private void not(String tool, String because, Object... args) throws Exception {
        Map<String, Object> was = kept();
        String r = he(tool, with(args));
        check(r.startsWith("Error") && r.contains(because), tool + " " + with(args) + " is refused (" + r + ")");
        check(apart(was, kept()).isEmpty() && AppUndo.takeWaiting().isEmpty(), "and nothing changed (" + apart(was, kept()) + ")");
    }

    private Fragment capture() throws Exception {
        MainActivity a = open(MainActivity.class, new Intent().putExtra("navigate_to_tab", 0));
        Fragment[] f = {null};
        until(40_000, () -> {
            for (Fragment x : a.getSupportFragmentManager().getFragments()) {
                if (x.getClass().getSimpleName().equals("CaptureFragment") && x.getView() != null) f[0] = x;
            }
            return f[0] != null;
        });
        Emu.sleep(5000);
        return f[0];
    }

    private String state(Fragment f) throws Exception { return String.valueOf(get(get(f, "camera"), "state")); }

    private static boolean soon(long ms, java.util.concurrent.Callable<Boolean> c) {
        return until(ms, () -> {
            try {
                return c.call();
            } catch (Exception e) {
                return false;
            }
        });
    }

    @Test
    public void eachDoneAndTakenBack() throws Exception {
        out = Emu.dir("joybot-capture");
        AiService.standIn("");
        AppUndo.takeWaiting();
        p = SharedPreferencesManager.getInstance(app);
        p.sharedPreferences.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        half();
        capture();                       // what it settles for itself, it settles before
        step("read", () -> {
            String r = he("capture_describe", with());
            check(r.contains("Camera: ") && r.contains("Film: ") && r.contains("Teleprompter: "), "he reads how it is set (" + r + ")");
        });

        step("the camera", () -> {
            there("set_camera", "camera", () -> p.getCameraSelection() == CameraType.FRONT, "camera", "front");
            there("set_camera", "camera choices", () -> p.isAeLockedSaved() && p.isFrontVideoMirrorEnabled() && Math.abs(p.getSpecificZoomRatio(CameraType.BACK) - 2) < 0.01,
                    "zoom", 2, "hold_brightness", true, "mirror", true);
            there("set_camera", "picture", () -> !p.isPreviewEnabled(), "picture", false);
            not("set_camera", "zooms from", "zoom", 99);
            not("set_camera", "no tele lens", "lens", "tele");
        });
        step("the film", () -> {
            there("set_camera_film", "film choices", () -> "landscape".equals(p.getVideoOrientation()) && p.getCurrentBitrate() == 12_000_000, "way", "sideways", "detail", 12);
            int now = Math.min(p.getCameraResolution().getWidth(), p.getCameraResolution().getHeight());
            String has = he("set_camera_film", with("quality", "4K")), other = null;    // (some emulators' cameras have one quality only)
            for (String q : new String[]{"480p", "720p", "1080p"}) if (has.startsWith("Error") && has.contains(q) && !q.equals(now + "p")) other = q;
            AppUndo.takeWaiting();
            final String to = other;
            if (to != null) there("set_camera_film", "quality", () -> to.equals(Math.min(p.getCameraResolution().getWidth(), p.getCameraResolution().getHeight()) + "p"), "quality", to);
            not("set_camera_film", "It has", "quality", "4K");
            not("set_camera_film", "Only you", "place_in_file", true);
        });
        step("the stamp", () -> {
            there("set_stamp", "stamp", () -> "Our holiday".equals(p.getWatermarkCustomText()) && "timestamp".equals(p.getWatermarkOption()), "stamp", "date", "words", "Our holiday");
            for (String s : new String[]{"weather", "loudness", "speed", "height", "accuracy", "map_grid"}) not("set_stamp", "Only you", s, true);
            not("set_stamp", "Only you", "where", "address");
            // One that can't be done takes the rest of the same request with it.
            not("set_stamp", "Only you", "words", "half done", "weather", true);
            p.setSpeedEnabled(true);
            there("set_stamp", "speed", () -> !p.isSpeedEnabled(), "speed", false);
            p.setSpeedEnabled(false);
        });
        step("not over what the person did since", () -> {
            he("set_stamp", with("words", "His words"));
            p.setWatermarkCustomText("Their words");
            String said = press("LOBBY", "Undo Joybot's stamp");
            check("Their words".equals(p.getWatermarkCustomText()) && said.contains("changed since"), "their own later words stay, and he says so (" + said + ")");
            p.setWatermarkCustomText("");
        });
        step("a photo", () -> {
            AIChatState.liveAsk = "make the picture brighter";
            not("take_photo", "Only you");
            String[] got = {null};
            BroadcastReceiver b = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) { got[0] = i.getStringExtra(Constants.EXTRA_RECORDING_URI_STRING); }
            };
            ContextCompat.registerReceiver(app, b, new IntentFilter(Constants.ACTION_RECORDING_COMPLETE), ContextCompat.RECEIVER_NOT_EXPORTED);
            AIChatState.liveAsk = "take a photo";
            String r = he("take_photo", with("camera", "back"));
            check(until(60_000, () -> got[0] != null), "asked for in their own words, there is a photo (" + r + ", " + got[0] + ")");
            app.unregisterReceiver(b);
            AIChatState.liveAsk = "";
            Emu.sleep(2000);
        });
        step("the voice recorder", () -> {
            VoiceEngine v = VoiceEngine.get(app);
            AIChatState.liveAsk = "what can you do?";
            not("voice_recorder", "Only you", "step", "start");
            check(!v.isActive(), "the microphone stayed off");
            AIChatState.liveAsk = "record a voice note";
            String r = he("voice_recorder", with("step", "start"));
            check(v.isRecording(), "asked for, it records (" + r + ")");
            AIChatState.liveAsk = "";
            Emu.sleep(3000);
            r = he("voice_recorder", with("step", "bookmark", "name", "chorus"));
            check(v.bookmarks().size() == 1 && "chorus".equals(v.bookmarks().all().get(0).name), "a bookmark (" + r + ")");
            press("LOBBY", "Undo Joybot's bookmark “chorus”");
            check(v.bookmarks().size() == 0 && v.isRecording(), "taken back; it goes on recording");
            r = he("voice_recorder", with("step", "pause"));
            check(v.isPaused(), "paused (" + r + ")");
            AIChatState.liveAsk = "go on";
            r = he("voice_recorder", with("step", "go_on"));
            check(v.isRecording(), "on again (" + r + ")");
            AIChatState.liveAsk = "";
            Emu.sleep(1500);
            r = he("voice_recorder", with("step", "stop"));
            check(!v.isActive() && v.recording() != null && v.recording().lengthMs() > 3000, "stopped, and kept (" + r + ")");
            Fragment f = capture();
            check(String.valueOf(get(f, "mode")).equals("AUDIO"), "Capture shows the voice recorder");
            shot("voice");
            p.sharedPreferences.edit().putString("capture_ui_mode", "camera").commit();
        });
        step("the teleprompter", () -> {
            StringBuilder t = new StringBuilder("# TEST speech\n\n");
            for (int i = 0; i < 80; i++) t.append("Line ").append(i).append(" of what I want to say today.\n\n");
            folder().writeAtomic("TEST speech.md", t.toString().getBytes("UTF-8"));
            folderDone();
            folder().index.scan(folder().fs);
            folderDone();
            there("teleprompter", "teleprompter script", () -> "TEST speech.md".equals(app.getSharedPreferences("capture_prompter", 0).getString("script", null)), "script", "TEST speech");
            he("teleprompter", with("script", "TEST speech", "countdown", false));
            AppUndo.takeWaiting();
            there("teleprompter", "teleprompter", () -> prompter().get("prompter look").equals("paper") && prompter().get("prompter speed").equals(1.5f),
                    "look", "paper", "faster", 2, "size", 1.4, "shape", "one_line");
            Fragment f = capture();
            String r = he("teleprompter", with("roll", true, "speed", 2));           // asked over Capture, as his chat is
            PrompterView words = (PrompterView) find(f.requireView(), v -> v instanceof PrompterView);
            check(soon(20_000, () -> ui(() -> words.isShown() && words.hasScript() && words.motion().running)), "Capture opens and the words roll (" + r + ")");
            check(soon(20_000, () -> ui(words::progress) > 0.005f), "they move (" + ui(words::progress) + ")");
            shot("teleprompter");
            press("LOBBY", "Undo Joybot's teleprompter");
            he("teleprompter", with("open", false));
            AppUndo.takeWaiting();
        });
        step("while it films", () -> {
            Fragment f = capture();
            ui(() -> f.requireView().findViewById(com.fadcam.R.id.capture_record).performClick());
            check(soon(60_000, () -> state(f).equals("IN_PROGRESS")), "a take runs (" + state(f) + ")");
            Emu.sleep(3000);
            not("set_camera_film", "recording", "way", "sideways");
            not("set_camera", "recording", "lens", "main");
            there("set_camera", "camera", () -> p.getCameraSelection() == CameraType.FRONT && p.isRecordingInProgress(), "camera", "front");
            check(soon(15_000, () -> p.getCameraSelection() == CameraType.BACK && p.isRecordingInProgress()), "back on the first camera, still filming");
            there("set_camera", "zoom", () -> Math.abs(p.getSpecificZoomRatio(CameraType.BACK) - 1.5) < 0.01, "zoom", 1.5);
            shot("filming");
            String r = he("recording", with("step", "stop"));
            check(soon(60_000, () -> !p.isRecordingInProgress()), "and it stops (" + r + ")");
        });
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals(log.toString(), 0, fails);
    }
}
