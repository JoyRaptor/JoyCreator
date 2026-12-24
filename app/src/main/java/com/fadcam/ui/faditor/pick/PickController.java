package com.fadcam.ui.faditor.pick;

import android.content.Context;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.dialogkit.JoyToast;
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
public final class PickController implements EditorTimelineView.MarqueeListener, PushTab.Host {

    public interface Host extends Pile.Host {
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
        /** Who is kept together changed: one Undo, and say so. */
        void together(@NonNull Together.Step step, int said);
        /** Tie a sound to the film clip above it, or free it: one Undo. */
        void stitch(@NonNull String soundId);
        /** Picking started or stopped: handles, drawer and the Select button follow. */
        void pickingChanged(boolean on);
    }

    private static final int WIDTH_DP = 336;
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
    @Nullable private PushMove push;
    private final PushTab pushTab;
    private final Pile pile;
    private long delta;
    /** Where After was tapped, while what it picked is still exactly what is picked; -1 = not. */
    private long afterMs = -1L;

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
            @Override public void after() { pickAfter(); }
            @Override public void together() { tie(); }
            @Override public void delete() { host.delete(view.getMarqueeSelectedItems()); }
            @Override public void more() { host.more(view.getMarqueeSelectedItems()); }
            @Override public void done() { picked.setPicking(false); }
        });
        view.setMarqueeListener(this);
        view.setPickBoxFullOnly(PickSettings.boxFullOnly(c));
        picked.keepTogether(id -> {
            Timeline tl = host.timeline();
            return tl == null ? java.util.Collections.singleton(id)
                    : Together.whole(tl, java.util.Collections.singleton(id));
        }, this::open);
        picked.listen(set -> changed());
        pushTab = new PushTab(view, this);
        pile = new Pile(root, preview, picture, picked, host);
        view.setPushTab(pushTab);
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
        if (pile.close()) return true;
        if (!picked.isPicking()) return false;
        picked.setPicking(false);
        return true;
    }

    public void settingsChanged() {
        view.setPickBoxFullOnly(PickSettings.boxFullOnly(view.getContext()));
        placeBar();
    }

    /** Every touch in the window, watched for a hold on a pile. True: the list has it. */
    public boolean watchTouch(@NonNull android.view.MotionEvent e) {
        boolean onBar = false;
        if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && bar.isShown()) {
            bar.getLocationInWindow(at);
            onBar = e.getX() >= at[0] && e.getX() <= at[0] + bar.getWidth()
                    && e.getY() >= at[1] && e.getY() <= at[1] + bar.getHeight();
        }
        return pile.watch(e, onBar);
    }

    /** The playhead moved: other things show, and the bar follows what is picked. */
    public void playheadMoved() {
        if (!picked.isPicking()) return;
        layer.invalidate();
        bar.canAfter(canPush(view.getPlayheadPositionMs()));
        placeBar();
    }

    /** After: everything from the playhead on is picked, and dragging it opens or closes the gap, as the push tab does. */
    private void pickAfter() {
        Timeline tl = host.timeline();
        if (tl == null) return;
        long now = view.getPlayheadPositionMs();
        Set<String> ids = PushMove.idsFrom(tl, now);
        if (ids.isEmpty()) return;
        picked.replaceAll(ids);
        afterMs = now;
    }

    /** Is what is picked still all that After picked? */
    private boolean isAfter(@NonNull Timeline tl) {
        return afterMs >= 0 && picked.ids().equals(PushMove.idsFrom(tl, afterMs));
    }

    // ── kept together ─────────────────────────────────────────────────────────────────────────────────────────

    /** The Together button: join them, free them, or take one out. Nothing ever moves. */
    private void tie() {
        Timeline tl = host.timeline();
        if (tl == null) return;
        Together.Step step;
        int said;
        switch (tieNow(tl)) {
            case JOIN:
                step = Together.join(tl, picked.ids());
                said = com.fadcam.R.string.pick_said_together;
                break;
            case FREE:
                step = Together.apart(tl, Together.common(tl, picked.ids()));
                said = com.fadcam.R.string.pick_said_free;
                break;
            case TAKE_OUT:
                step = Together.takeOut(tl, picked.ids());
                said = com.fadcam.R.string.pick_said_out;
                break;
            default:
                return;
        }
        if (step == null) return;
        host.together(step, said);
        changed();
    }

    @NonNull
    private PickBar.Tie tieNow(@NonNull Timeline tl) {
        com.fadcam.ui.faditor.layers.LinkGroup g = picked.isEmpty() ? null : Together.common(tl, picked.ids());
        if (g != null) {
            return picked.size() == Together.ids(tl, g).size() ? PickBar.Tie.FREE : PickBar.Tie.TAKE_OUT;
        }
        return Together.canJoin(tl, picked.ids()) ? PickBar.Tie.JOIN : PickBar.Tie.NOTHING;
    }

    /**
     * An ordinary tap on something, outside picking: when it is kept together with others they are all picked, and
     * true is returned. Inside a group that was opened, and for everything else, the tap is an ordinary one.
     */
    public boolean tapped(@NonNull String id) {
        Timeline tl = host.timeline();
        if (tl == null || picked.isPicking()) return false;
        com.fadcam.ui.faditor.layers.LinkGroup g = Together.of(tl, id);
        if (g != null && g.id.equals(tl.getOpenLinkGroup())) return false;
        tl.setOpenLinkGroup(null);
        if (g == null) return false;
        host.select(null);
        picked.startWith(id);
        return true;
    }

    @Override public void onStitchTapped(@NonNull String soundId) { host.stitch(soundId); }

    /** Dropped on another thing: the two are kept together, with whatever each was already together with. */
    @Override
    public void onDroppedOn(@NonNull String id) {
        Timeline tl = host.timeline();
        if (tl == null) return;
        Set<String> ids = new LinkedHashSet<>(picked.ids());
        ids.add(id);
        Together.Step step = Together.join(tl, ids);
        if (step == null) return;
        host.together(step, com.fadcam.R.string.pick_said_together);
        picked.replaceAll(Together.whole(tl, ids));
    }

    @NonNull @Override
    public String nameOf(@NonNull String id) {
        for (ItemHit h : view.itemsByIds(java.util.Collections.singleton(id))) return host.name(h.item);
        return "";
    }

    /** The one thing in a group that was tapped again: it is selected as if it stood alone, and moves alone. */
    public void open(@NonNull String id) {
        for (ItemHit h : view.itemsByIds(java.util.Collections.singleton(id))) host.select(h.item);
    }

    /** Something was selected, or let go of (null): a group stays open only while one of its own is selected. */
    public void selected(@Nullable String id) {
        Timeline tl = host.timeline();
        if (tl == null || tl.getOpenLinkGroup() == null) return;
        com.fadcam.ui.faditor.layers.LinkGroup g = id == null ? null : Together.of(tl, id);
        if (g == null || !g.id.equals(tl.getOpenLinkGroup())) tl.setOpenLinkGroup(null);
    }

    /** Is this one of several kept together, with that group not opened? Then it is never selected by itself. */
    public boolean closedGroup(@NonNull String id) {
        Timeline tl = host.timeline();
        com.fadcam.ui.faditor.layers.LinkGroup g = tl == null ? null : Together.of(tl, id);
        return g != null && !g.id.equals(tl.getOpenLinkGroup());
    }

    /** The touch that just picked a group on the picture goes on here: a drag moves the group, a lift does nothing. */
    public void adoptTouch(@NonNull android.view.MotionEvent e) {
        if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) layer.adopt();
        layer.dispatchTouchEvent(e);
    }

    /** After any edit: what was deleted or undone away is no longer picked. */
    public void projectChanged() {
        pushTab.changed();
        view.tiesChanged();
        if (!picked.isPicking()) return;
        Timeline tl = host.timeline();
        if (tl != null && !picked.isEmpty()) picked.keepOnly(aliveIds(tl));
        if (tl != null) bar.tie(tieNow(tl));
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
        if (!on) afterMs = -1L;
        bar.show(picked.size());
        if (on) bar.canAfter(canPush(view.getPlayheadPositionMs()));
        Timeline tl = host.timeline();
        if (on && tl != null) bar.tie(tieNow(tl));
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
            bar.named(thumb);
            bar.setElevation(thumb ? 0f : SheetKit.dp(c, 13));
            bar.setTranslationX(0f);
            bar.setTranslationY(0f);
            parent.addView(bar, thumb
                    ? new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT)
                    : new FrameLayout.LayoutParams(SheetKit.dp(c, WIDTH_DP), SheetKit.dp(c, 48),
                            Gravity.TOP | Gravity.START));
        }
        if (thumb) return;
        int side = SheetKit.dp(c, 8), w = SheetKit.dp(c, WIDTH_DP), h = SheetKit.dp(c, 48);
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

    @Override public boolean onThingTapped(@NonNull String id) { return tapped(id); }

    @Override
    public void onGroupMoveStart(@NonNull Set<String> ids) {
        Timeline tl = host.timeline();
        move = null;
        delta = 0L;
        if (tl == null) return;
        if (isAfter(tl) && pushStart(afterMs)) {
            dragging = true;
            placeBar();
            return;
        }
        Set<String> free = new LinkedHashSet<>();
        for (String id : ids) if (!host.locked(id)) free.add(id);
        SetMove m = new SetMove(tl, free, host::gap);
        if (m.isEmpty()) return;
        move = m;
        dragging = true;
        host.dragging(true);
        placeBar();
    }

    /**
     * One step for someone who does not drag (ACC-1a): these move as under a finger, locked ones staying behind. With a
     * film clip among them they hop one clip; else they go {@code deltaMs}, and stop together at 0. One Undo.
     * Null when there was no room.
     */
    @Nullable
    public MoveStep step(@NonNull Set<String> ids, long deltaMs) {
        Timeline tl = host.timeline();
        if (tl == null || dragging) return null;
        Set<String> free = new LinkedHashSet<>();
        for (String id : ids) if (!host.locked(id)) free.add(id);
        SetMove m = new SetMove(tl, free, null);
        long by = m.movesFilm() ? m.nextHop(deltaMs < 0 ? -1 : 1) : deltaMs;
        if (m.isEmpty() || by == 0L) return null;
        host.dragging(true);
        MoveStep done = m.commit(by);
        host.dragging(false);
        if (done != null) host.moved(done);
        return done;
    }

    @Override
    public void onGroupMoveDelta(long deltaMs) {
        if (push != null) {
            pushTo(deltaMs);
            return;
        }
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
        if (push != null) {
            dragging = false;
            pushEnd(commit);
            placeBar();
            return;
        }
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

    // ── the push tab ──────────────────────────────────────────────────────────────────────────────────────────

    @Override
    public boolean canPush(long atMs) {
        Timeline tl = host.timeline();
        return tl != null && PushMove.anything(tl, atMs);
    }

    @Override
    public boolean pushStart(long atMs) {
        Timeline tl = host.timeline();
        PushMove p = tl == null ? null : new PushMove(tl, atMs, host::gap);
        if (p == null || p.isEmpty()) return false;
        push = p;
        delta = 0L;
        host.dragging(true);
        return true;
    }

    @Override
    public long pushTo(long deltaMs) {
        if (push == null) return 0L;
        delta = deltaMs;
        long went = push.landing(deltaMs);
        push.preview(deltaMs);
        host.movedLive();
        view.showFilmPush(push.firstFilm(), went);
        return went;
    }

    @Override
    public void pushEnd(boolean commit) {
        PushMove p = push;
        if (p == null) return;
        push = null;
        MoveStep step = null;
        if (commit) step = p.commit(delta);
        else p.cancel();
        host.dragging(false);
        view.showFilmPush(-1, 0L);
        if (step != null) host.moved(step);
        else host.movedLive();
    }

    @Override
    public void pushTapped() {
        JoyToast.done(view.getContext(), com.fadcam.R.string.push_tab_desc, android.widget.Toast.LENGTH_SHORT).show();
    }
}
