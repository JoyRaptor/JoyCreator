package com.fadcam.ui.faditor.timeline;

import android.content.res.Resources;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.layers.KeyMoments;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Keyframes for someone who has the timeline read out (ACC-1h), the part {@link TimelineAccess} asks. Everything with
 * keyframes says how many it has; the picked one's are stops of their own right after it, each with what it holds and
 * when, and can be gone to, moved a step, brought to the playhead, made louder or quieter, and deleted. As with a finger,
 * only a picked thing's keyframes can be got hold of.
 */
final class TimelineKeyAccess {
    /** One press moves a keyframe this far, unless a step of the person's own is set. */
    static final long STEP_MS = 100L;
    private static final float LOUDER = 0.1f;

    private TimelineKeyAccess() {}

    @NonNull
    static List<KeyMoments.Moment> of(@NonNull TimedItem item, long startMs, long lengthMs) {
        if (item.getCaptionSpan() != null) return new ArrayList<>();
        return KeyMoments.of(item, startMs, startMs + lengthMs);
    }

    /** "Keyframe 2 of 3, position and size. At 3.5 seconds". */
    @NonNull
    static String words(@NonNull Resources r, @NonNull KeyMoments.Moment m, int number, int of, @NonNull String time) {
        Set<String> names = new LinkedHashSet<>();
        for (String what : m.what()) names.add(r.getString(name(what)));
        String said = r.getString(R.string.tla_key, number, of, join(r, new ArrayList<>(names)), time);
        return m.volume() < 0f ? said : said + ". " + volume(r, m);
    }

    @NonNull
    private static String join(@NonNull Resources r, @NonNull List<String> names) {
        return android.icu.text.ListFormatter.getInstance(r.getConfiguration().getLocales().get(0)).format(names);
    }

    @NonNull
    private static String volume(@NonNull Resources r, @NonNull KeyMoments.Moment m) {
        return r.getString(R.string.tla_key_volume, Math.round(m.volume() * 100f));
    }

    private static int name(@NonNull String what) {
        switch (what) {
            case KeyframeSet.X: case KeyframeSet.Y: return R.string.tla_key_position;
            case KeyframeSet.SCALE: case KeyframeSet.SCALE_X: case KeyframeSet.SCALE_Y: return R.string.tla_key_size;
            case KeyframeSet.ROTATION: return R.string.tla_key_rotation;
            case KeyframeSet.OPACITY: return R.string.tla_key_opacity;
            case KeyMoments.VOLUME: return R.string.tla_key_volume_name;
            case DocObject.PROGRESS: return R.string.tla_key_scroll;
            case DocObject.ZOOM: return R.string.tla_key_zoom;
            case DocObject.MARK: return R.string.web_page_key_mark;
            case TextOverlayItem.TRACK_STROKE_WIDTH: return R.string.tla_key_outline;
            case TextOverlayItem.TRACK_GLOW_RADIUS: return R.string.tla_key_glow;
            case TextOverlayItem.TRACK_SHADOW_RADIUS: case TextOverlayItem.TRACK_SHADOW_ANGLE:
            case TextOverlayItem.TRACK_SHADOW_DISTANCE: return R.string.tla_key_shadow;
            default: return R.string.tla_key_look;
        }
    }

    /**
     * What an action does to the keyframe, and what to say about it. {@code stepMs}: the person's own step, or 0;
     * {@code when} puts a time in words. Null = not one of these actions, or nothing left to act on.
     */
    @Nullable
    static String act(@NonNull Resources r, int action, @Nullable KeyMoments.Moment m, long playheadMs, long stepMs, @NonNull When when) {
        if (m == null) return null;
        long step = stepMs > 0 ? stepMs : STEP_MS;
        if (action == R.id.tla_earlier) return moved(r, m, m.moveBy(-step), R.string.tla_said_no_earlier, when);
        if (action == R.id.tla_later) return moved(r, m, m.moveBy(step), R.string.tla_said_no_later, when);
        if (action == R.id.tla_key_here) {
            long by = playheadMs - m.timeMs();
            return moved(r, m, m.moveBy(by), by < 0 ? R.string.tla_said_no_earlier : R.string.tla_said_no_later, when);
        }
        if (action == R.id.tla_key_louder || action == R.id.tla_key_quieter) {
            m.volumeBy(action == R.id.tla_key_louder ? LOUDER : -LOUDER);
            return volume(r, m);
        }
        if (action == R.id.tla_delete) {
            m.remove();
            return r.getString(R.string.tla_said_deleted);
        }
        return null;
    }

    interface When { @NonNull String words(long ms); }

    @NonNull
    private static String moved(@NonNull Resources r, @NonNull KeyMoments.Moment m, long by, int none, @NonNull When when) {
        return by == 0L ? r.getString(none) : r.getString(R.string.tla_said_moved, when.words(m.timeMs()));
    }
}
