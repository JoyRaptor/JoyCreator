package com.fadcam.ui.faditor.ai;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.bridge.ComputerAi;

/**
 * The AI on the person's computer that Joybot's chat talks to (BOT-6, the talk half): which one, its
 * home address, and its password (sealed with the same Keystore key as AI keys, never in plain text),
 * plus whether the chat is talking to it now. Kept on the phone only.
 */
public final class TalkLink {
    private static final String PREFS = "JoyTalkLink";

    @NonNull public final ComputerAi.Kind kind;
    @NonNull public final String base;
    @NonNull public final String secret;

    private TalkLink(@NonNull ComputerAi.Kind kind, @NonNull String base, @NonNull String secret) {
        this.kind = kind;
        this.base = base;
        this.secret = secret;
    }

    /** The saved link, or null when none (or its password can't be read on this install). */
    @Nullable
    public static TalkLink get(@NonNull Context c) {
        SharedPreferences p = prefs(c);
        ComputerAi.Kind k = ComputerAi.Kind.named(p.getString("kind", null));
        String base = p.getString("base", null);
        if (k == null || !k.canTalk || base == null) return null;
        String blob = p.getString("secret", "");
        String secret = blob == null || blob.isEmpty() ? "" : AiKey.open(blob);
        if (blob != null && !blob.isEmpty() && secret.isEmpty()) return null;
        return new TalkLink(k, base, secret);
    }

    /** Save a checked link and start talking to it. False when the password couldn't be locked away. */
    public static boolean save(@NonNull Context c, @NonNull ComputerAi.Kind kind, @NonNull String base,
                               @NonNull String secret) {
        String blob = secret.isEmpty() ? "" : AiKey.seal(secret);
        if (blob == null) return false;
        prefs(c).edit().putString("kind", kind.name()).putString("base", base).putString("secret", blob)
                .putBoolean("on", true).apply();
        return true;
    }

    /** Whether typed messages go to the computer's AI now. */
    public static boolean on(@NonNull Context c) {
        return prefs(c).getBoolean("on", false) && get(c) != null;
    }

    public static void setOn(@NonNull Context c, boolean on) {
        prefs(c).edit().putBoolean("on", on).apply();
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
