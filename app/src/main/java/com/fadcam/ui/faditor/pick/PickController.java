package com.fadcam.ui.faditor.pick;

import android.content.Context;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.layers.LayerRowRenderer.ItemHit;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Picking several things in Studio (UX-GRP): ties the one {@link PickedSet} to the timeline, the picture and the
 * buttons, and moves the set. The editor stays the owner of the project, the player and Undo ({@link Host}).
 */
public final class PickController implements EditorTimelineView.MarqueeListener {

    public interface Host {
        @Nullable Timeline timeline();
        /** Something this drag may not take along: a locked object. */
        boolean locked(@NonNull String id);
        /** Black for the film, or null when it could not be made. */
        @Nullable Clip gap(long ms);
        /** While a drag is on, the editor must not tidy the film's black tail under it. */
        void dragging(boolean on);
        /** Layers moved under the finger: redraw them. */
        void movedLive();
        /** One finished move: record it as one Undo and bring everything up to date. */
        void moved(@NonNull MoveStep step);
        void delete(@NonNull List<ItemHit> items);
        void more(@NonNull List<ItemHit> items);
        /** Picking started or stopped: handles, drawer and the Select button follow. */
        void pickingChanged(boolean on);
    }

    private final EditorTimelineView view;
    private final Host host;
    private final PickedSet picked;
    private final FrameLayout root, preview, thumbSlot;
    private final PicturePickLayer layer;
    private final PickBar bar;
    private final RectF bounds = new RectF();
    private final int[] at = new int[2], from = new int[2];
    private boolean wasPicking, dragging;
    @Nullable private SetMove move;
    private long delta;

    /**
     * @param root      the whole editor: the bar floats here above the selection
     * @param preview   the picture's container: the pick layer lies in it
     * @param thumbSlot the tool row at the bottom: the bar covers it when it sits by the thumb
     */
    public PickController(@NonNull EditorTimelineView view, @NonNull FrameLayout root, @NonNull FrameLayout preview,
                          @NonNull FrameLayout thumbSlot, @NonNull PicturePickLayer.Source picture, @NonNull Host host) {
        this.view = view;
        this.host = host;
        this.root = root;
        this.preview = preview;
        this.thumbSlot = thumbSlot;
        picked = view.picked();
        Context c = view.getContext();
        layer = new PicturePickLayer(c, picked, picture, on -> { dragging = on; placeBar(); });
        layer.setVisibility(View.GONE);
        layer.setContentDescription(c.getString(com.fadcam.R.string.pick_picture_desc));
        preview.addView(layer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        bar = new PickBar(c, new PickBar.Actions() {
            @Override public void delete() { host.delete(view.getMarqueeSelectedItems()); }
            @Override public void more() { host.more(view.getMarqueeSelectedItems()); }
            @Override public void done() { picked.setPicking(false); }
        });
        view.setMarqueeListener(this);
        view.setPickBoxFullOnly(PickSettings.boxFullOnly(c));
        picked.listen(set -> changed());
        // The picture resizes with drawers and the timeline's grip: the bar goes with it.
        preview.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (picked.isPicking()) v.post(this::placeBar);
        });
    }

    /** For the preview's stacking order. */
    @NonNull public View layer() { return layer; }

    /** The Select button. */
    public void toggle() { picked.setPicking(!picked.isPicking()); }

    /** Back leaves picking first. */
    public boolean back() {
        if (!picked.isPicking()) return false;
        picked.setPicking(false);
        return true;
    }

    public void settingsChanged() {
        view.setPickBoxFullOnly(PickSettings.boxFullOnly(view.getContext()));
        placeBar();
    }

    /** The playhead moved: other things show, and the bar follows what is picked. */
    public void playheadMoved() {
        if (!picked.isPicking()) return;
        layer.invalidate();
        placeBar();
    }

    /** After any edit: what was deleted or undone away is no longer picked. */
    public void projectChanged() {
        if (!picked.isPicking()) return;
        Timeline tl = host.timeline();
        if (tl != null && !picked.isEmpty()) picked.keepOnly(aliveIds(tl));
        layer.invalidate();
    }

    @NonNull
    private static Set<String> aliveIds(@NonNull Timeline tl) {
        Set<String> alive = new HashSet<>();
        for (Clip c : tl.getClips()) alive.add(c.getId());
        List<com.fadcam.ui.faditor.layers.Track> rows = new ArrayList<>(tl.getVisualBand());
        rows.addAll(tl.getCaptionTracks());
        rows.addAll(tl.getAudioTracks());
        for (com.fadcam.ui.faditor.layers.Track t : rows) {
            for (com.fadcam.ui.faditor.layers.TimedItem i : t.getItems()) alive.add(i.getId());
        }
        return alive;
    }

    private void changed() {
        boolean on = picked.isPicking();
        if (on != wasPicking) {
            wasPicking = on;
            layer.setVisibility(on ? View.VISIBLE : View.GONE);
            host.pickingChanged(on);
        }
        layer.invalidate();
        bar.show(picked.size());
        placeBar();
    }

    // ── the buttons ───────────────────────────────────────────────────────────────────────────────────────────

    /** By the thumb: over the tool row. Else above what is picked on the picture; with nothing showing, its foot. */
    private void placeBar() {
        boolean thumb = PickSettings.barByThumb(view.getContext());
        FrameLayout parent = thumb ? thumbSlot : root;
        boolean show = picked.isPicking() && (thumb || !dragging);
        if (bar.getParent() != null && (!show || bar.getParent() != parent)) {
            ((ViewGroup) bar.getParent()).removeView(bar);
        }
        if (!show) return;
        Context c = view.getContext();
        if (bar.getParent() == null) {
            bar.setBackground(thumb ? new android.graphics.drawable.ColorDrawable(Studio.PANEL)
                    : SheetKit.pillBackground(c, Studio.RAISED));
            bar.setElevation(thumb ? 0f : SheetKit.dp(c, 13));
            bar.setTranslationX(0f);
            bar.setTranslationY(0f);
            parent.addView(bar, thumb
                    ? new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT)
                    : new FrameLayout.LayoutParams(SheetKit.dp(c, 272), SheetKit.dp(c, 48),
                            Gravity.TOP | Gravity.START));
        }
        if (thumb) return;
        int side = SheetKit.dp(c, 8), w = SheetKit.dp(c, 272), h = SheetKit.dp(c, 48);
        if (!preview.isShown() || preview.getRootView() != root.getRootView()) {
            // No picture here (it is folded away, or floats in its own window): just above the tools.
            root.getLocationInWindow(from);
            thumbSlot.getLocationInWindow(at);
            bar.setTranslationX((root.getWidth() - w) / 2f);
            bar.setTranslationY(at[1] - from[1] - h - side);
            return;
        }
        root.getLocationInWindow(from);
        // The container's own rest place, so a zoomed picture never takes the bar off the screen.
        ((View) preview.getParent()).getLocationInWindow(at);
        float left = at[0] - from[0] + preview.getLeft(), top = at[1] - from[1] + preview.getTop();
        float right = left + preview.getWidth(), bottom = top + preview.getHeight();
        float x = (left + right - w) / 2f, y = bottom - h - side;
        if (layer.pickedBounds(bounds)) {
            float s = preview.getScaleX();
            layer.getLocationInWindow(at);
            x = at[0] - from[0] + bounds.centerX() * s - w / 2f;
            y = at[1] - from[1] + bounds.top * s - h - side;
        }
        bar.setTranslationX(Math.max(left + side, Math.min(x, right - w - side)));
        bar.setTranslationY(Math.max(top + side, Math.min(y, bottom - h - side)));
    }

    // ── moving the set in time ────────────────────────────────────────────────────────────────────────────────

    @Override public void onBatchActionRequested(@NonNull List<ItemHit> items) { host.more(items); }

    @Override
    public void onGroupMoveStart(@NonNull Set<String> ids) {
        Timeline tl = host.timeline();
        move = null;
        delta = 0L;
        if (tl == null) return;
        Set<String> free = new LinkedHashSet<>();
        for (String id : ids) if (!host.locked(id)) free.add(id);
        SetMove m = new SetMove(tl, free, host::gap);
        if (m.isEmpty()) return;
        move = m;
        dragging = true;
        host.dragging(true);
        placeBar();
    }

    @Override
    public void onGroupMoveDelta(long deltaMs) {
        if (move == null) return;
        delta = deltaMs;
        if (move.movesFilm()) {
            view.showPickGhost(deltaMs, move.landingSeamMs(deltaMs));
        } else {
            move.preview(deltaMs);
            host.movedLive();
        }
    }

    @Override
    public void onGroupMoveEnd(boolean commit) {
        SetMove m = move;
        if (m == null) return;
        move = null;
        dragging = false;
        view.clearPickGhost();
        MoveStep step = null;
        if (commit) step = m.commit(delta);
        else m.cancel();
        host.dragging(false);
        if (step != null) host.moved(step);
        else host.movedLive();
        placeBar();
    }
}
