package com.fadcam.ui.lobby;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

import java.lang.ref.WeakReference;
import java.util.Random;

/**
 * When Joybot shows off (BOT5-d, owner's picks of 12-10): B6, on your firsts (first drawing, first export, first
 * project) and on three quick taps on him; B5, a loop-the-loop, barrel roll, spin or salute ({@link JoybotStunts});
 * B7, no switch for it.
 *
 * <p>Any part of the app reports a first with {@link #milestone}: it counts once ever. If an animated Joybot is on
 * screen he shows off now; otherwise the next time one lands on his seat (the chat, a pop-up, Capture).</p>
 */
public final class JoybotShowOff {
    private JoybotShowOff() {}

    public static final String FIRST_DRAWING = JoybotMilestones.FIRST_DRAWING;
    public static final String FIRST_EXPORT = JoybotMilestones.FIRST_EXPORT;
    public static final String FIRST_PROJECT = JoybotMilestones.FIRST_PROJECT;

    static final String PREFS = "joybot_showoff";
    /** After he lands on his seat, how long before a waiting milestone plays: his landing first. */
    static final long AFTER_LANDING_MS = 1200L;

    private static final Random DICE = new Random();
    private static final JoybotStunts.Picker PICKER = new JoybotStunts.Picker(DICE);
    @Nullable private static WeakReference<JoybotView> live;

    /**
     * {@code key} ({@link #FIRST_DRAWING}, {@link #FIRST_EXPORT}, {@link #FIRST_PROJECT}, or another word) just happened.
     * The first time ever, he shows off for it; after that nothing. Any thread.
     */
    public static void milestone(@NonNull Context context, @NonNull String key) {
        Context app = context.getApplicationContext();
        JoybotMilestones.Store s = store(app);
        if (!JoybotMilestones.reach(s, key)) return;
        Log.i(JoybotDirector.LIFE, "milestone " + key + ": show off when he can");
        new Handler(Looper.getMainLooper()).post(() -> {
            JoybotView bot = live != null ? live.get() : null;
            if (bot == null || !bot.isAttachedToWindow() || !bot.isShown()) return;    // waits for his next landing
            if (play(bot, key)) JoybotMilestones.shown(s, key);
        });
    }

    /** He has landed on a seat (chat, pop-up, Capture): he is the one on screen; a waiting first plays shortly. */
    static void arrived(@NonNull JoybotView bot) {
        live = new WeakReference<>(bot);
        bot.postDelayed(() -> {
            if (!bot.isAttachedToWindow() || !bot.isShown() || bot.tossed()) return;
            JoybotMilestones.Store s = store(bot.getContext());
            String key = JoybotMilestones.take(s);
            if (key != null && !play(bot, key)) JoybotMilestones.putBack(s, key);     // could not: keep it waiting
        }, AFTER_LANDING_MS);
    }

    /** He left the screen. */
    static void left(@NonNull JoybotView bot) {
        if (live != null && live.get() == bot) live = null;
    }

    /** A tap on him (before any other tap handling). True when it was the third quick one and he shows off. */
    static boolean tapped(@NonNull JoybotView bot, @NonNull JoybotTriple triple) {
        if (!triple.tap(SystemClock.uptimeMillis())) return false;
        return play(bot, null);
    }

    /**
     * Show off now: a move he has the drawings for, never the one before, and a word for a first ({@code milestone}) or
     * for taps. False when he can't (no director, flung, no move ready).
     */
    public static boolean play(@NonNull JoybotView bot, @Nullable String milestone) {
        if (bot.getDirector() == null || bot.tossed() || !bot.isAttachedToWindow()) return false;
        JoybotFilm spin = JoybotDirector.artOf(bot, JoybotStunts.SPIN_ART);
        JoybotFilm salute = JoybotDirector.artOf(bot, JoybotStunts.SALUTE_ART);   // opens it for next time if shut
        JoybotStunts.Move m = PICKER.next(spin != null, salute != null);
        if (m == null) return false;
        long ms = bot.stunt(m, spin, salute, null);
        if (ms <= 0L) return false;
        String word = word(bot.getContext(), milestone);
        // the word as he reaches the top, so it pops out of the move, not before it
        bot.postDelayed(() -> { if (bot.isAttachedToWindow()) bot.say(word); }, JoybotStunts.CROUCH_MS + 300L);
        Log.i(JoybotDirector.LIFE, "show-off " + m.name().toLowerCase(java.util.Locale.ROOT)
                + (milestone != null ? " for " + milestone : " for three taps"));
        return true;
    }

    @NonNull
    private static String word(@NonNull Context c, @Nullable String milestone) {
        if (JoybotMilestones.FIRST_DRAWING.equals(milestone)) return c.getString(R.string.joybot_showoff_first_drawing);
        if (JoybotMilestones.FIRST_EXPORT.equals(milestone)) return c.getString(R.string.joybot_showoff_first_export);
        if (JoybotMilestones.FIRST_PROJECT.equals(milestone)) return c.getString(R.string.joybot_showoff_first_project);
        return c.getString(R.string.joybot_showoff_taps);
    }

    @NonNull
    private static JoybotMilestones.Store store(@NonNull Context c) {
        final SharedPreferences p = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return new JoybotMilestones.Store() {
            @Nullable @Override public String get(@NonNull String key) { return p.getString(key, null); }
            @Override public void put(@NonNull String key, @Nullable String value) {
                if (value == null) p.edit().remove(key).apply(); else p.edit().putString(key, value).apply();
            }
        };
    }
}
