package com.fadcam.ui.faditor.pick;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.List;

/**
 * The small stitch on a sound (UX-GRP H1): closed, the sound goes wherever the film clip above it goes; open, it keeps
 * its own time whatever happens to the film. A tap changes it. A sound added under a clip starts out stitched.
 */
public final class Stitches {

    /** On a bar shorter than this a finger would hit the stitch instead of the sound. */
    private static final float BAR_DP = 60f;

    private static final class Mark {
        final String id;
        final float x, y;
        Mark(@NonNull String id, float x, float y) { this.id = id; this.x = x; this.y = y; }
    }

    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final List<Mark> marks = new ArrayList<>();

    public Stitches(float density) { this.density = density; }

    /** Is there a film clip above this sound to go with? In gap mode nothing goes along with the film. */
    public static boolean canTie(@NonNull Timeline tl, @NonNull AudioClip a) {
        return canTie(tl, a, tl.clipStarts());
    }

    private static boolean canTie(@NonNull Timeline tl, @NonNull AudioClip a, @NonNull long[] starts) {
        if ("gap".equals(tl.getRippleMode())) return false;
        int i = tl.hostIndexForTime(a.getOffsetMs(), starts);
        return i >= 0 && i < FilmState.realCount(tl) && !FilmState.isGap(tl.getClip(i));
    }

    public void draw(@NonNull Canvas canvas, @NonNull Timeline tl, @NonNull Ties.Bars where) {
        marks.clear();
        long[] starts = tl.clipStarts();
        for (AudioClip a : tl.getAudioClips()) {
            RectF bar = where.of(a.getId());
            if (bar == null || bar.width() < BAR_DP * density) continue;
            float x = bar.left + 17f * density, y = bar.top + 2f * density, out = 13f * density;
            if (canvas.quickReject(x - out, y - out, x + out, y + out, Canvas.EdgeType.AA)) continue;   // out of sight
            if (!canTie(tl, a, starts)) continue;
            marks.add(new Mark(a.getId(), x, y));
            boolean tied = !a.isFreeOfFilm();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Studio.PANEL);
            canvas.drawCircle(x, y, 11f * density, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f * density);
            paint.setColor(tied ? Studio.AUDIO : Studio.INK_OFF);
            canvas.drawCircle(x, y, 11f * density, paint);
            // Two links standing on each other: through one another when tied, apart when free.
            paint.setStrokeWidth(1.8f * density);
            paint.setColor(tied ? Studio.AUDIO : Studio.INK_DIM);
            float half = 2.6f * density, tall = tied ? 7.5f * density : 5f * density, meet = tied ? 1.8f * density : -1.4f * density;
            r.set(x - half, y - tall + meet, x + half, y + meet);
            canvas.drawRoundRect(r, half, half, paint);
            r.set(x - half, y - meet, x + half, y + tall - meet);
            canvas.drawRoundRect(r, half, half, paint);
        }
    }

    /** The sound whose stitch is under a point of the scrolled timeline, or null. */
    @Nullable
    public String at(float x, float y) {
        for (Mark m : marks) if (Math.hypot(x - m.x, y - m.y) <= 16f * density) return m.id;
        return null;
    }
}
