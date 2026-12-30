package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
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
    @Nullable private CharSequence action2;
    @Nullable private Runnable onAction2;
    @Nullable private Runnable onAction;
    @Nullable private Toast fallback;
    @Nullable private String resName;

    private JoyToast(@NonNull Context c, @Nullable CharSequence words, int duration) {
        this.context = c;
        this.words = words == null ? "" : words;
        this.duration = duration;
        watch(c);
    }

    @NonNull public static JoyToast makeText(@NonNull Context c, @Nullable CharSequence words, int duration) { return new JoyToast(c, words, duration); }
    @NonNull public static JoyToast makeText(@NonNull Context c, int res, int duration) {
        JoyToast t = new JoyToast(c, c.getText(res), duration);
        try { t.resName = c.getResources().getResourceEntryName(res); } catch (Exception ignored) { }
        return t;
    }

    @NonNull public static JoyToast error(@NonNull Context c, @Nullable CharSequence w, int duration) { return makeText(c, w, duration).kind(JoyBanner.Kind.ERROR); }
    @NonNull public static JoyToast error(@NonNull Context c, int res, int duration) { return makeText(c, res, duration).kind(JoyBanner.Kind.ERROR); }
    @NonNull public static JoyToast warn(@NonNull Context c, @Nullable CharSequence w, int duration) { return makeText(c, w, duration).kind(JoyBanner.Kind.WARN); }
    @NonNull public static JoyToast warn(@NonNull Context c, int res, int duration) { return makeText(c, res, duration).kind(JoyBanner.Kind.WARN); }
    @NonNull public static JoyToast done(@NonNull Context c, @Nullable CharSequence w, int duration) { return makeText(c, w, duration).kind(JoyBanner.Kind.DONE); }
    @NonNull public static JoyToast done(@NonNull Context c, int res, int duration) { JoyToast t = makeText(c, res, duration); return t.kind(fit(t.resName)); }
    /** A finished job that is a trim or a cut: Joybot shows the scissors. */
    @NonNull public static JoyToast trimmed(@NonNull Context c, @Nullable CharSequence w, int duration) { return makeText(c, w, duration).kind(JoyBanner.Kind.TRIM); }
    /** Pick the act that fits a "done" message from its string's name (trim, delete, export, copy, saved ...). */
    @NonNull static JoyBanner.Kind fit(@Nullable String n) {
        if (n == null) return JoyBanner.Kind.DONE;
        n = n.toLowerCase(java.util.Locale.US);
        if (n.contains("trim") || n.contains("split") || n.contains("cut_")) return JoyBanner.Kind.TRIM;
        if (n.contains("delete") || n.contains("removed") || n.contains("trash") || n.contains("emptied")) return JoyBanner.Kind.DELETED;
        if (n.contains("export")) return JoyBanner.Kind.EXPORTED;
        if (n.contains("copied") || n.contains("copy")) return JoyBanner.Kind.COPIED;
        if (n.contains("saved") || n.contains("success")) return JoyBanner.Kind.SAVED;
        if (n.contains("join") || n.contains("merge") || n.contains("transition")) return JoyBanner.Kind.JOINED;
        if (n.contains("volume") || n.contains("audio") || n.contains("sound") || n.contains("mute")) return JoyBanner.Kind.SOUND;
        if (n.contains("color") || n.contains("colour") || n.contains("filter") || n.contains("grade")) return JoyBanner.Kind.COLOUR;
        if (n.contains("caption") || n.contains("transcript") || n.contains("words")) return JoyBanner.Kind.WORDS;
        if (n.contains("order") || n.contains("moved") || n.contains("layer")) return JoyBanner.Kind.ARRANGED;
        return JoyBanner.Kind.DONE;
    }
    @NonNull public static JoyToast selectFirst(@NonNull Context c, @Nullable CharSequence w, int duration) { return makeText(c, w, duration).kind(JoyBanner.Kind.SELECT_FIRST); }
    @NonNull public static JoyToast selectFirst(@NonNull Context c, int res, int duration) { return makeText(c, res, duration).kind(JoyBanner.Kind.SELECT_FIRST); }

    @NonNull public JoyToast kind(@NonNull JoyBanner.Kind k) { kind = k; return this; }

    private float lift;
    /** This much higher than usual, for a screen with a bar of its own at the bottom (the omnibar). */
    @NonNull public JoyToast lift(float dp) { lift = dp; return this; }

    /** A button on the banner (Undo): the black pill with the cyan outline. */
    @NonNull public JoyToast action(@NonNull CharSequence label, @NonNull Runnable tap) { action = label; onAction = tap; return this; }
    /** LIB-x1: the app's screen in front now, or null when the app is away (a service then keeps quiet). */
    @Nullable public static Activity resumedActivity() {
        Activity a = resumed.get();
        return a == null || a.isFinishing() ? null : a;
    }

    /** LIB-x1: a second choice beside the first (an export's "Show in Library" beside "Watch"). */
    @NonNull public JoyToast action2(@NonNull CharSequence label, @NonNull Runnable tap) { action2 = label; onAction2 = tap; return this; }

    @Nullable private CharSequence first;
    @Nullable private Runnable onFirst;

    /** What most people want next, solid green in front of the other two ("Share" on a finished title). */
    @NonNull public JoyToast first(@NonNull CharSequence label, @NonNull Runnable tap) { first = label; onFirst = tap; return this; }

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
        if (a != null && !a.isFinishing() && a.getWindow() != null) {
            View decor = a.getWindow().getDecorView();
            if (decor.isAttachedToWindow()) { banner(a); return; }
            showOnceOpen(a, decor);
            return;
        }
        stock();
    }

    /** How long a screen that is still opening may take before the words go to a stock toast instead. */
    static final long OPENING_WAIT_MS = 3000L;

    /**
     * DUMP-1 (12-16): a toast asked for while its screen is still opening (from {@code onCreate}: the editor tells an
     * export that finished while it was away) waits for the screen's window and shows as the usual banner. It used to
     * become a stock system toast: a window of its own that appeared just as the opening screen took the focus. On the
     * Note 9 (Android 10) accessibility then kept that toast as the active window after it had gone, so the editor
     * could not be read at all ("null root node" for every screen dump, and nothing for a screen reader) until some
     * other window came and went (Note 9 queue 1108: 22 of 22 dumps failed; with no toast at the opening, 1109-1111,
     * all read). If the screen never gets a window (it closes while opening), the stock toast still says it.
     */
    private void showOnceOpen(@NonNull Activity a, @NonNull View decor) {
        final boolean[] done = {false};
        final View.OnAttachStateChangeListener[] watch = new View.OnAttachStateChangeListener[1];
        final Runnable late = () -> {
            if (done[0]) return;
            done[0] = true;
            decor.removeOnAttachStateChangeListener(watch[0]);
            if (!a.isFinishing() && !a.isDestroyed() && decor.isAttachedToWindow()) banner(a); else stock();
        };
        watch[0] = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) {
                v.removeOnAttachStateChangeListener(this);
                // after this frame: the content view the banner goes into is laid out
                v.post(() -> {
                    if (done[0]) return;
                    done[0] = true;
                    MAIN.removeCallbacks(late);
                    if (!a.isFinishing() && !a.isDestroyed()) banner(a); else stock();
                });
            }
            @Override public void onViewDetachedFromWindow(@NonNull View v) { }
        };
        decor.addOnAttachStateChangeListener(watch[0]);
        MAIN.postDelayed(late, OPENING_WAIT_MS);
    }

    private void banner(@NonNull Activity a) {
        JoyBanner.show(a, words, kind, duration == LENGTH_LONG ? JoyBanner.LONG_MS : JoyBanner.SHORT_MS, first, onFirst, action, onAction,
                action2, onAction2, lift);
    }

    private void stock() {
        fallback = Toast.makeText(context.getApplicationContext(), words, duration);
        fallback.show();
    }

    public void cancel() {
        if (fallback != null) fallback.cancel();
        JoyBanner.cancelShowing();
    }

    /** LIB-x1: start remembering the screen in front from app start (a service's notice asks before any toast). */
    public static void watchScreens(@NonNull Context c) {
        watch(c);
    }

    /** The screen that is up, or null (debug checks put a card over it). */
    @Nullable
    static Activity screenUp() {
        return resumed.get();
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
            @Override public void onActivityDestroyed(@NonNull Activity a) { JoyBanner.screenGone(a); }
        });
    }
}
