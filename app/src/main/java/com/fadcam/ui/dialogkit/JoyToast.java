package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

/**
 * The one helper every toast goes through (UI-DIALOGS step 6). Shaped like {@link Toast} so a call site changes
 * only its first word: {@code Toast.makeText(...)} becomes {@code JoyToast.makeText(...)}, with the same
 * {@code .show()}. It draws a {@link JoyBanner} on the screen that is showing, or a stock toast when the app has
 * none (a background job finishing after the user left).
 *
 * <p>{@link #error}, {@link #warn}, {@link #done}, {@link #selectFirst} name what the banner says, which picks
 * Joybot's still pose; plain {@link #makeText} is information, without him.</p>
 */
public final class JoyToast {

    public static final int LENGTH_SHORT = Toast.LENGTH_SHORT;
    public static final int LENGTH_LONG = Toast.LENGTH_LONG;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<Activity> resumed = new WeakReference<>(null);
    private static boolean watching;

    private final Context context;
    private CharSequence words;
    private int duration;
    private JoyBanner.Kind kind = JoyBanner.Kind.INFO;
    @Nullable private CharSequence action;
    @Nullable private Runnable onAction;
    @Nullable private Toast fallback;

    private JoyToast(@NonNull Context c, @Nullable CharSequence words, int duration) {
        this.context = c;
        this.words = words == null ? "" : words;
        this.duration = duration;
        watch(c);
    }

    @NonNull public static JoyToast makeText(@NonNull Context c, @Nullable CharSequence words, int duration) { return new JoyToast(c, words, duration); }
    @NonNull public static JoyToast makeText(@NonNull Context c, int res, int duration) { return new JoyToast(c, c.getText(res), duration); }

    @NonNull public static JoyToast error(@NonNull Context c, @Nullable CharSequence w, int duration) { return makeText(c, w, duration).kind(JoyBanner.Kind.ERROR); }
    @NonNull public static JoyToast error(@NonNull Context c, int res, int duration) { return makeText(c, res, duration).kind(JoyBanner.Kind.ERROR); }
    @NonNull public static JoyToast warn(@NonNull Context c, @Nullable CharSequence w, int duration) { return makeText(c, w, duration).kind(JoyBanner.Kind.WARN); }
    @NonNull public static JoyToast warn(@NonNull Context c, int res, int duration) { return makeText(c, res, duration).kind(JoyBanner.Kind.WARN); }
    @NonNull public static JoyToast done(@NonNull Context c, @Nullable CharSequence w, int duration) { return makeText(c, w, duration).kind(JoyBanner.Kind.DONE); }
    @NonNull public static JoyToast done(@NonNull Context c, int res, int duration) { return makeText(c, res, duration).kind(JoyBanner.Kind.DONE); }
    @NonNull public static JoyToast selectFirst(@NonNull Context c, @Nullable CharSequence w, int duration) { return makeText(c, w, duration).kind(JoyBanner.Kind.SELECT_FIRST); }
    @NonNull public static JoyToast selectFirst(@NonNull Context c, int res, int duration) { return makeText(c, res, duration).kind(JoyBanner.Kind.SELECT_FIRST); }

    @NonNull public JoyToast kind(@NonNull JoyBanner.Kind k) { kind = k; return this; }

    /** A button on the banner (Undo): the black pill with the cyan outline. */
    @NonNull public JoyToast action(@NonNull CharSequence label, @NonNull Runnable tap) { action = label; onAction = tap; return this; }

    // ── Toast's own surface, so call sites need no other change ───────────

    public void setText(@Nullable CharSequence w) { words = w == null ? "" : w; }
    public void setText(int res) { words = context.getText(res); }
    public void setDuration(int d) { duration = d; }
    public int getDuration() { return duration; }
    /** Banners have one place (lower right, above the bars); a requested gravity is ignored. */
    public void setGravity(int gravity, int x, int y) { }

    public void show() {
        if (Looper.myLooper() != Looper.getMainLooper()) { MAIN.post(this::show); return; }
        Activity a = JoyDialog.activity(context);
        if (a == null) a = resumed.get();
        if (a != null && !a.isFinishing() && a.getWindow() != null && a.getWindow().getDecorView().isAttachedToWindow()) {
            JoyBanner.show(a, words, kind, duration == LENGTH_LONG ? JoyBanner.LONG_MS : JoyBanner.SHORT_MS, action, onAction);
            return;
        }
        fallback = Toast.makeText(context.getApplicationContext(), words, duration);
        fallback.show();
    }

    public void cancel() {
        if (fallback != null) fallback.cancel();
        JoyBanner.cancelShowing();
    }

    /** Remember the screen that is showing, for toasts made with the application's context. */
    private static synchronized void watch(@NonNull Context c) {
        if (watching) return;
        Context app = c.getApplicationContext();
        if (!(app instanceof Application)) return;
        watching = true;
        Activity now = JoyDialog.activity(c);
        if (now != null) resumed = new WeakReference<>(now);
        ((Application) app).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(@NonNull Activity a) { resumed = new WeakReference<>(a); }
            @Override public void onActivityPaused(@NonNull Activity a) { if (resumed.get() == a) resumed = new WeakReference<>(null); }
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }
}
