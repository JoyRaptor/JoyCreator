package com.fadcam.ui.faditor.export;

import java.util.List;
import java.util.Locale;

/**
 * What FFmpeg is told about the parts of a long film: which files, and how long each one's place on the timeline is. Without the
 * length it puts a part after everything the one before holds, and that ends with a whole frame, wherever the cut was: the
 * picture fell up to a frame behind the sound at every join (AUD-late, 12-22: 250 ms by the end of a twenty-minute film).
 */
final class JoinList {
    private JoinList() {}

    /** @param startsMs where each part starts on the timeline, or null when that is not known (then FFmpeg measures, as before) */
    static String of(List<String> files, List<Long> startsMs) {
        StringBuilder b = new StringBuilder("ffconcat version 1.0\n");
        for (int i = 0; i < files.size(); i++) {
            b.append("file '").append(files.get(i).replace("'", "'\\''")).append("'\n");
            if (startsMs == null || i + 1 >= files.size()) continue;
            long ms = startsMs.get(i + 1) - startsMs.get(i);
            if (ms > 0) b.append(String.format(Locale.US, "duration %.3f\n", ms / 1000.0));
        }
        return b.toString();
    }
}
