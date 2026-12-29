package com.fadcam.ui.dialogkit;

import androidx.annotation.NonNull;

/** What a {@link JoyBanner} says aloud: its message, then the words of its buttons, so that someone who cannot see it knows Undo is there. */
final class BannerSpeech {

    private BannerSpeech() { }

    @NonNull
    static String spoken(@NonNull CharSequence words, CharSequence... buttons) {
        StringBuilder all = new StringBuilder(words.toString().trim());
        boolean first = true;
        for (CharSequence b : buttons) {
            if (b == null || b.length() == 0) continue;
            if (!first) all.append(", ");
            else if (all.length() > 0) all.append(Character.isLetterOrDigit(all.charAt(all.length() - 1)) ? ". " : " ");
            all.append(b);
            first = false;
        }
        return all.toString();
    }
}
