package com.fadcam.ui.capture.voice;

import android.content.Context;

import com.fadcam.R;
import com.fadcam.ui.faditor.audio.VoiceoverRecorder;
import com.fadcam.ui.faditor.model.WaveformStyle;
import com.fadcam.visualizer.LiveVisualizer;
import com.fadcam.vislab.room.VisLabSession;

import java.util.ArrayList;
import java.util.List;

/**
 * The looks the recorder's visualizer can wear: built-in bars, Studio's live-eligible
 * visualizer styles and every VisLab look (the person's own included), and the one chosen.
 */
final class VoiceLooks {
    private static final String PREFS = "voice_recorder", PREF_LOOK = "look", PREF_NAME = "look_name";

    static final class Option {
        final String key;
        final String name;

        Option(String key, String name) {
            this.key = key;
            this.name = name;
        }
    }

    private VoiceLooks() {}

    static String chosen(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREF_LOOK, VoiceLookKey.BARS);
    }

    static void choose(Context c, Option o) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(PREF_LOOK, o.key).putString(PREF_NAME, o.name).apply();
    }

    /** The pill's words for the chosen look, without waking VisLab. */
    static String chosenName(Context c) {
        String n = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREF_NAME, null);
        return n != null ? n : c.getString(R.string.voice_look_bars);
    }

    /** Every choice, bars first. Reads Studio's styles and wakes VisLab's looks: call when the picker opens. */
    static List<Option> all(Context c) {
        List<Option> out = new ArrayList<>();
        out.add(new Option(VoiceLookKey.BARS, c.getString(R.string.voice_look_bars)));
        for (WaveformStyle s : LiveVisualizer.loadLiveEligibleBuiltins(c)) {
            out.add(new Option(VoiceLookKey.studio(s.id), c.getString(R.string.voice_look_studio, s.displayName)));
        }
        VisLabSession v = VisLabSession.get(c);
        List<String> ids = v.lookIds(), names = v.lookNames();
        for (int i = 0; i < ids.size() && i < names.size(); i++) {
            out.add(new Option(VoiceLookKey.vislab(ids.get(i)), c.getString(R.string.voice_look_vislab, names.get(i))));
        }
        return out;
    }

    /** The look for a key; bars when the style is gone. */
    static VoiceLookSurface make(Context c, String key) {
        VoiceLookKey k = VoiceLookKey.parse(key);
        if (k.kind == VoiceLookKey.Kind.STUDIO) {
            WaveformStyle s = LiveVisualizer.resolveArmedStyle(c, k.id);
            if (s != null && k.id.equals(s.id)) return new VoiceStudioLook(c, s, VoiceoverRecorder.sampleRate());
        } else if (k.kind == VoiceLookKey.Kind.VISLAB) {
            return new VoiceVisLabLook(c, k.id);
        }
        return new VoiceBarsLook(c);
    }
}
