package com.fadcam.ui.faditor;

import android.app.Activity;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.ui.dialogkit.JoyBanner;

import java.util.function.Supplier;

/** Said when a film is too big to copy, so Studio uses it where it is: our banner, with Joybot one tap away to bring it in. */
final class LargeFileNote {

    /** It is a whole thought, and a choice. */
    static final long STAYS_MS = 10_000L;

    private LargeFileNote() { }

    /**
     * After "Added", which follows at once: there is one banner at a time, and that one would take this one's place unread.
     *
     * @param joybot his button, looked up when it is asked for; pressing "Ask Joybot" is a tap on it, once
     */
    static void show(@NonNull Activity a, @NonNull View root, @NonNull CharSequence words, @NonNull Supplier<View> joybot) {
        final boolean[] asked = {false};
        // The second button's place, for its line of its own: beside so many words the button would cut off their end.
        root.postDelayed(() -> {
            if (a.isFinishing() || a.isDestroyed()) return;     // Studio was left meanwhile; the banner belongs to its window alone
            JoyBanner.show(a, words, JoyBanner.Kind.INFO, STAYS_MS, null, null, "Ask Joybot", () -> {
                if (asked[0]) return;             // it can still be tapped as it fades, and a second tap would close his chat
                asked[0] = true;
                View bot = joybot.get();
                if (bot != null) bot.performClick();
            }, 0f);
        }, JoyBanner.LONG_MS);
    }
}
