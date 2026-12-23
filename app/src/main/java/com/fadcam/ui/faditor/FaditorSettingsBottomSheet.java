package com.fadcam.ui.faditor;

import android.app.Dialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.widget.NestedScrollView;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * "Editor settings" bottom sheet for Faditor Mini.
 *
 * <p>Three groups, one line each ({@link SettingsRows}); what a setting does is its hover and hold. Joybot sits in the
 * corner ({@link SettingsJoybot}).</p>
 */
public class FaditorSettingsBottomSheet extends BottomSheetDialogFragment {

    private static final String TAG = "FaditorSettingsBottomSheet";

    /** Notified immediately when the safe-zone guide toggle changes, so the editor
     *  can update the live preview overlay without waiting for a resume/reopen. */
    public interface Callback {
        void onSafeZoneOverlayToggled(boolean enabled);
    }

    @Nullable private Callback callback;

    /** AV4: tapped when the "Waveform visualizer" row is clicked — the host opens the
     *  {@link com.fadcam.ui.faditor.waveform.WaveformVisualizerSettingsSheet}. Kept as a
     *  separate setter (not a Callback method) so the existing method-reference wiring of
     *  {@link Callback} stays intact. */
    @Nullable private Runnable onOpenWaveformVisualizer;
    @Nullable private Runnable onConsolidateProject;

    /** STU-5 choice A step 7: the project's clock, and what to do when it is switched (project-only row). */
    public interface OverlapSwitch {
        void set(boolean overlap);
    }
    @Nullable private OverlapSwitch onOverlapSwitch;
    private boolean overlapNow;

    /** Wire the "Clips overlap at transitions" row: shown only with a project open behind the sheet. */
    public void setOverlapClock(boolean overlap, @Nullable OverlapSwitch onSwitch) {
        this.overlapNow = overlap;
        this.onOverlapSwitch = onSwitch;
    }

    /** Wire the "Make project self-contained" row (audit 3.4's packaging half). */
    public void setOnConsolidateProject(@Nullable Runnable action) { this.onConsolidateProject = action; }

    /** Factory method. */
    @NonNull
    public static FaditorSettingsBottomSheet newInstance() {
        return new FaditorSettingsBottomSheet();
    }

    public void setCallback(@Nullable Callback callback) {
        this.callback = callback;
    }

    /** AV4: set the action run when the "Waveform visualizer" row is tapped. */
    public void setOnOpenWaveformVisualizer(@Nullable Runnable action) {
        this.onOpenWaveformVisualizer = action;
    }

    // ── Theme & dark styling ─────────────────────────────────────────

    @Override
    public int getTheme() {
        return R.style.CustomBottomSheetDialogTheme;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        // E6 (bug hunt 11-15): Android rebuilt the editor (unfolding the Fold, a dark-mode
        // switch, a font-size change) and restored this sheet without its owner, so every
        // button would do nothing. Close it; the person opens it again from the editor.
        if (savedInstanceState != null && callback == null) {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (isAdded()) dismissAllowingStateLoss();
            });
        }
        SheetKit.install(dialog, null);
        return dialog;
    }

    // ── View creation ────────────────────────────────────────────────

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        float dp = getResources().getDisplayMetrics().density;
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(requireContext());

        // Root layout
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(requireContext(), 20));

        // ── Header (title + close button) ───────────────────────
        SheetKit.Header header = SheetKit.header(requireContext(),
                getString(R.string.faditor_settings_title), null);
        joybotSeat = SettingsJoybot.seat(requireContext(), this::askJoybot);
        header.addTrailing(joybotSeat);
        header.addTrailing(SheetKit.closeButton(requireContext(), this::dismiss));
        root.addView(header.view);

        // ── Scrollable content (NestedScrollView — small-screen rule) ──
        NestedScrollView scrollView = new NestedScrollView(requireContext());
        scrollView.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        scrollView.setFillViewport(true);

        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(content);
        root.addView(scrollView);

        // ── Three groups, one line each (owner's pick A, 12-23) ──
        final android.content.Context ctx = requireContext();
        content.addView(SheetKit.sectionLabel(ctx, getString(R.string.settings_group_screen), 0));
        addSeeThroughRow(content);
        addPlaceRows(content);
        addTick(content, getString(R.string.faditor_settings_safe_zone_title),
                getString(R.string.faditor_settings_safe_zone_desc),
                prefs.isFaditorSafeZoneOverlayEnabled(),
                on -> {
                    prefs.setFaditorSafeZoneOverlayEnabled(on);
                    if (callback != null) callback.onSafeZoneOverlayToggled(on);
                });
        // Shown only when a project is open behind the sheet; from the Settings hub a row that does nothing is worse than none.
        if (onOpenWaveformVisualizer != null) addOpen(content,
                getString(R.string.studio_sheet_settings_waveform_title),
                getString(R.string.studio_sheet_settings_waveform_desc), "",
                v -> {
                    if (onOpenWaveformVisualizer != null) onOpenWaveformVisualizer.run();
                    dismiss();
                });

        content.addView(SheetKit.sectionLabel(ctx, getString(R.string.settings_group_editing), 0));
        // STU-5 ripple check: the standing answer for layers after a length change, and the way back to "ask".
        addOpen(content, getString(R.string.studio_settings_ripple_title),
                getString(R.string.studio_settings_ripple_desc, ripplePolicyLabel(prefs.getStudioRippleCheckChoice())),
                rippleShort(prefs.getStudioRippleCheckChoice()), v -> showRipplePolicyChooser(prefs, (TextView) v));
        // §4A: what happens to layer objects anchored to a clip you delete.
        addOpen(content, getString(R.string.faditor_settings_orphan_title),
                getString(R.string.faditor_settings_orphan_desc, orphanPolicyLabel(prefs.getFaditorOrphanAnchorPolicy())),
                orphanShort(prefs.getFaditorOrphanAnchorPolicy()), v -> showOrphanPolicyChooser(prefs, (TextView) v));
        // STU-5 choice A: the older clock (clips end to end) stays selectable, per project. Project-only.
        if (onOverlapSwitch != null) addTick(content, getString(R.string.studio_settings_overlap_title),
                getString(R.string.studio_settings_overlap_desc), overlapNow,
                on -> {
                    overlapNow = on;
                    if (onOverlapSwitch != null) onOverlapSwitch.set(on);
                });
        addTick(content, getString(R.string.settings_row_transcribe),
                getString(R.string.faditor_settings_ask_transcribe_desc),
                prefs.isFaditorAskToTranscribeEnabled(),
                on -> prefs.setFaditorAskToTranscribeEnabled(on));

        content.addView(SheetKit.sectionLabel(ctx, getString(R.string.settings_group_phone), 0));
        // AUD-1 (F1): A/V Sync is this phone's sound delay, not a clip's, so it lives here.
        if (getActivity() instanceof FaditorEditorActivity) {
            addOpen(content, getString(R.string.aud1_avsync_title), getString(R.string.aud1_avsync_desc), "",
                    v -> {
                        FaditorEditorActivity a = (FaditorEditorActivity) getActivity();
                        dismiss();
                        if (a != null) a.showAvSyncSheet();
                    });
        }
        addInStepRow(content);
        // 3.4: copy every referenced file INTO the project. An action with a cost (disk, time), so it is never automatic.
        if (onConsolidateProject != null) addOpen(content,
                getString(R.string.studio_sheet_settings_selfcontained_title),
                getString(R.string.studio_sheet_settings_selfcontained_desc), "",
                v -> {
                    if (onConsolidateProject != null) onConsolidateProject.run();
                    dismiss();
                });

        // NOTE (v2): the old "Tool order" manual/recent switch was removed. The
        // carousel now uses the divider model — pinned home row left of the
        // divider (manual order), usage-sorted right of it — controlled directly
        // by drag-and-drop in the carousel's edit mode.

        return SheetKit.fitNavBar(root);
    }

    /** Human label for the stored ripple-check answer (ASK, MOVE or LEAVE). */
    @NonNull
    private String ripplePolicyLabel(@NonNull String choice) {
        switch (choice) {
            case "MOVE":  return getString(R.string.studio_settings_ripple_move);
            case "LEAVE": return getString(R.string.studio_settings_ripple_leave);
            default:      return getString(R.string.studio_settings_ripple_ask);
        }
    }

    private void showRipplePolicyChooser(@NonNull com.fadcam.SharedPreferencesManager prefs, @NonNull TextView now) {
        final String[] values = {"ASK", "MOVE", "LEAVE"};
        String[] labels = new String[values.length];
        int current = 0;
        String cur = prefs.getStudioRippleCheckChoice();
        for (int i = 0; i < values.length; i++) {
            labels[i] = ripplePolicyLabel(values[i]);
            if (values[i].equals(cur)) current = i;
        }
        StudioDialog.builder(requireContext()).kind(DialogKind.SETTING_LIST)
                .setTitle(R.string.studio_settings_ripple_title)
                .setSingleChoiceItems(labels, current, (d, which) -> {
                    prefs.setStudioRippleCheckChoice(values[which]);
                    d.dismiss();
                    now.setText(rippleShort(values[which]) + "  ›");
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Human label for a stored orphan-anchor policy value. */
    @NonNull
    private String orphanPolicyLabel(@NonNull String policy) {
        switch (policy) {
            case "reanchor": return getString(R.string.faditor_orphan_keep);
            case "delete":   return getString(R.string.faditor_orphan_delete);
            default:         return getString(R.string.faditor_settings_orphan_ask);
        }
    }

    /**
     * Three-choice picker for the orphan-anchor policy. "Always ask" is offered explicitly so a
     * remembered choice can be UNDONE — a "remember my preference" checkbox that cannot be
     * un-remembered is a trap, which is the whole reason this row exists.
     */
    private void showOrphanPolicyChooser(@NonNull com.fadcam.SharedPreferencesManager prefs, @NonNull TextView now) {
        final String[] values = {"ask", "reanchor", "delete"};
        String[] labels = new String[values.length];
        int current = 0;
        String cur = prefs.getFaditorOrphanAnchorPolicy();
        for (int i = 0; i < values.length; i++) {
            labels[i] = orphanPolicyLabel(values[i]);
            if (values[i].equals(cur)) current = i;
        }
        StudioDialog.builder(requireContext()).kind(DialogKind.SETTING_LIST)
                .setTitle(R.string.faditor_settings_orphan_title)
                .setSingleChoiceItems(labels, current, (d, which) -> {
                    prefs.setFaditorOrphanAnchorPolicy(values[which]);
                    d.dismiss();
                    now.setText(orphanShort(values[which]) + "  ›");
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Nullable private android.widget.FrameLayout joybotSeat;

    @NonNull
    private String rippleShort(@NonNull String choice) {
        return getString("MOVE".equals(choice) ? R.string.settings_policy_move
                : "LEAVE".equals(choice) ? R.string.settings_policy_leave : R.string.settings_policy_ask);
    }

    @NonNull
    private String orphanShort(@NonNull String policy) {
        return getString("reanchor".equals(policy) ? R.string.settings_policy_keep
                : "delete".equals(policy) ? R.string.settings_policy_delete : R.string.settings_policy_ask);
    }

    /** A tick row: the whole row is the thumb's target. */
    private void addTick(@NonNull LinearLayout parent, @NonNull String name, @NonNull String what,
                         boolean on, @NonNull OnToggle onToggle) {
        com.google.android.material.checkbox.MaterialCheckBox box = SheetKit.tickBox(requireContext());
        box.setChecked(on);
        SheetKit.label(box, name);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(box, what);   // hovering the tick explains, like the row
        box.setOnCheckedChangeListener((b, checked) -> onToggle.onToggle(checked));
        LinearLayout row = SettingsRows.row(requireContext(), name, what, box, box::toggle);
        SettingsRows.explainOnHold(box, row, what);
        parent.addView(row);
    }

    /** A row that opens or turns something; {@code onTap} is handed the word at its end. */
    private TextView addOpen(@NonNull LinearLayout parent, @NonNull String name, @NonNull String what,
                             @NonNull String now, @NonNull View.OnClickListener onTap) {
        TextView value = SettingsRows.value(requireContext(), now);
        parent.addView(SettingsRows.row(requireContext(), name, what, value, () -> onTap.onClick(value)));
        return value;
    }

    /** Settings row: name, slider, percentage. While it is dragged the sheet itself turns see-through over the picture. */
    private void addSeeThroughRow(@NonNull LinearLayout parent) {
        final android.content.Context ctx = requireContext();
        final com.google.android.material.slider.Slider slider = new com.google.android.material.slider.Slider(ctx);
        slider.setValueFrom(com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.SEE_THROUGH_MIN);
        slider.setValueTo(com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.SEE_THROUGH_MAX);
        slider.setStepSize(5f);
        int cur = com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.seeThroughPct(ctx);
        slider.setValue(Math.round(cur / 5f) * 5f);
        slider.setLabelBehavior(com.google.android.material.slider.LabelFormatter.LABEL_GONE);
        slider.setTickVisible(false);
        slider.setTrackStopIndicatorSize(0);   // no dot at the far end: it read as a second thumb
        SheetKit.label(slider, getString(R.string.settings_drawer_see_through));
        final TextView pct = new TextView(ctx);
        pct.setText(cur + "%");
        pct.setTextColor(Studio.INK_DIM);
        pct.setTextSize(12f);
        pct.setPadding(0, 0, SheetKit.dp(ctx, 6), 0);
        LinearLayout end = new LinearLayout(ctx);
        end.setGravity(Gravity.CENTER_VERTICAL);
        end.addView(slider, new LinearLayout.LayoutParams(SheetKit.dp(ctx, 150), SheetKit.dp(ctx, SettingsRows.ROW_DP)));
        end.addView(pct);
        slider.addOnChangeListener((s, value, fromUser) -> {
            if (!fromUser) return;
            com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.setSeeThroughPct(ctx, Math.round(value));
            pct.setText(Math.round(value) + "%");
            if (preview != null) preview.setColor(com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.drawerFill(ctx));
        });
        slider.addOnSliderTouchListener(new com.google.android.material.slider.Slider.OnSliderTouchListener() {
            @Override public void onStartTrackingTouch(@NonNull com.google.android.material.slider.Slider s) { showThrough(parent, true); }
            @Override public void onStopTrackingTouch(@NonNull com.google.android.material.slider.Slider s) {
                s.postDelayed(() -> showThrough(parent, false), 700L);
            }
        });
        parent.addView(SettingsRows.row(ctx, getString(R.string.settings_drawer_see_through),
                getString(R.string.settings_drawer_see_through_desc, cur), end, null));
    }

    @Nullable private android.graphics.drawable.GradientDrawable preview;
    @Nullable private android.graphics.drawable.Drawable wall;

    /** The sheet wears the drawers' own fill over the real picture, undimmed, so the number can be judged by eye. */
    private void showThrough(@NonNull LinearLayout rows, boolean on) {
        Dialog dialog = getDialog();
        if (dialog == null || dialog.getWindow() == null) return;
        View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        if (on && preview == null) {
            wall = sheet.getBackground();
            preview = new android.graphics.drawable.GradientDrawable();
            float r = SheetKit.dp(requireContext(), 20);
            preview.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            preview.setColor(com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.drawerFill(requireContext()));
            sheet.setBackground(preview);
            dialog.getWindow().setDimAmount(0f);
        } else if (!on && preview != null) {
            sheet.setBackground(wall);
            preview = null;
            dialog.getWindow().setDimAmount(0.6f);
        }
        for (int i = 0; i < rows.getChildCount(); i++) {
            android.graphics.drawable.Drawable bg = rows.getChildAt(i).getBackground();
            if (bg != null) bg.mutate().setAlpha(on ? 60 : 255);
        }
    }

    /** TAB-1: drawers on a wide screen. The first row turns Automatic, Drop down, Beside on a tap. */
    private void addPlaceRows(@NonNull LinearLayout parent) {
        final android.content.Context ctx = requireContext();
        final String[] modes = {com.fadcam.ui.faditor.tools.DrawerPlace.AUTO,
                com.fadcam.ui.faditor.tools.DrawerPlace.DROP,
                com.fadcam.ui.faditor.tools.DrawerPlace.BESIDE};
        final int[] words = {R.string.tab1_settings_place_auto, R.string.tab1_settings_place_drop,
                R.string.tab1_settings_place_beside};
        final int[] shorts = {R.string.settings_wide_auto, R.string.settings_wide_drop, R.string.settings_wide_beside};
        String cur = com.fadcam.ui.faditor.tools.DrawerPlace.mode(ctx);
        final int[] now = {0};
        for (int i = 0; i < modes.length; i++) if (modes[i].equals(cur)) now[0] = i;
        addOpen(parent, getString(R.string.settings_row_wide), getString(words[now[0]]), getString(shorts[now[0]]), v -> {
            now[0] = (now[0] + 1) % modes.length;
            com.fadcam.ui.faditor.tools.DrawerPlace.setMode(ctx, modes[now[0]]);
            ((TextView) v).setText(getString(shorts[now[0]]) + "  ›");
        });
        addTick(parent, getString(R.string.tab1_settings_column_title), getString(R.string.tab1_settings_column),
                com.fadcam.ui.faditor.tools.DrawerPlace.column(ctx),
                on -> com.fadcam.ui.faditor.tools.DrawerPlace.setColumn(ctx, on));
        addTick(parent, getString(R.string.tab1_settings_left_title), getString(R.string.tab1_settings_left),
                com.fadcam.ui.faditor.tools.DrawerPlace.left(ctx),
                on -> com.fadcam.ui.faditor.tools.DrawerPlace.setLeft(ctx, on));
        addTick(parent, getString(R.string.settings_row_second), getString(R.string.tab1_settings_split),
                com.fadcam.ui.faditor.tools.DrawerPlace.split(ctx),
                on -> com.fadcam.ui.faditor.tools.DrawerPlace.setSplit(ctx, on));
    }

    /** AUD-live: Preview in step turns Automatic, On, Off on a tap, and the open project carries on that way at once. */
    private void addInStepRow(@NonNull LinearLayout parent) {
        final android.content.Context ctx = requireContext();
        final String[] modes = {com.fadcam.ui.faditor.audio.live.LiveLanesSetting.AUTOMATIC,
                com.fadcam.ui.faditor.audio.live.LiveLanesSetting.ON, com.fadcam.ui.faditor.audio.live.LiveLanesSetting.OFF};
        final int[] shorts = {R.string.settings_wide_auto, R.string.studio_lanes_on, R.string.studio_lanes_off};
        final int[] now = {0};
        for (int i = 0; i < modes.length; i++) if (modes[i].equals(com.fadcam.ui.faditor.audio.live.LiveLanesSetting.mode(ctx))) now[0] = i;
        addOpen(parent, getString(R.string.studio_lanes_setting_title), getString(R.string.studio_lanes_setting_desc), getString(shorts[now[0]]), v -> {
            now[0] = (now[0] + 1) % modes.length;
            com.fadcam.ui.faditor.audio.live.LiveLanesSetting.setMode(ctx, modes[now[0]]);
            ((TextView) v).setText(getString(shorts[now[0]]) + "  ›");
            if (getActivity() instanceof FaditorEditorActivity) ((FaditorEditorActivity) getActivity()).laneSettingChanged();
        });
    }

    /** His chat, on these settings. */
    private void askJoybot() {
        android.app.Activity a = getActivity();
        dismiss();
        if (a instanceof FaditorEditorActivity) ((FaditorEditorActivity) a).askJoybotAboutSettings();
        else if (a != null) a.startActivity(new android.content.Intent(a, com.fadcam.ui.faditor.ai.ChatAssistantActivity.class));
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog == null) return;
        if (dialog instanceof BottomSheetDialog) {   // all of it in view, not a peek
            com.google.android.material.bottomsheet.BottomSheetBehavior<?> b = ((BottomSheetDialog) dialog).getBehavior();
            b.setSkipCollapsed(true);
            b.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        }
        if (joybotSeat != null) SettingsJoybot.flyHome(dialog, joybotSeat, SettingsJoybot.homeButton(getActivity()), this::askJoybot);
    }

    /** Simple callback for a row's switch toggling. */
    private interface OnToggle {
        void onToggle(boolean isChecked);
    }
}
