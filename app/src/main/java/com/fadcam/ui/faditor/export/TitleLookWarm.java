package com.fadcam.ui.faditor.export;

import android.content.Context;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

/**
 * STU-8o (12-16): before an export starts, each title wearing a TextLab look draws its first picture once, in the
 * export process, so its shaders are compiled before the video's frame clock runs.
 *
 * <p>Why: the export draws a look title by asking TextLab's own GL thread for the picture and waiting for it (up to
 * {@code StudioTextLab.EXPORT_WAIT_MS}, 60 s) on the export's GL thread. A cold first picture on a slow GPU took about
 * 40 s on the cloud emulator; media3 gives up on missing video after 20 s ("Forcing EOS after missing 4 frames"), and
 * the frame came out with no film under the title (white, under an Invert layer). Warmed here, off that clock, the
 * export's own wait is short.</p>
 */
public final class TitleLookWarm {

    private static final String TAG = "TitleLookWarm";

    private TitleLookWarm() {}

    /** True when the timeline has a shown title wearing a TextLab look. */
    public static boolean needed(@NonNull Timeline tl) {
        for (TextOverlayItem o : tl.getTextOverlays()) {
            if (!o.isHidden() && o.hasTextLook()) return true;
        }
        return false;
    }

    /** Draws every look title's first picture once. Blocks; call off the main thread. Never throws. */
    public static void warm(@NonNull Context context, @NonNull Timeline tl, int outH) {
        long t0 = System.currentTimeMillis();
        int n = 0;
        for (TextOverlayItem o : tl.getTextOverlays()) {
            if (o.isHidden() || !o.hasTextLook() || o.getTextLook() == null) continue;
            try {
                float fontPx = Math.max(1f, o.getSizeFraction() * Math.max(1, outH));
                cc.joycreator.textlab.StudioTextLab.get(context).renderForExport(
                        cc.joycreator.textlab.StudioTextLab.exportKey(o.getId()), o.getTextLook(), o.getText(),
                        o.lookTime(o.getStartMs()), fontPx);
                n++;
            } catch (RuntimeException e) {
                FLog.w(TAG, "a title look did not warm (the export will wait for it as before)", e);
            }
        }
        FLog.i(TAG, "TITLE_LOOK_WARM " + n + " title(s) in " + (System.currentTimeMillis() - t0) + " ms");
    }
}
