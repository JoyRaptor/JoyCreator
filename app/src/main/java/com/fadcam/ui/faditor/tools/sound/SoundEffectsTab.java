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
import android.widget.ProgressBar;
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
import com.fadcam.ui.faditor.model.AudioClip;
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
    }

    /** Clips with a clean-up being made, and how far along it is (-1 = no figure yet). */
    private static final Map<String, Float> BAKING = new HashMap<>();
    /** Cards folded shut (how the card looks, not an edit, so not saved; resets after an undo). */
    private static final java.util.Set<AudioFxCard> FOLDED =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    /** The name of the clean-up being made on each clip. */
    private static final Map<String, String> BAKING_NAME = new HashMap<>();

    private SoundEffectsTab() {}

    @NonNull
    public static View build(@NonNull Context ctx, @NonNull AudioParams clip, @NonNull Host host) {
        // A video clip or picture-in-picture has the same cards and voice clean-up; clean-up
        // copies are made for sound clips only for now (the picker says so when tapped).
        final AudioClip audio = clip instanceof AudioClip ? (AudioClip) clip : null;
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(ctx, 8);
        root.setPadding(pad, dp(ctx, 4), pad, dp(ctx, 8));
        final Runnable[] fill = new Runnable[1];
        final String[] shown = {""};
        fill[0] = () -> {
            root.removeAllViews();
            shown[0] = signature(clip);
            root.addView(header(ctx, host));
            boolean hasCleanUp = audio != null && (audio.hasCleanUpCard() || BAKING.containsKey(clip.getId()));
            AudioFxStack fx = clip.getAudioFx();
            int cards = fx == null ? 0 : fx.size();
            if (SoundEffectCatalog.showPickerOnly(hasCleanUp, clip.isVoiceFxEnabled(), cards)) {
                root.addView(ObjectDrawer.Kit.note(ctx, ctx.getString(R.string.aud1_fx_empty)));
                root.addView(picker(ctx, clip, host, fill));
                root.addView(AudioDrawerTabs.fxTab(ctx, host, null));   // beat link + compressor meter, kept
                return;
            }
            if (hasCleanUp) root.addView(cleanUpCard(ctx, audio, host, fill));
            if (clip.isVoiceFxEnabled()) root.addView(voiceCard(ctx, clip, host, fill));
            for (int i = 0; i < cards; i++) root.addView(liveCard(ctx, clip::getOrCreateAudioFx, host, fill, i, cards));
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
            if (!signature(clip).equals(shown[0])) fill[0].run();
        });
        return root;
    }

    /** Everything the tab draws, as text, so the tick can tell when to redraw. */
    private static String signature(@NonNull AudioParams clip) {
        AudioFxStack fx = clip.getAudioFx();
        Float baking = BAKING.get(clip.getId());
        return (fx == null ? "-" : fx.toJson().toString()) + "|" + clip.isVoiceFxEnabled() + "|"
                + clip.isBakedSource() + "|" + (clip instanceof AudioClip ? ((AudioClip) clip).getParkedBakeFile()
                + "|" + ((AudioClip) clip).getBakeKind() : "")
                + "|" + (baking == null ? "" : Math.round(baking * 20f));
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
        for (SoundEffectCatalog.Family f : SoundEffectCatalog.Family.values()) {
            TextView label = ObjectDrawer.Kit.sectionLabel(ctx, familyName(ctx, f));
            label.setPadding(0, dp(ctx, 10), 0, dp(ctx, 4));
            col.addView(label);
            android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(ctx);
            scroll.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = new LinearLayout(ctx);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            for (SoundEffectCatalog.Entry e : SoundEffectCatalog.family(f)) {
                String name = entryName(ctx, e.key);
                TextView chip = ObjectDrawer.Kit.chip(ctx, e.available() ? name
                        : ctx.getString(R.string.aud1_fx_coming_chip, name));
                if (!e.available()) chip.setAlpha(0.45f);
                String hover = e.available() ? entryHover(ctx, e.key)
                        : ctx.getString(R.string.aud1_fx_coming_toast, name);
                chip.setTooltipText(hover);
                chip.setContentDescription(hover);
                chip.setOnClickListener(v -> pick(ctx, clip, host, fill, e));
                chips.addView(chip, ObjectDrawer.Kit.chipLp(ctx));
            }
            scroll.addView(chips);
            col.addView(scroll);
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
                if (!(clip instanceof AudioClip)) {
                    JoyToast.makeText(ctx, ctx.getString(R.string.aud1_fx_cleanup_video_coming, name),
                            android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean baking = BAKING.containsKey(clip.getId()) || AudioDrawerTabs.isBaking(clip.getId());
                if (!SoundEffectCatalog.canStartCleanUp(((AudioClip) clip).hasCleanUpCard(), baking)) {
                    JoyToast.makeText(ctx, ctx.getString(R.string.aud1_fx_one_cleanup),
                            android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                if (SoundEffectCatalog.STUDIO_VOICE.equals(e.ref)) {
                    host.runStudioVoice();
                } else {
                    startBake(ctx, (AudioClip) clip, host, fill, e.ref, name);
                }
                fill[0].run();
                return;
            default:
        }
    }

    // ── the clean-up card (B1) ────────────────────────────────────────────────────────────

    @NonNull
    private static View cleanUpCard(@NonNull Context ctx, @NonNull AudioClip clip, @NonNull Host host,
                                    @NonNull Runnable[] fill) {
        Float baking = BAKING.get(clip.getId());
        String name = baking != null ? BAKING_NAME.get(clip.getId())
                : clip.getBakeKind() != null ? clip.getBakeKind() : ctx.getString(R.string.aud1_fx_cleanup_generic);
        LinearLayout card = cardFrame(ctx);
        LinearLayout head = cardHead(ctx);
        TextView title = cardTitle(ctx, name == null ? ctx.getString(R.string.aud1_fx_cleanup_generic) : name);
        head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (baking != null) {
            ProgressBar ring = new ProgressBar(ctx, null, android.R.attr.progressBarStyleSmall);
            ring.setIndeterminate(true);
            ring.setContentDescription(ctx.getString(R.string.aud1_fx_making_copy));
            head.addView(ring, new LinearLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20)));
            TextView pct = cardNote(ctx, baking < 0 ? ctx.getString(R.string.aud1_fx_making_copy)
                    : ctx.getString(R.string.aud1_fx_making_copy_pct, Math.round(baking * 100f)));
            pct.setPadding(dp(ctx, 8), 0, 0, 0);
            head.addView(pct);
            card.addView(head);
            return card;
        }
        boolean on = clip.isBakedSource();
        head.addView(onBox(ctx, on, ctx.getString(R.string.aud1_fx_cleanup_on_hover), checked -> {
            setCleanUpOn(ctx, clip, host, checked);
            fill[0].run();
        }));
        head.addView(removeButton(ctx, ctx.getString(R.string.aud1_fx_cleanup_remove_hover), () -> {
            revertCleanUp(ctx, clip, host);
            fill[0].run();
        }));
        card.addView(head);
        card.addView(cardNote(ctx, ctx.getString(on ? R.string.aud1_fx_cleanup_note_on
                : R.string.aud1_fx_cleanup_note_off)));
        return card;
    }

    /** The clip's sound file state, captured for undo. */
    private static final class BakeState {
        final String source, bakedFromUri, bakedFromFile, parked, kind;

        BakeState(AudioClip c) {
            source = c.getSourceUri().toString();
            bakedFromUri = c.getBakedFromUri();
            bakedFromFile = c.getBakedFromFile();
            parked = c.getParkedBakeFile();
            kind = c.getBakeKind();
        }

        void apply(AudioClip c) {
            c.setSourceUri(Uri.parse(source));
            c.setBakedFrom(bakedFromUri, bakedFromFile);
            c.setParkedBakeFile(parked);
            c.setBakeKind(kind);
        }
    }

    private static void recordBake(@NonNull Context ctx, @NonNull AudioClip clip, @NonNull Host host,
                                   @NonNull String label, @NonNull BakeState before) {
        BakeState after = new BakeState(clip);
        host.recordUndo(label,
                () -> { after.apply(clip); afterSourceSwap(ctx, clip, host); },
                () -> { before.apply(clip); afterSourceSwap(ctx, clip, host); });
        afterSourceSwap(ctx, clip, host);
    }

    /** Off plays the original and keeps the processed file; On brings it back. */
    private static void setCleanUpOn(@NonNull Context ctx, @NonNull AudioClip clip, @NonNull Host host,
                                     boolean on) {
        BakeState before = new BakeState(clip);
        if (on) {
            String parked = clip.getParkedBakeFile();
            if (parked == null || clip.isBakedSource()) return;
            String original = clip.getSourceUri().toString();
            clip.setSourceUri(Uri.fromFile(new File(parked)));
            clip.setBakedFrom(original, parked);
            clip.setParkedBakeFile(null);
        } else {
            if (!clip.isBakedSource()) return;
            String original = clip.getBakedFromUri();
            String baked = clip.getBakedFromFile();
            if (baked == null) {
                // An old project's bake with no file on record: Off would lose it for good,
                // so Off means Revert here (said by the card's note).
                revertCleanUp(ctx, clip, host);
                return;
            }
            clip.setSourceUri(Uri.parse(original));
            clip.setBakedFrom(null, null);
            clip.setParkedBakeFile(baked);
        }
        recordBake(ctx, clip, host, ctx.getString(on ? R.string.aud1_fx_undo_cleanup_on
                : R.string.aud1_fx_undo_cleanup_off), before);
    }

    /** x = Revert: the original sound, no clean-up card. The processed file is kept for Undo. */
    private static void revertCleanUp(@NonNull Context ctx, @NonNull AudioClip clip, @NonNull Host host) {
        if (!clip.hasCleanUpCard()) return;
        BakeState before = new BakeState(clip);
        if (clip.isBakedSource()) clip.setSourceUri(Uri.parse(clip.getBakedFromUri()));
        clip.setBakedFrom(null, null);
        clip.setParkedBakeFile(null);
        clip.setBakeKind(null);
        recordBake(ctx, clip, host, ctx.getString(R.string.lane_b_audio_revert), before);
    }

    private static void startBake(@NonNull Context ctx, @NonNull AudioClip clip, @NonNull Host host,
                                  @NonNull Runnable[] fill, @NonNull String chain, @NonNull String name) {
        final String id = clip.getId();
        final Handler main = new Handler(Looper.getMainLooper());
        BAKING.put(id, -1f);
        BAKING_NAME.put(id, name);
        BakedAudioCache.Request req = new BakedAudioCache.Request(
                clip.getSourceUri(), clip.getInPointMs(), clip.getOutPointMs(), chain);
        host.cache().bakeAsync(host.projectDir(), req,
                frac -> main.post(() -> {
                    if (!BAKING.containsKey(id)) return;
                    BAKING.put(id, frac);
                    host.onChanged();
                }),
                (result, error) -> main.post(() -> {
                    BAKING.remove(id);
                    BAKING_NAME.remove(id);
                    if (result == null) {
                        JoyToast.warn(ctx, ctx.getString(R.string.lane_b_audio_bake_failed,
                                error != null ? error : "?"), android.widget.Toast.LENGTH_LONG).show();
                        if (fill[0] != null) fill[0].run();
                        return;
                    }
                    if (clip.hasCleanUpCard()) return;   // something else cleaned it meanwhile
                    BakeState before = new BakeState(clip);
                    String original = clip.getSourceUri().toString();
                    File baked = result.bakedFile;
                    clip.setSourceUri(Uri.fromFile(baked));
                    clip.setBakedFrom(original, baked.getAbsolutePath());
                    clip.setParkedBakeFile(null);
                    clip.setBakeKind(name);
                    recordBake(ctx, clip, host, name, before);
                    if (fill[0] != null) fill[0].run();
                }));
    }

    /** Tell the players a source swap happened. Its callers (recordBake, setCleanUpOn, revertCleanUp) record the undo step. */
    private static void afterSourceSwap(@NonNull Context ctx, @NonNull AudioClip clip, @NonNull Host host) {
        // No undo here: recordBake, setCleanUpOn and revertCleanUp record the step around this call.
        host.onChanged();
        host.onVoiceFxChanged();   // the preview players hold the old file until rebuilt
        com.fadcam.ui.faditor.audio.SourceWaveform.refresh(ctx, clip, host::onChanged);
    }

    // ── the voice clean-up card ───────────────────────────────────────────────────────────

    @NonNull
    private static View voiceCard(@NonNull Context ctx, @NonNull AudioParams clip, @NonNull Host host,
                                  @NonNull Runnable[] fill) {
        LinearLayout card = cardFrame(ctx);
        LinearLayout head = cardHead(ctx);
        head.addView(cardTitle(ctx, entryName(ctx, "voice_cleanup")),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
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
                                 @NonNull Runnable[] fill, int index, int count) {
        AudioFxCard c = clip.getOrCreateAudioFx().get(index);
        AudioFxTypes.Type type = c.type();
        SoundEffectCatalog.Entry entry = SoundEffectCatalog.forCardType(c.id);
        String name = entry != null ? entryName(ctx, entry.key) : c.id;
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
        head.addView(cardTitle(ctx, name), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (index > 0) {
            TextView up = smallButton(ctx, "▲", ctx.getString(R.string.aud1_fx_up_hover, name));
            up.setOnClickListener(v -> {
                changeStack(ctx, clip, host, ctx.getString(R.string.aud1_fx_undo_move, name),
                        s -> s.move(index, index - 1));
                fill[0].run();
            });
            head.addView(up);
        }
        if (index < count - 1) {
            TextView down = smallButton(ctx, "▼", ctx.getString(R.string.aud1_fx_down_hover, name));
            down.setOnClickListener(v -> {
                changeStack(ctx, clip, host, ctx.getString(R.string.aud1_fx_undo_move, name),
                        s -> s.move(index, index + 1));
                fill[0].run();
            });
            head.addView(down);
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
        if (!folded && type != null) {
            for (AudioFxTypes.Param p : type.params) card.addView(paramRow(ctx, clip, host, index, p));
        }
        return card;
    }

    @NonNull
    private static View paramRow(@NonNull Context ctx, @NonNull StackRef clip, @NonNull CardHost host,
                                 int index, @NonNull AudioFxTypes.Param p) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        String label = paramName(ctx, p.name);
        TextView name = ObjectDrawer.Kit.rowLabel(ctx, label, 64);
        row.addView(name);
        SeekBar bar = new SeekBar(ctx);
        ObjectDrawer.Kit.styleSlider(bar);
        bar.setMax(1000);
        AudioFxCard c = clip.getOrCreateAudioFx().get(index);
        float v0 = c.get(p.name);
        bar.setProgress(Math.round((v0 - p.min) / (p.max - p.min) * 1000f));
        TextView value = ObjectDrawer.Kit.rowLabel(ctx, paramValue(ctx, p.name, v0), 56);
        value.setGravity(Gravity.END);
        bar.setContentDescription(label + " " + value.getText());
        bar.setTooltipText(label);
        final AudioFxStack[] before = new AudioFxStack[1];
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (!fromUser) return;
                float v = p.min + (p.max - p.min) * progress / 1000f;
                clip.getOrCreateAudioFx().setParam(index, p.name, v);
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
        row.addView(bar, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(value);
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
    private static View removeButton(@NonNull Context ctx, @NonNull String hover, @NonNull Runnable r) {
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
    private static LinearLayout cardFrame(@NonNull Context ctx) {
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
    private static LinearLayout cardHead(@NonNull Context ctx) {
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinimumHeight(dp(ctx, 40));
        return head;
    }

    @NonNull
    private static TextView cardTitle(@NonNull Context ctx, @NonNull String s) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextColor(Studio.DRAWER_INK);
        t.setTextSize(13);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    @NonNull
    private static TextView cardNote(@NonNull Context ctx, @NonNull String s) {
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
            default: return ctx.getString(R.string.aud1_family_character);
        }
    }

    @NonNull
    static String entryName(@NonNull Context ctx, @NonNull String key) {
        switch (key) {
            case "studio_voice": return ctx.getString(R.string.aud1_fx_studio_voice);
            case "reduce_noise": return ctx.getString(R.string.aud1_fx_reduce_noise);
            case "fix_audio": return ctx.getString(R.string.aud1_fx_fix_audio);
            case "normalize": return ctx.getString(R.string.aud1_fx_normalize);
            case "voice_cleanup": return ctx.getString(R.string.aud1_fx_voice_cleanup);
            case "eq": return ctx.getString(R.string.aud1_fx_eq);
            case "low_high_cut": return ctx.getString(R.string.aud1_fx_low_high_cut);
            case "compressor": return ctx.getString(R.string.aud1_fx_compressor);
            case "de_ess": return ctx.getString(R.string.aud1_fx_de_ess);
            case "reverb": return ctx.getString(R.string.aud1_fx_reverb);
            case "echo": return ctx.getString(R.string.aud1_fx_echo);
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
            case "studio_voice": return ctx.getString(R.string.aud1_fx_studio_voice_hover);
            case "reduce_noise": return ctx.getString(R.string.aud1_fx_reduce_noise_hover);
            case "fix_audio": return ctx.getString(R.string.aud1_fx_fix_audio_hover);
            case "normalize": return ctx.getString(R.string.aud1_fx_normalize_hover);
            case "voice_cleanup": return ctx.getString(R.string.aud1_fx_voice_cleanup_hover);
            case "reverb": return ctx.getString(R.string.aud1_fx_reverb_hover);
            case "echo": return ctx.getString(R.string.aud1_fx_echo_hover);
            default: return entryName(ctx, key);
        }
    }

    @NonNull
    private static String paramName(@NonNull Context ctx, @NonNull String param) {
        switch (param) {
            case "delayMs": return ctx.getString(R.string.aud1_param_delay);
            case "feedback": return ctx.getString(R.string.aud1_param_repeats);
            case "mix": return ctx.getString(R.string.aud1_param_mix);
            case "roomSize": return ctx.getString(R.string.aud1_param_room);
            case "damping": return ctx.getString(R.string.aud1_param_damping);
            default: return param;
        }
    }

    @NonNull
    private static String paramValue(@NonNull Context ctx, @NonNull String param, float v) {
        if ("delayMs".equals(param)) return ctx.getString(R.string.aud1_value_ms, Math.round(v));
        return ctx.getString(R.string.aud1_value_pct, Math.round(v * 100f));
    }

    private static int dp(@NonNull Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
