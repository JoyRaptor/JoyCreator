package cc.joycreator.tape;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.model.BandedWaveformData;

/**
 * Where a sound goes over the ceiling at the volume it is set to: a small red cap at the very top and the very bottom of its tape,
 * never over the middle, so that the wave under it can still be read (the owner, 12-30).
 */
public final class ClipMarks {
    /** How thick a cap is, the least it is wide, and the gap that two of them close. */
    private static final float THICK_DP = 3f, LEAST_DP = 1.5f, GAP_DP = 1f;

    private final Paint red = new Paint();
    private final Rect seen = new Rect();
    private final float d;

    public ClipMarks(float density) {
        d = density;
        red.setColor(Studio.DANGER);
    }

    /** The tape drawn in {@code r} shows {@code lengthMs} of the recording from {@code fromMs} on. */
    public void draw(@NonNull Canvas c, @NonNull RectF r, @NonNull BandedWaveformData raw, @NonNull TapeLevel level, long fromMs, long lengthMs) {
        PeakLine peaks = raw.peaks;
        float most = level.most();
        if (peaks == null || !level.heard() || r.width() < 1f || peaks.loudest() * most <= PeakLine.CEILING || !c.getClipBounds(seen)) return;
        double perPx = lengthMs / (double) r.width(), pieces = raw.envRate / 1000.0;
        int end = (int) Math.min(Math.ceil(r.width()), seen.right - r.left + 1);
        float from = -1, to = -1;
        for (int x = (int) Math.max(0, seen.left - r.left - 1); x < end; x++) {
            double ms = fromMs + x * perPx;
            int a = (int) Math.floor((ms - raw.startOffsetMs) * pieces), b = (int) Math.floor((ms + perPx - raw.startOffsetMs) * pieces);
            float peak = peaks.max(a, Math.max(a + 1, b));
            if (peak * most <= PeakLine.CEILING || peak * level.at(Math.round(ms + perPx / 2)) <= PeakLine.CEILING) continue;
            if (from >= 0 && x - to > GAP_DP * d) {
                cap(c, r, from, to);
                from = -1;
            }
            if (from < 0) from = x;
            to = x + 1;
        }
        if (from >= 0) cap(c, r, from, to);
    }

    private void cap(Canvas c, RectF r, float from, float to) {
        float more = Math.max(0, LEAST_DP * d - (to - from)) / 2, left = r.left + from - more, right = r.left + to + more;
        c.drawRect(left, r.top, right, r.top + THICK_DP * d, red);
        c.drawRect(left, r.bottom - THICK_DP * d, right, r.bottom, red);
    }
}