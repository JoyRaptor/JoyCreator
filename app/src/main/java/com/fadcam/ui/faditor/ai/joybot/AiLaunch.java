package com.fadcam.ui.faditor.ai.joybot;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Opens an AI app: the installed app first, the browser when it isn't installed. Changes nothing in the project. */
public final class AiLaunch {
    private AiLaunch() { }

    /**
     * Put {@code prompt} on the clipboard (when not null), then open {@code app}.
     * @return true when something opened.
     */
    public static boolean open(@NonNull Context c, @NonNull AiApps.App app, @Nullable String prompt) {
        if (prompt != null) {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Prompt", prompt));
        }
        try {
            Intent in = app.pkg.isEmpty() ? null : c.getPackageManager().getLaunchIntentForPackage(app.pkg);
            if (in != null) {
                in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(in);
                return true;
            }
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(app.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
