package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A clip's ORDERED list of audio effect cards: the audio twin of the visual {@code FxStack}, same
 * methods, same JSON ({@code {"cards":[...],"nextSlot":N}}). Lives on audio clips AND video clips
 * (spine and picture-in-picture), because video has sound.
 *
 * <p><b>Order is meaning.</b> The first card hears the clip first: echo then reverb puts the
 * echoes in the room; reverb then echo repeats the room. {@code AudioFxChainFactory} runs them in
 * exactly this order, in preview and export alike.</p>
 *
 * <p><b>The drawer's API</b> (every option A-G calls the same five things, then records undo by
 * snapshotting with {@link #copy()} and restoring with {@link #copyFrom}):</p>
 * <ul>
 *   <li>add: {@link #add(String)} ({@link AudioFxTypes#ECHO}, {@link AudioFxTypes#REVERB})</li>
 *   <li>reorder: {@link #move(int, int)}</li>
 *   <li>remove: {@link #remove(int)}</li>
 *   <li>bypass: {@link #setEnabled(int, boolean)}</li>
 *   <li>knobs: {@link #setParam(int, String, float)}</li>
 * </ul>
 * then tells the live preview with {@code AudioFxChainFactory.refreshLaneChain} (audio lanes),
 * {@code MasterPlaybackEngine.refreshAudioFx()} (spine) or a player rebuild (PiP).
 *
 * <p>An empty stack is never written to the project file, so a project with no audio effects
 * stays byte-identical.</p>
 */
public final class AudioFxStack {

    @NonNull private final List<AudioFxCard> cards = new ArrayList<>();

    /** Next slot to hand out. Monotonic and persisted: a slot is never reused. */
    private int nextSlot = 0;

    // ── The list ────────────────────────────────────────────────────────────

    /** The cards, first-heard first. Read-only: change them through the methods below. */
    @NonNull
    public List<AudioFxCard> cards() { return Collections.unmodifiableList(cards); }

    public int size() { return cards.size(); }

    public boolean isEmpty() { return cards.isEmpty(); }

    @Nullable
    public AudioFxCard get(int index) {
        return index < 0 || index >= cards.size() ? null : cards.get(index);
    }

    /** True when at least one card would change the sound: switched on and of a known type. */
    public boolean hasActive() {
        for (AudioFxCard c : cards) if (c.enabled && c.type() != null) return true;
        return false;
    }

    /**
     * These cards for the chain of a clip that begins at {@code inMs} of its recording and plays it at {@code speed}:
     * stretches and the turns people take are put on the clip's own clock. The same stack when no card has any.
     */
    @NonNull
    AudioFxStack onClip(long inMs, float speed) {
        boolean any = false;
        for (AudioFxCard c : cards) any |= c.hasStretch() || AudioFxTypes.VOICES.equals(c.id);
        if (!any) return this;
        AudioFxStack s = copy();
        for (AudioFxCard c : s.cards) {
            if (AudioFxTypes.VOICES.equals(c.id)) VoiceTurns.curve(c, inMs, speed);
            c.heardFrom = com.fadcam.ui.faditor.model.SpeedSpan.editorRound(speed, c.stretchFrom() - inMs);
            c.heardTo = com.fadcam.ui.faditor.model.SpeedSpan.editorRound(speed, c.stretchTo() - inMs);
        }
        return s;
    }

    /** Append a card of {@code typeId} with default knobs, on a fresh slot. */
    @NonNull
    public AudioFxCard add(@NonNull String typeId) {
        AudioFxCard c = new AudioFxCard(typeId, nextSlot++);
        cards.add(c);
        return c;
    }

    @Nullable
    public AudioFxCard remove(int index) {
        if (index < 0 || index >= cards.size()) return null;
        return cards.remove(index);
    }

    /** Move a card from one place in the order to another. Touches nothing but order. */
    public void move(int from, int to) {
        if (from < 0 || from >= cards.size() || to < 0 || to >= cards.size() || from == to) return;
        cards.add(to, cards.remove(from));
    }

    /** Copy a card, knobs and switch, onto a new slot directly after the original. */
    @Nullable
    public AudioFxCard duplicate(int index) {
        if (index < 0 || index >= cards.size()) return null;
        AudioFxCard c = cards.get(index).copyAs(nextSlot++);
        cards.add(index + 1, c);
        return c;
    }

    /** Switch a card on or off (off = bypass). */
    public void setEnabled(int index, boolean enabled) {
        AudioFxCard c = get(index);
        if (c != null) c.enabled = enabled;
    }

    /** Set one knob on one card, clamped into its range. */
    public void setParam(int index, @NonNull String name, float value) {
        AudioFxCard c = get(index);
        if (c != null) c.set(name, value);
    }

    /** The clip's front moved: every card's keys keep their place on the sound (EQ-1b). */
    public void moveKeys(long byMs) { for (AudioFxCard c : cards) c.moveKeys(byMs); }

    /** The clip's speed changed: every card's keys stay on their sound ({@link AudioFxCard#retimeKeys}). */
    public void retimeKeys(double ratio) { for (AudioFxCard c : cards) c.retimeKeys(ratio); }

    /** Put another stack's keys onto the same cards here (a trim being dragged reads from where it began). */
    public void takeKeys(@NonNull AudioFxStack from) {
        for (int i = 0; i < cards.size(); i++) for (AudioFxCard f : from.cards) {
            if (f.slot != cards.get(i).slot || !f.id.equals(cards.get(i).id)) continue;
            cards.get(i).copyKeys(f);
        }
    }

    public boolean hasKeys() {
        for (AudioFxCard c : cards) if (c.hasKeys()) return true;
        return false;
    }

    /** The cards' type ids in order: what decides whether a live chain can be re-tuned in place. */
    @NonNull
    String shape() {
        StringBuilder b = new StringBuilder();
        for (AudioFxCard c : cards) b.append(c.id).append('#').append(c.slot).append(';');
        return b.toString();
    }

    // ── Serialization ───────────────────────────────────────────────────────

    @NonNull
    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        JsonArray arr = new JsonArray();
        for (AudioFxCard c : cards) arr.add(c.toJson());
        o.add("cards", arr);
        o.addProperty("nextSlot", nextSlot);
        return o;
    }

    /** Never null and never throws: a broken entry is dropped, never the project load. */
    @NonNull
    public static AudioFxStack fromJson(@Nullable JsonObject o) {
        AudioFxStack s = new AudioFxStack();
        if (o == null) return s;
        try {
            if (o.has("cards") && o.get("cards").isJsonArray()) {
                JsonArray arr = o.getAsJsonArray("cards");
                for (int i = 0; i < arr.size(); i++) {
                    if (!arr.get(i).isJsonObject()) continue;
                    AudioFxCard c = AudioFxCard.fromJson(arr.get(i).getAsJsonObject());
                    if (c != null) s.cards.add(c);
                }
            }
            if (o.has("nextSlot")) s.nextSlot = o.get("nextSlot").getAsInt();
        } catch (RuntimeException ignored) {
            // Keep what parsed.
        }
        for (AudioFxCard c : s.cards) s.nextSlot = Math.max(s.nextSlot, c.slot + 1);
        return s;
    }

    /** Deep copy: a split or duplicated clip gets its own cards, never shared ones. */
    @NonNull
    public AudioFxStack copy() {
        AudioFxStack s = new AudioFxStack();
        s.copyFrom(this);
        return s;
    }

    /** Become {@code other} in place (undo restores into the object the UI already holds). */
    public void copyFrom(@NonNull AudioFxStack other) {
        if (other == this) return;
        cards.clear();
        for (AudioFxCard c : other.cards) cards.add(c.copy());
        nextSlot = other.nextSlot;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AudioFxStack)) return false;
        AudioFxStack s = (AudioFxStack) o;
        return nextSlot == s.nextSlot && cards.equals(s.cards);
    }

    @Override
    public int hashCode() { return 31 * cards.hashCode() + nextSlot; }
}
