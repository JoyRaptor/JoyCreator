package com.fadcam.ui.faditor;

import android.app.Activity;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.dialogkit.JoyToast;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Said when a film is too big to copy, so Studio uses it where it is: our banner, with Joybot one tap away to bring it in. It is held
 * from the moment the film is taken in until "Added" is said: a question can come between the two, and behind it nobody could read this.
 */
final class LargeFileNote {

    /** Link and size of each large film taken in and not yet said to be added. One that never gets into the project is never spoken of. */
    private final Map<String, Long> held = new LinkedHashMap<>();

    /** A large film is being taken in (any thread). */
    synchronized void hold(@NonNull String link, long size) {
        held.put(link, size);
    }

    /** "Added" is being said: the size of the largest held film that is in the project now, or -1. Those are not held any more. */
    synchronized long added(@NonNull Supplier<Set<String>> inProject) {
        long largest = -1;
        if (held.isEmpty()) return largest;
        Set<String> there = inProject.get();
        for (Iterator<Map.Entry<String, Long>> i = held.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<String, Long> film = i.next();
            if (!there.contains(film.getKey())) continue;
            largest = Math.max(largest, film.getValue());
            i.remove();
        }
        return largest;
    }

    /**
     * After "Added", which is said now: there is one banner at a time, and that one would take this one's place unread.
     *
     * @param joybot his button, looked up when it is asked for; pressing "Ask Joybot" is a tap on it, once
     */
    static void show(@NonNull Activity a, @NonNull View root, @NonNull CharSequence words, @NonNull Supplier<View> joybot) {
        final boolean[] asked = {false};
        // The second button's place, for its line of its own: beside so many words the button would cut off their end.
        final Runnable[] note = {null};
        note[0] = () -> {
            if (a.isFinishing() || a.isDestroyed()) return;     // Studio was left meanwhile; the banner belongs to its window alone
            if (root.getWindowVisibility() != View.VISIBLE) { root.postDelayed(note[0], JoyBanner.LONG_MS); return; }     // away for a moment: once it is back
            JoyToast.makeText(a, words, JoyToast.LENGTH_LONG).action2("Ask Joybot", () -> {
                if (asked[0]) return;             // it can still be tapped as it fades, and a second tap would close his chat
                asked[0] = true;
                View bot = joybot.get();
                if (bot != null) bot.performClick();
            }).show();
        };
        root.postDelayed(note[0], JoyBanner.LONG_MS);
    }
}
