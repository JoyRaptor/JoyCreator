package com.fadcam.ui.faditor.waveform;

import com.fadcam.ui.faditor.StudioDialog;

import com.fadcam.ui.faditor.Studio;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;

import cc.joycreator.tape.TapeDefault;
import cc.joycreator.tape.TapeLook;
import cc.joycreator.tape.TapeLooks;

/**
 * Settings → "Waveform visualizer": edits the open project's {@link TapeWaveformStyle} live. Built
 * programmatically in the dark editor theme (matching {@code FilterBottomSheet}). Every control
 * writes straight back into the {@link TapeWaveformStyle} handed to {@link #newInstance}
 * and fires {@link Listener#onStyleChanged(boolean)} so
 * the host can react — passing {@code true} only when a crossover/presence change means the cached
 * band envelopes must be re-EXTRACTED (expensive) rather than just re-shaped/redrawn (cheap). Then
 * {@link Listener#onKept} hands over the whole set for the project, once for each touch: a crossover is not even tried before the
 * finger is off its slider, as every step would read the sounds again. The buttons at the foot: this project only, or also the
 * default for new ones; the set goes from project to project as text by Copy and Paste.
 *
 * <p>The style + listener are held as plain (non-persisted) fields set right after construction;
 * the sheet is shown transiently from the editor, matching how the other faditor sheets carry live
 * callbacks. On process recreation with no style bound, it simply dismisses itself.</p>
 */
public class WaveformVisualizerSettingsSheet extends BottomSheetDialogFragment {

    /** Host hook: the style changed. {@code crossoversChanged} true → re-extract, else re-shape. */
    public interface Listener {
        void onStyleChanged(boolean crossoversChanged);

        /** A change is made, not just tried: the project keeps {@code look} (cc.joycreator.tape.TapeLook). */
        void onKept(@NonNull String look);
    }

    // Crossover Hz slider bounds (shared min so SeekBar progress == hz - HZ_MIN).
    private static final int HZ_MIN = 60;
    private static final int HZ_MAX = 8000;

    // Float-slider mapped ranges.
    private static final float CONTRAST_MIN = 0.5f, CONTRAST_MAX = 2.0f;
    private static final float SMOOTH_MIN = 0.05f, SMOOTH_MAX = 0.6f;
    private static final int FLOAT_STEPS = 1000; // SeekBar resolution for the float sliders

    private static final String[] BAND_LABELS = {"Bass", "Voice", "Presence", "Highs"};

    /**
     * Preset swatches for the per-band color chooser.
     *
     * <p>CONTENT, not chrome: these are colours the USER picks for their own waveform, so they
     * are a palette of choices and are deliberately not Studio tokens. A tokenising pass had
     * mapped each one onto the nearest UI role, which collapsed twelve choices into ten (two
     * reds, two identical greys) and dropped teal, blue and indigo entirely — and because the
     * bands' shipped defaults (red #FF4D42, sky #57A8FF, yellow #F5D442) were no longer in the
     * grid, the chooser could never ring the colour a band was actually using. Restored to the
     * original twelve, with slot 4 set to the presence band's shipped default (#35F6BF, see
     * TapeWaveformStyle) so every default is re-pickable.
     */
    private static final int[] PRESET_COLORS = {
            0xFFFF4D42, 0xFFFF8A3D, 0xFFF5D442, 0xFF35F6BF,   // content: red, orange, yellow, aqua
            0xFF2EC7B8, 0xFF57A8FF, 0xFF6C7BFF, 0xFFB56CFF,   // content: teal, sky, indigo, violet
            0xFFFF5EAE, 0xFFFFFFFF, 0xFFB0B0B0, 0xFF555555,   // content: pink, white, grey, dark grey
    };

    @Nullable private TapeWaveformStyle style;
    @Nullable private Listener listener;

    // Live references needed by dialogs / cross-updates.
    @Nullable private View[] bandSwatches;
    @Nullable private TextView[] bandLaneButtons;
    @Nullable private TextView lowValue, presValue, highValue;

    /**
     * Bind the live style right after construction (fragment args can't carry a mutable object;
     * this sheet is transient so a plain field is fine).
     */
    @NonNull
    public static WaveformVisualizerSettingsSheet newInstance(@NonNull TapeWaveformStyle style) {
        WaveformVisualizerSettingsSheet s = new WaveformVisualizerSettingsSheet();
        s.style = style;
        return s;
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    @Override
    public int getTheme() {
        return R.style.CustomBottomSheetDialogTheme;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(d -> {
            BottomSheetDialog bsd = (BottomSheetDialog) dialog;
            View bs = bsd.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bs != null) {
                bs.setBackgroundResource(R.drawable.picker_bottom_sheet_dark_gradient_bg);
                int cap = (int) (getResources().getDisplayMetrics().heightPixels * 0.78);
                ViewGroup.LayoutParams lp = bs.getLayoutParams();
                lp.height = cap;
                bs.setLayoutParams(lp);
                com.google.android.material.bottomsheet.BottomSheetBehavior<View> beh =
                        com.google.android.material.bottomsheet.BottomSheetBehavior.from(bs);
                beh.setPeekHeight(cap);
                beh.setFitToContents(true);
                beh.setSkipCollapsed(true);
                beh.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
            }
        });
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        if (style == null) {
            dismissAllowingStateLoss();
            return new View(requireContext());
        }
        final float dp = getResources().getDisplayMetrics().density;

        androidx.core.widget.NestedScrollView scroll =
                new androidx.core.widget.NestedScrollView(requireContext());
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (20 * dp), (int) (8 * dp), (int) (20 * dp), (int) (28 * dp));
        scroll.addView(root);
        LinearLayout sheet = new LinearLayout(requireContext());
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        sheet.addView(foot(root, dp));
        controls(root, dp);
        return sheet;
    }

    /** Which projects the settings are for. Always in sight, under the settings that scroll. */
    @NonNull
    private View foot(@NonNull LinearLayout controls, float dp) {
        LinearLayout foot = new LinearLayout(requireContext());
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setPadding((int) (20 * dp), (int) (8 * dp), (int) (20 * dp), (int) (12 * dp));
        LinearLayout text = new LinearLayout(requireContext());
        text.addView(SheetKit.pillButton(requireContext(), getString(R.string.studio_tape_look_copy), false, v -> copy()), half(0));
        text.addView(SheetKit.pillButton(requireContext(), getString(R.string.studio_tape_look_paste), false, v -> paste(controls, dp)), half((int) (8 * dp)));
        foot.addView(text);
        foot.addView(SheetKit.pillButton(requireContext(), getString(R.string.studio_tape_look_here), false, v -> use(false)), under(dp));
        foot.addView(SheetKit.pillButton(requireContext(), getString(R.string.studio_tape_look_new), false, v -> use(true)), under(dp));
        return foot;
    }

    private static LinearLayout.LayoutParams half(int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.setMarginStart(gap);
        return p;
    }

    private static LinearLayout.LayoutParams under(float dp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = (int) (8 * dp);
        return p;
    }

    private void copy() {
        if (style == null) return;
        ((ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(
                ClipData.newPlainText(getString(R.string.studio_tape_look_undo), TapeLook.text(style)));
        JoyToast.done(requireContext(), R.string.studio_tape_look_copied, JoyToast.LENGTH_SHORT).show();
    }

    private void paste(@NonNull LinearLayout controls, float dp) {
        if (style == null) return;
        ClipData d = ((ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip();
        TapeWaveformStyle now = new TapeWaveformStyle();
        TapeLook.copy(style, now);
        if (d == null || d.getItemCount() == 0 || !TapeLook.read(String.valueOf(d.getItemAt(0).coerceToText(requireContext())), now)) {
            JoyToast.error(requireContext(), R.string.studio_tape_look_bad, JoyToast.LENGTH_LONG).show();
            return;
        }
        boolean splits = TapeLook.splitsDiffer(now, style);
        TapeLook.copy(now, style);
        controls.removeAllViews();
        controls(controls, dp);
        commit(splits);
        JoyToast.done(requireContext(), R.string.studio_tape_look_pasted, JoyToast.LENGTH_SHORT).show();
    }

    private void use(boolean forNewToo) {
        if (style == null) return;
        if (listener != null) listener.onKept(TapeLook.text(style));
        if (forNewToo) TapeDefault.set(requireContext(), TapeLook.text(style));
        JoyToast.done(requireContext(), forNewToo ? R.string.studio_tape_look_kept_new : R.string.studio_tape_look_kept_here, JoyToast.LENGTH_SHORT).show();
        dismiss();
    }

    private void controls(@NonNull LinearLayout root, float dp) {
        // Grabber handle — a round rail (record 06 .dgrab), not a square bar.
        View grabber = new View(requireContext());
        GradientDrawable grabBg = new GradientDrawable();
        grabBg.setColor(Studio.INK_OFF);
        grabBg.setCornerRadius(999 * dp);
        grabber.setBackground(grabBg);
        LinearLayout.LayoutParams grabLp = new LinearLayout.LayoutParams(
                (int) (40 * dp), (int) (4 * dp));
        grabLp.gravity = Gravity.CENTER_HORIZONTAL;
        grabLp.bottomMargin = (int) (8 * dp);
        grabber.setLayoutParams(grabLp);
        root.addView(grabber);

        TextView title = new TextView(requireContext());
        title.setText(R.string.studio_waveform_settings_title);
        title.setTextColor(Studio.INK);
        title.setTextSize(18);
        // Archivo — the display face, for a title meant to be LOOKED AT.
        com.fadcam.ui.type.Type.display(title, com.fadcam.ui.type.Type.BOLD);
        title.setPadding(0, 0, 0, (int) (8 * dp));
        root.addView(title);

        final CheckBox follow = check(root, getString(R.string.studio_tape_follows_volume), style.followVolume);
        hint(root, dp, getString(R.string.studio_tape_follows_volume_hint));
        follow.setOnCheckedChangeListener((b, checked) -> {
            if (style == null) return;
            style.followVolume = checked;
            commit(false);
        });

        // ── Analysis timing ──────────────────────────────────────────
        sectionHeader(root, dp, "Analysis");
        final CheckBox eager = check(root, "Analyze waveforms immediately", style.analyzeEager);
        final TextView eagerHint = hint(root, dp, style.analyzeEager
                ? "Analyzed at import." : "Analyzed when a clip is first opened.");
        eager.setOnCheckedChangeListener((b, checked) -> {
            if (style == null) return;
            style.analyzeEager = checked;
            eagerHint.setText(checked
                    ? "Analyzed at import." : "Analyzed when a clip is first opened.");
            TapeLooks.setReadAtOnce(requireContext(), checked);   // for every project; nothing to draw anew
        });

        // ── Crossovers ───────────────────────────────────────────────
        sectionHeader(root, dp, "Crossovers");

        lowValue = new TextView(requireContext());
        presValue = new TextView(requireContext());
        highValue = new TextView(requireContext());

        SeekBar lowBar = hzRow(root, dp, "Bass / Voice", style.lowHz, lowValue);
        SeekBar presBar = hzRow(root, dp, "Voice / Presence", style.presHz, presValue);
        SeekBar highBar = hzRow(root, dp, "Presence / Highs", style.highHz, highValue);

        lowBar.setOnSeekBarChangeListener(new SimpleSeek(() -> {
            if (style == null) return;
            int v = HZ_MIN + lowBar.getProgress();
            // keep low < pres (leave a 10 Hz guard)
            if (v >= style.presHz) { v = Math.max(HZ_MIN, style.presHz - 10); lowBar.setProgress(v - HZ_MIN); }
            lowValue.setText(hz(v));
        }, () -> {
            if (style == null) return;
            style.lowHz = HZ_MIN + lowBar.getProgress();
            commit(true);
        }));
        presBar.setOnSeekBarChangeListener(new SimpleSeek(() -> {
            if (style == null) return;
            int v = HZ_MIN + presBar.getProgress();
            if (v <= style.lowHz) { v = style.lowHz + 10; presBar.setProgress(v - HZ_MIN); }
            if (v >= style.highHz) { v = style.highHz - 10; presBar.setProgress(v - HZ_MIN); }
            presValue.setText(hz(v));
        }, () -> {
            if (style == null) return;
            style.presHz = HZ_MIN + presBar.getProgress();
            commit(true);
        }));
        highBar.setOnSeekBarChangeListener(new SimpleSeek(() -> {
            if (style == null) return;
            int v = HZ_MIN + highBar.getProgress();
            if (v <= style.presHz) { v = Math.min(HZ_MAX, style.presHz + 10); highBar.setProgress(v - HZ_MIN); }
            highValue.setText(hz(v));
        }, () -> {
            if (style == null) return;
            style.highHz = HZ_MIN + highBar.getProgress();
            commit(true);
        }));

        final CheckBox presence = check(root, "Presence band", style.presenceOn);
        presence.setOnCheckedChangeListener((b, checked) -> {
            if (style == null) return;
            style.presenceOn = checked;
            commit(true); // presence toggle re-splits the bands → re-extract
        });

        // ── Per-band rows ────────────────────────────────────────────
        sectionHeader(root, dp, "Bands");
        bandSwatches = new View[BAND_LABELS.length];
        bandLaneButtons = new TextView[BAND_LABELS.length];
        for (int i = 0; i < BAND_LABELS.length; i++) {
            buildBandRow(root, dp, i);
        }

        // ── Normalize ────────────────────────────────────────────────
        sectionHeader(root, dp, "Normalize");
        final CheckBox norm = check(root, "Normalize each band independently",
                style.perBandNormalize);
        final TextView normHint = hint(root, dp, style.perBandNormalize
                ? "Each band fills its own height." : "Bands keep relative loudness.");
        norm.setOnCheckedChangeListener((b, checked) -> {
            if (style == null) return;
            style.perBandNormalize = checked;
            normHint.setText(checked
                    ? "Each band fills its own height." : "Bands keep relative loudness.");
            commit(false); // re-shape only
        });

        // ── Shaping ──────────────────────────────────────────────────
        sectionHeader(root, dp, "Shaping");
        final TextView contrastValue = new TextView(requireContext());
        SeekBar contrastBar = floatRow(root, dp, "Contrast",
                style.contrast, CONTRAST_MIN, CONTRAST_MAX, contrastValue);
        contrastBar.setOnSeekBarChangeListener(new SimpleSeek(() -> {
            if (style == null) return;
            style.contrast = fromProgress(contrastBar.getProgress(), CONTRAST_MIN, CONTRAST_MAX);
            contrastValue.setText(f2(style.contrast));
            if (listener != null) listener.onStyleChanged(false);
        }, () -> commit(false)));

        final TextView smoothValue = new TextView(requireContext());
        SeekBar smoothBar = floatRow(root, dp, "Smooth",
                style.smooth, SMOOTH_MIN, SMOOTH_MAX, smoothValue);
        smoothBar.setOnSeekBarChangeListener(new SimpleSeek(() -> {
            if (style == null) return;
            style.smooth = fromProgress(smoothBar.getProgress(), SMOOTH_MIN, SMOOTH_MAX);
            smoothValue.setText(f2(style.smooth));
            if (listener != null) listener.onStyleChanged(false);
        }, () -> commit(false)));

        // ── FX ───────────────────────────────────────────────────────
        sectionHeader(root, dp, "Effects");
        fxCheck(root, "Baseline glow", style.fxGlow, checked -> { if (style != null) { style.fxGlow = checked; commit(false); } });
        fxCheck(root, "Rounded", style.fxRound, checked -> { if (style != null) { style.fxRound = checked; commit(false); } });
        fxCheck(root, "Peak sparks", style.fxSparks, checked -> { if (style != null) { style.fxSparks = checked; commit(false); } });
        fxCheck(root, "Overlap tint", style.fxTint, checked -> { if (style != null) { style.fxTint = checked; commit(false); } });
    }

    // ── Row builders ─────────────────────────────────────────────────

    // ── one builder per visual: section label, check, hint, labelled slider ──
    // This sheet is an OPAQUE panel, not the drawer scrim, so it wears the SCREEN ramp:
    // INK for values, LABEL for a control's own label, INK_DIM for secondary lines. It had
    // INK_FAINT (#71717A) on hints and every value — about 4:1 on this panel, under the 4.5:1
    // small text needs — and INK_DIM on the labels of the controls themselves.

    /** Record 06's section label: IBM Plex Mono, .14em, UPPERCASE. */
    private void sectionHeader(@NonNull LinearLayout root, float dp, @NonNull String text) {
        TextView h = new TextView(requireContext());
        h.setText(text.toUpperCase(java.util.Locale.US));
        h.setTextColor(Studio.INK_DIM);
        h.setTextSize(10);
        com.fadcam.ui.type.Type.mono(h, com.fadcam.ui.type.Type.SEMIBOLD);
        h.setLetterSpacing(0.14f);
        h.setPadding(0, (int) (16 * dp), 0, (int) (4 * dp));
        root.addView(h);
    }

    /** A labelled checkbox, added to {@code root}. The caller wires its listener. */
    @NonNull
    private CheckBox check(@NonNull LinearLayout root, @NonNull String label, boolean initial) {
        CheckBox cb = new CheckBox(requireContext());
        com.fadcam.ui.faditor.SheetKit.styleCheckbox(cb);
        cb.setText(label);
        cb.setTextColor(Studio.LABEL);
        cb.setTextSize(14);
        com.fadcam.ui.type.Type.body(cb, com.fadcam.ui.type.Type.REGULAR);
        tintCheck(cb);
        cb.setMinHeight((int) (44 * getResources().getDisplayMetrics().density));
        cb.setChecked(initial);
        root.addView(cb);
        return cb;
    }

    /** A secondary explanatory line under a control, added to {@code root}. */
    @NonNull
    private TextView hint(@NonNull LinearLayout root, float dp, @NonNull String text) {
        TextView t = new TextView(requireContext());
        t.setTextColor(Studio.INK_DIM);
        t.setTextSize(12);
        com.fadcam.ui.type.Type.body(t, com.fadcam.ui.type.Type.REGULAR);
        t.setText(text);
        t.setPadding((int) (2 * dp), 0, 0, (int) (6 * dp));
        root.addView(t);
        return t;
    }

    /** A labelled Hz SeekBar (60..8000). Returns the SeekBar so the caller wires the listener. */
    @NonNull
    private SeekBar hzRow(@NonNull LinearLayout root, float dp, @NonNull String label,
                          int initialHz, @NonNull TextView valueView) {
        valueView.setText(hz(initialHz));
        return labelledSlider(root, dp, label, valueView,
                HZ_MAX - HZ_MIN, clampInt(initialHz, HZ_MIN, HZ_MAX) - HZ_MIN);
    }

    /** A labelled float SeekBar mapped onto [min,max] with FLOAT_STEPS resolution. */
    @NonNull
    private SeekBar floatRow(@NonNull LinearLayout root, float dp, @NonNull String label,
                             float initial, float min, float max, @NonNull TextView valueView) {
        valueView.setText(f2(initial));
        return labelledSlider(root, dp, label, valueView, FLOAT_STEPS,
                toProgress(initial, min, max));
    }

    /** Label and mono value on one line, the slider under them. The one slider builder here. */
    @NonNull
    private SeekBar labelledSlider(@NonNull LinearLayout root, float dp, @NonNull String label,
                                   @NonNull TextView valueView, int max, int progress) {
        LinearLayout labelRow = new LinearLayout(requireContext());
        labelRow.setOrientation(LinearLayout.HORIZONTAL);
        labelRow.setGravity(Gravity.CENTER_VERTICAL);
        labelRow.setPadding(0, (int) (2 * dp), 0, 0);
        root.addView(labelRow);

        TextView l = new TextView(requireContext());
        l.setText(label);
        l.setTextColor(Studio.LABEL);
        l.setTextSize(14);
        com.fadcam.ui.type.Type.body(l, com.fadcam.ui.type.Type.REGULAR);
        l.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        labelRow.addView(l);

        // A number the machine is telling you exactly: mono, tabular, full ink.
        valueView.setTextColor(Studio.INK);
        valueView.setTextSize(13);
        com.fadcam.ui.type.Type.mono(valueView, com.fadcam.ui.type.Type.SEMIBOLD);
        valueView.setFontFeatureSettings("tnum");
        labelRow.addView(valueView);

        SeekBar bar = new SeekBar(requireContext());
        com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.styleSlider(bar);
        bar.setMax(max);
        bar.setProgress(progress);
        bar.setContentDescription(label);
        tintSeek(bar);
        root.addView(bar);
        return bar;
    }

    private void buildBandRow(@NonNull LinearLayout root, float dp, final int band) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, (int) (6 * dp), 0, (int) (6 * dp));
        root.addView(row);

        // color swatch — 28dp of colour inside a 44dp target (the inset lives in applySwatch).
        View swatch = new View(requireContext());
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams((int) (44 * dp), (int) (44 * dp));
        swLp.setMarginEnd((int) (4 * dp));
        swatch.setLayoutParams(swLp);
        applySwatch(swatch, style.bandColor[band]);
        hoverLabel(swatch, getString(R.string.lane_b_wave_swatch, BAND_LABELS[band]));
        swatch.setOnClickListener(v -> showColorChooser(band));
        row.addView(swatch);
        if (bandSwatches != null) bandSwatches[band] = swatch;

        // label
        TextView l = new TextView(requireContext());
        l.setText(BAND_LABELS[band]);
        l.setTextColor(Studio.LABEL);
        l.setTextSize(15);
        com.fadcam.ui.type.Type.body(l, com.fadcam.ui.type.Type.MEDIUM);
        l.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(l);

        // lane toggle (▲ top = -1, ▼ below = +1). 44dp square target around a 16sp glyph.
        TextView lane = new TextView(requireContext());
        lane.setTextSize(16);
        lane.setTypeface(null, Typeface.BOLD);
        lane.setGravity(Gravity.CENTER);
        lane.setMinWidth((int) (44 * dp));
        lane.setMinHeight((int) (44 * dp));
        LinearLayout.LayoutParams laneLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        laneLp.setMarginEnd((int) (4 * dp));
        lane.setLayoutParams(laneLp);
        lane.setTag(BAND_LABELS[band]);
        updateLaneButton(lane, style.bandLane[band]);
        lane.setOnClickListener(v -> {
            if (style == null) return;
            style.bandLane[band] = (style.bandLane[band] <= 0) ? +1 : -1;
            updateLaneButton(lane, style.bandLane[band]);
            commit(false); // lane is a layout/redraw change, not a re-extract
        });
        row.addView(lane);
        if (bandLaneButtons != null) bandLaneButtons[band] = lane;

        // on/off
        CheckBox on = new CheckBox(requireContext());
        com.fadcam.ui.faditor.SheetKit.styleCheckbox(on);
        tintCheck(on);
        hoverLabel(on, getString(R.string.lane_b_wave_band_show, BAND_LABELS[band]));
        on.setChecked(style.bandOn[band]);
        on.setOnCheckedChangeListener((b, checked) -> {
            if (style == null) return;
            style.bandOn[band] = checked;
            commit(false);
        });
        row.addView(on);
    }

    private void fxCheck(@NonNull LinearLayout root, @NonNull String label, boolean initial,
                         @NonNull BoolSink sink) {
        CheckBox cb = check(root, label, initial);
        cb.setOnCheckedChangeListener((b, checked) -> sink.set(checked));
    }

    // ── Color chooser (preset grid in a dialog) ──────────────────────

    private void showColorChooser(final int band) {
        if (style == null) return;
        final float dp = getResources().getDisplayMetrics().density;
        android.widget.GridLayout grid = new android.widget.GridLayout(requireContext());
        grid.setColumnCount(4);
        int pad = (int) (16 * dp);
        grid.setPadding(pad, pad, pad, pad);

        final Dialog[] holder = new Dialog[1];
        for (int idx = 0; idx < PRESET_COLORS.length; idx++) {
            final int color = PRESET_COLORS[idx];
            View cell = new View(requireContext());
            hoverLabel(cell, getString(color == style.bandColor[band]
                            ? R.string.lane_b_wave_preset_on : R.string.lane_b_wave_preset,
                    idx + 1, PRESET_COLORS.length));
            android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
            lp.width = (int) (44 * dp);
            lp.height = (int) (44 * dp);
            lp.setMargins((int) (6 * dp), (int) (6 * dp), (int) (6 * dp), (int) (6 * dp));
            cell.setLayoutParams(lp);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(color);
            if (color == style.bandColor[band]) d.setStroke((int) (3 * dp), Studio.INK);
            else d.setStroke((int) (1 * dp), Studio.OFF);
            cell.setBackground(d);
            cell.setOnClickListener(v -> {
                if (style == null) return;
                style.bandColor[band] = color;
                if (bandSwatches != null && bandSwatches[band] != null) {
                    applySwatch(bandSwatches[band], color);
                }
                commit(false); // color is a redraw-only change
                if (holder[0] != null) holder[0].dismiss();
            });
            grid.addView(cell);
        }

        holder[0] = StudioDialog.builder(requireContext()).kind(DialogKind.PICKER_GRID)
                .setTitle(BAND_LABELS[band] + " colour")
                .setView(grid)
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ── Commit / persist ─────────────────────────────────────────────

    /** A change is made: the host draws it and the project keeps it. {@code crossoversChanged} → host must re-extract. */
    private void commit(boolean crossoversChanged) {
        if (style == null || listener == null) return;
        listener.onStyleChanged(crossoversChanged);
        listener.onKept(TapeLook.text(style));
    }

    // ── Small helpers ────────────────────────────────────────────────

    private void applySwatch(@NonNull View swatch, int color) {
        float dp = getResources().getDisplayMetrics().density;
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(6 * dp);
        d.setColor(color);
        d.setStroke((int) (1 * dp), Studio.OFF);
        // 28dp of colour centred in the 44dp view: the target grows, the swatch does not.
        swatch.setBackground(new android.graphics.drawable.InsetDrawable(d, (int) (8 * dp)));
    }

    private void updateLaneButton(@NonNull TextView lane, int laneVal) {
        boolean top = laneVal <= 0; // -1 = top lane
        lane.setText(top ? "▲" : "▼"); // ▲ / ▼
        // Top is the default and sits quiet; "below" is a changed arrangement and is marked in
        // the ARMED colour. It was CAREFUL amber, which says "warning" — nothing here warns.
        lane.setTextColor(top ? Studio.INK_DIM : Studio.ARMED);
        Object band = lane.getTag();
        if (band != null) {
            hoverLabel(lane, getString(top ? R.string.lane_b_wave_lane_top
                    : R.string.lane_b_wave_lane_below, band));
        }
    }

    /** Spoken name AND hover tooltip — a stylus or a mouse shows it on Android. */
    private static void hoverLabel(@NonNull View v, @NonNull CharSequence label) {
        v.setContentDescription(label);
        androidx.core.view.ViewCompat.setTooltipText(v, label);
    }

    /** The checkbox tint: ARMED when on, the secondary ink when off — never the theme's. */
    private static void tintCheck(@NonNull CheckBox cb) {
        cb.setButtonTintList(new android.content.res.ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{Studio.ARMED, Studio.INK_DIM}));
    }

    private void tintSeek(@NonNull SeekBar bar) {
        android.content.res.ColorStateList active =
                android.content.res.ColorStateList.valueOf(Studio.ARMED);
        bar.setProgressTintList(active);
        bar.setThumbTintList(active);
        bar.setProgressBackgroundTintList(
                android.content.res.ColorStateList.valueOf(Studio.OFF));
    }

    private static int toProgress(float v, float min, float max) {
        float t = (v - min) / (max - min);
        return clampInt(Math.round(t * FLOAT_STEPS), 0, FLOAT_STEPS);
    }

    private static float fromProgress(int progress, float min, float max) {
        return min + (max - min) * (progress / (float) FLOAT_STEPS);
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static String hz(int v) {
        return v + " Hz";
    }

    private static String f2(float v) {
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    /** {@code moved} at every step a person makes; {@code done} once, when the finger is off (at every step of a keyboard). */
    private static final class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
        private final Runnable moved, done;
        private boolean held;
        SimpleSeek(Runnable moved, Runnable done) {
            this.moved = moved;
            this.done = done;
        }
        @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            if (!fromUser) return;
            moved.run();
            if (!held) done.run();
        }
        @Override public void onStartTrackingTouch(SeekBar seekBar) { held = true; }
        @Override public void onStopTrackingTouch(SeekBar seekBar) {
            held = false;
            moved.run();
            done.run();
        }
    }

    private interface BoolSink { void set(boolean value); }
}
