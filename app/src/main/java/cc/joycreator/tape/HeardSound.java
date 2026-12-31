package cc.joycreator.tape;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxCardChain;
import com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.audio.fx.CleanPatchProcessor;
import com.fadcam.ui.faditor.audio.fx.FxChain;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.tools.AudioDrawerTabs;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What a sound passes before its volume and fades, as it was at one moment: its Clean cards, its voice clean-up and its cards with
 * their keys, in the order the film has them ({@link AudioFxChainFactory}). What a group's or the whole mix's cards do is not in it.
 */
final class HeardSound {
    /** Another one whenever the sound that comes out is another. */
    @NonNull final String key;
    /** Which cards are on and in what order; only a knob was moved when this stays. */
    @NonNull final String kind;
    @NonNull final Uri uri;
    /** How long before a stretch the cards have to listen for their tails, and what changes loudness, to be right in it. */
    final long leadMs;

    private final long inMs;
    private final float speed;
    private final boolean voice;
    @Nullable private final AudioFxStack asIs;
    @Nullable private final AudioFxStack cards, clean;

    /** Whether anything of this sound's own changes how it is heard. */
    static boolean any(@NonNull AudioParams c) {
        if (voice(c) || CleanPatchProcessor.wanted(c)) return true;
        AudioFxStack s = c.getAudioFx();
        if (s != null) for (AudioFxCard k : s.cards()) if (runs(k)) return true;
        return false;
    }

    private static boolean voice(@NonNull AudioParams c) { return c.isVoiceFxEnabled() && !AudioDrawerTabs.fxChainBypassed; }

    private static boolean runs(@NonNull AudioFxCard k) { return k.enabled && k.type() != null && !AudioFxTypes.CLEAN.equals(k.id); }

    HeardSound(@NonNull AudioParams c) {
        uri = c.getSourceUri();
        inMs = c.getInPointMs();
        speed = c.soundSpeed();
        voice = voice(c);
        asIs = own(c.getAudioFx());
        cards = own(AudioFxChainFactory.cardsOf(c));
        clean = CleanPatchProcessor.wanted(c) ? asIs : null;
        StringBuilder all = new StringBuilder("1|").append(uri).append('|').append(inMs).append('|').append(speed).append('|').append(voice), on = new StringBuilder().append(voice);
        long lead = 5000;
        if (cards != null) for (AudioFxCard k : cards.cards()) {
            boolean runs = runs(k);
            if (!runs && !(clean != null && k.enabled && AudioFxTypes.CLEAN.equals(k.id))) continue;
            JsonObject j = k.toJson();
            j.remove("slot");
            all.append('|').append(j).append(Arrays.toString(k.curveMs)).append(Arrays.toString(k.curveGain));
            on.append('|').append(k.id).append(k.slot);
            if (runs) lead = Math.max(lead, lead(k));
        }
        leadMs = lead;
        kind = on.toString();
        key = hash(all.toString());
    }

    /** Whether the sound is still as it was here. Asked at every drawing. */
    boolean still(@NonNull AudioParams c) {
        if (inMs != c.getInPointMs() || speed != c.soundSpeed() || voice != voice(c) || (clean != null) != CleanPatchProcessor.wanted(c) || !uri.equals(c.getSourceUri())) return false;
        AudioFxStack s = c.getAudioFx();
        if (s == null || asIs == null) return s == asIs;
        if (!s.equals(asIs)) return false;
        for (int i = 0; i < s.size(); i++) {
            AudioFxCard a = s.get(i), b = asIs.get(i);
            if (!Arrays.equals(a.curveMs, b.curveMs) || !Arrays.equals(a.curveGain, b.curveGain) || a.turns != b.turns) return false;
        }
        return true;
    }

    /** The cards themselves, not to be changed by a finger; and what is read here does not move the levels on an open card. */
    @Nullable
    private static AudioFxStack own(@Nullable AudioFxStack s) {
        if (s == null) return null;
        AudioFxStack o = s.copy();
        for (AudioFxCard k : o.cards()) k.live = null;
        return o;
    }

    /** Until an echo's repeats, or a room, are 40 dB down. */
    private static long lead(@NonNull AudioFxCard k) {
        if (AudioFxTypes.ECHO.equals(k.id)) {
            double again = Math.min(0.95, most(k, "feedback"));
            return again < 0.01 ? 5000 : Math.min(45_000, (long) (k.get("delayMs") * (1 + Math.ceil(Math.log(0.01) / Math.log(again)))));
        }
        return AudioFxTypes.REVERB.equals(k.id) && most(k, "roomSize") > 0.7 ? 10_000 : 5000;
    }

    private static float most(@NonNull AudioFxCard k, @NonNull String knob) {
        float m = k.hasKeys() ? 0 : k.get(knob);
        for (long t : k.keyTimes()) m = Math.max(m, k.getAt(knob, t));
        return m;
    }

    /** The recording's first moment that is heard: before it the cards have heard nothing. */
    long beginMs() { return inMs; }

    /** All of it, ready for the recording's samples from {@code fromMs} on. */
    @NonNull
    List<AudioProcessor> chain(int rate, int channels, double fromMs) throws AudioProcessor.UnhandledAudioFormatException {
        List<AudioProcessor> l = new ArrayList<>();
        if (clean != null) {
            CleanPatchProcessor p = new CleanPatchProcessor();
            p.setCards(clean);
            p.setStartMs(fromMs);
            l.add(p);
        }
        if (voice) l.add(FxChain.createVoiceChain(rate));
        if (cards != null && cards.hasActive()) {
            AudioFxCardChain p = new AudioFxCardChain(cards);
            p.setSourceRate(speed);
            p.setStartMs(Math.round((fromMs - inMs) / speed));
            l.add(p);
        }
        AudioProcessor.AudioFormat f = new AudioProcessor.AudioFormat(rate, channels, C.ENCODING_PCM_16BIT);
        for (AudioProcessor p : l) {
            p.configure(f);
            p.flush();
        }
        return l;
    }

    @NonNull
    static String hash(@NonNull String s) {
        try {
            StringBuilder b = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8))) b.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
            return b.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
