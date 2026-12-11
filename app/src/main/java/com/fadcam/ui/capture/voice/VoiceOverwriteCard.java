package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.os.SystemClock;
import android.widget.Toast;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;

/**
 * "Record from here" (REB-CAM step 6): the guard's warning card in the dialog kit (the OVERWRITE
 * kind). It arms {@link OverwriteGuard} through the engine while it shows, says what gets replaced,
 * and only its yes starts recording over the old sound; cancelling or closing disarms. At the very
 * end nothing would be replaced, so it simply records more (appends) without asking.
 */
final class VoiceOverwriteCard {
    private VoiceOverwriteCard() {}

    /**
     * @param bookmarkId the bookmark it was asked from, or -1 for the play line's place {@code atMs}
     * @param recordMore the saved view's Record more, used when there is nothing after {@code atMs}
     */
    static void show(Context c, VoiceEngine engine, long atMs, long bookmarkId, Runnable recordMore) {
        VoiceRecording r = engine.recording();
        if (r == null || engine.isActive()) return;
        long replaceable = VoiceRules.replaceableMs(atMs, r.lengthMs());
        if (replaceable <= 0) {
            recordMore.run();
            return;
        }
        if (!VoiceEngine.hasMic(c)) {
            JoyToast.selectFirst(c, R.string.voice_allow_mic, Toast.LENGTH_LONG).show();
            return;
        }
        if (bookmarkId >= 0) engine.armOverwrite(bookmarkId); else engine.armOverwriteAt(atMs);
        final long shownAt = SystemClock.uptimeMillis();
        String from = VoiceRules.clock(atMs);
        StudioDialog.builder(c).kind(DialogKind.OVERWRITE)
                .setTitle(c.getString(R.string.voice_over_title, from))
                .setMessage(c.getString(R.string.voice_over_body, from, VoiceRules.clock(replaceable)))
                .setPositiveButton(R.string.voice_over_yes, (d, w) -> {
                    if (engine.recordOverwrite()) return;
                    boolean late = SystemClock.uptimeMillis() - shownAt > OverwriteGuard.WINDOW_MS;
                    JoyToast.error(c, late ? R.string.voice_over_late : R.string.voice_mic_busy, Toast.LENGTH_LONG).show();
                })
                .setNegativeButton(R.string.universal_cancel, null)
                .setOnDismissListener(d -> engine.disarmOverwrite())
                .show();
    }
}
