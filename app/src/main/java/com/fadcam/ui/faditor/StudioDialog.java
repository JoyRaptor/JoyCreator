package com.fadcam.ui.faditor;

import android.content.Context;
import android.content.res.ColorStateList;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyDialogBuilder;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.google.android.material.shape.ShapeAppearanceModel;

/**
 * THE ONE WAY STUDIO ASKS A QUESTION (STU-D4).
 *
 * <p>Every Studio dialog is built here, so it wears the Studio frame (panel, 1dp hairline,
 * 14dp corners, Archivo title, flat pill buttons; see {@code res/values/studio_dialog.xml})
 * instead of stock Material grey and purple. It returns a plain
 * {@link MaterialAlertDialogBuilder}, so a call site changes only its first word and
 * behaves exactly as before.</p>
 *
 * <ul>
 *   <li>{@link #builder} for ordinary questions: the positive action is the aqua pill.</li>
 *   <li>{@link #danger} when the positive action loses something (Delete, Remove, Forget):
 *       that pill is red instead.</li>
 *   <li>{@link #dangerNeutral} when the third (neutral) button is the one that loses
 *       something.</li>
 * </ul>
 *
 * <p><b>UI-DIALOGS (12-04):</b> every builder here is now a {@link JoyDialogBuilder}, so the dialog draws
 * through the app-wide dialog kit (glass card, slanted buttons, Joybot in his seat for the kind) while every
 * caller keeps compiling and behaving as before. A caller may add {@code .kind(DialogKind.X)}; the Studio frame
 * below stays only as the fallback for lists the kit does not draw yet.</p>
 */
public final class StudioDialog {

    private StudioDialog() { }

    private static final float RADIUS_DP = 14f;   // record .dialog --r-card
    private static final float RING_DP = 1f;      // record .dialog border

    @NonNull
    public static JoyDialogBuilder builder(@NonNull Context ctx) {
        return framed(ctx, R.style.ThemeOverlay_Studio_Dialog, false, false);
    }

    @NonNull
    public static JoyDialogBuilder danger(@NonNull Context ctx) {
        return framed(ctx, R.style.ThemeOverlay_Studio_Dialog_Danger, true, false);
    }

    @NonNull
    public static JoyDialogBuilder dangerNeutral(@NonNull Context ctx) {
        return framed(ctx, R.style.ThemeOverlay_Studio_Dialog_DangerNeutral, false, true);
    }

    @NonNull
    private static JoyDialogBuilder framed(@NonNull Context ctx, int overlay, boolean danger, boolean dangerNeutral) {
        ctx = material(ctx);
        JoyDialogBuilder b = new JoyDialogBuilder(ctx, overlay, danger, dangerNeutral);
        b.setBackground(frame(ctx));       // the fallback path's frame
        return b;
    }

    /**
     * APP-theme (12-22): a Material dialog throws on a screen with a plain Android theme (the crash-report offer opens over
     * whatever screen is up), so such a context gets the app's own theme first.
     */
    @NonNull
    static Context material(@NonNull Context ctx) {
        android.util.TypedValue v = new android.util.TypedValue();
        if (ctx.getTheme().resolveAttribute(com.google.android.material.R.attr.colorPrimaryVariant, v, true)) return ctx;
        return new androidx.appcompat.view.ContextThemeWrapper(ctx, R.style.Base_Theme_FadCam);
    }

    /** The card: panel fill, a hairline ring, 14dp corners. */
    @NonNull
    public static MaterialShapeDrawable frame(@NonNull Context ctx) {
        float d = ctx.getResources().getDisplayMetrics().density;
        MaterialShapeDrawable bg = new MaterialShapeDrawable(
                ShapeAppearanceModel.builder().setAllCornerSizes(RADIUS_DP * d).build());
        bg.setFillColor(ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.s_panel)));
        bg.setStroke(Math.max(1f, RING_DP * d), ContextCompat.getColor(ctx, R.color.s_line));
        return bg;
    }
}
