package com.fadcam.ui.faditor.tools;


import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;

import com.fadcam.ui.faditor.Studio;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.KeyframeDiamondControl;
import com.fadcam.ui.faditor.ObjectMenuSheet;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.VolumeKeyframe;

import java.util.ArrayList;
import java.util.List;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * Content for {@link ObjectDrawer}'s AUDIO tabs (SPEC_AUDIO_UX_V1 §2.1:
 * Level · Clean · Tone · FX). Built like {@link PipDrawerTabs} — a {@link Host}
 * interface back to the editor, static ContentBuilder methods returning a View, COMPACT
 * one-line rows — so {@code ObjectDrawer} stays chrome and knows nothing about audio.
 *
* <p><b>SCOPED (2026-08-23): the Level, Pan, and Clean tabs.</b> Tone/FX still need C1.E's
 * real-time chain, which does not exist; §0 rule 6 forbids shipping their sliders ahead of
 * it. Within Level, exactly four controls ship because exactly four are real today:</p>
 * <ul>
 *   <li><b>Level</b> — flat gain ({@code volumeLevel}) or, once the envelope is armed,
 *       the envelope point under the playhead ({@code gainAtClipMs});</li>
 *   <li><b>Pan</b> — stereo position (−1 = full left, 0 = center, +1 = full right),</li>
 *       using the same equal-power law as export ({@link VolumeAudioProcessor}) so
 *       preview and export change together (A5.U).</li>
 *   <li><b>The volume envelope</b> — the diamond drops/deletes/jumps keys; fades ride
 *       the same envelope;</li>
 *   <li><b>Fade in / Fade out</b> — durations written through
 *       {@link AudioClip#getFadeInMs()}/{@link AudioClip#setFadeInMs(long)} and the
 *       fade-out mirror, THE single definition of a fade, matching what the timeline's
 *       fade drag handle writes.</li>
 * </ul>
 *
 * <p>"+ Cross-fade" (B2.E) and Compressor/limiter/normalize-peak (C1.E) are left OUT
 * entirely — no disabled placeholders.</p>
 */
public final class AudioDrawerTabs {

    private AudioDrawerTabs() {}
    // Over the frosted scrim, so this is the DRAWER ramp, not the screen ramp.
    // Same value it has always rendered; it simply asks for it by the right name now.

    private static final int TXT = Studio.DRAWER_INK;
    private static final int TXT_DIM = Studio.DRAWER_LABEL;

    // ── record 06 §02, the drawer's control vocabulary ──────────────────────────────────
    // Every visual below comes from ObjectDrawer.Kit, the ONE drawer kit (drawer audit
    // 2026-09-24, A1-A8). This file used to carry a private copy — its own glass alphas, a
    // drop shadow on every word, 8sp caps row labels and value pills — so Level looked unlike
    // Transform. The drawer wears the OBJECT's colour: the host calls
    // setAccent(ObjectPalette.AUDIO) before the tabs are built, and Kit reads Kit.accent().
    private static final int SLIDER_STEPS = 1000;
    /** Key-match tolerance in clip-ms — the SAME tolerance addOrUpdateVolumeKeyframe uses. */
    private static final int KEY_TOLERANCE_MS = 40;

    /** Everything the tabs need back from the editor. */
    public interface Host {
        long playheadMs();
        /** Where on the timeline this sound's own clock starts. A film clip does not know it itself: its host has to say. */
        default long soundFromMs(@NonNull AudioParams clip) { return clip.getOffsetMs(); }
        /** Jump the timeline playhead — the envelope diamond's ‹ › key navigation. */
        void seekTo(long timelineMs);
        /** A value/keyframe changed — repaint preview + timeline and schedule a save. */
        void onChanged();
        /** Record one undo step. */
        void recordUndo(@NonNull String label, @NonNull Runnable redo, @NonNull Runnable undo);
        /**
         * The per-clip voice-chain flag flipped: chains are built once per player, so the
         * host must rebuild whichever preview players carry this clip. Default no-op so a
         * host that cannot rebuild live still compiles.
         */
        default void onVoiceFxChanged() {}

        /**
         * D8: whether the host can source an audio-reactive link from THIS drawer's clip.
         * Gates the "Beat-reactive link…" row — a control a host cannot honour must not
         * be offered at all (the G18 rule).
         */
        default boolean supportsAudioReactiveLink() { return false; }

        /** D8: open the audio-reactive link sheet with this drawer's clip as the SOURCE. */
        default void onAudioReactiveLinkRequested() {}

        /**
         * Peak amplitude 0..1 of this drawer's sound at {@code clipLocalMs} on the clip's own
         * clock, for the Level meters — or negative when the host has no analysed waveform for
         * it (the meters then show the gain alone). An AudioClip with a stored waveform is read
         * directly and never asks; a video's or picture-in-picture's sound asks here.
         */
        default float sourceAmplitudeAt(long clipLocalMs) { return -1f; }
    }

    /**
     * The LEVEL tab: one Level slider (flat gain ↔ envelope-under-playhead, with its
     * keyframe diamond), an envelope state line, and the two fade sliders.
     */
    @NonNull
    public static View levelTab(@NonNull Context ctx, @NonNull AudioClip clip,
                                @NonNull Host host) {
        return levelTab(ctx, clip, host, true);
    }

    /**
     * @param allowPan offer the stereo pan row (with its channel chips and key diamond).
     *
     *        <p>Only where the pan has somewhere to live. A video clip's sound is shown this tab
     *        through a stand-in {@code AudioClip} whose Host copies its values back to the real
     *        {@code Clip}; when {@code Clip} had no pan, the slider moved and the pan died with
     *        the stand-in, so the row was hidden. AUD-1b gave {@code Clip} pan, channel choice and
     *        pan keys, the stand-in copies them back, and the video drawer passes true. A caller
     *        that cannot write pan back must still pass false: a control that silently drops the
     *        user's input is worse than none.</p>
     */
    public static View levelTab(@NonNull Context ctx, @NonNull AudioClip clip,
                                @NonNull Host host, boolean allowPan) {
        LinearLayout root = column(ctx);
        final RowRefreshers rows = new RowRefreshers();
        // Owner's notes 2026-12-13: the level slider wears a LEFT channel meter above it and a
        // RIGHT channel meter below it, and pan stands upright beside them (up = left,
        // down = right), so turning either control shows at once how loud this slice is.
        LinearLayout levelBlock = new LinearLayout(ctx);
        // A phone narrower than most (or one set to the largest display size) had no width left for the Level slider: only
        // its knob was drawn. There pan stands under it and each fade has its own line.
        boolean narrow = ctx.getResources().getConfiguration().screenWidthDp < 360;
        levelBlock.setOrientation(narrow ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        levelBlock.setGravity(narrow ? Gravity.END : Gravity.CENTER_VERTICAL);
        root.addView(levelBlock);
        LinearLayout levelCol = new LinearLayout(ctx);
        levelCol.setOrientation(LinearLayout.VERTICAL);
        levelBlock.addView(levelCol, new LinearLayout.LayoutParams(narrow ? LinearLayout.LayoutParams.MATCH_PARENT : 0,
                LinearLayout.LayoutParams.WRAP_CONTENT, narrow ? 0f : 1f));
        com.fadcam.ui.faditor.tools.sound.LevelMeterView meterL =
                new com.fadcam.ui.faditor.tools.sound.LevelMeterView(ctx);
        com.fadcam.ui.faditor.tools.sound.LevelMeterView meterR =
                new com.fadcam.ui.faditor.tools.sound.LevelMeterView(ctx);
        hoverLabel(meterL, ctx.getString(R.string.meters_left_hover));
        hoverLabel(meterR, ctx.getString(R.string.meters_right_hover));
        // One frame loop drives both bars; it lives and dies with the left bar's view.
        meterL.setOnFrame(() -> {
            float[] lr = clipLevelsAtPlayhead(clip, host, allowPan);
            meterL.setLevel(lr[0]);
            meterR.setLevel(lr[1]);
        });
        rows.add(levelRow(ctx, levelCol, clip, host, meterL, meterR));
        if (allowPan) {
            LinearLayout panCol = new LinearLayout(ctx);
            panCol.setOrientation(LinearLayout.HORIZONTAL);
            panCol.setGravity(Gravity.CENTER_VERTICAL);
            levelBlock.addView(panCol, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            rows.add(panRow(ctx, panCol, root, clip, host));
        }
        rows.add(envelopeStateRow(ctx, root, clip, host));
        // A zero-length clip has nothing to fade — omit the rows rather than show dead ones.
        if (clip.getTrimmedDurationMs() > 0) root.addView(fadeLine(ctx, clip, host, narrow,
                R.string.lane_b_audio_fade_in_short, R.string.lane_b_audio_fade_out_short, rows, rows::all));
        // One pass NOW. The rows are built empty and only fill in on refresh, so without this
        // a drawer opened on a paused playhead showed blank value pills and every slider at
        // zero until something moved the playhead (PipDrawerTabs.videoTab does the same).
        rows.all();
        // Same row-refresh contract as PipDrawerTabs.videoTab: hang the refresh off the VIEW
        // so the drawer can re-read every row at the live playhead without knowing tabs.
        root.setTag(R.id.faditor_tag_row_refresh, (Runnable) rows::all);
        return root;
    }

    // ── Row 1: LEVEL ─────────────────────────────────────────────────────────────────────

    /**
     * Label · slider · value · diamond, one line. What the slider WRITES depends on the
     * clip's live mode: no envelope → the whole-clip gain; envelope armed → the key under
     * the playhead (add-or-update). One control that is honest in both modes beats two
     * controls fighting over one slider.
     */
    @NonNull
    private static Runnable levelRow(@NonNull Context ctx, @NonNull LinearLayout parent,
                                     @NonNull AudioParams clip, @NonNull Host host,
                                     @NonNull View meterL, @NonNull View meterR) {
        LinearLayout row = sliderRow(ctx);
        row.addView(PipDrawerTabs.rowIcon(ctx, "pipVolume"));   // the shared slider-row icon
        row.addView(inlineLabel(ctx, ctx.getString(R.string.lane_b_audio_level_slider), LABEL_W));

        FineSeekBar bar = slider(ctx, R.string.lane_b_audio_level_slider);

        TextView value = valuePill(ctx, VALUE_W, R.string.lane_b_audio_level_value);

        final Runnable[] selfRefresh = new Runnable[1];
        final Runnable refreshAll = () -> {
            if (selfRefresh[0] != null) selfRefresh[0].run();
        };

        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Nullable List<VolumeKeyframe> beforeKfs;
            float beforeVol;

            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                // isFineDriving: a fine drag reports fromUser == false exactly as the
                // playhead-tick refresh does — see PipDrawerTabs.propRow.
                if (!fromUser && !bar.isFineDriving()) return;
                writeLevel(clip, host, gainOf(p), localMs(clip, host.playheadMs()));
                value.setText(fmtGain(levelAt(clip, localMs(clip, host.playheadMs()))));
                host.onChanged();
            }
            // ONE undo step per gesture (§0 rule 7), not one per tick.
            @Override public void onStartTrackingTouch(SeekBar s) {
                beforeKfs = copyKeyframes(clip);
                beforeVol = clip.getVolumeLevel();
            }
            @Override public void onStopTrackingTouch(SeekBar s) {
                commitLevelGesture(ctx, clip, host, beforeKfs, beforeVol, refreshAll);
            }
        });

        // The slider sits between its two channel meters, which line up with its track.
        LinearLayout stack = new LinearLayout(ctx);
        stack.setOrientation(LinearLayout.VERTICAL);
        meterL.setPadding(bar.getPaddingLeft(), 0, bar.getPaddingRight(), 0);
        meterR.setPadding(bar.getPaddingLeft(), 0, bar.getPaddingRight(), 0);
        stack.addView(meterL, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 10)));
        stack.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        stack.addView(meterR, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 10)));
        row.addView(stack, sliderLp());
        row.addView(value);
        // TAP THE NUMBER TO TYPE IT — exact percentages are unreachable on a 1000-step
        // slider (same justification as PipDrawerTabs' Scale row). Underlined like the
        // Transform rows' numbers, which is what says "this number is a control".
        value.setOnClickListener(v -> promptForGain(ctx, clip, host, refreshAll));

        KeyframeDiamondControl diamond = new KeyframeDiamondControl(ctx);
        diamond.bind(volumeProp(ctx, clip, host, refreshAll),
                new KeyframeDiamondControl.Host() {
                    @Override public long playheadMs() { return host.playheadMs(); }
                    @Override public void onFocus() { }
                    @Override public void onAction() {
                        host.onChanged();
                        if (selfRefresh[0] != null) selfRefresh[0].run();
                    }
                });
        row.addView(diamond);
        parent.addView(row);

        selfRefresh[0] = () -> {
            float cur = levelAt(clip, localMs(clip, host.playheadMs()));
            value.setText(fmtGain(cur));
            bar.setProgress(progressOf(cur));
            diamond.refresh(host.playheadMs());
        };
        return selfRefresh[0];
    }

    /**
     * The stereo pan control, upright beside the level slider (owner's notes 2026-12-13: "up is
     * left and down is right"), with its tap-to-type value and its key diamond. Center (0) =
     * true no-op. Uses the same equal-power law as VolumeAudioProcessor so preview and export
     * match. The channel chips go on their own line below, in {@code parent}.
     */
    @NonNull
    private static Runnable panRow(@NonNull Context ctx, @NonNull LinearLayout panHost,
                                   @NonNull LinearLayout parent,
                                   @NonNull AudioParams clip, @NonNull Host host) {
        com.fadcam.ui.faditor.tools.sound.VerticalPanSlider bar =
                new com.fadcam.ui.faditor.tools.sound.VerticalPanSlider(ctx);
        bar.setAccent(ObjectDrawer.Kit.accent());
        hoverLabel(bar, ctx.getString(R.string.meters_pan_hover));

        TextView value = valuePill(ctx, VALUE_W, R.string.lane_b_audio_pan_value);
        value.setGravity(Gravity.CENTER);

        final Runnable[] selfRefresh = new Runnable[1];
        final Runnable refreshAll = () -> {
            if (selfRefresh[0] != null) selfRefresh[0].run();
        };

        bar.setListener(new com.fadcam.ui.faditor.tools.sound.VerticalPanSlider.Listener() {
            PanState beforePan;

            @Override public void onPan(float pan) {
                writePan(clip, host, pan);
                value.setText(fmtPan(value.getContext(), panAt(clip, host)));
                host.onChanged();
            }
            @Override public void onStart() {
                // Captured HERE, not in undo: undo must restore the value the user had
                // BEFORE the drag, not the neutral centre — an undo that recentres is not
                // an undo, it is a second edit wearing its clothes.
                beforePan = new PanState(clip);
            }
            @Override public void onStop() {
                final PanState was = beforePan;
                final PanState now = new PanState(clip);
                if (was == null || was.same(now)) return;
                // Undo names are read back ("Undid …"), so they are words (A18).
                host.recordUndo(ctx.getString(R.string.lane_b_audio_pan_slider),
                        () -> { now.apply(clip); host.onChanged(); },
                        () -> { was.apply(clip); host.onChanged(); });
            }
        });

        // TAP THE NUMBER TO TYPE IT — same as Level.
        value.setOnClickListener(v -> promptForPan(ctx, clip, host, refreshAll));

        // AUD-1 (E1): pan is keyable like level. The diamond adds a pan key at the playhead,
        // or removes the one under it; with keys, the slider writes the key under the playhead.
        TextView diamond = new TextView(ctx);
        diamond.setGravity(Gravity.CENTER);
        diamond.setTextSize(16);
        diamond.setTextColor(TXT);
        hoverLabel(diamond, ctx.getString(R.string.aud1_pan_key_hover));
        diamond.setOnClickListener(v -> {
            PanState was = new PanState(clip);
            long at = panLocalMs(clip, host);
            Long near = panKeyNear(clip, at);
            java.util.TreeMap<Long, Float> keys = new java.util.TreeMap<>(clip.getPanKeys());
            if (near != null) {
                keys.remove(near);
                if (keys.isEmpty()) clip.setPan(clip.panAtClipMs(at));   // the last key gone: pan stays where it was heard
            } else {
                keys.put(at, clip.panAtClipMs(at));
            }
            clip.setPanKeys(keys);
            PanState now = new PanState(clip);
            host.recordUndo(ctx.getString(near != null ? R.string.aud1_pan_key_removed : R.string.aud1_pan_key_added),
                    () -> { now.apply(clip); host.onChanged(); refreshAll.run(); },
                    () -> { was.apply(clip); host.onChanged(); refreshAll.run(); });
            host.onChanged();
            refreshAll.run();
        });
        // Value over diamond, then the upright slider: the block stays about as tall as the
        // level row with its two meters, so the drawer does not grow.
        LinearLayout side = new LinearLayout(ctx);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setGravity(Gravity.CENTER_HORIZONTAL);
        side.addView(value);
        side.addView(diamond, new LinearLayout.LayoutParams(dp(ctx, VALUE_W), dp(ctx, 32)));
        panHost.addView(side);
        panHost.addView(bar, new LinearLayout.LayoutParams(dp(ctx, 36), dp(ctx, 84)));

        // AUD-1 (E1): channel chips, one tap to fix a one-sided mic.
        LinearLayout chips = row(ctx);
        android.widget.HorizontalScrollView chipScroll = new android.widget.HorizontalScrollView(ctx);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.addView(chips);
        final int[] modes = {com.fadcam.ui.faditor.model.PanShape.BOTH, com.fadcam.ui.faditor.model.PanShape.LEFT,
                com.fadcam.ui.faditor.model.PanShape.RIGHT, com.fadcam.ui.faditor.model.PanShape.MONO,
                com.fadcam.ui.faditor.model.PanShape.SWAP};
        final int[] names = {R.string.aud1_channel_both, R.string.aud1_channel_left, R.string.aud1_channel_right,
                R.string.aud1_channel_mono, R.string.aud1_channel_swap};
        final int[] hovers = {R.string.aud1_channel_both_hover, R.string.aud1_channel_left_hover,
                R.string.aud1_channel_right_hover, R.string.aud1_channel_mono_hover, R.string.aud1_channel_swap_hover};
        final TextView[] chipViews = new TextView[modes.length];
        for (int i = 0; i < modes.length; i++) {
            final int mode = modes[i];
            TextView c = ObjectDrawer.Kit.chip(ctx, ctx.getString(names[i]));
            hoverLabel(c, ctx.getString(hovers[i]));
            c.setOnClickListener(v -> {
                int was = clip.getChannelMode();
                if (was == mode) return;
                clip.setChannelMode(mode);
                host.recordUndo(ctx.getString(R.string.aud1_channel_undo),
                        () -> { clip.setChannelMode(mode); host.onChanged(); refreshAll.run(); },
                        () -> { clip.setChannelMode(was); host.onChanged(); refreshAll.run(); });
                host.onChanged();
                refreshAll.run();
            });
            chipViews[i] = c;
            chips.addView(c, ObjectDrawer.Kit.chipLp(ctx));
        }
        parent.addView(chipScroll);

        selfRefresh[0] = () -> {
            float cur = panAt(clip, host);
            value.setText(fmtPan(value.getContext(), cur));
            bar.setPan(cur);
            Long near = panKeyNear(clip, panLocalMs(clip, host));
            diamond.setText(near != null ? "\u25C6" : "\u25C7");
            diamond.setTextColor(clip.hasPanKeys() ? Studio.ARMED : TXT);
            for (int i = 0; i < modes.length; i++) {
                ObjectDrawer.Kit.setChipOn(chipViews[i], clip.getChannelMode() == modes[i]);
            }
        };
        return selfRefresh[0];
    }

    /**
     * The envelope diamond's brain. The envelope is LINEAR-only (no easing segments), so
     * the ease picker gets null and shows its disabled hint rather than pretending; ‹ ›
     * walk existing keys by seeking the playhead to them.
     */
    @NonNull
    private static ObjectMenuSheet.Prop volumeProp(@NonNull Context ctx,
                                                   @NonNull AudioParams clip, @NonNull Host host,
                                                   @Nullable Runnable refresh) {
        return new ObjectMenuSheet.Prop(
                "audioVolume", ctx.getString(R.string.lane_b_audio_level_slider), 0f, 2f,
                AudioDrawerTabs::fmtGain,
                ph -> levelAt(clip, localMs(clip, ph)),
                (v, ph) -> writeLevel(clip, host, v, localMs(clip, ph)),
                ph -> onKeyNear(clip, localMs(clip, ph)),
                () -> dropKeyHere(ctx, clip, host, refresh),
                () -> nudgeToKey(clip, host, -1),
                () -> nudgeToKey(clip, host, 1),
                () -> deleteKeyHere(ctx, clip, host, refresh),
                clip::hasVolumeKeyframes,
                null, null)
                .withSpan(ph -> {
                    long local = localMs(clip, ph);
                    return local >= 0 && local <= clip.getTrimmedDurationMs();
                });
    }

    /**
     * Envelope state line under the Level row: what the slider is currently driving, plus
     * the way back to flat. No envelope → no Clear chip — nothing for it to do.
     */
    @NonNull
    private static Runnable envelopeStateRow(@NonNull Context ctx, @NonNull LinearLayout parent,
                                             @NonNull AudioParams clip, @NonNull Host host) {
        LinearLayout row = row(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView state = note(ctx, null);
        state.setPadding(dp(ctx, 8), 0, dp(ctx, 8), 0);
        row.addView(state, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView clear = chip(ctx, ctx.getString(R.string.faditor_kf_clear));
        hoverLabel(clear, ctx.getString(R.string.lane_b_audio_clear_envelope));
        // STU-4 (11-24): one press is ONE undo step. recordUndo takes redo FIRST; the old handler passed them the
        // other way round (Undo cleared an already clear line) and never re-read the "10 pts" row. See EnvelopeClearStep.
        final Runnable[] reread = new Runnable[1];
        clear.setOnClickListener(v -> EnvelopeClearStep.press(new EnvelopeClearStep.Envelope() {
            @Override public boolean has() { return clip.hasVolumeKeyframes(); }
            @Override public List<VolumeKeyframe> snapshot() { return copyKeyframes(clip); }
            @Override public void restore(List<VolumeKeyframe> keys) { clip.setVolumeKeyframes(keys); }
            @Override public void clear() { clip.clearVolumeKeyframes(); }
        }, ctx.getString(R.string.lane_b_audio_undo_clear_envelope), host::recordUndo, () -> {
            host.onChanged();
            if (reread[0] != null) reread[0].run();
        }));
        row.addView(clear);
        parent.addView(row);

        reread[0] = () -> {
            int n = clip.getVolumeKeyframes().size();
            state.setText(n == 0
                    ? ctx.getString(R.string.lane_b_audio_env_flat)
                    : ctx.getResources().getQuantityString(
                            R.plurals.lane_b_audio_env_count, n, n));
            clear.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
        };
        return reread[0];
    }

    // ── Rows 2–3: FADE IN / FADE OUT ─────────────────────────────────────────────────────

    /**
     * STU-w-fade: the two fades by themselves, for the Volume panel. Re-read them through the view's row-refresh tag.
     *
     * @param after run when a fade was set
     */
    @NonNull
    public static View fades(@NonNull Context ctx, @NonNull AudioClip clip, @NonNull Host host, @NonNull Runnable after) {
        final RowRefreshers rows = new RowRefreshers();
        // By their full names, a line each: the word "fade" was nowhere on the screen before.
        View line = fadeLine(ctx, clip, host, true, R.string.lane_b_audio_fade_in_slider, R.string.lane_b_audio_fade_out_slider, rows, () -> { rows.all(); after.run(); });
        rows.all();
        line.setTag(R.id.faditor_tag_row_refresh, (Runnable) rows::all);
        return line;
    }

    /** Both fades share ONE line (JoyRaptor 2026-08-23) — see fadeRow's {@code half}. */
    @NonNull
    private static LinearLayout fadeLine(@NonNull Context ctx, @NonNull AudioClip clip, @NonNull Host host, boolean ownLines, int in, int out,
                                         @NonNull RowRefreshers rows, @NonNull Runnable everyRow) {
        LinearLayout fades = new LinearLayout(ctx);
        fades.setOrientation(ownLines ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        fades.setGravity(Gravity.CENTER_VERTICAL);
        // The short "In" / "Out" words fit the half-width label column; each slider
        // still says its full name ("Fade in") to TalkBack.
        rows.add(fadeRow(ctx, fades, ctx.getString(in), true, clip, host, !ownLines, everyRow));
        rows.add(fadeRow(ctx, fades, ctx.getString(out), false, clip, host, !ownLines, everyRow));
        return fades;
    }

    /**
     * Writes through {@link AudioClip#setFadeInMs(long)} / {@code setFadeOutMs} — the same
     * two-key convention the timeline's fade drag handle writes, so the slider and the
     * handle cannot ever disagree about what a fade is.
     */
    @NonNull
    /**
     * @param half JoyRaptor, 2026-08-23: "Fade in and fade out should be on the same line. They
     *             don't need a full screen's width." When true the row narrows its label and
     *             value columns and takes an equal share of a horizontal parent, so the pair
     *             costs ONE line of drawer height instead of two. Height over the preview is
     *             the scarcest thing in this drawer.
     */
private static Runnable fadeRow(@NonNull Context ctx, @NonNull LinearLayout parent,
                                   @NonNull String label, boolean fadeIn,
                                   @NonNull AudioClip clip, @NonNull Host host,
                                   boolean half, @NonNull Runnable everyRow) {
        LinearLayout row = sliderRow(ctx);
        row.addView(PipDrawerTabs.rowIcon(ctx, fadeIn ? "audio_fade_in" : "audio_fade_out"));
        row.addView(inlineLabel(ctx, label, half ? HALF_LABEL_W : label.length() > 4 ? FULL_LABEL_W : LABEL_W));

        long maxFade = Math.max(1, clip.getTrimmedDurationMs() / 2);

        FineSeekBar bar = slider(ctx, fadeIn
                ? R.string.lane_b_audio_fade_in_slider
                : R.string.lane_b_audio_fade_out_slider);

        TextView value = valuePill(ctx, VALUE_W, fadeIn
                ? R.string.lane_b_audio_fade_in_value
                : R.string.lane_b_audio_fade_out_value);

        final Runnable[] selfRefresh = new Runnable[1];
        // A fade is written into the volume line, so the "points" row changes with it: re-read the whole tab.
        final Runnable refreshAll = everyRow;

        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Nullable List<VolumeKeyframe> beforeKfs;

            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser && !bar.isFineDriving()) return;
                setFade(clip, fadeIn, fadeMsOf(p, maxFade));
                value.setText(fmtMs(value.getContext(), readFade(clip, fadeIn)));
                host.onChanged();
            }
            // ONE undo step per gesture (§0 rule 7).
            @Override public void onStartTrackingTouch(SeekBar s) {
                beforeKfs = copyKeyframes(clip);
            }
            @Override public void onStopTrackingTouch(SeekBar s) {
                commitFadeGesture(ctx, clip, host, fadeIn, beforeKfs, refreshAll);
            }
        });

        row.addView(bar, sliderLp());
        row.addView(value);
        // TAP TO TYPE, in seconds ("0.5") — exactly 500ms is a fingertip lottery otherwise.
        value.setOnClickListener(v ->
                promptForFadeSeconds(ctx, clip, host, fadeIn, maxFade, refreshAll));
        if (half) {
            // A gap after each half: the In value ran straight into the Out label ("0msOut",
            // drawer sweep on the Note 9, 2026-09-25).
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (fadeIn) hlp.setMarginEnd(dp(ctx, 12));
            parent.addView(row, hlp);
        } else {
            parent.addView(row);
        }

        selfRefresh[0] = () -> {
            long cur = readFade(clip, fadeIn);
            value.setText(fmtMs(value.getContext(), cur));
            bar.setProgress(fadeProgressOf(cur, maxFade));
        };
        return selfRefresh[0];
    }

    // ── Tab 2: CLEAN ─────────────────────────────────────────────────────────────────────

    /**
     * The CLEAN tab (C2.U): offline denoise + loudness normalization through
     * {@link BakedAudioCache}, with live progress and a way back to the original.
     *
     * <p>BAKED per §6.2, and honest about it: these run ffmpeg OFFLINE over the clip's
     * trimmed source span and REPOINT the clip at the rendered file — the progress bar is
     * real because the wait is real. Applying records ONE undo step (its undo restores the
     * original uri and deletes the artifact), and while a bake is applied the tab offers
     * "Revert to original" directly, which survives session restarts via the clip's
     * {@link AudioClip#getBakedFromUri()} bookkeeping.</p>
     *
     * <p>{@code projectDir} and {@code cache} come in as parameters rather than through
     * {@link Host} so wiring this tab touches nothing else: the caller passes
     * {@code ProjectStorage.projectDir(id)} and one shared cache instance.</p>
     */
    /**
     * Clips with a bake IN FLIGHT (ids). The Clean tab is rebuilt every time the drawer
     * opens, so its {@code baking} local cannot see across close/reopen — without this,
     * reopening mid-bake offered a second "Reduce noise" tap that started a SECOND ffmpeg
     * job on the same clip: last writer wins on sourceUri and the loser's output is an
     * orphaned artifact eating disk.
     */
    private static final java.util.Set<String> BAKING_CLIP_IDS = new java.util.HashSet<>();

    /** True while the named clip has a bake running, regardless of drawer rebuilds. */
    public static boolean isBaking(@NonNull String clipId) {
        return BAKING_CLIP_IDS.contains(clipId);
    }

    /**
     * After the clip changes the file it plays: repaint and save, and re-read the clip's stored
     * waveform from the new file (an audio clip's own picture; a film clip's audio has none).
     */
    private static void afterSourceSwap(@NonNull Context ctx, @NonNull AudioParams clip,
                                        @NonNull Host host) {
        host.onChanged();
        host.onVoiceFxChanged(); // the preview players hold the old file until rebuilt
        if (clip instanceof com.fadcam.ui.faditor.model.AudioClip) {
            com.fadcam.ui.faditor.audio.SourceWaveform.refresh(ctx,
                    (com.fadcam.ui.faditor.model.AudioClip) clip, host::onChanged);
        }
    }

    @NonNull
    public static View cleanTab(@NonNull Context ctx, @NonNull AudioParams clip,
                                @NonNull Host host, @NonNull java.io.File projectDir,
                                @NonNull com.fadcam.ui.faditor.audio.BakedAudioCache cache,
                                @NonNull Runnable studioVoice) {
        LinearLayout root = column(ctx);
        final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        // Seeded from the CLIP-id registry, not a fresh local: a reopen mid-bake must show
        // the honest "Processing…" state, not an idle sheet inviting a duplicate job.
        final boolean[] baking = {BAKING_CLIP_IDS.contains(clip.getId())};

        TextView state = note(ctx, null);
        state.setPadding(dp(ctx, 8), dp(ctx, 4), dp(ctx, 8), dp(ctx, 6));
        root.addView(state);

        LinearLayout actions = row(ctx);
        // Three chips are wider than a 360dp phone. A plain row CLIPPED the last one off the
        // right edge with no sign it existed; scrolling keeps every chip reachable.
        android.widget.HorizontalScrollView actionScroll =
                new android.widget.HorizontalScrollView(ctx);
        actionScroll.setHorizontalScrollBarEnabled(false);
        actionScroll.addView(actions);
        root.addView(actionScroll);

        // Holder, not a plain local: the row's own listeners re-run this refresh, and a
        // lambda may not capture itself before its initializer completes.
        final Runnable[] refreshHolder = new Runnable[1];
        // The two process chips are built further down; the refresh puts them back each time
        // it rebuilds the row (it used to clear them for good after the first Revert).
        final java.util.List<View> applyChips = new java.util.ArrayList<>();
        // The state the row was last DRAWN for. Every redraw records it (a Revert tap redraws
        // too), so the drawer tick below sees a later undo as a change (Note 9, 11-14: after
        // Revert then Undo the row stayed on "original").
        final int[] shown = {-1};
        final Runnable refresh = () -> {
            shown[0] = stateOf(clip, baking[0]);
            actions.removeAllViews();
            if (baking[0]) {
                state.setText(R.string.lane_b_audio_bake_processing);
                return;
            }
            if (clip.isBakedSource()) {
                state.setText(R.string.lane_b_audio_bake_in_use);
            } else {
                state.setText(R.string.lane_b_audio_bake_offline);
            }
            TextView revert = chip(ctx, ctx.getString(R.string.lane_b_audio_revert));
            hoverLabel(revert, ctx.getString(R.string.lane_b_audio_revert_desc));
            revert.setTextColor(clip.isBakedSource() ? TXT : TXT_DIM);
            revert.setOnClickListener(v -> {
                if (!clip.isBakedSource() || baking[0]) return;
                String origUri = clip.getBakedFromUri();
                String bakedPath = clip.getBakedFromFile();
                java.io.File bakedFile =
                        bakedPath == null ? null : new java.io.File(bakedPath);
                clip.setSourceUri(android.net.Uri.parse(origUri));
                clip.setBakedFrom(null, null);
                // redo = revert again; undo = back to the processed file. These two were swapped
                // (Undo of a Revert left the original playing), and the processed file was a bare
                // path rather than a file link. The processed file is KEPT: Undo needs it, and a
                // later Fix or Clean of the same span reuses it (STU-B2, 11-13).
                final android.net.Uri bakedUri = bakedFile != null
                        ? android.net.Uri.fromFile(bakedFile) : android.net.Uri.parse(origUri);
                host.recordUndo(ctx.getString(R.string.lane_b_audio_revert),
                        () -> {
                            clip.setSourceUri(android.net.Uri.parse(origUri));
                            clip.setBakedFrom(null, null);
                            afterSourceSwap(ctx, clip, host);
                        },
                        () -> {
                            clip.setSourceUri(bakedUri);
                            clip.setBakedFrom(origUri, bakedPath);
                            afterSourceSwap(ctx, clip, host);
                        });
                afterSourceSwap(ctx, clip, host);
                if (refreshHolder[0] != null) refreshHolder[0].run();
            });
            actions.addView(revert);
            if (!clip.isBakedSource()) {
                for (View c : applyChips) {
                    if (c.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) c.getParent()).removeView(c);
                    actions.addView(c);
                }
            }
        };
        refresh.run();
        refreshHolder[0] = refresh;

        // One apply action per chain; both share the bracket below.
        class Apply implements Runnable {
            private final String chain;
            private final String label;
            Apply(String chain, String label) { this.chain = chain; this.label = label; }

            @Override public void run() {
                if (baking[0] || clip.isBakedSource()) return;
                baking[0] = true;
                BAKING_CLIP_IDS.add(clip.getId());
                refresh.run();
                long startMs = clip.getInPointMs();
                long endMs = clip.getOutPointMs();
                com.fadcam.ui.faditor.audio.BakedAudioCache.Request req =
                        new com.fadcam.ui.faditor.audio.BakedAudioCache.Request(
                                clip.getSourceUri(), startMs, endMs, chain);
                cache.bakeAsync(projectDir, req,
                        frac -> main.post(() -> state.setText(frac < 0
                                ? ctx.getString(R.string.lane_b_audio_bake_processing)
                                : ctx.getString(R.string.lane_b_audio_bake_progress,
                                        label, Math.round(frac * 100f)))),
                        (result, error) -> main.post(() -> {
                            baking[0] = false;
                            BAKING_CLIP_IDS.remove(clip.getId());
                            if (result == null) {
                                state.setText(ctx.getString(R.string.lane_b_audio_bake_failed,
                                        error != null ? error : "?"));
                                return;
                            }
                            String origUri = clip.getSourceUri().toString();
                            java.io.File bakedFile = result.bakedFile;
                            android.net.Uri baked = android.net.Uri.fromFile(bakedFile);
                            clip.setSourceUri(baked);
                            clip.setBakedFrom(origUri, bakedFile.getAbsolutePath());
                            // Undo keeps the processed file: Redo plays it again (it used to be
                            // deleted here, and Redo then pointed at a missing file).
                            host.recordUndo(label,
                                    () -> {
                                        clip.setSourceUri(baked);
                                        clip.setBakedFrom(origUri,
                                                bakedFile.getAbsolutePath());
                                        afterSourceSwap(ctx, clip, host);
                                    },
                                    () -> {
                                        clip.setSourceUri(android.net.Uri.parse(origUri));
                                        clip.setBakedFrom(null, null);
                                        afterSourceSwap(ctx, clip, host);
                                    });
                            afterSourceSwap(ctx, clip, host);
                            refresh.run();
                        }));
            }
        }
        TextView voice = chip(ctx, ctx.getString(R.string.studio_voice));
        hoverLabel(voice, ctx.getString(R.string.studio_voice_hint));
        voice.setOnClickListener(v -> studioVoice.run());
        applyChips.add(voice);
        TextView dn = chip(ctx, ctx.getString(R.string.lane_b_audio_denoise));
        hoverLabel(dn, ctx.getString(R.string.lane_b_audio_denoise_desc));
        dn.setOnClickListener(v -> new Apply(
                com.fadcam.ui.faditor.audio.BakedAudioCache.CHAIN_DENOISE,
                ctx.getString(R.string.lane_b_audio_denoise)).run());
        applyChips.add(dn);
        TextView ln = chip(ctx, ctx.getString(R.string.lane_b_audio_normalize));
        hoverLabel(ln, ctx.getString(R.string.lane_b_audio_normalize_desc));
        ln.setOnClickListener(v -> new Apply(
                com.fadcam.ui.faditor.audio.BakedAudioCache.CHAIN_LOUDNORM,
                ctx.getString(R.string.lane_b_audio_normalize)).run());
        applyChips.add(ln);
        refresh.run();
        // Undo/Redo change the clip behind this tab: the drawer's row tick re-checks it and
        // rebuilds only when processed/original/busy actually changed.
        root.setTag(R.id.faditor_tag_row_refresh, (Runnable) () -> {
            int now = stateOf(clip, baking[0]);
            if (now != shown[0]) refresh.run();
        });

        root.addView(note(ctx, ctx.getString(R.string.lane_b_audio_bake_note)));
        return root;
    }

    private static int stateOf(@NonNull AudioParams clip, boolean baking) {
        return baking ? 2 : clip.isBakedSource() ? 1 : 0;
    }

    // ── Tab 3: FX ────────────────────────────────────────────────────────────────────────

    /**
     * C7: A/B bypass of the WHOLE real-time FX chain. One flag, session-scoped, read by
     * whatever wires the chain into preview/export (C1.E) — flipping it must mute every
     * effect at once so a tuned sound can be compared against the untouched source.
     *
     * <p>HONESTY (§0 rule 6): until that wiring lands, no engine reads this flag, so the
     * toggle says exactly that in its toast and the FX tab carries the standing note. The
     * control is not pretending to do something it does not; it is the switch the engine
     * will be wired to, shipped first so the wiring has a consumer on day one.</p>
     */
    public static volatile boolean fxChainBypassed = false;

    /**
     * C6: live gain reduction reported by the wired chain's compressor, in dB (0 = no
     * reduction). {@code Float.NaN} means nothing has reported yet — the bar rests at zero.
     * The engine calls {@link #reportGainReductionDb} per buffer or per tick; the drawer only
     * ever READS it, so preview and export can both feed it without touching this class.
     */
    public static volatile float reportedGainReductionDb = Float.NaN;

    /** Engine-side hook: report the compressor's current gain reduction in dB. */
    public static void reportGainReductionDb(float db) {
        reportedGainReductionDb = db;
    }

    /**
     * The FX tab (C6): the compressor's gain-reduction bar — because a compressor tuned blind
     * is guesswork. The bar is ALWAYS drawn (G18 resting-state rule): full-width dim track,
     * fill showing how many dB are being pushed down right now, value readout beside it.
     * Scale is 0..−12 dB, the range where vocal compression actually lives.
     */
    @NonNull
    public static View fxTab(@NonNull Context ctx, @NonNull Host host) {
        return fxTab(ctx, host, null);
    }

    /**
     * FX tab with the PER-CLIP voice-chain switch. Pass the clip the drawer is really for —
     * for the clip-audio shelf drawer that is the REAL {@code Clip}, not a proxy, so the
     * setting cannot die with a throwaway object (the pan lesson, {@code levelTab}).
     * {@code null} omits the row (no dead controls).
     *
     * <p>This is §2's "Clean" intent as one honest control until the full Clean/Tone tabs
     * exist: the chain it gates is de-hum, low cut, gate, presence boost, compressor,
     * de-esser and limiter — speech processing that must be ASKED for per clip, because on
     * music it chops tails and dulls cymbals.</p>
     */
    @NonNull
    public static View fxTab(@NonNull Context ctx, @NonNull Host host,
                             @Nullable AudioParams clip) {
        LinearLayout root = column(ctx);

        if (clip != null) {
            // Record 06's drawer checkbox (.dcb): box, then its label, and the whole 44dp line
            // is the target. It was a platform Switch beside a separate label, which drew in
            // the theme's colours rather than the object's and only the thumb was tappable.
            // Same CompoundButton, same listener, same checked state — only the look moved.
            android.widget.CheckBox vSwitch = checkBox(ctx, ctx.getString(R.string.lane_b_audio_voice));
            vSwitch.setChecked(clip.isVoiceFxEnabled());
            vSwitch.setOnCheckedChangeListener((b, on) -> {
                if (on == clip.isVoiceFxEnabled()) return;
                final boolean before = !on;
                host.recordUndo(ctx.getString(R.string.lane_b_audio_voice_undo),
                        () -> clip.setVoiceFxEnabled(on),
                        () -> clip.setVoiceFxEnabled(before));
                clip.setVoiceFxEnabled(on);
                JoyToast.makeText(ctx, on
                                ? R.string.lane_b_audio_voice_on
                                : R.string.lane_b_audio_voice_off,
                        Toast.LENGTH_SHORT).show();
                host.onVoiceFxChanged();
                host.onChanged();
            });
            root.addView(vSwitch);

            TextView vNote = note(ctx, ctx.getString(R.string.lane_b_audio_voice_note));
            vNote.setPadding(dp(ctx, 8), dp(ctx, 2), dp(ctx, 8), dp(ctx, 4));
            root.addView(vNote);
        }

        // D8: the door to audio-reactive links — pick a band of THIS clip's sound, a target
        // property on an overlay clip, and the linker writes ordinary editable keyframes.
        if (host.supportsAudioReactiveLink()) {
            TextView linkBtn = chip(ctx, ctx.getString(R.string.lane_b_audio_beat_link_chip));
            hoverLabel(linkBtn, ctx.getString(R.string.lane_b_audio_beat_link));
            linkBtn.setOnClickListener(v -> host.onAudioReactiveLinkRequested());
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) linkBtn.getLayoutParams();
            lp.topMargin = dp(ctx, 6);
            root.addView(linkBtn, lp);

            root.addView(note(ctx, ctx.getString(R.string.lane_b_audio_beat_link_note)));
        }

        root.addView(sectionLabel(ctx, ctx.getString(R.string.lane_b_audio_comp)));

        GainReductionBar bar = new GainReductionBar(ctx);
        bar.setContentDescription(ctx.getString(R.string.lane_b_audio_gain_meter));
        root.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 10)));

        LinearLayout valRow = row(ctx);
        // A number the machine reports: record 06's mono value face, read-only so no pill.
        TextView value = text(ctx, 11f, TXT);
        com.fadcam.ui.type.Type.mono(value, com.fadcam.ui.type.Type.SEMIBOLD);
        value.setPadding(dp(ctx, 8), 0, dp(ctx, 8), 0);
        valRow.addView(value, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(valRow);

        // §0 rule 6: say what the control IS, including when it cannot be live yet.
        TextView note = note(ctx, null);
        root.addView(note);

        Runnable refresh = () -> {
            float gr = reportedGainReductionDb;
            boolean live = !Float.isNaN(gr);
            bar.setLevelDb(live ? Math.max(0f, -gr) : 0f);
            value.setText(fmtGr(value.getContext(), live ? gr : 0f));
            note.setText(fxChainBypassed
                    ? R.string.lane_b_audio_comp_bypassed
                    : live ? R.string.lane_b_audio_comp_live
                    : R.string.lane_b_audio_comp_idle);
        };
        refresh.run();
        // Same row-refresh contract as levelTab: PipDrawerTabs.refreshRows walks the showing
        // drawer on every playhead tick, so the bar tracks live GR without owning a timer.
        root.setTag(R.id.faditor_tag_row_refresh, refresh);
        return root;
    }

    @NonNull
    private static String fmtGr(@NonNull Context ctx, float negativeDb) {
        return ctx.getString(R.string.audio_readout_db, negativeDb);
    }

    /**
     * The gain-reduction meter itself: a horizontal track whose fill grows RIGHT-TO-LEFT as
     * the compressor pushes the level down — reduction reads as subtraction, leftward.
     */
    private static final class GainReductionBar extends android.view.View {
        /** The same 18%-white track every drawer slider sits on, so a meter reads as one. */
        private static final int TRACK_COLOR = ObjectDrawer.Kit.TRACK;
        private static final int FILL_COLOR = Studio.CAREFUL;
        /** Full scale: 12 dB of reduction sweeps the whole bar. */
        private static final float MAX_DB = 12f;
        private final android.graphics.Paint trackPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint fillPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private float level01 = 0f;

        GainReductionBar(@NonNull Context ctx) {
            super(ctx);
        }

        void setLevelDb(float reductionDb) {
            float f = Math.max(0f, Math.min(1f, reductionDb / MAX_DB));
            if (Math.abs(f - level01) > 0.002f) {
                level01 = f;
                invalidate();
            }
        }

        @Override
        protected void onDraw(@NonNull android.graphics.Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float r = h / 2f;
            trackPaint.setColor(TRACK_COLOR);
            canvas.drawRoundRect(0f, 0f, w, h, r, r, trackPaint);
            if (level01 > 0.005f) {
                fillPaint.setColor(FILL_COLOR);
                canvas.drawRoundRect(w - w * level01, 0f, w, h, r, r, fillPaint);
            }
        }
    }

    // ── shared builders (the PipDrawerTabs idiom) ────────────────────────────────────────

    @NonNull
    private static LinearLayout column(@NonNull Context ctx) {
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(Math.round(14 * d), 0, Math.round(14 * d), Math.round(10 * d));
        return l;
    }

    @NonNull
    private static LinearLayout row(@NonNull Context ctx) {
        // STU-4b (audit fix 8): the drawer's own row (.dr: centred, 46dp), with this tab's padding
        LinearLayout l = ObjectDrawer.Kit.row(ctx);
        l.setPadding(0, dp(ctx, 6), 0, dp(ctx, 2));
        return l;
    }

    // ── the drawer kit — ObjectDrawer.Kit, asked for by this file's old names ──────────
    // These used to be a private copy of the kit (drawer audit 2026-09-24, A1-A8). They are
    // thin now: each says which Kit piece a control is, plus the one local layout fact the
    // Kit does not know (a padding, a width).

    /** Inline row label width (dp), and the narrower one for the paired fade rows. */
    private static final int LABEL_W = 44;
    private static final int HALF_LABEL_W = 28;
    /** A fade by its full name, "Fade out", as the Volume panel shows it. */
    private static final int FULL_LABEL_W = 60;
    /**
     * Value width (dp). FIXED, not wrap: a readout that grew from "95%" to "100%" would
     * shorten the slider beside it mid-drag. The same 46dp the Transform rows use.
     */
    private static final int VALUE_W = 46;

    /** Record 06 {@code .dr}: a 46dp line, centred — "controls look 26dp; the row is the target". */
    @NonNull
    private static LinearLayout sliderRow(@NonNull Context ctx) {
        return ObjectDrawer.Kit.row(ctx);
    }

    @NonNull
    private static LinearLayout.LayoutParams sliderLp() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    /**
     * Plain drawer text: body face in {@code colour}. No drop shadow — the other drawers
     * dropped theirs, and one drawer's words looking heavier was the mismatch (A2).
     */
    @NonNull
    private static TextView text(@NonNull Context ctx, float sp, int colour) {
        TextView t = new TextView(ctx);
        t.setTextColor(colour);
        t.setTextSize(sp);
        com.fadcam.ui.type.Type.body(t, com.fadcam.ui.type.Type.REGULAR);
        return t;
    }

    /** Record 06 {@code .dsec}, from the Kit; the side padding lines it up with this tab's notes. */
    @NonNull
    private static TextView sectionLabel(@NonNull Context ctx, @NonNull String label) {
        TextView t = ObjectDrawer.Kit.sectionLabel(ctx, label);
        t.setPadding(dp(ctx, 8), dp(ctx, 7), dp(ctx, 8), dp(ctx, 3));
        return t;
    }

    /** A row's leading label: the Kit's 11sp row label, as every other drawer's (A2). */
    @NonNull
    private static TextView inlineLabel(@NonNull Context ctx, @NonNull String label, int widthDp) {
        return ObjectDrawer.Kit.rowLabel(ctx, label, widthDp);
    }

    /** A short explanatory line: the Kit's note, indented to this tab's text column. */
    @NonNull
    private static TextView note(@NonNull Context ctx, @Nullable String line) {
        TextView t = ObjectDrawer.Kit.note(ctx, line != null ? line : "");
        t.setPadding(dp(ctx, 8), dp(ctx, 2), dp(ctx, 8), 0);
        return t;
    }

    /** Record 06 {@code .dchip}: the Kit's chip, placed, with press feedback (A3). */
    @NonNull
    private static TextView chip(@NonNull Context ctx, @NonNull String label) {
        TextView t = ObjectDrawer.Kit.chip(ctx, label);
        t.setLayoutParams(ObjectDrawer.Kit.chipLp(ctx));
        ObjectDrawer.Kit.pressable(t);
        return t;
    }

    /**
     * A tap-to-type number: the Kit's value face — the SAME readout the Transform rows show
     * (A4) — underlined, as they are, to say it is editable.
     */
    @NonNull
    private static TextView valuePill(@NonNull Context ctx, int widthDp, int hoverRes) {
        TextView t = ObjectDrawer.Kit.value(ctx, widthDp);
        t.setSingleLine(true);
        com.fadcam.ui.WordFit.shrinkWhenCut(t, 6f);     // "100%" whole at the biggest text (ACC-1c)
        t.setPaintFlags(t.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
        t.setPadding(0, dp(ctx, 6), 0, dp(ctx, 6));
        // Tooltip only, no contentDescription: a description would REPLACE the live number
        // for a screen reader, and the number is the thing being read.
        androidx.core.view.ViewCompat.setTooltipText(t, ctx.getString(hoverRes));
        return t;
    }

    /** Record 06 {@code .dsl}, from the Kit (A5): the audio accent, because the host set it. */
    @NonNull
    private static FineSeekBar slider(@NonNull Context ctx, int nameRes) {
        FineSeekBar bar = new FineSeekBar(ctx);
        bar.setMax(SLIDER_STEPS);
        ObjectDrawer.Kit.styleSlider(bar);
        bar.setContentDescription(ctx.getString(nameRes));
        // W1-P008: the one slider: a ghost of the start value, magnets at the low end and the start.
        bar.setStudioRow(0, SLIDER_STEPS, 0f);
        return bar;
    }

    /**
     * Record 06 {@code .dcb}: a platform CheckBox in the Kit's colours (A6). The whole 44dp
     * line is the target.
     */
    @NonNull
    private static android.widget.CheckBox checkBox(@NonNull Context ctx, @NonNull String label) {
        android.widget.CheckBox cb = new android.widget.CheckBox(ctx);
        cb.setText(label);
        ObjectDrawer.Kit.styleCheck(cb);
        cb.setMinHeight(dp(ctx, 44));
        return cb;
    }

    /** Spoken name AND hover tooltip, through the Kit (A7). */
    private static void hoverLabel(@NonNull View v, @NonNull CharSequence label) {
        ObjectDrawer.Kit.describe(v, label);
    }

    private static float density(@NonNull Context ctx) {
        return ctx.getResources().getDisplayMetrics().density;
    }

    private static int dp(@NonNull Context ctx, float v) {
        return Math.round(v * density(ctx));
    }

    // ── model plumbing ───────────────────────────────────────────────────────────────────

    /** Clip-local ms of a timeline position — the domain the envelope keys live in. */
    private static long localMs(@NonNull AudioParams clip, long timelineMs) {
        return timelineMs - clip.getOffsetMs();
    }

    /**
     * The audible level at a clip-local time: the envelope when armed (it OVERRIDES the
     * whole-clip gain, both in preview and at export), else the flat gain.
     */
    private static float levelAt(@NonNull AudioParams clip, long localMs) {
        return clip.gainAtClipMs(localMs);
    }

    /**
     * Left and right level of this clip at the playhead, linear (1 = full scale): its source
     * peak there × its gain there × the export's equal-power pan gains. Zero when the playhead is
     * off the clip or the clip is muted. Read every frame, so a slider drag shows at once.
     */
    @NonNull
    private static float[] clipLevelsAtPlayhead(@NonNull AudioClip clip, @NonNull Host host,
                                                boolean panned) {
        float[] out = new float[2];
        long local = localMs(clip, host.playheadMs());
        if (clip.isMuted() || local < 0 || local > clip.getTrimmedDurationMs()) return out;
        float gain = levelAt(clip, local);
        if (gain <= 0f) return out;
        float amp = clip.amplitudeAt(local);
        if (amp < 0f) amp = host.sourceAmplitudeAt(local);
        float pan = panned ? clip.panAtClipMs(local) : 0f;
        out[0] = com.fadcam.ui.faditor.tools.sound.LevelMeterView.LevelZones
                .channelLevel(amp, gain, pan, false);
        out[1] = com.fadcam.ui.faditor.tools.sound.LevelMeterView.LevelZones
                .channelLevel(amp, gain, pan, true);
        return out;
    }

    /** The current pan at a clip-local time (no envelope for pan yet). */
    /** The pan heard at the playhead: its keys when it has any, else the flat pan (AUD-1 E1). */
    private static float panAt(@NonNull AudioParams clip, @NonNull Host host) {
        return clip.panAtClipMs(panLocalMs(clip, host));
    }

    /** The playhead on the clip's own clock, held inside the clip. */
    private static long panLocalMs(@NonNull AudioParams clip, @NonNull Host host) {
        long local = localMs(clip, host.playheadMs());
        return Math.max(0L, Math.min(Math.max(0L, clip.getTrimmedDurationMs()), local));
    }

    /** A pan key within 60 ms of {@code localMs}, or null. */
    @Nullable
    private static Long panKeyNear(@NonNull AudioParams clip, long localMs) {
        for (Long t : clip.getPanKeys().keySet()) if (Math.abs(t - localMs) <= 60L) return t;
        return null;
    }

    /** A clip's whole pan (flat value, keys, channel choice), for one undo step. */
    private static final class PanState {
        final float pan;
        final java.util.TreeMap<Long, Float> keys;
        final int mode;

        PanState(@NonNull AudioParams c) {
            pan = c.getPan();
            keys = new java.util.TreeMap<>(c.getPanKeys());
            mode = c.getChannelMode();
        }

        void apply(@NonNull AudioParams c) {
            c.setPan(pan);
            c.setPanKeys(keys);
            c.setChannelMode(mode);
        }

        boolean same(@NonNull PanState o) {
            return pan == o.pan && mode == o.mode && keys.equals(o.keys);
        }
    }

    /** Write a pan value — no envelope support yet, just flat pan. */
    private static void writePan(@NonNull AudioParams clip, @NonNull Host host, float pan) {
        if (clip.hasPanKeys()) {
            // AUD-1 (E1): keyed pan: write (or add) the key under the playhead.
            java.util.TreeMap<Long, Float> keys = new java.util.TreeMap<>(clip.getPanKeys());
            long at = panLocalMs(clip, host);
            Long near = panKeyNear(clip, at);
            keys.put(near != null ? near : at, pan);
            clip.setPanKeys(keys);
            return;
        }
        clip.setPan(pan);
    }

    /**
     * Route a slider/value write to whatever is LIVE: an envelope point under the playhead
     * when the envelope is armed (clamped to the clip — a key outside it could never be
     * heard or seen), else the whole-clip flat gain. {@code gain} is the FINAL audible
     * gain the user sees on the row; B1.Q stores it as a MULTIPLIER over volumeLevel, so
     * moving the slider later rescales the whole envelope instead of stranding stale peaks.
     */
    private static void writeLevel(@NonNull AudioParams clip, @NonNull Host host,
                                   float gain, long localMs) {
        if (clip.hasVolumeKeyframes()
                && localMs >= 0 && localMs <= clip.getTrimmedDurationMs()) {
            clip.addOrUpdateVolumeKeyframe(localMs, multiplierFor(clip, gain));
        } else {
            clip.setVolumeLevel(gain);
        }
    }

    /** Desired FINAL gain → stored envelope multiplier (B1.Q). Silent clip → 0. */
    private static float multiplierFor(@NonNull AudioParams clip, float finalGain) {
        float lvl = clip.getVolumeLevel();
        if (lvl < 0.0001f) return 0f;
        return Math.max(0f, Math.min(2f, finalGain / lvl));
    }

    private static void setFade(@NonNull AudioClip clip, boolean fadeIn, long fadeMs) {
        if (fadeIn) clip.setFadeInMs(fadeMs); else clip.setFadeOutMs(fadeMs);
    }

    private static long readFade(@NonNull AudioClip clip, boolean fadeIn) {
        return fadeIn ? clip.getFadeInMs() : clip.getFadeOutMs();
    }

    private static float gainOf(int progress) {
        return progress / (float) SLIDER_STEPS * 2f;
    }

    private static int progressOf(float gain) {
        return Math.round(Math.max(0f, Math.min(2f, gain)) / 2f * SLIDER_STEPS);
    }


    /**
     * Slider position to fade length, on a square curve: the range is half the clip, so on a long
     * song an even slider jumped to 24 s for a short drag (Note 9, 10-28). Squared, the first half
     * of the travel covers the first quarter of the range, where most fades are.
     */
    private static long fadeMsOf(int progress, long maxFade) {
        float f = Math.max(0, Math.min(SLIDER_STEPS, progress)) / (float) SLIDER_STEPS;
        return Math.round(f * f * maxFade);
    }

    /** The inverse of {@link #fadeMsOf}. */
    private static int fadeProgressOf(long fadeMs, long maxFade) {
        float f = Math.max(0, Math.min(maxFade, fadeMs)) / (float) maxFade;
        return Math.round((float) Math.sqrt(f) * SLIDER_STEPS);
    }

    @NonNull
    private static List<VolumeKeyframe> copyKeyframes(@NonNull AudioParams clip) {
        List<VolumeKeyframe> out = new ArrayList<>();
        for (VolumeKeyframe kf : clip.getVolumeKeyframes()) {
            out.add(new VolumeKeyframe(kf.timeMs, kf.volume));
        }
        return out;
    }

    private static boolean sameEnvelope(@Nullable List<VolumeKeyframe> a,
                                        @NonNull List<VolumeKeyframe> b) {
        if (a == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i).timeMs != b.get(i).timeMs
                    || Float.floatToIntBits(a.get(i).volume)
                            != Float.floatToIntBits(b.get(i).volume)) {
                return false;
            }
        }
        return true;
    }

    private static void restoreEnvelope(@NonNull AudioParams clip,
                                        @NonNull List<VolumeKeyframe> kfs,
                                        float volumeLevel) {
        clip.setVolumeKeyframes(kfs);
        clip.setVolumeLevel(volumeLevel);
    }

    private static boolean onKeyNear(@NonNull AudioParams clip, long localMs) {
        for (VolumeKeyframe kf : clip.getVolumeKeyframes()) {
            if (Math.abs(kf.timeMs - localMs) <= KEY_TOLERANCE_MS) return true;
        }
        return false;
    }

    /** Hollow-diamond tap: drop a key AT the current audible level (then drag the slider). */
    private static void dropKeyHere(@NonNull Context ctx, @NonNull AudioParams clip,
                                    @NonNull Host host, @Nullable Runnable refresh) {
        long local = localMs(clip, host.playheadMs());
        if (local < 0 || local > clip.getTrimmedDurationMs()) return; // span query guards first
        List<VolumeKeyframe> before = copyKeyframes(clip);
        clip.addOrUpdateVolumeKeyframe(local, multiplierFor(clip, levelAt(clip, local)));
        List<VolumeKeyframe> after = copyKeyframes(clip);
        host.recordUndo(ctx.getString(R.string.lane_b_audio_undo_envelope_point),
                () -> { clip.setVolumeKeyframes(after); notifyChanged(host, refresh); },
                () -> { clip.setVolumeKeyframes(before); notifyChanged(host, refresh); });
        host.onChanged();
    }

    /** Solid-diamond ×: remove THIS key (the nearest within tolerance). */
    private static void deleteKeyHere(@NonNull Context ctx, @NonNull AudioParams clip,
                                      @NonNull Host host, @Nullable Runnable refresh) {
        long local = localMs(clip, host.playheadMs());
        List<VolumeKeyframe> before = copyKeyframes(clip);
        boolean removed = clip.getVolumeKeyframes()
                .removeIf(kf -> Math.abs(kf.timeMs - local) <= KEY_TOLERANCE_MS);
        if (!removed) return;
        List<VolumeKeyframe> after = copyKeyframes(clip);
        host.recordUndo(ctx.getString(R.string.lane_b_audio_undo_delete_point),
                () -> { clip.setVolumeKeyframes(after); notifyChanged(host, refresh); },
                () -> { clip.setVolumeKeyframes(before); notifyChanged(host, refresh); });
        host.onChanged();
    }

    /** ‹ › : seek the playhead to the nearest key strictly before / after it. */
    private static void nudgeToKey(@NonNull AudioParams clip, @NonNull Host host, int dir) {
        long local = localMs(clip, host.playheadMs());
        VolumeKeyframe best = null;
        long bestDelta = Long.MAX_VALUE;
        for (VolumeKeyframe kf : clip.getVolumeKeyframes()) {
            long delta = dir > 0 ? kf.timeMs - local : local - kf.timeMs;
            if (delta > 0 && delta < bestDelta) { bestDelta = delta; best = kf; }
        }
        if (best != null) host.seekTo(clip.getOffsetMs() + best.timeMs);
    }

    private static void notifyChanged(@NonNull Host host, @Nullable Runnable refresh) {
        host.onChanged();
        if (refresh != null) refresh.run();
    }

    // ── undo commits (one step per gesture) ──────────────────────────────────────────────

    private static void commitLevelGesture(@NonNull Context ctx,
                                           @NonNull AudioParams clip, @NonNull Host host,
                                           @Nullable List<VolumeKeyframe> beforeKfs,
                                           float beforeVol, @Nullable Runnable refresh) {
        List<VolumeKeyframe> afterKfs = copyKeyframes(clip);
        float afterVol = clip.getVolumeLevel();
        if (beforeKfs == null || (sameEnvelope(beforeKfs, afterKfs) && beforeVol == afterVol)) {
            return;
        }
        host.recordUndo(ctx.getString(R.string.lane_b_audio_undo_level),
                () -> { restoreEnvelope(clip, afterKfs, afterVol); notifyChanged(host, refresh); },
                () -> { restoreEnvelope(clip, beforeKfs, beforeVol); notifyChanged(host, refresh); });
    }

    private static void commitFadeGesture(@NonNull Context ctx,
                                          @NonNull AudioParams clip, @NonNull Host host,
                                          boolean fadeIn,
                                          @Nullable List<VolumeKeyframe> beforeKfs,
                                          @Nullable Runnable refresh) {
        if (beforeKfs == null) return;
        List<VolumeKeyframe> afterKfs = copyKeyframes(clip);
        if (sameEnvelope(beforeKfs, afterKfs)) return;
        String label = ctx.getString(fadeIn ? R.string.lane_b_audio_fade_in_slider
                : R.string.lane_b_audio_fade_out_slider);
        host.recordUndo(label,
                () -> { clip.setVolumeKeyframes(afterKfs); notifyChanged(host, refresh); },
                () -> { clip.setVolumeKeyframes(beforeKfs); notifyChanged(host, refresh); });
    }

    // ── type-an-exact-value dialogs ──────────────────────────────────────────────────────

    private static void promptForGain(@NonNull Context ctx, @NonNull AudioParams clip,
                                      @NonNull Host host, @Nullable Runnable refresh) {
        float[] pad = dialogPadding(ctx);
        EditText input = new EditText(ctx);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setText(trimNumber(levelAt(clip, localMs(clip, host.playheadMs())) * 100f));
        input.setSelectAllOnFocus(true);
        input.setHint(R.string.lane_b_audio_prompt_level_hint);
        LinearLayout wrap = column(ctx);
        wrap.setPadding((int) pad[0], (int) pad[1], (int) pad[0], 0);
        wrap.addView(input);

        confirmDialog(ctx, ctx.getString(R.string.lane_b_audio_prompt_level), wrap, () -> {
            Float typed = leadingNumber(input.getText().toString());
            if (typed == null) return;
            List<VolumeKeyframe> before = copyKeyframes(clip);
            float beforeVol = clip.getVolumeLevel();
            writeLevel(clip, host, Math.max(0f, Math.min(2f, typed / 100f)),
                    localMs(clip, host.playheadMs()));
            commitLevelGesture(ctx, clip, host, before, beforeVol, refresh);
            notifyChanged(host, refresh);
        });
        input.requestFocus();
    }

    private static void promptForPan(@NonNull Context ctx, @NonNull AudioParams clip,
                                     @NonNull Host host, @Nullable Runnable refresh) {
        float[] pad = dialogPadding(ctx);
        EditText input = new EditText(ctx);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setText(trimNumber(panAt(clip, host) * 100f));
        input.setSelectAllOnFocus(true);
        input.setHint(R.string.lane_b_audio_prompt_pan_hint);
        LinearLayout wrap = column(ctx);
        wrap.setPadding((int) pad[0], (int) pad[1], (int) pad[0], 0);
        wrap.addView(input);

        confirmDialog(ctx, ctx.getString(R.string.lane_b_audio_prompt_pan), wrap, () -> {
            Float typed = leadingNumber(input.getText().toString());
            if (typed == null) return;
            float now = Math.max(-1f, Math.min(1f, typed / 100f));
            if (panAt(clip, host) == now) return;
            PanState was = new PanState(clip);
            writePan(clip, host, now);
            PanState after = new PanState(clip);
            // Rule 7: a typed value is a mutation like a drag — it gets an undo step.
            host.recordUndo(ctx.getString(R.string.lane_b_audio_pan_slider),
                    () -> { after.apply(clip); host.onChanged(); },
                    () -> { was.apply(clip); host.onChanged(); });
            host.onChanged();
            if (refresh != null) refresh.run();
        });
        input.requestFocus();
    }

private static void promptForFadeSeconds(@NonNull Context ctx, @NonNull AudioClip clip,
                                         @NonNull Host host, boolean fadeIn,
                                         long maxFade, @Nullable Runnable refresh) {
        float[] pad = dialogPadding(ctx);
        EditText input = new EditText(ctx);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setText(com.fadcam.ui.faditor.util.TypedNumber.shown(trimNumber(readFade(clip, fadeIn) / 1000f)));
        input.setSelectAllOnFocus(true);
        input.setHint(ctx.getString(R.string.lane_b_audio_prompt_fade_hint,
                trimNumber(maxFade / 1000f)));
        LinearLayout wrap = column(ctx);
        wrap.setPadding((int) pad[0], (int) pad[1], (int) pad[0], 0);
        wrap.addView(input);

        confirmDialog(ctx, ctx.getString(R.string.lane_b_audio_fade_prompt,
                ctx.getString(fadeIn ? R.string.lane_b_audio_fade_in_slider
                        : R.string.lane_b_audio_fade_out_slider)), wrap, () -> {
            Float typed = leadingNumber(input.getText().toString());
            if (typed == null) return;
            List<VolumeKeyframe> before = copyKeyframes(clip);
            long ms = Math.round(Math.max(0f, Math.min(maxFade / 1000f, typed)) * 1000f);
            setFade(clip, fadeIn, ms);
            commitFadeGesture(ctx, clip, host, fadeIn, before, refresh);
            notifyChanged(host, refresh);
        });
        input.requestFocus();
    }

    private static void confirmDialog(@NonNull Context ctx, @NonNull String title,
                                      @NonNull View body, @NonNull Runnable onOk) {
        StudioDialog.builder(ctx).kind(DialogKind.YES_NO)
                .setTitle(title)
                .setView(body)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dlg, w) -> onOk.run())
                .show();
    }

    /** The {h, v} dialog-content padding, in px. */
    private static float[] dialogPadding(@NonNull Context ctx) {
        float d = ctx.getResources().getDisplayMetrics().density;
        return new float[]{20 * d, 8 * d};
    }

    // ── formatting ───────────────────────────────────────────────────────────────────────

    @NonNull
    private static String fmtGain(float gain) {
        return Math.round(gain * 100f) + "%";
    }

    @NonNull
    private static String fmtPan(@NonNull Context ctx, float pan) {
        if (pan == 0f) return ctx.getString(R.string.audio_readout_pan_centre);
        int pct = Math.round(Math.abs(pan) * 100f);
        return ctx.getString(pan > 0 ? R.string.audio_readout_pan_right
                : R.string.audio_readout_pan_left, pct);
    }

    @NonNull
    private static String fmtMs(@NonNull Context ctx, long ms) {
        if (ms < 1000) return ctx.getString(R.string.audio_readout_ms, ms);
        return ctx.getString(R.string.audio_readout_seconds, ms / 1000f);
    }

    /** "500" not "500.0"; keeps decimals only when they carry information. */
    @NonNull
    private static String trimNumber(float v) {
        if (Math.abs(v - Math.round(v)) < 0.005f) return String.valueOf(Math.round(v));
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    /** The first number in {@code s}, or null (same reader as PipDrawerTabs). */
    @Nullable
    private static Float leadingNumber(@NonNull String s) {
        return com.fadcam.ui.faditor.util.TypedNumber.leading(s);
    }
}
