package com.fadcam.ui.faditor.layers;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.VolumeKeyframe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The keyframes of one thing on the timeline as moments in the project's time, whatever they are stored in: a layer's
 * diamonds, a sound's volume dots, a film clip's volume, opacity and move. Keys that stand together (as one diamond does,
 * {@link RowKeys#TOGETHER_MS}) are one moment and move as one; no key passes its neighbour.
 *
 * <p>For the screen reader (ACC-1h). Undo, saving and the picture are the caller's. Tested by {@code KeyMomentsTest}.</p>
 */
public final class KeyMoments {
    private KeyMoments() {}

    public static final String VOLUME = "volume";
    private static final float SILENT = 0f, LOUDEST = 2f;

    /** One key, in the store it lives in. */
    private static final class Key {
        final String what;
        final long base;                                    // project time of the store's own 0
        @Nullable KeyframeTrack track;
        @Nullable KeyframeSet set;                          // the track's owner: an emptied track leaves it
        @Nullable Keyframe pose;
        @Nullable VolumeKeyframe volume;
        @Nullable Clip.OpacityKeyframe opacity;
        @Nullable List<?> list;
        long from, to;                                      // room between its neighbours, project time

        Key(String what, long base) { this.what = what; this.base = base; }

        long at() { return base + (pose != null ? pose.timeMs : volume != null ? volume.timeMs : opacity.timeMs); }

        void by(long ms) {
            if (pose != null) pose.timeMs += ms;
            else if (volume != null) volume.timeMs += ms;
            else opacity.timeMs += ms;
        }

        void remove() {
            if (track == null) {
                list.remove(volume != null ? volume : opacity);
                return;
            }
            track.keyframes.remove(pose);
            if (track.isEmpty()) set.removeProperty(track.property);
        }
    }

    /** Keys that stand together. */
    public static final class Moment {
        private final List<Key> keys = new ArrayList<>();
        private final float level;

        private Moment(float level) { this.level = level; }

        public long timeMs() {
            long t = Long.MAX_VALUE;
            for (Key k : keys) t = Math.min(t, k.at());
            return t;
        }

        /** What is keyed here, by property ({@link KeyframeSet}'s names, a document's, {@link #VOLUME}), each once. */
        @NonNull public List<String> what() {
            List<String> out = new ArrayList<>();
            for (Key k : keys) if (!out.contains(k.what)) out.add(k.what);
            return out;
        }

        /** How loud it is here as heard (1 = as recorded), or -1 when this is no volume key. */
        public float volume() {
            for (Key k : keys) if (k.volume != null) return k.volume.volume * level;
            return -1f;
        }

        /** Louder or quieter by this much, as heard. False = it is already as far as it goes. */
        public boolean volumeBy(float by) {
            for (Key k : keys) {
                if (k.volume == null) continue;
                float one = level > 0f ? level : 1f;
                float to = clamp(clamp(k.volume.volume * one + by) / one);
                boolean changed = Math.abs(to - k.volume.volume) > 0.0005f;
                k.volume.volume = to;
                return changed;
            }
            return false;
        }

        /** Move it, as far as its neighbours and its owner's two ends let it. Returns how far it went. */
        public long moveBy(long ms) {
            long least = Long.MIN_VALUE, most = Long.MAX_VALUE;
            for (Key k : keys) {
                least = Math.max(least, Math.min(0L, k.from - k.at()));
                most = Math.min(most, Math.max(0L, k.to - k.at()));
            }
            long by = Math.max(least, Math.min(most, ms));
            for (Key k : keys) k.by(by);
            return by;
        }

        /** A ready-made move wrote one of these: once changed by hand it is the person's own. */
        public boolean isReadyMade() {
            for (Key k : keys) if (k.pose != null && k.pose.presetOwned) return true;
            return false;
        }

        public void remove() { for (Key k : keys) k.remove(); }
    }

    private static float clamp(float v) { return Math.max(SILENT, Math.min(LOUDEST, v)); }

    /** Its keyframes in order of time; empty when it has none. {@code startMs}, {@code endMs}: its place in the project. */
    @NonNull
    public static List<Moment> of(@NonNull TimedItem item, long startMs, long endMs) {
        List<Key> all = new ArrayList<>();
        Clip c = item.getClip();
        float level = 1f;
        if (item.getAudioClip() != null) {
            level = item.getAudioClip().getVolumeLevel();
            volumes(all, item.getAudioClip().getVolumeKeyframes(), startMs, endMs);
        } else if (c != null) {
            volumes(all, c.getVolumeKeyframes(), startMs, endMs);
            List<Key> row = new ArrayList<>();
            for (Clip.OpacityKeyframe o : c.getOpacityKeyframes()) {
                Key k = new Key(KeyframeSet.OPACITY, startMs);
                k.opacity = o;
                k.list = c.getOpacityKeyframes();
                row.add(k);
            }
            room(all, row, startMs, endMs);
            // a picture-in-picture's move is timed on the project's clock, a film clip's from its own start
            if (c.isOverlayClip()) poses(all, c.getOverlayTransform(), 0L, startMs, endMs);
            else poses(all, c.getSpineTransform(), startMs, startMs, endMs);
        } else {
            poses(all, item.getTextOverlay() != null ? item.getTextOverlay().getKeyframes()
                    : item.getSprite() != null ? item.getSprite().getKeyframes() : null, startMs, startMs, endMs);
            if (item.getTextOverlay() != null && item.getTextOverlay().getDocObject() != null) {
                poses(all, item.getTextOverlay().getDocObject().keys(), startMs, startMs, endMs);
            }
        }
        Collections.sort(all, (a, b) -> Long.compare(a.at(), b.at()));
        List<Moment> out = new ArrayList<>();
        long first = 0L;
        for (Key k : all) {
            if (out.isEmpty() || k.at() - first > RowKeys.TOGETHER_MS) {
                out.add(new Moment(level));
                first = k.at();
            }
            out.get(out.size() - 1).keys.add(k);
        }
        return out;
    }

    private static void volumes(@NonNull List<Key> all, @NonNull List<? extends VolumeKeyframe> from, long start, long end) {
        List<Key> row = new ArrayList<>();
        for (VolumeKeyframe v : from) {
            Key k = new Key(VOLUME, start);
            k.volume = v;
            k.list = from;
            row.add(k);
        }
        room(all, row, start, end);
    }

    private static void poses(@NonNull List<Key> all, @Nullable KeyframeSet set, long base, long start, long end) {
        if (set == null) return;
        for (KeyframeTrack t : set.tracks()) {
            List<Key> row = new ArrayList<>();
            for (Keyframe f : t.keyframes) {
                Key k = new Key(t.property, base);
                k.pose = f;
                k.track = t;
                k.set = set;
                row.add(k);
            }
            room(all, row, start, end);
        }
    }

    /** Between the key before and the one after, inside the thing itself. */
    private static void room(@NonNull List<Key> all, @NonNull List<Key> row, long start, long end) {
        Collections.sort(row, (a, b) -> Long.compare(a.at(), b.at()));
        for (int i = 0; i < row.size(); i++) {
            Key k = row.get(i);
            k.from = i == 0 ? start : row.get(i - 1).at() + 1;
            k.to = i == row.size() - 1 ? end : row.get(i + 1).at() - 1;
        }
        all.addAll(row);
    }
}
