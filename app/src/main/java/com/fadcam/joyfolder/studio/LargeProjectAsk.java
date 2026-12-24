package com.fadcam.joyfolder.studio;

import android.app.Activity;
import android.text.format.Formatter;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.faditor.StudioDialog;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Studio's own Import asks about a very large project, as the share card does ({@link ShareInActivity}). */
public final class LargeProjectAsk {
    private LargeProjectAsk() {}

    /** On the importing thread, which waits; closing the question, or the screen, is a no. */
    public static boolean ask(@NonNull Activity a, long bytes, boolean atLeast, long free) {
        ArrayBlockingQueue<Boolean> answer = new ArrayBlockingQueue<>(1);
        a.runOnUiThread(() -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            StudioDialog.builder(a).kind(DialogKind.FORK)
                    .setTitle(a.getString(R.string.receive_project_large_title))
                    .setMessage(a.getString(atLeast ? R.string.receive_project_larger : R.string.receive_project_large,
                            Formatter.formatShortFileSize(a, bytes), Formatter.formatShortFileSize(a, free)))
                    .setPositiveButton(a.getString(R.string.receive_project_large_yes), (d, w) -> answer.offer(true))
                    .setNegativeButton(a.getString(R.string.receive_project_large_no), null)
                    .setOnDismissListener(d -> answer.offer(false))
                    .show();
        });
        try {
            Boolean said = null;
            while (said == null && !a.isFinishing() && !a.isDestroyed()) said = answer.poll(500, TimeUnit.MILLISECONDS);
            return said != null && said;
        } catch (InterruptedException e) {
            return false;
        }
    }
}
