package cc.joycreator.avatar.perform;

import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;

/**
 * A take's voice as the character file keeps it (AVA_FORMAT B4): {@code take.voice = {rate, n, wav}} where {@code wav} is a
 * {@code data:audio/wav;base64,...} string of a mono 16-bit WAV exactly as long as the take. Anyone who plays a character's take
 * (the room, Studio's puppet, a scene sent to Studio) reads the voice with {@link #read}.
 */
public final class TakeVoiceFile {
    private static final String PREFIX = "data:audio/wav;base64,";

    private TakeVoiceFile() {
    }

    /** The voice a take carries, or null when it has none or keeps it in a file beside (only the inline form is read here). */
    public static Wav.Pcm read(JSONObject voice) {
        if (voice == null) return null;
        String w = voice.optString("wav", "");
        if (!w.startsWith(PREFIX)) return null;
        try {
            return Wav.decode(Base64.decode(w.substring(PREFIX.length()), Base64.DEFAULT));
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static JSONObject write(Wav.Pcm p) throws JSONException {
        String wav = PREFIX + Base64.encodeToString(Wav.encode(p.d, p.rate), Base64.NO_WRAP);
        return new JSONObject().put("rate", p.rate).put("n", p.d.length).put("wav", wav);
    }

    /** The voice after a pass in which the Mic was on: the old one with what was heard laid over it. */
    public static JSONObject compose(VoiceCapture cap, double takeSeconds, JSONObject oldVoice, double endPh) throws JSONException {
        Wav.Pcm v = cap.finish(takeSeconds, read(oldVoice), endPh);
        return v == null ? null : write(v);
    }

    /** A take that grew or shrank keeps a voice exactly as long as itself (the format's voice-len rule). */
    public static void fit(JSONObject take, double takeSeconds) throws JSONException {
        JSONObject voice = take.optJSONObject("voice");
        Wav.Pcm pcm = read(voice);
        if (pcm == null) return;
        if (Math.abs(pcm.seconds() - takeSeconds) <= 1.0 / Math.max(1, take.optInt("fps", Take.FPS))) return;
        Wav.Pcm fitted = TakeVoice.compose(takeSeconds, pcm, Collections.<TakeVoice.Stretch>emptyList(), null);
        if (fitted != null) take.put("voice", write(fitted));
    }
}
