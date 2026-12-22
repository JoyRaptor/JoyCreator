package com.fadcam.ui.faditor.pick;

import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.compositor.LayerPreviewController;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.LinkFollower;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.overlay.PreviewHandlesOverlay;
import com.fadcam.ui.faditor.transform.SpineTransformHost;
import com.fadcam.ui.faditor.transform.TransformOverlayView;
import com.fadcam.ui.faditor.transform.VisualizerTransformHost;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Where things are on the picture, and moving several of them at once (UX-GRP). Every box and every write goes
 * through the same target or host that one selected object uses, so keys, links and undo behave the same.
 */
public final class PictureSource implements PicturePickLayer.Source {

    public interface Host {
        @Nullable Timeline timeline();
        /** The time the picture is drawn at. */
        long clockMs();
        /** The handles' target for text, a picture, a sprite or a video layer; null for anything else. */
        @Nullable PreviewHandlesOverlay.Target target(@NonNull TimedItem item);
        @Nullable VisualizerTransformHost visualizer(@NonNull TimedItem item);
        @NonNull RectF visualizerCanvas();
        boolean hits(@NonNull TimedItem item, float x, float y, long timeMs);
        /** The user's own film clip under the playhead, or null (the editor's black tail is nobody's). */
        @Nullable Clip filmClip();
        @NonNull SpineTransformHost film(@NonNull Clip clip);
        boolean locked(@NonNull String id);
        /** Everything {@code commits} records becomes one Undo with this many things in its name. */
        void asOneUndo(int count, @NonNull List<Runnable> commits);
    }

    /** One thing being moved: either a target (its place is a centre) or a transform host. */
    private static final class Mover {
        final PreviewHandlesOverlay.Target target;
        final TransformOverlayView.Host host;
        float cx, cy;

        Mover(@Nullable PreviewHandlesOverlay.Target target, @Nullable TransformOverlayView.Host host) {
            this.target = target;
            this.host = host;
        }
    }

    private final Host host;
    private final List<Mover> movers = new ArrayList<>();
    private final float[] quad = new float[8];
    private long movingAtMs;
    private boolean moved;

    public PictureSource(@NonNull Host host) { this.host = host; }

    @Nullable
    @Override
    public TimedItem item(@NonNull String id) {
        Timeline tl = host.timeline();
        if (tl == null) return null;
        for (LayerPreviewController.VisualItem v : LayerPreviewController.orderedVisualItems(tl)) {
            if (v.item.getId().equals(id)) return v.item;
        }
        Clip film = film(id);
        return film == null ? null : TimedItem.ofClip(film, tl.getClipStartMs(tl.indexOfClip(film)));
    }

    @Nullable
    private Clip film(@NonNull String id) {
        Clip c = host.filmClip();
        return c != null && c.getId().equals(id) ? c : null;
    }

    @NonNull
    @Override
    public List<String> showing() {
        List<String> out = new ArrayList<>();
        Timeline tl = host.timeline();
        if (tl == null) return out;
        RectF r = new RectF();
        for (LayerPreviewController.VisualItem v : LayerPreviewController.orderedVisualItems(tl)) {
            if (boxOf(v.item, r)) out.add(v.item.getId());
        }
        return out;
    }

    private boolean boxOf(@NonNull TimedItem item, @NonNull RectF out) {
        long t = host.clockMs();
        if (item.getWaveform() != null) {
            return item.getWaveform().isVisibleAt(t)
                    && VisualizerTransformHost.frame(item.getWaveform(), host.visualizerCanvas(), t, out);
        }
        PreviewHandlesOverlay.Target target = host.target(item);
        return target != null && target.frame(t, out);
    }

    @Override
    public boolean box(@NonNull String id, @NonNull RectF out) {
        Clip film = film(id);
        if (film != null) {
            if (!host.film(film).readQuad(quad)) return false;
            float cx = (quad[0] + quad[2] + quad[4] + quad[6]) / 4f, cy = (quad[1] + quad[3] + quad[5] + quad[7]) / 4f;
            float w = (float) Math.hypot(quad[2] - quad[0], quad[3] - quad[1]) / 2f;
            float h = (float) Math.hypot(quad[6] - quad[0], quad[7] - quad[1]) / 2f;
            out.set(cx - w, cy - h, cx + w, cy + h);
            return true;
        }
        TimedItem item = item(id);
        return item != null && boxOf(item, out);
    }

    @Override
    public float rotation(@NonNull String id) {
        Clip film = film(id);
        if (film != null) return host.film(film).currentRotationDeg();
        TimedItem item = item(id);
        if (item == null) return 0f;
        if (item.getWaveform() != null) return item.getWaveform().animatedRotation(host.clockMs());
        PreviewHandlesOverlay.Target t = host.target(item);
        return t == null ? 0f : t.rotationDeg(host.clockMs());
    }

    @Override
    public boolean hit(@NonNull String id, float x, float y) {
        TimedItem item = item(id);
        return item != null && host.hits(item, x, y, host.clockMs());
    }

    @Nullable
    @Override
    public String filmAt(float x, float y) {
        Clip c = host.filmClip();
        if (c == null) return null;
        RectF r = new RectF();
        if (!box(c.getId(), r)) return null;
        double a = Math.toRadians(-rotation(c.getId()));
        float dx = x - r.centerX(), dy = y - r.centerY();
        float ux = (float) (dx * Math.cos(a) - dy * Math.sin(a)), uy = (float) (dx * Math.sin(a) + dy * Math.cos(a));
        return Math.abs(ux) <= r.width() / 2f && Math.abs(uy) <= r.height() / 2f ? c.getId() : null;
    }

    // ── moving ────────────────────────────────────────────────────────────────────────────────────────────────

    @Override
    public void beginMove(@NonNull Set<String> ids) {
        movers.clear();
        moved = false;
        movingAtMs = host.clockMs();
        Timeline tl = host.timeline();
        if (tl == null) return;
        List<String> order = new ArrayList<>();
        for (String id : showing()) if (ids.contains(id) && !host.locked(id)) order.add(id);
        // What others follow goes first: a follower's own place is worked out from where its leader is by then.
        order.sort((a, b) -> Integer.compare(depth(tl, a), depth(tl, b)));
        for (String id : order) {
            TimedItem item = item(id);
            if (item == null) continue;
            VisualizerTransformHost viz = item.getWaveform() == null ? null : host.visualizer(item);
            if (viz != null) {
                viz.beginGesture();
                movers.add(new Mover(null, viz));
                continue;
            }
            PreviewHandlesOverlay.Target t = host.target(item);
            if (t == null) continue;
            Mover m = new Mover(t, null);
            m.cx = t.centerX(movingAtMs);
            m.cy = t.centerY(movingAtMs);
            t.beginGesture();
            movers.add(m);
        }
        Clip film = host.filmClip();
        if (film != null && ids.contains(film.getId()) && !host.locked(film.getId())) {
            SpineTransformHost h = host.film(film);
            h.beginGesture();
            movers.add(new Mover(null, h));
        }
    }

    /** How many leaders are above this one. */
    private static int depth(@NonNull Timeline tl, @NonNull String id) {
        int d = 0;
        LinkFollower f = tl.linkFollowerById(id);
        while (f != null && f.getSpaceLink() != null && d < 32) {
            d++;
            f = tl.linkFollowerById(f.getSpaceLink().parentId);
        }
        return d;
    }

    @Override
    public void moveBy(float dxPx, float dyPx) {
        for (Mover m : movers) {
            if (m.host != null) {
                m.host.writeTranslate(dxPx, dyPx);
            } else {
                RectF v = m.target.videoRect();
                if (v.width() <= 0f || v.height() <= 0f) continue;
                m.target.moveTo(m.cx + dxPx / v.width(), m.cy + dyPx / v.height(), movingAtMs);
            }
            moved = true;
        }
    }

    @Override
    public void endMove() {
        if (!moved) {
            for (Mover m : movers) if (m.host != null) m.host.cancelGesture();
            movers.clear();
            return;
        }
        List<Runnable> commits = new ArrayList<>();
        for (Mover m : movers) {
            commits.add(m.host != null ? () -> m.host.commitGesture("Move") : () -> m.target.commit("Move"));
        }
        movers.clear();
        host.asOneUndo(commits.size(), commits);
    }
}
