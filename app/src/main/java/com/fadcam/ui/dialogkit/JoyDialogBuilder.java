package com.fadcam.ui.dialogkit;

import android.content.Context;
import android.content.DialogInterface;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ListAdapter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * The builder every {@code StudioDialog} call now returns (UI-DIALOGS routing). It IS a
 * {@link MaterialAlertDialogBuilder}, so all callers compile and behave as before, and it remembers what it was
 * told so {@link #create()} can draw the pop-up through the kit instead.
 *
 * <p>Kinds the kit does not draw yet (a list from an adapter or a cursor, a custom title view) take the old path:
 * {@code super.create()} with the Studio frame. That path is a fallback only, never a user-facing choice.</p>
 *
 * <p>A caller may name its kind with {@link #kind}; otherwise {@link DialogKind#guess} picks one.</p>
 */
public class JoyDialogBuilder extends MaterialAlertDialogBuilder {

    private final DialogSpec spec = new DialogSpec();
    private final int theme;
    /** Something the kit does not draw yet was asked for: use the old path. */
    private boolean legacy;

    public JoyDialogBuilder(@NonNull Context c, int overlayTheme, boolean danger, boolean dangerNeutral) {
        super(c, overlayTheme);
        theme = overlayTheme;
        spec.danger = danger;
        spec.dangerNeutral = dangerNeutral;
    }

    /** Name this pop-up's kind (its pose, seat and arrival). */
    @NonNull public JoyDialogBuilder kind(@NonNull DialogKind k) { spec.kind = k; return this; }

    /** The small caps line above the title (the room or the job, e.g. "Export"). */
    @NonNull public JoyDialogBuilder eyebrow(@Nullable CharSequence e) { spec.eyebrow = e; return this; }

    /** The bare X is drawn although a neutral button sits beside the go button; there is no Cancel (a sheet that closes by its X). */
    @NonNull public JoyDialogBuilder closeX(boolean on) { spec.closeX = on; return this; }

    /** True when {@link #create()} will draw through the kit. */
    public boolean drawsThroughKit() { return !legacy; }

    @NonNull
    @Override
    public AlertDialog create() {
        if (legacy) return super.create();
        JoyDialog d = new JoyDialog(getContext(), theme, spec);
        copyListeners(d);
        return d;
    }

    // ── what the kit records (each still reaches the old path too) ────────

    @NonNull @Override public JoyDialogBuilder setTitle(@Nullable CharSequence t) { spec.title = t; super.setTitle(t); return this; }
    @NonNull @Override public JoyDialogBuilder setTitle(int res) { spec.title = text(res); super.setTitle(res); return this; }
    @NonNull @Override public JoyDialogBuilder setMessage(@Nullable CharSequence m) { spec.message = m; super.setMessage(m); return this; }
    @NonNull @Override public JoyDialogBuilder setMessage(int res) { spec.message = text(res); super.setMessage(res); return this; }

    @NonNull @Override
    public JoyDialogBuilder setPositiveButton(@Nullable CharSequence t, @Nullable DialogInterface.OnClickListener l) {
        spec.positive = t; spec.onPositive = l; super.setPositiveButton(t, l); return this;
    }
    @NonNull @Override
    public JoyDialogBuilder setPositiveButton(int res, @Nullable DialogInterface.OnClickListener l) {
        spec.positive = text(res); spec.onPositive = l; super.setPositiveButton(res, l); return this;
    }
    @NonNull @Override
    public JoyDialogBuilder setNegativeButton(@Nullable CharSequence t, @Nullable DialogInterface.OnClickListener l) {
        spec.negative = t; spec.onNegative = l; super.setNegativeButton(t, l); return this;
    }
    @NonNull @Override
    public JoyDialogBuilder setNegativeButton(int res, @Nullable DialogInterface.OnClickListener l) {
        spec.negative = text(res); spec.onNegative = l; super.setNegativeButton(res, l); return this;
    }
    @NonNull @Override
    public JoyDialogBuilder setNeutralButton(@Nullable CharSequence t, @Nullable DialogInterface.OnClickListener l) {
        spec.neutral = t; spec.onNeutral = l; super.setNeutralButton(t, l); return this;
    }
    @NonNull @Override
    public JoyDialogBuilder setNeutralButton(int res, @Nullable DialogInterface.OnClickListener l) {
        spec.neutral = text(res); spec.onNeutral = l; super.setNeutralButton(res, l); return this;
    }

    @NonNull @Override public JoyDialogBuilder setView(@Nullable View v) { spec.view = v; super.setView(v); return this; }
    @NonNull @Override public JoyDialogBuilder setView(int res) { spec.viewRes = res; super.setView(res); return this; }
    @NonNull @Override public JoyDialogBuilder setCancelable(boolean c) { spec.cancelable = c; super.setCancelable(c); return this; }

    // The kit has no title icon: Joybot is the picture. Kept for the old path.
    @NonNull @Override public JoyDialogBuilder setIcon(int res) { super.setIcon(res); return this; }
    @NonNull @Override public JoyDialogBuilder setIcon(@Nullable Drawable i) { super.setIcon(i); return this; }

    // Listeners reach the dialog the same way on both paths: AlertDialog.Builder.create() would copy them, so the
    // kit's create() copies them too.
    @Nullable private DialogInterface.OnCancelListener onCancel;
    @Nullable private DialogInterface.OnDismissListener onDismiss;
    @Nullable private DialogInterface.OnKeyListener onKey;

    @NonNull @Override public JoyDialogBuilder setOnCancelListener(@Nullable DialogInterface.OnCancelListener l) { onCancel = l; super.setOnCancelListener(l); return this; }
    @NonNull @Override public JoyDialogBuilder setOnDismissListener(@Nullable DialogInterface.OnDismissListener l) { onDismiss = l; super.setOnDismissListener(l); return this; }
    @NonNull @Override public JoyDialogBuilder setOnKeyListener(@Nullable DialogInterface.OnKeyListener l) { onKey = l; super.setOnKeyListener(l); return this; }

    // ── kinds the kit does not draw yet: the old path ─────────────────────

    @NonNull @Override public JoyDialogBuilder setCustomTitle(@Nullable View v) { spec.titleView = v; super.setCustomTitle(v); return this; }
    @NonNull @Override
    public JoyDialogBuilder setAdapter(@Nullable ListAdapter a, @Nullable DialogInterface.OnClickListener l) {
        if (a instanceof com.fadcam.ui.faditor.PartThumbs.Names) {
            // Names with pictures: the kit draws them in its own rows.
            com.fadcam.ui.faditor.PartThumbs.Names n = (com.fadcam.ui.faditor.PartThumbs.Names) a;
            rows(n.names, n.ticks ? KitList.MULTI : KitList.NONE);
            spec.pictures = n.source;
            spec.onItem = l;
        } else {
            legacy = true;
        }
        super.setAdapter(a, l);
        return this;
    }
    @NonNull @Override public JoyDialogBuilder setCursor(@Nullable Cursor c, @Nullable DialogInterface.OnClickListener l, @NonNull String col) { legacy = true; super.setCursor(c, l, col); return this; }
    @NonNull @Override public JoyDialogBuilder setMultiChoiceItems(@Nullable Cursor c, @NonNull String isOn, @NonNull String label, @Nullable DialogInterface.OnMultiChoiceClickListener l) { legacy = true; super.setMultiChoiceItems(c, isOn, label, l); return this; }
    @NonNull @Override public JoyDialogBuilder setSingleChoiceItems(@Nullable Cursor c, int on, @NonNull String label, @Nullable DialogInterface.OnClickListener l) { legacy = true; super.setSingleChoiceItems(c, on, label, l); return this; }
    @NonNull @Override public JoyDialogBuilder setSingleChoiceItems(@Nullable ListAdapter a, int on, @Nullable DialogInterface.OnClickListener l) { legacy = true; super.setSingleChoiceItems(a, on, l); return this; }

    // ── lists and menus: the kit's rows (KitList) ─────────────────────────

    @NonNull @Override public JoyDialogBuilder setItems(int res, @Nullable DialogInterface.OnClickListener l) { return setItems(array(res), l); }
    @NonNull @Override public JoyDialogBuilder setItems(@Nullable CharSequence[] i, @Nullable DialogInterface.OnClickListener l) {
        rows(i, KitList.NONE); spec.onItem = l; super.setItems(i, l); return this;
    }
    @NonNull @Override public JoyDialogBuilder setSingleChoiceItems(int res, int on, @Nullable DialogInterface.OnClickListener l) { return setSingleChoiceItems(array(res), on, l); }
    @NonNull @Override public JoyDialogBuilder setSingleChoiceItems(@Nullable CharSequence[] i, int on, @Nullable DialogInterface.OnClickListener l) {
        rows(i, KitList.SINGLE); spec.checked = on; spec.onItem = l; super.setSingleChoiceItems(i, on, l); return this;
    }
    @NonNull @Override public JoyDialogBuilder setMultiChoiceItems(int res, @Nullable boolean[] on, @Nullable DialogInterface.OnMultiChoiceClickListener l) { return setMultiChoiceItems(array(res), on, l); }
    @NonNull @Override public JoyDialogBuilder setMultiChoiceItems(@Nullable CharSequence[] i, @Nullable boolean[] on, @Nullable DialogInterface.OnMultiChoiceClickListener l) {
        rows(i, KitList.MULTI); spec.checkedItems = on; spec.onMulti = l; super.setMultiChoiceItems(i, on, l); return this;
    }

    /**
     * Give some menu rows a tick box (an on/off the menu sets, such as "Tween to next frame"): null for a plain row,
     * else the box's state. The row's words stay the same either way; a tap still picks and closes the menu.
     */
    @NonNull public JoyDialogBuilder setRowTicks(@Nullable Boolean[] ticks) { spec.ticks = ticks; return this; }

    /** A small picture before each list row's words; the rows themselves are set as usual. */
    @NonNull public JoyDialogBuilder setRowPictures(@Nullable com.fadcam.ui.faditor.PartThumbs.Source s) { spec.pictures = s; return this; }

    private void rows(@Nullable CharSequence[] i, int mode) {
        spec.items = i == null ? new CharSequence[0] : i;
        spec.choice = mode;
    }

    @NonNull
    private CharSequence[] array(int res) { return getContext().getResources().getTextArray(res); }

    @Nullable
    private CharSequence text(int res) { return res == 0 ? null : getContext().getText(res); }

    /** Copy the builder's listeners onto a kit dialog (AlertDialog.Builder.create() does this for the old path). */
    void copyListeners(@NonNull JoyDialog d) {
        d.setOnCancelListener(onCancel);
        d.setOnDismissListener(onDismiss);
        if (onKey != null) d.setOnKeyListener(onKey);
    }
}
