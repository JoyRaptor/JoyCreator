package com.fadcam.ui.faditor.pick;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.layers.LinkGroup;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * The coloured tie between lanes for things kept together (UX-GRP D1): a line just before the first of them, a branch
 * to each, and a dot that picks the whole group. On a crowded timeline only the ties of what is picked are drawn.
 */
public final class Ties {

    /** Where a thing's bar is drawn now, in the timeline's scrolled pixels; null when it is out of sight. */
    public interface Bars { @Nullable RectF of(@NonNull String id); }

    private static final int[] COLOURS = {Studio.GUIDE, Studio.ROOM_VIZ, Studio.ROOM_SPRITE, Studio.ROOM_TEXTLAB};
    /** More lanes or more groups than this, and the ties would tangle. */
    private static final int CROWDED_LANES = 7, CROWDED_GROUPS = 6;
    /** A bar shorter than this has no dot: the finger would hit the bar. */
    private static final float DOT_BAR_DP = 60f;

    private static final class Dot {
        final float x, y;
        final Set<String> ids;
        Dot(float x, float y, @NonNull Set<String> ids) { this.x = x; this.y = y; this.ids = ids; }
    }

    private final float density;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<Set<String>> groups = Collections.emptyList();
    private boolean crowded;
    private final List<Dot> dots = new ArrayList<>();
    private final List<RectF> bars = new ArrayList<>();

    public Ties(float density) { this.density = density; }

    public static boolean crowded(@NonNull Timeline tl) {
        int groups = 0;
        for (LinkGroup g : tl.getLinkGroups()) if (Together.is(g)) groups++;
        return groups > CROWDED_GROUPS || tl.getVisualBand().size() + tl.getAudioTracks().size() > CROWDED_LANES;
    }

    /** After an edit: who is kept together now. */
    public void read(@NonNull Timeline tl) {
        groups = new ArrayList<>();
        for (LinkGroup g : tl.getLinkGroups()) if (Together.is(g)) groups.add(Together.ids(tl, g));
        crowded = crowded(tl);
    }

    public void draw(@NonNull Canvas canvas, @NonNull Collection<String> picked, @NonNull Bars where) {
        dots.clear();
        for (int i = 0; i < groups.size(); i++) {
            Set<String> ids = groups.get(i);
            if (ids.size() < 2 || (crowded && Collections.disjoint(ids, picked))) continue;
            bars.clear();
            float left = Float.MAX_VALUE, top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
            for (String id : ids) {
                RectF r = where.of(id);
                if (r == null) continue;
                bars.add(new RectF(r));
                left = Math.min(left, r.left);
                top = Math.min(top, r.centerY());
                bottom = Math.max(bottom, r.centerY());
            }
            if (bars.isEmpty()) continue;
            float x = left - 8f * density;
            int colour = COLOURS[i % COLOURS.length];
            for (int pass = 0; pass < 2; pass++) {
                // A dark edge first, so the line reads over a bright bar.
                float half = pass == 0 ? 2.5f * density : 1.5f * density;
                line.setColor(pass == 0 ? Studio.alpha(Studio.GROUND, 0xB3) : colour);
                canvas.drawRect(x - half, top - half, x + half, bottom + half, line);
                for (RectF r : bars) {
                    canvas.drawRect(x, r.centerY() - half, r.left, r.centerY() + half, line);
                }
            }
            for (RectF r : bars) {
                if (r.width() < DOT_BAR_DP * density) continue;
                line.setColor(Studio.GROUND);
                canvas.drawCircle(x, r.centerY(), 7f * density, line);
                line.setColor(colour);
                canvas.drawCircle(x, r.centerY(), 5f * density, line);
                dots.add(new Dot(x, r.centerY(), ids));
            }
        }
    }

    /** The group whose dot is under a point of the scrolled timeline, or null. */
    @Nullable
    public Set<String> dotAt(float x, float y) {
        Dot best = null;
        double near = 16f * density;
        for (Dot d : dots) {
            double far = Math.hypot(x - d.x, y - d.y);
            if (far <= near) { near = far; best = d; }
        }
        return best == null ? null : best.ids;
    }
}
