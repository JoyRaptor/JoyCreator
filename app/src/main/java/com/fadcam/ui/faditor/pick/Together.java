package com.fadcam.ui.faditor.pick;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.layers.LinkGroup;
import com.fadcam.ui.faditor.layers.LinkMember;
import com.fadcam.ui.faditor.layers.LinkedProperty;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Things kept together (UX-GRP-e): they are picked as one, and move as one in time and on the picture. It is the link
 * group the project file has always had, so a "timing" link from an older project IS a Together. A thing is in one
 * Together at most; joining never moves anything. A film clip can be in one too.
 *
 * <p>"Follow" links (one leads, the rest come after) are animation and stay what they are.</p>
 */
public final class Together {

    private Together() { }

    public static boolean is(@NonNull LinkGroup g) {
        return !g.isPreset() && g.getHost() == null && g.properties.contains(LinkedProperty.TIME);
    }

    /** The Together this thing is in, or null. */
    @Nullable
    public static LinkGroup of(@NonNull Timeline tl, @NonNull String id) {
        for (LinkGroup g : tl.getLinkGroups()) {
            if (is(g) && g.findMember(id) != null && ids(tl, g).size() > 1) return g;
        }
        return null;
    }

    /** What is in it now: something deleted is not, until Undo brings it back. */
    @NonNull
    public static Set<String> ids(@NonNull Timeline tl, @NonNull LinkGroup g) {
        Set<String> out = new LinkedHashSet<>();
        for (LinkMember m : g.members) if (tl.resolveLinkStartMs(m.kind, m.id) != Long.MIN_VALUE) out.add(m.id);
        return out;
    }

    /** The film clips among them. */
    @NonNull
    static Set<String> film(@NonNull Timeline tl, @NonNull Collection<String> ids) {
        Set<String> out = new LinkedHashSet<>();
        for (Clip c : tl.getClips()) if (ids.contains(c.getId())) out.add(c.getId());
        return out;
    }

    /** {@code ids} and everything kept together with any of them. */
    @NonNull
    public static Set<String> whole(@NonNull Timeline tl, @NonNull Collection<String> ids) {
        Set<String> out = new LinkedHashSet<>();
        for (String id : ids) {
            LinkGroup g = of(tl, id);
            if (g == null) out.add(id);
            else out.addAll(ids(tl, g));
        }
        return out;
    }

    /** The one Together these all belong to, or null. */
    @Nullable
    public static LinkGroup common(@NonNull Timeline tl, @NonNull Collection<String> ids) {
        LinkGroup g = null;
        for (String id : ids) {
            LinkGroup mine = of(tl, id);
            if (mine == null || (g != null && g != mine)) return null;
            g = mine;
        }
        return g;
    }

    /** One finished change to who is together: undo and redo put the whole list back as it was. */
    public static final class Step {
        public final int count;
        private final Timeline tl;
        private final List<LinkGroup> before, after;

        private Step(@NonNull Timeline tl, @NonNull List<LinkGroup> before, int count) {
            this.tl = tl;
            this.before = before;
            this.after = copy(tl.getLinkGroups());
            this.count = count;
        }

        public void undo() { put(before); }
        public void redo() { put(after); }

        private void put(@NonNull List<LinkGroup> which) {
            tl.getLinkGroups().clear();
            tl.getLinkGroups().addAll(copy(which));
            tl.rebaselineLinkOffsets();
        }
    }

    /** Two or more that can be kept together, and are not all so already? */
    public static boolean canJoin(@NonNull Timeline tl, @NonNull Collection<String> ids) {
        int n = 0;
        for (String id : ids) if (kind(tl, id) != null && ++n > 1) return true;
        return false;
    }

    /** Keep these together, with whatever each was already together with. Null when there is nothing to join. */
    @Nullable
    public static Step join(@NonNull Timeline tl, @NonNull Collection<String> ids) {
        Set<String> all = whole(tl, ids);
        LinkGroup one = common(tl, all);
        if (one != null && ids(tl, one).size() == all.size()) return null;
        LinkGroup g = new LinkGroup(UUID.randomUUID().toString());
        g.properties.add(LinkedProperty.TIME);
        g.properties.add(LinkedProperty.POSITION);
        for (String id : all) {
            String kind = kind(tl, id);
            if (kind != null) g.members.add(new LinkMember(kind, id, false));
        }
        if (g.members.size() < 2) return null;
        List<LinkGroup> before = copy(tl.getLinkGroups());
        for (LinkGroup old : new ArrayList<>(tl.getLinkGroups())) {
            if (!is(old) || g.findMember(old.members.get(0).id) == null) continue;
            // One that shares its fade as well goes on sharing that.
            old.properties.remove(LinkedProperty.TIME);
            old.properties.remove(LinkedProperty.POSITION);
            if (old.properties.isEmpty()) tl.removeLinkGroup(old.id);
        }
        tl.addLinkGroup(g);
        tl.rebaselineLinkOffsets();
        return new Step(tl, before, g.members.size());
    }

    /** Free them all again; nothing moves. */
    @NonNull
    public static Step apart(@NonNull Timeline tl, @NonNull LinkGroup g) {
        List<LinkGroup> before = copy(tl.getLinkGroups());
        int n = g.members.size();
        tl.removeLinkGroup(g.id);
        return new Step(tl, before, n);
    }

    /** Take these out; the rest stay together while there are two of them. */
    @Nullable
    public static Step takeOut(@NonNull Timeline tl, @NonNull Collection<String> ids) {
        List<LinkGroup> before = copy(tl.getLinkGroups());
        int n = 0;
        for (LinkGroup g : new ArrayList<>(tl.getLinkGroups())) {
            if (!is(g)) continue;
            int had = g.members.size();
            g.members.removeIf(m -> ids.contains(m.id));
            n += had - g.members.size();
            if (g.members.size() < 2) tl.removeLinkGroup(g.id);
        }
        return n == 0 ? null : new Step(tl, before, n);
    }

    @Nullable
    private static String kind(@NonNull Timeline tl, @NonNull String id) {
        String kind = tl.movableKindOfId(id);
        if (kind != null) return kind;
        int n = FilmState.realCount(tl);
        for (int i = 0; i < n; i++) {
            Clip c = tl.getClip(i);
            if (c.getId().equals(id)) return FilmState.isGap(c) ? null : "clip";
        }
        return null;
    }

    @NonNull
    private static List<LinkGroup> copy(@NonNull List<LinkGroup> from) {
        List<LinkGroup> out = new ArrayList<>();
        for (LinkGroup g : from) {
            LinkGroup c = new LinkGroup(g.id);
            c.presetKind = g.presetKind;
            c.properties.addAll(g.properties);
            for (LinkMember m : g.members) {
                LinkMember n = new LinkMember(m.kind, m.id, m.isHost);
                n.hostOffsetMs = m.hostOffsetMs;
                n.virtualStartMs = m.virtualStartMs;
                n.lastKnownDurMs = m.lastKnownDurMs;
                n.virtualOpacity = m.virtualOpacity;
                c.members.add(n);
            }
            out.add(c);
        }
        return out;
    }
}
