package com.fadcam.ui.faditor.util;

import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

/**
 * "Every button gets a hover label" (owner rule), as one mechanism instead of hundreds of calls:
 * a tappable view that already has a spoken name (content description) and no hover label gets
 * that name as its hover label. Stylus and mouse users see it; nothing else changes.
 *
 * <p>Runs over the editor's whole window after layouts (throttled), so drawers and sheets built
 * later are covered too. Android 8+ only: before that there are no tooltips, and the compat shim
 * would take over the view's long-press, which Studio uses for "hold" gestures.</p>
 *
 * <p>Views with no name at all are not guessed at: a glyph's ligature word ("tune", "check") is
 * not a name. Those still need a real label, one by one (STU-D1).</p>
 */
public final class HoverLabels {

    private static final long MIN_GAP_MS = 400;

    private HoverLabels() {}

    /** Keep {@code root}'s tree labelled from now on (call once, after setContentView). */
    public static void watch(@NonNull View root) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        final long[] last = {0};
        final boolean[] queued = {false};
        root.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                if (queued[0]) return;
                long wait = Math.max(0, MIN_GAP_MS - (SystemClock.uptimeMillis() - last[0]));
                queued[0] = true;
                root.postDelayed(() -> {
                    queued[0] = false;
                    last[0] = SystemClock.uptimeMillis();
                    fill(root.getRootView());
                }, wait);
            }
        });
    }

    /**
     * Every room at once: each activity of the app (any module in this process) gets
     * {@link #watch} on its window when it is created. Call once from Application.onCreate.
     */
    public static void installEverywhere(@NonNull android.app.Application app) {
        app.registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(@NonNull android.app.Activity a, android.os.Bundle b) {
                watch(a.getWindow().getDecorView());
                watchDialogFragments(a);
            }
            @Override public void onActivityStarted(@NonNull android.app.Activity a) {}
            @Override public void onActivityResumed(@NonNull android.app.Activity a) {}
            @Override public void onActivityPaused(@NonNull android.app.Activity a) {}
            @Override public void onActivityStopped(@NonNull android.app.Activity a) {}
            @Override public void onActivitySaveInstanceState(@NonNull android.app.Activity a, @NonNull android.os.Bundle b) {}
            @Override public void onActivityDestroyed(@NonNull android.app.Activity a) {}
        });
    }

    /**
     * Bottom sheets and other DialogFragments live in their own window, which the activity's
     * watch never sees. Watch each one's window as it starts (about fifty sheets in the app).
     */
    private static void watchDialogFragments(@NonNull android.app.Activity a) {
        if (!(a instanceof androidx.fragment.app.FragmentActivity)) return;
        ((androidx.fragment.app.FragmentActivity) a).getSupportFragmentManager()
                .registerFragmentLifecycleCallbacks(
                        new androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                            @Override
                            public void onFragmentStarted(
                                    @NonNull androidx.fragment.app.FragmentManager fm,
                                    @NonNull androidx.fragment.app.Fragment f) {
                                if (!(f instanceof androidx.fragment.app.DialogFragment)) return;
                                android.app.Dialog d = ((androidx.fragment.app.DialogFragment) f).getDialog();
                                if (d != null && d.getWindow() != null) {
                                    watch(d.getWindow().getDecorView());
                                }
                            }
                        }, true);
    }

    /**
     * A plain {@link android.app.Dialog} / AlertDialog is its own window, so the activity's watch never
     * sees it. Call right after building it (before or after show): its buttons get their hover labels.
     */
    public static void watch(@NonNull android.app.Dialog d) {
        if (d.getWindow() != null) watch(d.getWindow().getDecorView());
    }

    /** Same for a {@link android.widget.PopupWindow}: call once its content view is set. */
    public static void watch(@NonNull android.widget.PopupWindow p) {
        if (p.getContentView() != null) watch(p.getContentView());
    }

    /** Label every named, tappable view under {@code v} that has no hover label yet. */
    @RequiresApi(Build.VERSION_CODES.O)
    public static void fill(@NonNull View v) {
        if ((v.isClickable() || v.isLongClickable())
                && TextUtils.isEmpty(v.getTooltipText())
                && !TextUtils.isEmpty(v.getContentDescription())) {
            v.setTooltipText(v.getContentDescription());
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) fill(g.getChildAt(i));
        }
    }
}
