package com.fadcam.ui.library;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A picture copied in another app, as a third way in beside share and import (SHELL-25; the owner's 09-24 plan:
 * "one Add image entry"). The picture goes where a share into Joy Creator goes ({@code ShareInActivity}): the
 * Assets folder or the top of the Joy Creator folder, with a readable name and no second copy, so it shows in the
 * Library at once and Studio can use it.
 *
 * <p>Only a copied picture FILE is taken (a clip item with a link the phone can read as an image). Copied text is
 * left alone. Android 12 and later show their own "pasted from your clipboard" notice: reading happens only when
 * the person taps Paste.</p>
 */
public final class ClipboardPicture {

    private ClipboardPicture() {}

    /** The first copied picture's link, or null when the clipboard holds no picture. Main thread. */
    @Nullable
    public static Uri find(@NonNull Context c) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip()) return null;
        ClipData clip;
        try {
            clip = cm.getPrimaryClip();
        } catch (SecurityException e) {
            return null;   // not in front: Android refuses, and there is nothing to paste
        }
        if (clip == null) return null;
        int n = clip.getItemCount();
        boolean[] hasLink = new boolean[n];
        String[] types = new String[n];
        for (int i = 0; i < n; i++) {
            Uri u = clip.getItemAt(i).getUri();
            hasLink[i] = u != null;
            if (u == null) continue;
            try {
                types[i] = c.getContentResolver().getType(u);
            } catch (Exception ignored) {
                // a link we may not read: its type stays unknown
            }
        }
        String[] mimes = new String[clip.getDescription() == null ? 0 : clip.getDescription().getMimeTypeCount()];
        for (int m = 0; m < mimes.length; m++) mimes[m] = clip.getDescription().getMimeType(m);
        int at = ClipboardPictureRules.firstPicture(hasLink, types, mimes);
        return at < 0 ? null : clip.getItemAt(at).getUri();
    }

    /**
     * Intent action for a pasted picture handed to {@code ShareInActivity} inside this app. Not ACTION_SEND: Android
     * turns a SEND's stream into a "grant read" request, and a link this app only borrowed from the clipboard cannot be
     * granted on, so the start threw a SecurityException and closed the app (test Fold, 12-09). The share screen runs in
     * this same app, which already holds the clipboard's read permission: nothing needs granting.
     */
    public static final String ACTION_PASTE_PICTURE = "cc.joycreator.action.PASTE_PICTURE";

    /** File the picture the way a share does. False if Android refused to hand it over (nothing changed). */
    public static boolean fileIt(@NonNull Activity a, @NonNull Uri picture) {
        Intent in = new Intent(a, com.fadcam.joyfolder.studio.ShareInActivity.class);
        in.setAction(ACTION_PASTE_PICTURE);
        in.setType("image/*");
        in.putExtra(Intent.EXTRA_STREAM, picture);
        try {
            a.startActivity(in);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
