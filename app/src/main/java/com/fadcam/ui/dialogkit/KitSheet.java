package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/**
 * Every slide-up sheet in the app wears the pop-up kit's card (UI-DIALOGS step 3, "app-shell sheets"):
 * {@link KitSheetWall} as the sheet's background, so a sheet is the same studio as the pop-ups.
 *
 * <p>{@link #install} reaches every {@link BottomSheetDialogFragment} in every screen without touching each one;
 * a sheet that sets its own background calls {@link #skin} instead of its old gradient. Sheets stay sheets (they
 * slide up and drag down as before): only their look changes. Tool sheets get no Joybot (tools are not messages).</p>
 */
public final class KitSheet {

    private KitSheet() { }

    private static boolean installed;

    /** The kit's wall for a sheet (Studio's SheetKit uses this for its own sheets). */
    @NonNull
    public static KitSheetWall wall(@NonNull android.content.Context c) { return new KitSheetWall(c); }

    /** Put the kit's wall on a sheet's container ({@code design_bottom_sheet}). Safe to call twice. */
    public static void skin(@Nullable View sheet) {
        if (sheet == null) return;
        apply(sheet);
        if (sheet.getTag(com.fadcam.R.id.dialogkit_sheet) == null) {
            sheet.setTag(com.fadcam.R.id.dialogkit_sheet, Boolean.TRUE);
            // Material puts its own shape back on the sheet's first layout; ours goes back on after it.
            sheet.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (!(v.getBackground() instanceof KitSheetWall)) apply(v);
            });
        }
    }

    /** The same, given the sheet's dialog. */
    public static void skin(@Nullable Dialog dialog) {
        if (dialog instanceof BottomSheetDialog) {
            skin((View) dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet));
        }
    }

    /**
     * Joybot for a sheet that asks something (type a name or a number, reset, confirm): perched on the sheet's top
     * edge at the right, over the dimmed app, so he never covers the sheet's words, its field or its buttons (the
     * tab is at the left). He rides the sheet as it moves and keeps clear when the sheet is too tall to leave room
     * above it (he hides rather than sit on the words). The kind picks his pose; he hops in, as typing kinds do.
     */
    public static void perch(@Nullable View sheet, @NonNull DialogKind kind) {
        if (sheet == null || !kind.hasJoybot() || !(sheet.getParent() instanceof android.view.ViewGroup)) return;
        if (sheet.getTag(com.fadcam.R.id.dialogkit_card) != null) return;      // already perched
        android.view.ViewGroup parent = (android.view.ViewGroup) sheet.getParent();
        float d = sheet.getResources().getDisplayMetrics().density;
        int size = Math.round(DialogGeometry.JOYBOT_MENU * d);
        DialogJoybot bot = new DialogJoybot(sheet.getContext());
        bot.play(kind.act);
        bot.setClickable(false);
        bot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        parent.addView(bot, new android.view.ViewGroup.LayoutParams(size, size));
        sheet.setTag(com.fadcam.R.id.dialogkit_card, bot);
        Runnable follow = () -> {
            int above = Math.round(size * PERCH_ABOVE);
            bot.setX(sheet.getX() + sheet.getWidth() - size - Math.round(16 * d));
            bot.setY(sheet.getY() - above);
            bot.setVisibility(sheet.getY() - above < 0 ? View.INVISIBLE : View.VISIBLE);
        };
        sheet.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> follow.run());
        sheet.getViewTreeObserver().addOnPreDrawListener(() -> { follow.run(); return true; });
        follow.run();
        sheet.post(() -> {
            android.graphics.Rect seat = new android.graphics.Rect();
            bot.getGlobalVisibleRect(seat);
            bot.arrive(DialogKind.Arrival.HOP, null, seat, null);
        });
    }

    /** How much of him rises above the sheet's top edge (the rest overlaps the tab's strip, clear of words). */
    static final float PERCH_ABOVE = 0.86f;

    private static void apply(@NonNull View sheet) {
        sheet.setBackgroundTintList(null);
        sheet.setBackground(new KitSheetWall(sheet.getContext()));
    }

    /**
     * The sheet rises above the keyboard instead of sliding under it. A sheet's window starts on "pan", which moves
     * it only far enough to show the cursor: on the Note 9 (12-05) the name sheet's field was cut in half and its
     * OK sat under the keys. Asking to resize is not enough on Android 10 ({@link KeyboardCover}), so the sheet's
     * floor (Material's coordinator) is raised by what the keyboard hides, and the sheet is opened fully so its
     * buttons are not left below the fold. A sheet that chose "nothing" keeps it.
     */
    public static void liftAboveKeyboard(@Nullable Dialog dialog) {
        android.view.Window w = dialog != null ? dialog.getWindow() : null;
        if (w == null) return;
        com.fadcam.ui.window.SameBars.asUnder(w, dialog.getContext());   // here, because every sheet comes by
        int mode = w.getAttributes().softInputMode;
        int adjust = mode & android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST;
        if (adjust == android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING) return;
        if (adjust != android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) {
            w.setSoftInputMode((mode & ~android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        View floor = dialog.findViewById(com.google.android.material.R.id.coordinator);
        if (floor == null || !(floor.getParent() instanceof View)
                || floor.getTag(com.fadcam.R.id.dialogkit_sheet) != null) return;
        floor.setTag(com.fadcam.R.id.dialogkit_sheet, Boolean.TRUE);
        View frame = (View) floor.getParent();
        KeyboardCover.watch(frame, px -> {
            if (!(floor.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams)) return;
            android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) floor.getLayoutParams();
            int up = Math.max(0, px - frame.getPaddingBottom());     // the bars are already padded for
            if (lp.bottomMargin == up) return;
            lp.bottomMargin = up;
            floor.post(() -> {
                floor.setLayoutParams(lp);
                if (up > 0 && dialog instanceof BottomSheetDialog) openFully((BottomSheetDialog) dialog, floor);
            });
        });
    }

    /**
     * Opens the sheet once its floor has been laid out at its new height. Before that, "open" still means the place the
     * taller floor gave it: a sheet that had just grown shorter (Rename turns the Library's rows into one field) slid to
     * that place, under the keyboard, and the name was typed unseen (LIB-SMALL, 12-24). Laying out again when it comes to
     * rest puts right a sheet that changed height on its way.
     */
    private static void openFully(@NonNull BottomSheetDialog dialog, @NonNull View floor) {
        final com.google.android.material.bottomsheet.BottomSheetBehavior<android.widget.FrameLayout> b = dialog.getBehavior();
        floor.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int btm, int ol, int ot, int or, int ob) {
                floor.removeOnLayoutChangeListener(this);
                floor.post(() -> {
                    b.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
                    floor.requestLayout();
                });
            }
        });
        b.addBottomSheetCallback(new com.google.android.material.bottomsheet.BottomSheetBehavior.BottomSheetCallback() {
            @Override public void onStateChanged(@NonNull View sheet, int state) {
                if (state != com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED) return;
                sheet.post(() -> {
                    b.removeBottomSheetCallback(this);
                    sheet.requestLayout();
                });
            }

            @Override public void onSlide(@NonNull View sheet, float at) { }
        });
    }

    /** True when the sheet wears the kit's wall (for tests and the emulator bench). */
    public static boolean skinned(@Nullable View sheet) {
        return sheet != null && sheet.getBackground() instanceof KitSheetWall;
    }

    /** Watch every screen's fragments and skin each slide-up sheet as it starts (and lift it above the keyboard). Once, at start-up. */
    public static synchronized void install(@NonNull Application app) {
        if (installed) return;
        installed = true;
        final FragmentManager.FragmentLifecycleCallbacks sheets = new FragmentManager.FragmentLifecycleCallbacks() {
            @Override
            public void onFragmentStarted(@NonNull FragmentManager fm, @NonNull Fragment f) {
                if (!(f instanceof BottomSheetDialogFragment)) return;
                Dialog d = ((BottomSheetDialogFragment) f).getDialog();
                skin(d);
                liftAboveKeyboard(d);
            }
        };
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) {
                if (a instanceof FragmentActivity) {
                    ((FragmentActivity) a).getSupportFragmentManager().registerFragmentLifecycleCallbacks(sheets, true);
                }
            }
            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityResumed(@NonNull Activity a) { }
            @Override public void onActivityPaused(@NonNull Activity a) { }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }
}
