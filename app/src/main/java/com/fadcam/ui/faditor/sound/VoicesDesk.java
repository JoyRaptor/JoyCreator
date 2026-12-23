package com.fadcam.ui.faditor.sound;

import android.app.Activity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.audio.fx.VoiceTurns;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptParagraphs;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.ui.faditor.undo.EditActions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Two voices (W1-P014, pick F3): one card on every piece of a recording that brings its quiet moments up and gives each
 * named person a volume. The sound is listened to once; after other names or another sound the card is measured again.
 */
final class VoicesDesk {

    private final Activity a;
    private final SoundDesk.Host host;
    private final VoicesPanel panel;
    /** What was measured, by {@link #sign}. */
    private final Map<Integer, List<VoiceTurns.Turn>> known = new HashMap<>();
    private final Set<Integer> asked = new HashSet<>(), unreadable = new HashSet<>();
    @Nullable private AudioClip voice;
    private boolean open;
    /** The cards as they were when a slider was taken hold of. */
    @Nullable private Map<AudioClip, AudioFxStack> held;

    VoicesDesk(@NonNull Activity a, @NonNull SoundDesk.Host host, @NonNull Runnable close, @NonNull Runnable locked) {
        this.a = a;
        this.host = host;
        panel = new VoicesPanel(a, new VoicesPanel.Actions() {
            @Override public void even(boolean on) {
                if (isLocked()) { locked.run(); show(); return; }
                hold();
                change(c -> c.set("even", on ? 1 : 0));
                letGo(a.getString(R.string.sound_voices_even));
            }
            @Override public boolean take() {
                if (isLocked()) { locked.run(); return false; }
                hold();
                return true;
            }
            @Override public void volume(@NonNull String who, float db) { change(c -> c.setOwn(who, db)); }
            @Override public void letGo(@NonNull String who) { VoicesDesk.this.letGo(a.getString(R.string.sound_voices_step, who)); }
            @Override public void words() {
                Transcript t = voice == null ? null : voice.getTranscript();
                if (t != null && !t.words.isEmpty()) { host.askWho(t, 0, t.words.size() - 1); return; }
                close.run();
                host.openWords();
            }
            @Override public void close() { close.run(); }
        });
    }

    @NonNull VoicesPanel panel() { return panel; }

    boolean isOpen() { return open; }

    void open(@NonNull AudioClip of) {
        voice = of;
        open = true;
        show();
        ensure(pieces(), this::show);
    }

    void close() { open = false; }

    // ── the card ──

    @Nullable
    static AudioFxCard card(@NonNull AudioClip c) {
        AudioFxStack s = c.getAudioFx();
        if (s != null) for (AudioFxCard k : s.cards()) if (AudioFxTypes.VOICES.equals(k.id)) return k;
        return null;
    }

    @NonNull
    private List<AudioClip> all() {
        Timeline tl = host.timeline();
        return tl == null ? Collections.emptyList() : tl.getAudioClips();
    }

    @NonNull
    private List<AudioClip> pieces() { return voice == null ? Collections.emptyList() : SoundWords.pieces(all(), voice); }

    private boolean isLocked() {
        for (AudioClip c : pieces()) if (c.isLocked()) return true;
        return false;
    }

    private void hold() {
        held = new HashMap<>();
        for (AudioClip c : pieces()) held.put(c, c.getOrCreateAudioFx().copy());
    }

    /** Heard at once, on every piece of the recording. */
    private void change(@NonNull Consumer<AudioFxCard> how) {
        List<AudioClip> pieces = pieces();
        for (AudioClip c : pieces) {
            AudioFxCard k = card(c);
            if (k == null) k = c.getOrCreateAudioFx().add(AudioFxTypes.VOICES);
            k.enabled = true;
            measured(c, k);
            how.accept(k);
        }
        host.cardsChanged(pieces);
    }

    /** One step for all of it; a card that does nothing goes. */
    private void letGo(@NonNull String step) {
        Map<AudioClip, AudioFxStack> before = held, after = new HashMap<>();
        held = null;
        if (before == null) return;
        boolean other = false;
        for (Map.Entry<AudioClip, AudioFxStack> e : before.entrySet()) {
            AudioFxStack s = e.getKey().getOrCreateAudioFx();
            AudioFxCard k = card(e.getKey());
            if (k != null && k.get("even") < 0.5f && k.own().isEmpty()) s.remove(s.cards().indexOf(k));
            after.put(e.getKey(), s.copy());
            other |= !s.cards().equals(e.getValue().cards());
        }
        show();
        if (!other) return;
        host.record(new EditActions.LambdaAction(step, () -> put(after), () -> put(before)));
    }

    private void put(@NonNull Map<AudioClip, AudioFxStack> stacks) {
        for (Map.Entry<AudioClip, AudioFxStack> e : stacks.entrySet()) e.getKey().getOrCreateAudioFx().copyFrom(e.getValue());
        host.cardsChanged(new ArrayList<>(stacks.keySet()));
        check();
    }

    // ── listening ──

    /** Who has which part of the recording, in its own time; empty when nobody has a name. */
    @NonNull
    static List<VoiceTurns.Turn> people(@NonNull List<AudioClip> all, @NonNull AudioClip c) {
        Transcript t = c.getTranscript();
        List<VoiceTurns.Turn> out = new ArrayList<>();
        if (t == null || t.words.isEmpty()) return out;
        List<AudioClip> pieces = SoundWords.pieces(all, c);
        TranscriptParagraphs p = TranscriptParagraphs.of(t);
        boolean any = false;
        for (int i = 0; i < p.paragraphCount(); i++) {
            String who = SoundWords.speaker(pieces, i);
            any |= who != null;
            int first = p.paragraphs.get(i)[0], last = p.paragraphs.get(i)[1];
            long from = first == 0 ? 0 : between(t, first), to = last + 1 >= t.words.size() ? Long.MAX_VALUE : between(t, last + 1);
            VoiceTurns.Turn l = out.isEmpty() ? null : out.get(out.size() - 1);
            if (l != null && Objects.equals(l.who, who)) out.set(out.size() - 1, new VoiceTurns.Turn(l.from, to, 0, who));
            else out.add(new VoiceTurns.Turn(from, to, 0, who));
        }
        return any ? out : new ArrayList<>();
    }

    /** Half way between word {@code i} and the one before it. */
    private static long between(@NonNull Transcript t, int i) {
        TranscriptWord a = t.words.get(i - 1), b = t.words.get(i);
        return (a.endMs + b.startMs) / 2;
    }

    /** What a clip's turns are measured from. */
    private int sign(@NonNull AudioClip c) { return Objects.hash(String.valueOf(c.getSourceUri()), people(all(), c)); }

    @Nullable
    private List<VoiceTurns.Turn> turns(@NonNull AudioClip c) {
        int s = sign(c);
        AudioFxCard k = card(c);
        return k != null && k.turns != null && k.turnsOf == s ? k.turns : known.get(s);
    }

    private void measured(@NonNull AudioClip c, @NonNull AudioFxCard k) {
        List<VoiceTurns.Turn> t = turns(c);
        if (t == null) return;
        k.turns = t;
        k.turnsOf = sign(c);
    }

    /** Listens to what was not listened to yet, one after the other, then goes on. */
    private void ensure(@NonNull List<AudioClip> clips, @NonNull Runnable then) {
        for (AudioClip c : clips) {
            int s = sign(c);
            if (turns(c) != null || unreadable.contains(s)) continue;
            if (!asked.add(s)) return;   // whoever asked first goes on, and looks at everything again
            host.turns(c, people(all(), c), t -> {
                asked.remove(s);
                known.put(s, t);
                ensure(clips, then);
                check();
            }, () -> {
                asked.remove(s);
                unreadable.add(s);
                ensure(clips, then);
            });
            return;
        }
        then.run();
    }

    /** After an edit: a card whose sound or names are others now is measured again. It is no step of its own. */
    void check() {
        List<AudioClip> old = new ArrayList<>();
        for (AudioClip c : all()) {
            AudioFxCard k = card(c);
            if (k != null && (k.turns == null || k.turnsOf != sign(c)) && !unreadable.contains(sign(c))) old.add(c);
        }
        if (open && held == null) show();
        if (old.isEmpty()) return;
        ensure(old, () -> {
            List<AudioClip> other = new ArrayList<>();
            for (AudioClip c : old) {
                AudioFxCard k = all().contains(c) ? card(c) : null;
                if (k == null || k.turnsOf == sign(c) && k.turns != null || turns(c) == null) continue;
                measured(c, k);
                other.add(c);
            }
            if (!other.isEmpty()) host.cardsChanged(other);
        });
    }

    private void show() {
        List<AudioClip> pieces = pieces();
        if (!open || pieces.isEmpty()) return;
        AudioClip c = pieces.contains(voice) ? voice : pieces.get(0);
        List<VoiceTurns.Turn> t = turns(c);
        AudioFxCard k = card(c);
        List<String> names = new ArrayList<>();
        for (VoiceTurns.Turn p : people(all(), c)) if (p.who != null && !names.contains(p.who)) names.add(p.who);
        panel.show(t, unreadable.contains(sign(c)), k != null && k.enabled && k.get("even") >= 0.5f, names,
                k == null || !k.enabled ? Collections.emptyMap() : k.own(), c.hasTranscript());
    }

    // ── names ──

    /** The words of every piece of the recording that {@code t} belongs to: a name is put on all of them. */
    @NonNull
    static List<Transcript> transcripts(@NonNull List<AudioClip> all, @NonNull Transcript t) {
        List<Transcript> out = new ArrayList<>();
        out.add(t);
        for (AudioClip c : all) {
            if (c.getTranscript() != t) continue;
            for (AudioClip p : SoundWords.pieces(all, c)) {
                Transcript o = p.getTranscript();
                if (o != null && !out.contains(o) && o.words.size() == t.words.size()) out.add(o);
            }
            break;
        }
        return out;
    }
}
