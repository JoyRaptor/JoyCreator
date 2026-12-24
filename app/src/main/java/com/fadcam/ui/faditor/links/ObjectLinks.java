package com.fadcam.ui.faditor.links;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.layers.LinkGroup;
import com.fadcam.ui.faditor.layers.LinkMember;
import com.fadcam.ui.faditor.layers.LinkedProperty;
import com.fadcam.ui.faditor.model.LinkFollower;
import com.fadcam.ui.faditor.model.LinkPose;
import com.fadcam.ui.faditor.model.MeshPinLink;
import com.fadcam.ui.faditor.model.SpaceLink;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * "This follows that", done to a project (SPEC_20260924_LINKING): link, unlink, and what happens to a link when its pin
 * goes. The link button, the list of names and Joybot all come here, so a link is the same thing however it was made.
 * Nothing moves when a link is made or let go. Each change is already done when it is handed back, with its way back.
 */
public final class ObjectLinks {
    private ObjectLinks() {}

    /** A change that has been made: how to take it back, and how to do it again. */
    public static final class Change {
        @NonNull public final Runnable redo, undo;
        Change(@NonNull Runnable redo, @NonNull Runnable undo) { this.redo = redo; this.undo = undo; }
    }

    public enum No { ITSELF, LOOP, KIND }

    /** Why {@code child} cannot follow {@code parent}, or null when it can. */
    @Nullable
    public static No refusal(@NonNull Timeline tl, @Nullable LinkFollower child, @Nullable LinkPose parent) {
        if (child == null || parent == null) return No.KIND;
        String owner = parent instanceof MeshPinLink ? ((MeshPinLink) parent).owner().getId() : parent.getId();
        if (owner.equals(child.getId())) return No.ITSELF;
        return tl.wouldCycle(child, parent) ? No.LOOP : null;
    }

    /** {@code child} follows {@code parent} as they stand at {@code t}. A later handoff it had stays. */
    @NonNull
    public static Change link(@NonNull Timeline tl, @NonNull LinkFollower child, @NonNull LinkPose parent,
                              @NonNull LinkProps props, long t, float frameAspect) {
        final Object beforePose = child.snapshotPose();
        final SpaceLink beforeLink = child.getSpaceLink();
        final LinkGroup beforeTime = timeLinkOf(tl, child.getId());
        bake(child, t);   // re-linking: keep where it is before following something new
        final SpaceLink link = SpaceLink.capture(parent, t, frameAspect);
        link.position = props.position;
        link.scale = props.scale;
        link.rotation = props.rotation;
        link.opacity = props.opacity;
        if (beforeLink != null) {
            for (SpaceLink.Switch sw : beforeLink.switches) if (sw.atMs > t) link.putSwitch(sw.atMs, sw.parentId);
        }
        child.setSpaceLink(link);
        tl.resolveSpaceLinks();
        final Object afterPose = child.snapshotPose();
        if (beforeTime != null) tl.removeLinkGroup(beforeTime.id);
        final LinkGroup afterTime = props.time ? makeTimeLink(tl, child.getId(), parent.getId()) : null;
        return new Change(
                () -> { child.restorePose(afterPose); child.setSpaceLink(link); swapTimeLink(tl, beforeTime, afterTime); },
                () -> { child.restorePose(beforePose); child.setSpaceLink(beforeLink); swapTimeLink(tl, afterTime, beforeTime); });
    }

    /** Each stops following and stays where it is at {@code t}. Null when none of them followed anything. */
    @Nullable
    public static Change unlink(@NonNull Timeline tl, @NonNull List<? extends LinkFollower> list, long t) {
        final List<LinkFollower> cs = new ArrayList<>(list);
        final int n = cs.size();
        final Object[] before = new Object[n], after = new Object[n];
        final SpaceLink[] links = new SpaceLink[n];
        final LinkGroup[] times = new LinkGroup[n];
        boolean any = false;
        for (int i = 0; i < n; i++) {
            LinkFollower c = cs.get(i);
            before[i] = c.snapshotPose();
            links[i] = c.getSpaceLink();
            times[i] = timeLinkOf(tl, c.getId());
            any |= links[i] != null || times[i] != null;
            bake(c, t);
            if (times[i] != null) tl.removeLinkGroup(times[i].id);
            after[i] = c.snapshotPose();
        }
        if (!any) return null;
        return new Change(
                () -> { for (int i = 0; i < n; i++) { cs.get(i).restorePose(after[i]);
                            cs.get(i).setSpaceLink(null); swapTimeLink(tl, times[i], null); } },
                () -> { for (int i = 0; i < n; i++) { cs.get(i).restorePose(before[i]);
                            cs.get(i).setSpaceLink(links[i]); swapTimeLink(tl, null, times[i]); } });
    }

    /**
     * A pin is about to be taken off {@code ownerId} ({@code pin}, or every pin with -1): what follows it is let go where
     * it stands at {@code t}, and what follows a later pin goes on following that same pin, whose number moves down.
     * Call it while the pin is still there. Null when no link is touched.
     */
    @Nullable
    public static Change pinGoes(@NonNull Timeline tl, @NonNull String ownerId, int pin, long t) {
        final List<LinkFollower> cs = new ArrayList<>();
        final List<Object> before = new ArrayList<>(), after = new ArrayList<>();
        final List<SpaceLink> old = new ArrayList<>(), now = new ArrayList<>();
        for (LinkFollower c : tl.linkFollowers()) {
            SpaceLink l = c.getSpaceLink();
            if (l == null) continue;
            boolean touched = false;
            for (String id : l.parentIds()) touched |= !id.equals(afterPinGoes(id, ownerId, pin));
            if (!touched) continue;
            cs.add(c);
            before.add(c.snapshotPose());
            old.add(l);
            SpaceLink next = follow(l, c, ownerId, pin, t);
            c.setSpaceLink(next);
            now.add(next);
            after.add(c.snapshotPose());
        }
        if (cs.isEmpty()) return null;
        return new Change(
                () -> { for (int i = 0; i < cs.size(); i++) { cs.get(i).restorePose(after.get(i)); cs.get(i).setSpaceLink(now.get(i)); } },
                () -> { for (int i = 0; i < cs.size(); i++) { cs.get(i).restorePose(before.get(i)); cs.get(i).setSpaceLink(old.get(i)); } });
    }

    /** {@code l} once the pin is gone; bakes {@code c} when the pin it follows first is the one that goes. */
    @Nullable
    private static SpaceLink follow(SpaceLink l, LinkFollower c, String ownerId, int pin, long t) {
        String to = afterPinGoes(l.parentId, ownerId, pin);
        SpaceLink next;
        if (to.isEmpty() && !l.parentId.isEmpty()) {
            bake(c, t);
            if (l.switches.isEmpty()) return null;
            next = new SpaceLink("", c.getCenterX(), c.getCenterY(), c.getSizeFraction(), c.getRotationDeg(),
                    c.getOpacity(), l.aspect);
        } else {
            next = new SpaceLink(to, l.baseX, l.baseY, l.baseSize, l.baseRot, l.baseOpacity, l.aspect);
        }
        next.position = l.position;
        next.scale = l.scale;
        next.rotation = l.rotation;
        next.opacity = l.opacity;
        for (SpaceLink.Switch sw : l.switches) next.putSwitch(sw.atMs, afterPinGoes(sw.parentId, ownerId, pin));
        return next;
    }

    /** The parent id once the pin is gone: "" for the pin itself, one lower for a later one, else as it was. */
    @NonNull
    static String afterPinGoes(@NonNull String id, @NonNull String ownerId, int pin) {
        String mark = ownerId + MeshPinLink.MARK;
        if (!id.startsWith(mark)) return id;
        try {
            int k = Integer.parseInt(id.substring(mark.length()));
            return pin < 0 || k == pin ? "" : k > pin ? mark + (k - 1) : id;
        } catch (NumberFormatException e) {
            return id;
        }
    }

    /**
     * Fold the parent's influence into the object's own pose and drop the link: every key keeps
     * the picture position it had at its own moment, and the statics take the position at
     * {@code t}. So the object stays where it is (owner's answer to §11 Q2).
     */
    public static void bake(@NonNull LinkFollower o, long t) {
        SpaceLink l = o.getSpaceLink();
        if (l == null) return;
        if (!l.active()) { o.setSpaceLink(null); return; }
        long start = Math.max(0, o.getStartMs());
        Map<Keyframe, Float> next = new HashMap<>();
        for (KeyframeTrack tr : o.getKeyframes().tracks()) {
            for (Keyframe k : tr.keyframes) {
                long tk = start + k.timeMs;
                if (KeyframeSet.X.equals(tr.property)) {
                    next.put(k, o.animatedCenterX(tk));
                } else if (KeyframeSet.Y.equals(tr.property)) {
                    next.put(k, o.animatedCenterY(tk));
                } else if (KeyframeSet.SCALE.equals(tr.property)
                        || "viz_w".equals(tr.property) || "viz_h".equals(tr.property)) {
                    next.put(k, l.sizeToWorld(k.value, tk));
                } else if (KeyframeSet.ROTATION.equals(tr.property)) {
                    next.put(k, l.rotToWorld(k.value, tk));
                }
            }
        }
        float wx = o.animatedCenterX(t), wy = o.animatedCenterY(t);
        float size = l.sizeToWorld(o.getSizeFraction(), t);
        float rot = l.rotToWorld(o.getRotationDeg(), t);
        float op = l.opacityToWorld(o.getOpacity(), t);
        for (Map.Entry<Keyframe, Float> e : next.entrySet()) e.getKey().value = e.getValue();
        o.setCenter(wx, wy);
        o.setSizeFraction(size);
        o.setRotationDeg(rot);
        o.setOpacity(op);
        o.setSpaceLink(null);
    }

    // TIME half of a link: a one-way host/rider TIME group (the parent hosts, the child rides).

    /** The follows-in-time group this object rides in, or null. */
    @Nullable
    public static LinkGroup timeLinkOf(@NonNull Timeline tl, @NonNull String childId) {
        for (LinkGroup g : tl.getLinkGroups()) {
            if (g.isPreset() || !g.properties.contains(LinkedProperty.TIME)) continue;
            LinkMember h = g.getHost(), m = g.findMember(childId);
            if (h != null && m != null && !m.isHost && g.members.size() == 2) return g;
        }
        return null;
    }

    /** Make and add the one-way time link; null if either object cannot move in time. A pin's time is its picture's. */
    @Nullable
    public static LinkGroup makeTimeLink(@NonNull Timeline tl, @NonNull String childId, @NonNull String parentId) {
        int mark = parentId.indexOf(MeshPinLink.MARK);
        if (mark > 0) parentId = parentId.substring(0, mark);
        String ck = tl.movableKindOfId(childId), pk = tl.movableKindOfId(parentId);
        if (ck == null || pk == null) return null;
        LinkGroup g = new LinkGroup(UUID.randomUUID().toString());
        g.properties.add(LinkedProperty.TIME);
        g.members.add(new LinkMember(pk, parentId, true));
        g.members.add(new LinkMember(ck, childId, false));
        tl.addLinkGroup(g);
        tl.captureLinkHostOffsets(g);
        return g;
    }

    /** Undo/redo helper: take {@code out} away, put {@code in} back (either may be null). */
    public static void swapTimeLink(@NonNull Timeline tl, @Nullable LinkGroup out, @Nullable LinkGroup in) {
        if (out != null) tl.removeLinkGroup(out.id);
        if (in == null) return;
        for (LinkGroup g : tl.getLinkGroups()) if (g.id.equals(in.id)) return;
        tl.addLinkGroup(in);
        in.getHost().virtualStartMs = LinkMember.UNSET;
    }
}
