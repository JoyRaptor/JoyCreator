package com.fadcam.ui.faditor.tools.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.audio.BakedAudioCache;
import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;

import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.tools.AudioDrawerTabs;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * AUD-1: the sound drawer's Effects tab (owner's picks B1, C1, G1).
 *
 * <p>Top to bottom, the way the sound is heard: the clean-up card (a processed copy), the voice
 * clean-up card (the live voice chain), then the live effect cards in the person's order. Below
 * them "+ Add effect" opens the picker. A clip with nothing on it shows the picker straight away
 * (the owner's empty-state rule). The header's "Hear dry" button plays the clip with every card
 * off while it is held; nothing is changed or saved.</p>
 */
public final class SoundEffectsTab {

    /** What the editor supplies on top of the drawer's usual host. */
    /**
     * What the card list needs from its owner: one undo step per change, push the stack to the
     * players, mark the work changed. A clip's Host is one; a sound group's drawer section is another.
     */
    public interface CardHost {
        void recordUndo(@NonNull String label, @NonNull Runnable redo, @NonNull Runnable undo);
        void refreshCards();
        void onChanged();
    }

    /** The effect stack a card list edits: a clip's own, or a sound group's. */
    public interface StackRef { @NonNull AudioFxStack getOrCreateAudioFx(); }

    public interface Host extends AudioDrawerTabs.Host, CardHost {
        /** Push this clip's card stack to its live player (no rebuild). */
        void refreshCards();
        /** Run Studio Voice on this clip (it shows its own progress and records its own undo). */
        void runStudioVoice();
        /** While held: play this clip with every card off. Nothing is saved. */
        void hearDry(boolean dry);
        @NonNull File projectDir();
        @NonNull BakedAudioCache cache();
        /**
         * AUD-1c: the clip's clean-up copy was made, switched, reverted or undone: the players that read the clip's
         * sound from its media source pick it up. Sound clips are rebuilt by {@link #onVoiceFxChanged()} already.
         */
        default void onCleanSoundChanged() { onVoiceFxChanged(); }
        /** VOX-3b: stop the timeline playing, so a clean-up preview is heard alone. */
        default void stopPlayback() {}
        /** Whether the timeline is playing: a preview steps aside for it. */
        default boolean isPlaying() { return false; }
        /** The clip's film is known to have no sound track: no cleaning is offered. */
        default boolean noSound() { return false; }
    }

    /** Clips with a clean-up being made, and how far along it is (-1 = no figure yet). */
    private static final Map<String, Float> BAKING = new HashMap<>();
    /** When each clean-up's work was first seen moving, for the time left on its card (VOX-3a). */
    private static final Map<String, Long> BAKING_SINCE = new HashMap<>();
    /** Cards folded shut (how the card looks, not an edit, so not saved; resets after an undo). */
    private static final java.util.Set<AudioFxCard> FOLDED =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    /** The name of the clean-up being made on each clip. */
    private static final Map<String, String> BAKING_NAME = new HashMap<>();
    /** What stops each clip's clean-up, and no other clip's. */
    private static final Map<String, BakedAudioCache.Ticket> BAKING_TICKET = new HashMap<>();

    private SoundEffectsTab() {}

    /** The clock the cards' keys are set on: the sound's own, which the preview and the film read them on. */
    @NonNull
    static CardKeys.Time clock(@NonNull AudioParams clip, @NonNull Host host, @NonNull java.util.List<Runnable> ticks) {
        return new CardKeys.Time() {
            @Override public long now() { return host.playheadMs() - host.soundFromMs(clip); }
            @Override public void go(long clipMs) { host.seekTo(host.soundFromMs(clip) + clipMs); }
            @Override public long lengthMs() { return clip.getTrimmedDurationMs(); }
            @Override public void follow(@NonNull Runnable r) { ticks.add(r); }
        };
    }

    @NonNull
    public static View build(@NonNull Context ctx, @NonNull AudioParams clip, @NonNull Host host) {
        // A video clip or picture-in-picture has the same cards, voice clean-up and clean-up copies (AUD-1c);
        // only a picture clip has no sound to clean.
        final CleanUpTarget cleanUp = CleanUpTarget.of(clip);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(ctx, 8);
        root.setPadding(pad, dp(ctx, 4), pad, dp(ctx, 8));
        final Runnable[] fill = new Runnable[1];
        final String[] shown = {""};
        final java.util.List<Runnable> ticks = new java.util.ArrayList<>();
        final CardKeys.Time time = clock(clip, host, ticks);
        // VOX-3b: leaving the Effects tab (or the drawer) ends a preview: it stops playing and its files go
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) { }
            @Override public void onViewDetachedFromWindow(@NonNull View v) { CleanUpPreview.end(); }
        });
        fill[0] = () -> {
            root.removeAllViews();
            ticks.clear();
            shown[0] = signature(clip, host);
            root.addView(header(ctx, host));
            // VOX-3b: a clean-up being previewed sits on top, with Before / After, Cancel and Apply
            final CleanUpPreview pv = CleanUpPreview.forClip(clip.getId());
            if (pv != null && cleanUp != null) {
                root.addView(pv.panel(ctx, () -> CleanUpPreview.start(ctx, clip, cleanUp, host, pv.chain, pv.name, fill[0]), () -> {
                    startBake(ctx, clip, cleanUp, host, fill, pv.chain, pv.name);
                    fill[0].run();
                }, fill[0]));
            }
            boolean hasCleanUp = cleanUp != null && (cleanUp.hasCard() || BAKING.containsKey(clip.getId()));
            AudioFxStack fx = clip.getAudioFx();
            int cards = fx == null ? 0 : fx.size();
            if (SoundEffectCatalog.showPickerOnly(hasCleanUp, clip.isVoiceFxEnabled(), cards)) {
                if (pv == null) root.addView(ObjectDrawer.Kit.note(ctx, ctx.getString(R.string.aud1_fx_empty)));
                root.addView(picker(ctx, clip, host, fill));
                root.addView(AudioDrawerTabs.fxTab(ctx, host, null));   // beat link + compressor meter, kept
                return;
            }
            if (hasCleanUp) root.addView(cleanUpCard(ctx, clip, cleanUp, host, fill));
            if (clip.isVoiceFxEnabled()) root.addView(voiceCard(ctx, clip, host, fill));
            for (int i = 0; i < cards; i++) if (inPiece(clip, fx.get(i))) root.addView(liveCard(ctx, clip::getOrCreateAudioFx, host, fill, i, cards, time));
            LinearLayout pickerHolder = new LinearLayout(ctx);
            pickerHolder.setOrientation(LinearLayout.VERTICAL);
            TextView add = ObjectDrawer.Kit.chip(ctx, ctx.getString(R.string.aud1_fx_add));
            add.setTooltipText(ctx.getString(R.string.aud1_fx_add_hover));
            add.setContentDescription(ctx.getString(R.string.aud1_fx_add_hover));
            add.setOnClickListener(v -> {
                if (pickerHolder.getChildCount() > 0) {
                    pickerHolder.removeAllViews();
                } else {
                    pickerHolder.addView(picker(ctx, clip, host, fill));
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(ctx, 8);
            root.addView(add, lp);
            root.addView(pickerHolder);
            // The old Effects tab's beat link and compressor meter stay (its voice switch is now
            // the Voice clean-up card above).
            root.addView(AudioDrawerTabs.fxTab(ctx, host, null));
        };
        fill[0].run();
        // Undo, redo and a finished clean-up change the clip behind this tab: the drawer's tick
        // redraws only when something it shows actually changed.
        root.setTag(R.id.faditor_tag_row_refresh, (Runnable) () -> {
            if (!signature(clip, host).equals(shown[0])) fill[0].run();
            else for (Runnable r : ticks) r.run();   // EQ-1b: what follows the playhead
        });
        return root;
    }

    /** W1-P014: a card on a stretch belongs to the piece that plays it, though a cut leaves it with both. */
    private static boolean inPiece(@NonNull AudioParams clip, @NonNull AudioFxCard c) {
        return !c.hasStretch() || !(clip instanceof com.fadcam.ui.faditor.model.AudioClip)
                || com.fadcam.ui.faditor.sound.StretchEdit.heard((com.fadcam.ui.faditor.model.AudioClip) clip, c) != null;
    }

    /** Everything the tab draws, as text, so the tick can tell when to redraw. */
    private static String signature(@NonNull AudioParams clip, @NonNull Host host) {
        AudioFxStack fx = clip.getAudioFx();
        Float baking = BAKING.get(clip.getId());
        CleanUpTarget cleanUp = CleanUpTarget.of(clip);
        return (fx == null ? "-" : cardsShown(fx)) + "|" + clip.isVoiceFxEnabled() + "|"
                + (cleanUp == null ? "" : java.util.Arrays.toString((String[]) cleanUp.snapshot()))
                + "|" + (baking != null) + host.noSound();   // the card's bar moves by itself
    }

    /** The cards as text; an EQ's own graph follows its points itself, so they are left out (no redraw under a finger). */
    static String cardsShown(@NonNull AudioFxStack fx) {
        StringBuilder b = new StringBuilder();
        for (AudioFxCard c : fx.cards())
            b.append(AudioFxTypes.EQ.equals(c.id) ? c.id + c.slot + c.enabled + c.get("linear") : c.toJson().toString()).append(';');
        return b.toString();
    }

    // ── header: the Hear dry hold button (G1) ────────────────────────────────────────────

    @SuppressLint("ClickableViewAccessibility")
    @NonNull
    private static View header(@NonNull Context ctx, @NonNull Host host) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ObjectDrawer.Kit.sectionLabel(ctx, ctx.getString(R.string.aud1_fx_title));
        row.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView dry = ObjectDrawer.Kit.chip(ctx, ctx.getString(R.string.aud1_fx_dry));
        dry.setTooltipText(ctx.getString(R.string.aud1_fx_dry_hover));
        dry.setContentDescription(ctx.getString(R.string.aud1_fx_dry_hover));
        dry.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    ObjectDrawer.Kit.setChipOn(dry, true);
                    host.hearDry(true);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    ObjectDrawer.Kit.setChipOn(dry, false);
                    host.hearDry(false);
                    return true;
                default:
                    return true;
            }
        });
        // TalkBack and keyboards cannot hold: a click plays dry for two seconds.
        // (Touch never reaches this: the touch listener above takes every finger event.)
        dry.setOnClickListener(v -> {
            ObjectDrawer.Kit.setChipOn(dry, true);
            host.hearDry(true);
            v.postDelayed(() -> {
                ObjectDrawer.Kit.setChipOn(dry, false);
                host.hearDry(false);
            }, 2000);
        });
        row.addView(dry);
        return row;
    }

    // ── the picker (C1) ───────────────────────────────────────────────────────────────────

    @NonNull
    private static View picker(@NonNull Context ctx, @NonNull AudioParams clip, @NonNull Host host,
                               @NonNull Runnable[] fill) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        boolean silent = host.noSound();
        for (SoundEffectCatalog.Family f : SoundEffectCatalog.Family.values()) {
            if (silent && f == SoundEffectCatalog.Family.OLDER) continue;   // cleaning, all of it
            TextView label = ObjectDrawer.Kit.sectionLabel(ctx, familyName(ctx, f));
            label.setPadding(0, dp(ctx, 10), 0, dp(ctx, 4));
            col.addView(label);
            if (silent && f == SoundEffectCatalog.Family.CLEAN_UP) {
                col.addView(ObjectDrawer.Kit.note(ctx, ctx.getString(R.string.sound_none_in_clip)));
                continue;
            }
            // VOX-1: rows wrap, so no clean-up button hides past the drawer's edge on an upright phone.
            ChipFlow chips = new ChipFlow(ctx, dp(ctx, 6));
            for (SoundEffectCatalog.Entry e : SoundEffectCatalog.family(f)) {
                if (SoundEffectCatalog.STEP_BACK.equals(e.ref) && !(clip instanceof com.fadcam.ui.faditor.model.AudioClip)) continue;
                String name = entryName(ctx, e.key);
                TextView chip = ObjectDrawer.Kit.chip(ctx, e.available() ? SoundIcon.label(ctx, e.key, name)
                        : ctx.getString(R.string.aud1_fx_coming_chip, name));
                if (!e.available()) chip.setAlpha(0.45f);
                boolean explained = e.available() && explainer(e.key) != null;
                String hover = !e.available() ? ctx.getString(R.string.aud1_fx_coming_toast, name)
                        : explained ? ctx.getString(R.string.vox1_hold_hint, entryHover(ctx, e.key))
                        : entryHover(ctx, e.key);
                chip.setTooltipText(hover);
                chip.setContentDescription(name + ". " + hover);
                chip.setOnClickListener(v -> pick(ctx, clip, host, fill, e));
                // VOX-1: hold for what it does, when to use it, what it can't fix and what it runs.
                if (explained) chip.setOnLongClickListener(v -> { explain(ctx, e.key); return true; });
                chips.addView(chip, ObjectDrawer.Kit.chipLp(ctx));
            }
            col.addView(chips);
        }
        return col;
    }

    private static void pick(@NonNull Context ctx, @NonNull AudioParams clip, @NonNull Host host,
                             @NonNull Runnable[] fill, @NonNull SoundEffectCatalog.Entry e) {
        String name = entryName(ctx, e.key);
        switch (e.kind) {
            case COMING:
                JoyToast.makeText(ctx, ctx.getString(R.string.aud1_fx_coming_toast, name),
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            case VOICE:
                if (clip.isVoiceFxEnabled()) return;
                setVoice(ctx, clip, host, true);
                fill[0].run();
                return;
            case LIVE:
                changeStack(ctx, clip::getOrCreateAudioFx, host, ctx.getString(R.string.aud1_fx_undo_add, name),
                        s -> s.add(e.ref));
                fill[0].run();
                return;
            case BAKE:
                CleanUpTarget target = CleanUpTarget.of(clip);
                if (target == null) {   // a picture clip: no sound to clean
                    JoyToast.makeText(ctx, ctx.getString(R.string.aud1_fx_cleanup_no_sound, name),
                            android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean baking = BAKING.containsKey(clip.getId()) || AudioDrawerTabs.isBaking(clip.getId());
                if (!SoundEffectCatalog.canStartCleanUp(target.hasCard(), baking)) {
                    JoyToast.makeText(ctx, ctx.getString(R.string.aud1_fx_one_cleanup),
                            android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                if (SoundEffectCatalog.STUDIO_VOICE.equals(e.ref)) {
                    host.runStudioVoice();
                } else if (CleanUpPreview.handles(e.ref)) {
                    // VOX-3b: hear about 5 s first; Apply in the preview runs the whole clip
                    CleanUpPreview.start(ctx, clip, target, host, e.ref, name, fill[0]);
                    return;
                } else {
                    startBake(ctx, clip, target, host, fill, e.ref, name);
                }
                fill[0].run();
                return;
            default:
        }
    }

    // ── the clean-up card (B1) ────────────────────────────────────────────────────────────

    @NonNull
    private static View cleanUpCard(@NonNull Context ctx, @NonNull AudioParams clip, @NonNull CleanUpTarget t,
                                    @NonNull Host host, @NonNull Runnable[] fill) {
        Float baking = BAKING.get(clip.getId());
        String name = baking != null ? BAKING_NAME.get(clip.getId())
                : t.kind() != null ? t.kind() : ctx.getString(R.string.aud1_fx_cleanup_generic);
        LinearLayout card = cardFrame(ctx);
        LinearLayout head = cardHead(ctx);
        String key = keyForName(ctx, name);
        head.addView(iconTile(ctx, key == null ? "voice_all" : key, baking != null || t.isOn()));
        TextView title = cardTitle(ctx, name == null ? ctx.getString(R.string.aud1_fx_cleanup_generic) : name);
        head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        explainOnHold(ctx, title, key);
        if (baking != null) {
            // VOX-3a: its own progress on the card, with the time left, and a way to stop it
            if (key != null && CleanUpPreview.handles(SoundEffectCatalog.byKey(key).ref)) {
                head.addView(removeButton(ctx, ctx.getString(R.string.vox3_stop_hover), () -> {
                    BakedAudioCache.Ticket ticket = BAKING_TICKET.get(clip.getId());
                    if (ticket != null) ticket.cancel();
                }));
            }
            card.addView(head);
            String id = clip.getId();
            card.addView(new BakeBar(ctx, () -> BAKING.containsKey(id) ? BAKING.get(id) : -1f,
                    () -> BAKING_SINCE.containsKey(id) ? android.os.SystemClock.elapsedRealtime() - BAKING_SINCE.get(id) : 0L));
            return card;
        }
        boolean on = t.isOn();
        head.addView(onBox(ctx, on, ctx.getString(R.string.aud1_fx_cleanup_on_hover), checked -> {
            setCleanUpOn(ctx, t, host, checked);
            fill[0].run();
        }));
        head.addView(removeButton(ctx, ctx.getString(R.string.aud1_fx_cleanup_remove_hover), () -> {
            revertCleanUp(ctx, t, host);
            fill[0].run();
        }));
        card.addView(head);
        com.fadcam.ui.faditor.audio.CleanSpan outgrown = t.outgrown();
        if (outgrown != null) {
            card.addView(cardNote(ctx, ctx.getString(R.string.vox_outgrown)));
            TextView rest = ObjectDrawer.Kit.chip(ctx, ctx.getString(R.string.vox_clean_rest));
            rest.setTooltipText(ctx.getString(R.string.vox_clean_rest_hover));
            rest.setContentDescription(ctx.getString(R.string.vox_clean_rest_hover));
            rest.setOnClickListener(v -> {
                startBake(ctx, clip, t, host, fill, outgrown.chain, name == null ? ctx.getString(R.string.aud1_fx_cleanup_generic) : name);
                fill[0].run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(ctx, 6);
            card.addView(rest, lp);
            return card;
        }
        card.addView(cardNote(ctx, ctx.getString(on ? R.string.aud1_fx_cleanup_note_on
                : R.string.aud1_fx_cleanup_note_off)));
        return card;
    }

    /** One undo step from {@code before} to the clip's state now, then tell the players. */
    private static void recordBake(@NonNull Context ctx, @NonNull CleanUpTarget t, @NonNull Host host,
                                   @NonNull String label, @NonNull Object before) {
        Object after = t.snapshot();
        host.recordUndo(label,
                () -> { t.restore(after); afterSourceSwap(ctx, t, host); },
                () -> { t.restore(before); afterSourceSwap(ctx, t, host); });
        afterSourceSwap(ctx, t, host);
    }

    /** Off plays the original and keeps the processed file; On brings it back. */
    private static void setCleanUpOn(@NonNull Context ctx, @NonNull CleanUpTarget t, @NonNull Host host,
                                     boolean on) {
        if (!on && t.offLosesCopy()) {
            // An old project's bake with no file on record: Off would lose it for good,
            // so Off means Revert here (said by the card's note).
            revertCleanUp(ctx, t, host);
            return;
        }
        Object before = t.snapshot();
        if (!t.setOn(on)) return;
        recordBake(ctx, t, host, ctx.getString(on ? R.string.aud1_fx_undo_cleanup_on
                : R.string.aud1_fx_undo_cleanup_off), before);
    }

    /** x = Revert: the original sound, no clean-up card. The processed file is kept for Undo. */
    private static void revertCleanUp(@NonNull Context ctx, @NonNull CleanUpTarget t, @NonNull Host host) {
        if (!t.hasCard()) return;
        Object before = t.snapshot();
        t.revert();
        recordBake(ctx, t, host, ctx.getString(R.string.lane_b_audio_revert), before);
    }

    private static void startBake(@NonNull Context ctx, @NonNull AudioParams clip, @NonNull CleanUpTarget t,
                                  @NonNull Host host, @NonNull Runnable[] fill, @NonNull String chain,
                                  @NonNull String name) {
        final String id = clip.getId();
        final Handler main = new Handler(Looper.getMainLooper());
        BAKING.put(id, -1f);
        BAKING_SINCE.remove(id);
        BAKING_NAME.put(id, name);
        BakedAudioCache.Request req = new BakedAudioCache.Request(t.original(), t.bakeStartMs(), t.bakeEndMs(), chain);
        BAKING_TICKET.put(id, host.cache().bakeAsync(host.projectDir(), req,
                frac -> main.post(() -> {
                    if (!BAKING.containsKey(id)) return;
                    BAKING.put(id, frac);
                    if (frac > 0f && !BAKING_SINCE.containsKey(id)) BAKING_SINCE.put(id, android.os.SystemClock.elapsedRealtime());
                }),
                (result, error) -> main.post(() -> {
                    BAKING.remove(id);
                    BAKING_SINCE.remove(id);
                    BAKING_NAME.remove(id);
                    BAKING_TICKET.remove(id);
                    if (result == null) {
                        JoyToast.warn(ctx, ctx.getString(R.string.lane_b_audio_bake_failed,
                                error != null ? error : "?"), android.widget.Toast.LENGTH_LONG).show();
                        if (fill[0] != null) fill[0].run();
                        return;
                    }
                    if (t.hasCard() && t.outgrown() == null) return;   // something else cleaned it meanwhile
                    Object before = t.snapshot();
                    t.apply(result.bakedFile, name);
                    recordBake(ctx, t, host, name, before);
                    if (!result.levelled) JoyToast.warn(ctx, ctx.getString(R.string.vox_not_levelled), android.widget.Toast.LENGTH_LONG).show();
                    if (fill[0] != null) fill[0].run();
                })));
    }

    /** Tell the players a source swap happened. Its callers (recordBake, setCleanUpOn, revertCleanUp) record the undo step. */
    private static void afterSourceSwap(@NonNull Context ctx, @NonNull CleanUpTarget t, @NonNull Host host) {
        // No undo here: recordBake, setCleanUpOn and revertCleanUp record the step around this call.
        host.onChanged();
        host.onCleanSoundChanged();   // the preview players hold the old sound until rebuilt
        if (t instanceof CleanUpTarget.ForSound) {
            com.fadcam.ui.faditor.audio.SourceWaveform.refresh(ctx, ((CleanUpTarget.ForSound) t).c, host::onChanged);
        }
    }

    // ── the voice clean-up card ───────────────────────────────────────────────────────────

    @NonNull
    private static View voiceCard(@NonNull Context ctx, @NonNull AudioParams clip, @NonNull Host host,
                                  @NonNull Runnable[] fill) {
        LinearLayout card = cardFrame(ctx);
        LinearLayout head = cardHead(ctx);
        head.addView(iconTile(ctx, "voice_cleanup", true));
        TextView title = cardTitle(ctx, entryName(ctx, "voice_cleanup"));
        head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        explainOnHold(ctx, title, "voice_cleanup");
        head.addView(removeButton(ctx, ctx.getString(R.string.aud1_fx_remove_hover,
                entryName(ctx, "voice_cleanup")), () -> {
            setVoice(ctx, clip, host, false);
            fill[0].run();
        }));
        card.addView(head);
        card.addView(cardNote(ctx, entryHover(ctx, "voice_cleanup")));
        return card;
    }

    private static void setVoice(@NonNull Context ctx, @NonNull AudioParams clip, @NonNull Host host, boolean on) {
        boolean was = clip.isVoiceFxEnabled();
        if (was == on) return;
        clip.setVoiceFxEnabled(on);
        host.recordUndo(ctx.getString(on ? R.string.aud1_fx_undo_voice_on : R.string.aud1_fx_undo_voice_off),
                () -> { clip.setVoiceFxEnabled(on); host.onChanged(); host.onVoiceFxChanged(); },
                () -> { clip.setVoiceFxEnabled(was); host.onChanged(); host.onVoiceFxChanged(); });
        host.onChanged();
        host.onVoiceFxChanged();
    }

    // ── live cards ────────────────────────────────────────────────────────────────────────

    interface StackChange { void apply(@NonNull AudioFxStack s); }

    /** One undo step for a change to the card stack; heard at once. */
    static void changeStack(@NonNull Context ctx, @NonNull StackRef clip, @NonNull CardHost host,
                                    @NonNull String label, @NonNull StackChange change) {
        AudioFxStack stack = clip.getOrCreateAudioFx();
        AudioFxStack before = stack.copy();
        change.apply(stack);
        if (stack.equals(before)) return;
        AudioFxStack after = stack.copy();
        host.recordUndo(label,
                () -> { clip.getOrCreateAudioFx().copyFrom(after); host.refreshCards(); host.onChanged(); },
                () -> { clip.getOrCreateAudioFx().copyFrom(before); host.refreshCards(); host.onChanged(); });
        host.refreshCards();
        host.onChanged();
    }

    @NonNull
    static View liveCard(@NonNull Context ctx, @NonNull StackRef clip, @NonNull CardHost host,
                                 @NonNull Runnable[] fill, int index, int count, @Nullable CardKeys.Time time) {
        AudioFxCard c = clip.getOrCreateAudioFx().get(index);
        AudioFxTypes.Type type = c.type();
        SoundEffectCatalog.Entry entry = SoundEffectCatalog.forCardType(c.id);
        String part = com.fadcam.ui.faditor.sound.StretchEdit.kind(c), key = part != null ? part : entry != null ? entry.key : AudioFxTypes.VOICES.equals(c.id) ? c.id : null;
        String name = key != null ? entryName(ctx, key) : c.id;
        final boolean folded = FOLDED.contains(c);
        LinearLayout card = cardFrame(ctx);
        LinearLayout head = cardHead(ctx);
        TextView caret = smallButton(ctx, folded ? "▸" : "▾",
                ctx.getString(folded ? R.string.aud1_fx_open_hover : R.string.aud1_fx_fold_hover, name));
        caret.setOnClickListener(v -> {
            // Folding is how the card looks, not an edit: no undo step (as with picture cards).
            if (folded) FOLDED.remove(c); else FOLDED.add(c);
            fill[0].run();
        });
        head.addView(caret);
        head.addView(iconTile(ctx, key, c.enabled));
        head.addView(cardTitle(ctx, name), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (count > 1) {
            // GEN-1: carry the card by its handle; what is above feeds what is below
            TextView handle = smallButton(ctx, "drag_indicator", ctx.getString(R.string.gen1_drag_hover, name));
            handle.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(ctx));
            handle.setTextSize(18);
            handle.setTextColor(Studio.INK_FAINT);
            CardDrag.on(handle, card, index, count, ctx.getString(R.string.aud1_fx_up_hover, name),
                    ctx.getString(R.string.aud1_fx_down_hover, name), to -> {
                changeStack(ctx, clip, host, ctx.getString(R.string.aud1_fx_undo_move, name), s -> s.move(index, to));
                fill[0].run();
            });
            head.addView(handle);
        }
        head.addView(onBox(ctx, c.enabled, ctx.getString(R.string.aud1_fx_on_hover, name), checked -> {
            changeStack(ctx, clip, host, ctx.getString(checked ? R.string.aud1_fx_undo_on
                    : R.string.aud1_fx_undo_off, name), s -> s.setEnabled(index, checked));
            fill[0].run();
        }));
        head.addView(removeButton(ctx, ctx.getString(R.string.aud1_fx_remove_hover, name), () -> {
            changeStack(ctx, clip, host, ctx.getString(R.string.aud1_fx_undo_remove, name),
                    s -> s.remove(index));
            fill[0].run();
        }));
        card.addView(head);
        if (part != null) card.addView(cardNote(ctx, ctx.getString(R.string.sound_stretch_note, seconds(c.stretchTo() - c.stretchFrom()))));
        if (com.fadcam.ui.faditor.sound.StretchCards.CLEAN.equals(part)) return card;
        if (AudioFxTypes.STEP_BACK.equals(c.id)) card.addView(cardNote(ctx, ctx.getString(c.curveMs == null ? R.string.sound_steps_back_nobody : R.string.sound_steps_back_note)));
        if (AudioFxTypes.VOICES.equals(c.id)) card.addView(cardNote(ctx, ctx.getString(R.string.sound_voices_note)));
        if (time != null) {   // a group's cards are heard in the export only: nothing to light them
            if (c.live == null) {
                c.live = new com.fadcam.ui.faditor.audio.fx.EqLive();
                host.refreshCards();
            }
            card.addView(new CardLevel(ctx, c.live));
        }
        if (!folded && AudioFxTypes.TONE.equals(c.id)) card.addView(waveRow(ctx, clip, host, fill, index));
        if (!folded && AudioFxTypes.EQ.equals(c.id)) {
            card.addView(EqPanel.build(ctx, clip, host, index, time));
        } else if (!folded && type != null) {
            for (AudioFxTypes.Param p : type.params) if (hasRow(c, p)) card.addView(paramRow(ctx, clip, host, index, p, time));
        }
        // a sound group's cards have no clock of their own, so no keys there
        if (!folded && time != null && CardKeys.canKey(c)) card.addView(CardKeys.row(ctx, clip, host, index, name, time));
        return card;
    }

    @NonNull
    private static String seconds(long ms) { return String.format(java.util.Locale.getDefault(), "%.1f", ms / 1000f); }

    /** A knob with a slider of its own: not a tone's kind of wave, nor the pitch of noise, which has none. */
    private static boolean hasRow(@NonNull AudioFxCard c, @NonNull AudioFxTypes.Param p) {
        return !p.name.equals("wave") && !p.name.equals("bleep") && !p.name.equals("auto") && !p.name.equals("even")
                && !(p.name.equals("hz") && AudioFxTypes.TONE.equals(c.id) && c.get("wave") >= com.fadcam.ui.faditor.audio.fx.ToneProcessor.WHITE);
    }

    /** GEN-1: which wave the Tone card plays. */
    @NonNull
    private static View waveRow(@NonNull Context ctx, @NonNull StackRef clip, @NonNull CardHost host, @NonNull Runnable[] fill, int index) {
        int[] names = {R.string.gen1_sine, R.string.gen1_triangle, R.string.gen1_square, R.string.gen1_saw, R.string.gen1_white, R.string.gen1_pink};
        LinearLayout row = new LinearLayout(ctx);
        AudioFxCard c = clip.getOrCreateAudioFx().get(index);
        int now = c == null ? 0 : Math.round(c.get("wave"));
        for (int w = 0; w < names.length; w++) {
            final int wave = w;
            WaveButton b = new WaveButton(ctx, w);
            b.set(w == now);
            String name = ctx.getString(names[w]);
            b.setTooltipText(name);
            b.setContentDescription(name);
            b.setOnClickListener(v -> {
                changeStack(ctx, clip, host, name, s -> s.setParam(index, "wave", wave));
                fill[0].run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(ctx, 40), 1f);
            lp.setMarginEnd(dp(ctx, 5));
            row.addView(b, lp);
        }
        return row;
    }

    /** Where a value sits on its slider, 0..1: a pitch by ear, the rest evenly. */
    private static float along(@NonNull AudioFxTypes.Param p, float v) {
        return p.ratio ? (float) (Math.log(v / p.min) / Math.log(p.max / p.min)) : (v - p.min) / (p.max - p.min);
    }

    private static float valueAt(@NonNull AudioFxTypes.Param p, float t) {
        return p.ratio ? (float) (p.min * Math.pow(p.max / p.min, t)) : p.min + (p.max - p.min) * t;
    }

    @NonNull
    private static View paramRow(@NonNull Context ctx, @NonNull StackRef clip, @NonNull CardHost host,
                                 int index, @NonNull AudioFxTypes.Param p, @Nullable CardKeys.Time time) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, 40));   // a finger's height: the sliders stood 11 dp apart (Note 9, 12-22)
        String label = paramName(ctx, p.name);
        TextView name = ObjectDrawer.Kit.rowLabel(ctx, label, 64);
        row.addView(name);
        SeekBar bar = new SeekBar(ctx);
        ObjectDrawer.Kit.styleSlider(bar);
        bar.setMax(1000);
        AudioFxCard c = clip.getOrCreateAudioFx().get(index);
        float v0 = time == null ? c.get(p.name) : c.getAt(p.name, time.now());
        bar.setProgress(Math.round(along(p, v0) * 1000f));
        TextView value = ObjectDrawer.Kit.rowLabel(ctx, paramValue(ctx, p.name, v0), 56);
        value.setGravity(Gravity.END);
        bar.setContentDescription(label + " " + value.getText());
        bar.setTooltipText(label);
        final AudioFxStack[] before = new AudioFxStack[1];
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (!fromUser) return;
                float v = valueAt(p, progress / 1000f);
                AudioFxCard live = clip.getOrCreateAudioFx().get(index);
                if (live == null) return;
                if (time == null) live.set(p.name, v); else live.setAt(p.name, v, time.now());
                value.setText(paramValue(ctx, p.name, v));
                s.setContentDescription(label + " " + value.getText());
                host.refreshCards();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {
                before[0] = clip.getOrCreateAudioFx().copy();
            }
            @Override public void onStopTrackingTouch(SeekBar s) {
                AudioFxStack was = before[0];
                before[0] = null;
                AudioFxStack after = clip.getOrCreateAudioFx().copy();
                if (was == null || after.equals(was)) return;
                host.recordUndo(ctx.getString(R.string.aud1_fx_undo_param, label),
                        () -> { clip.getOrCreateAudioFx().copyFrom(after); host.refreshCards(); host.onChanged(); },
                        () -> { clip.getOrCreateAudioFx().copyFrom(was); host.refreshCards(); host.onChanged(); });
                host.onChanged();
            }
        });
        row.addView(bar, new LinearLayout.LayoutParams(0, dp(ctx, 40), 1f));
        row.addView(value);
        if (time != null && p.keyed) time.follow(() -> {   // with keys, the slider travels with the playhead
            AudioFxCard live = clip.getOrCreateAudioFx().get(index);
            if (live == null || !live.hasKeys() || bar.isPressed()) return;
            float v = live.getAt(p.name, time.now());
            int at = Math.round(along(p, v) * 1000f);
            if (at == bar.getProgress()) return;
            bar.setProgress(at);
            value.setText(paramValue(ctx, p.name, v));
        });
        return row;
    }

    // ── small views ───────────────────────────────────────────────────────────────────────

    private interface Checked { void on(boolean checked); }

    @NonNull
    private static View onBox(@NonNull Context ctx, boolean on, @NonNull String hover, @NonNull Checked l) {
        com.google.android.material.checkbox.MaterialCheckBox box = com.fadcam.ui.faditor.SheetKit.tickBox(ctx);
        box.setText(R.string.aud1_fx_on);
        box.setChecked(on);
        box.setTooltipText(hover);
        box.setContentDescription(hover);
        box.setOnCheckedChangeListener((b, checked) -> l.on(checked));
        return box;
    }

    @NonNull
    static View removeButton(@NonNull Context ctx, @NonNull String hover, @NonNull Runnable r) {
        TextView x = smallButton(ctx, "×", hover);
        x.setTextSize(18);
        x.setOnClickListener(v -> r.run());
        return x;
    }

    @NonNull
    private static TextView smallButton(@NonNull Context ctx, @NonNull String glyph, @NonNull String hover) {
        TextView t = new TextView(ctx);
        t.setText(glyph);
        t.setTextColor(Studio.DRAWER_INK);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(ctx, 40));
        t.setMinHeight(dp(ctx, 40));
        t.setTooltipText(hover);
        t.setContentDescription(hover);
        android.util.TypedValue tv = new android.util.TypedValue();
        ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        t.setBackgroundResource(tv.resourceId);
        return t;
    }

    @NonNull
    static LinearLayout cardFrame(@NonNull Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(ctx, 8), dp(ctx, 2), dp(ctx, 4), dp(ctx, 6));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0x14FFFFFF);
        bg.setCornerRadius(dp(ctx, 10));
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 6);
        card.setLayoutParams(lp);
        return card;
    }

    @NonNull
    static LinearLayout cardHead(@NonNull Context ctx) {
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinimumHeight(dp(ctx, 40));
        return head;
    }

    /**
     * An effect's icon on its own small raised tile (VOX-3a): lit in the sound colour while the effect is on, grey
     * while it is off. {@code key}: the picker entry's.
     */
    @NonNull
    static View iconTile(@NonNull Context ctx, @Nullable String key, boolean on) {
        TextView t = new TextView(ctx);
        int art = SoundIcon.of(key);
        if (art != 0) {
            t.setText(SoundIcon.only(ctx, art, 20));
        } else {
            String glyph = key == null ? null : entryIcon(key);
            t.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(ctx));
            t.setText(glyph == null ? "graphic_eq" : glyph);
        }
        t.setTextSize(16);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        t.setTextColor(on ? Studio.ON_GO : Studio.INK_DIM);
        android.graphics.drawable.GradientDrawable bg = on
                ? new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                        new int[]{PairSwitch.mix(ObjectDrawer.Kit.accent(), Studio.INK, 0.35f), ObjectDrawer.Kit.accent()})
                : new android.graphics.drawable.GradientDrawable();
        if (!on) {
            bg.setColor(Studio.RAISED);
            bg.setStroke(Math.max(1, dp(ctx, 1)), Studio.LINE);
        }
        bg.setCornerRadius(dp(ctx, 8));
        t.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, 28), dp(ctx, 28));
        lp.setMarginEnd(dp(ctx, 9));
        t.setLayoutParams(lp);
        return t;
    }

    @NonNull
    static TextView cardTitle(@NonNull Context ctx, @NonNull String s) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextColor(Studio.DRAWER_INK);
        t.setTextSize(13);
        com.fadcam.ui.type.Type.body(t, com.fadcam.ui.type.Type.SEMIBOLD);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    @NonNull
    static TextView cardNote(@NonNull Context ctx, @NonNull String s) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextColor(Studio.DRAWER_LABEL);
        t.setTextSize(11);
        return t;
    }

    // ── words ─────────────────────────────────────────────────────────────────────────────

    @NonNull
    static String familyName(@NonNull Context ctx, @NonNull SoundEffectCatalog.Family f) {
        switch (f) {
            case CLEAN_UP: return ctx.getString(R.string.aud1_family_clean_up);
            case TONE: return ctx.getString(R.string.aud1_family_tone);
            case SPACE: return ctx.getString(R.string.aud1_family_space);
            case OLDER: return ctx.getString(R.string.aud1_family_older);
            case MAKE: return ctx.getString(R.string.gen1_family);
            default: return ctx.getString(R.string.aud1_family_character);
        }
    }

    @NonNull
    public static String entryName(@NonNull Context ctx, @NonNull String key) {
        switch (key) {
            case "voice_all": return ctx.getString(R.string.vox1_all);
            case "voice_noise": return ctx.getString(R.string.vox1_noise);
            case "voice_wind": return ctx.getString(R.string.vox4_wind);
            case "voice_echo": return ctx.getString(R.string.vox2_echo);
            case "voice_room": return ctx.getString(R.string.vox1_room);
            case "voice_mic": return ctx.getString(R.string.vox1_mic);
            case "normalize": return ctx.getString(R.string.vox1_loud);
            case "voice_cleanup": return ctx.getString(R.string.vox1_live);
            case "studio_voice": return ctx.getString(R.string.vox1_old_voice);
            case "reduce_noise": return ctx.getString(R.string.vox1_old_noise);
            case "fix_audio": return ctx.getString(R.string.vox1_old_fix);
            case "eq": return ctx.getString(R.string.aud1_fx_eq);
            case "low_high_cut": return ctx.getString(R.string.aud1_fx_low_high_cut);
            case "compressor": return ctx.getString(R.string.aud1_fx_compressor);
            case "de_ess": return ctx.getString(R.string.aud1_fx_de_ess);
            case "reverb": return ctx.getString(R.string.aud1_fx_reverb);
            case "echo": return ctx.getString(R.string.aud1_fx_echo);
            case "tone": return ctx.getString(R.string.gen1_tone);
            case "step_back": return ctx.getString(R.string.sound_steps_back);
            case "clean": return ctx.getString(R.string.sound_clean);
            case "quiet": return ctx.getString(R.string.sound_quiet);
            case "voices": return ctx.getString(R.string.sound_voices);
            case "bleep": return ctx.getString(R.string.sound_bleep);
            case "pitch": return ctx.getString(R.string.aud1_fx_pitch);
            case "telephone": return ctx.getString(R.string.aud1_fx_telephone);
            case "megaphone": return ctx.getString(R.string.aud1_fx_megaphone);
            case "voice_changer": return ctx.getString(R.string.aud1_fx_voice_changer);
            default: return key;
        }
    }

    /** What the entry does, for its hover label (a "coming" entry says so instead). */
    @NonNull
    static String entryHover(@NonNull Context ctx, @NonNull String key) {
        switch (key) {
            case "voice_all": return ctx.getString(R.string.vox1_all_hover);
            case "voice_noise": return ctx.getString(R.string.vox1_noise_hover);
            case "voice_wind": return ctx.getString(R.string.vox4_wind_hover);
            case "voice_echo": return ctx.getString(R.string.vox2_echo_hover);
            case "voice_room": return ctx.getString(R.string.vox1_room_hover);
            case "voice_mic": return ctx.getString(R.string.vox1_mic_hover);
            case "normalize": return ctx.getString(R.string.vox1_loud_hover);
            case "voice_cleanup": return ctx.getString(R.string.vox1_live_hover);
            case "studio_voice": return ctx.getString(R.string.vox1_old_voice_hover);
            case "reduce_noise": return ctx.getString(R.string.vox1_old_noise_hover);
            case "fix_audio": return ctx.getString(R.string.vox1_old_fix_hover);
            case "reverb": return ctx.getString(R.string.aud1_fx_reverb_hover);
            case "echo": return ctx.getString(R.string.aud1_fx_echo_hover);
            case "eq": return ctx.getString(R.string.eq1_hover);
            case "step_back": return ctx.getString(R.string.sound_steps_back_hover);
            case "tone": return ctx.getString(R.string.gen1_tone_hover);
            default: return entryName(ctx, key);
        }
    }

    // ── VOX-1: icons and hold-for-details explainers ──────────────────────────────────────

    /** A materialicons ligature for an entry, or null (only where it helps tell the buttons apart). */
    @Nullable
    static String entryIcon(@NonNull String key) {
        switch (key) {
            case "clean":
            case "voice_all": return "auto_fix_high";
            case "quiet": return "volume_off";
            case "step_back": return "volume_down";
            case "voices": return "record_voice_over";
            case "bleep": return "graphic_eq";
            case "voice_noise": return "blur_off";   // noise_control_off drew as a dot at chip size
            case "voice_wind": return "air";
            case "voice_echo": return "spatial_audio_off";
            case "voice_room": return "graphic_eq";
            case "voice_mic": return "mic_external_on";
            case "normalize": return "volume_up";
            case "voice_cleanup": return "record_voice_over";
            case "studio_voice": return "settings_voice";
            case "reduce_noise": return "noise_aware";
            case "fix_audio": return "tune";
            case "reverb": return "waves";
            case "echo": return "repeat";
            case "eq": return "equalizer";
            case "tone": return "show_chart";
            default: return null;
        }
    }

    /** What it does, when to use it, what it can't fix, what it runs; null for entries without one. */
    @Nullable
    static int[] explainer(@NonNull String key) {
        switch (key) {
            case "voice_all": return new int[]{R.string.vox1_all_what, R.string.vox1_all_when, R.string.vox1_all_cant, R.string.vox1_all_steps};
            case "voice_noise": return new int[]{R.string.vox1_noise_what, R.string.vox1_noise_when, R.string.vox1_noise_cant, R.string.vox1_noise_steps};
            case "voice_wind": return new int[]{R.string.vox4_wind_what, R.string.vox4_wind_when, R.string.vox4_wind_cant, R.string.vox4_wind_steps};
            case "voice_echo": return new int[]{R.string.vox2_echo_what, R.string.vox2_echo_when, R.string.vox2_echo_cant, R.string.vox2_echo_steps};
            case "voice_room": return new int[]{R.string.vox1_room_what, R.string.vox1_room_when, R.string.vox1_room_cant, R.string.vox1_room_steps};
            case "voice_mic": return new int[]{R.string.vox1_mic_what, R.string.vox1_mic_when, R.string.vox1_mic_cant, R.string.vox1_mic_steps};
            case "normalize": return new int[]{R.string.vox1_loud_what, R.string.vox1_loud_when, R.string.vox1_loud_cant, R.string.vox1_loud_steps};
            case "voice_cleanup": return new int[]{R.string.vox1_live_what, R.string.vox1_live_when, R.string.vox1_live_cant, R.string.vox1_live_steps};
            case "studio_voice": return new int[]{R.string.vox1_old_voice_what, R.string.vox1_old_voice_when, R.string.vox1_old_voice_cant, R.string.vox1_old_voice_steps};
            case "reduce_noise": return new int[]{R.string.vox1_old_noise_what, R.string.vox1_old_noise_when, R.string.vox1_old_noise_cant, R.string.vox1_old_noise_steps};
            case "fix_audio": return new int[]{R.string.vox1_old_fix_what, R.string.vox1_old_fix_when, R.string.vox1_old_fix_cant, R.string.vox1_old_fix_steps};
            default: return null;
        }
    }

    /** The explainer card: four short headed paragraphs under the button's name. */
    static void explain(@NonNull Context ctx, @NonNull String key) {
        int[] words = explainer(key);
        if (words == null) return;
        int[] heads = {R.string.vox1_explain_what, R.string.vox1_explain_when, R.string.vox1_explain_cant,
                R.string.vox1_explain_steps};
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) b.append("\n\n");
            int start = b.length();
            b.append(ctx.getString(heads[i]));
            b.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), start, b.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new android.text.style.ForegroundColorSpan(Studio.DRAWER_INK), start, b.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.append("\n").append(ctx.getString(words[i]));
        }
        com.fadcam.ui.faditor.StudioDialog.builder(ctx).kind(com.fadcam.ui.dialogkit.DialogKind.HELP)
                .setTitle(entryName(ctx, key))
                .setMessage(b)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /** A card title that opens its button's explainer when held. */
    private static void explainOnHold(@NonNull Context ctx, @NonNull TextView title, @Nullable String key) {
        if (key == null || explainer(key) == null) return;
        title.setTooltipText(ctx.getString(R.string.vox1_hold_hint, entryHover(ctx, key)));
        title.setOnLongClickListener(v -> { explain(ctx, key); return true; });
    }

    /** The entry a clean-up card's saved name came from (the name is the button's words), or null. */
    @Nullable
    private static String keyForName(@NonNull Context ctx, @Nullable String name) {
        if (name == null) return null;
        for (SoundEffectCatalog.Entry e : SoundEffectCatalog.all())
            if (e.kind == SoundEffectCatalog.Kind.BAKE && name.equals(entryName(ctx, e.key))) return e.key;
        return null;
    }

    /** "icon  words" with the icon drawn in the icon font; just the words when there is no icon. */
    @NonNull
    static CharSequence withIcon(@NonNull Context ctx, @Nullable String ligature, @NonNull String words) {
        if (ligature == null) return words;
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(ligature);
        b.setSpan(new IconSpan(com.fadcam.ui.faditor.SheetKit.icons(ctx)), 0, ligature.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.append("  ").append(words);
        return b;
    }

    /** Draws its text in the icon font, a little larger, centred on the words (minSdk 24 has no TypefaceSpan(Typeface)). */
    private static final class IconSpan extends android.text.style.MetricAffectingSpan {
        private final android.graphics.Typeface face;
        IconSpan(android.graphics.Typeface face) { this.face = face; }
        private void apply(android.text.TextPaint p) {
            p.setTypeface(face);
            float before = p.getTextSize();
            p.setTextSize(before * 1.35f);
            p.baselineShift += Math.round(before * 0.22f);
        }
        @Override public void updateDrawState(android.text.TextPaint p) { apply(p); }
        @Override public void updateMeasureState(@NonNull android.text.TextPaint p) { apply(p); }
    }

    @NonNull
    private static String paramName(@NonNull Context ctx, @NonNull String param) {
        switch (param) {
            case "delayMs": return ctx.getString(R.string.aud1_param_delay);
            case "feedback": return ctx.getString(R.string.aud1_param_repeats);
            case "mix": return ctx.getString(R.string.aud1_param_mix);
            case "roomSize": return ctx.getString(R.string.aud1_param_room);
            case "damping": return ctx.getString(R.string.aud1_param_damping);
            case "hz": return ctx.getString(R.string.gen1_pitch);
            case "level": return ctx.getString(R.string.gen1_level);
            case "cover": return ctx.getString(R.string.gen1_cover);
            case "under": return ctx.getString(R.string.sound_under);
            case "left": return ctx.getString(R.string.sound_left);
            default: return param;
        }
    }

    @NonNull
    private static String paramValue(@NonNull Context ctx, @NonNull String param, float v) {
        if ("hz".equals(param)) return EqGraphView.hz(v);
        if ("delayMs".equals(param)) return ctx.getString(R.string.aud1_value_ms, Math.round(v));
        return ctx.getString(R.string.aud1_value_pct, Math.round(v * 100f));
    }

    private static int dp(@NonNull Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
