package com.fadcam.ui.faditor.links;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.CanvasPickerBottomSheet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.LinkFollower;
import com.fadcam.ui.faditor.model.LinkPose;
import com.fadcam.ui.faditor.model.MeshPinLink;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.tools.LinkTool;

import java.util.Collections;
import java.util.List;

/**
 * NAME-2: linking by name, in one place. {@link #list} is what there is, {@link #find} is what a person means,
 * {@link #link} and {@link #unlink} do it. The Studio's own list and Joybot's tools both use this.
 *
 * <p>It works on the project it is given and saves nothing: the editor records {@link Done#change} as one Undo step; a
 * tool that works on a loaded copy saves it, and the open editor takes that in as one step of its own.
 */
public final class StudioLinks {

    /** What came of it. */
    public static final class Done {
        public final boolean ok;
        /** Plain words for the person: what happened, or why it could not. */
        @NonNull public final String said;
        /** What Undo calls it ("Hat follows Bob, left hand"); null when nothing changed. */
        @Nullable public final String undo;
        @Nullable public final ObjectLinks.Change change;

        private Done(boolean ok, @NonNull String said, @Nullable ObjectLinks.Change change) {
            this.ok = ok;
            this.said = said;
            this.undo = change == null ? null : said;
            this.change = change;
        }
    }

    private final Context c;
    private final FaditorProject project;
    private final Timeline tl;
    private final LinkNames.Words words;
    private LinkNames names;

    private StudioLinks(@NonNull Context c, @NonNull FaditorProject project) {
        this.c = c;
        this.project = project;
        this.tl = project.getTimeline();
        this.words = words(c, project);
        tl.setLinkFrameAspect(frameAspect(c, project));
        names = new LinkNames(tl, words);
    }

    @NonNull
    public static StudioLinks of(@NonNull Context c, @NonNull FaditorProject project) {
        return new StudioLinks(c, project);
    }

    /** Every object, by when it comes in, each with its pins ({@link LinkNames.Entry#pins}). */
    @NonNull public List<LinkNames.Entry> list() { return names.objects(); }

    /** What the words mean: one entry, several (ask which, by their labels), or none. Ids work too. */
    @NonNull public List<LinkNames.Entry> find(@Nullable String said) { return names.find(said); }

    @Nullable public LinkNames.Entry byId(@Nullable String id) { return names.byId(id); }

    /** What this is called in a sentence. */
    @NonNull public String label(@NonNull LinkPose p) { return names.label(p); }

    /**
     * {@code childId} follows {@code parentId} (an object, or one of its pins) from now on. Nothing moves. What it copies
     * is what the Link button was last told to copy, and the moment is the playhead of the open editor.
     */
    @NonNull
    public Done link(@NonNull String childId, @NonNull String parentId) {
        return link(childId, parentId, LinkTool.lastProps(c), playhead(project));
    }

    @NonNull
    public Done link(@NonNull String childId, @NonNull String parentId, @NonNull LinkProps props, long atMs) {
        LinkFollower child = tl.linkFollowerById(childId);
        LinkPose parent = tl.linkPoseById(parentId);
        ObjectLinks.No no = ObjectLinks.refusal(tl, child, parent);
        if (no != null) {
            return new Done(false, c.getString(no == ObjectLinks.No.ITSELF ? R.string.link_cant_self
                    : no == ObjectLinks.No.LOOP ? R.string.link_cant_cycle : R.string.link_cant_kind), null);
        }
        if (parent instanceof MeshPinLink) measure(((MeshPinLink) parent).owner());
        String said = c.getString(R.string.links_undo_follows, label(child), label(parent));
        ObjectLinks.Change ch = ObjectLinks.link(tl, child, parent, props, Math.max(0, atMs), frameAspect(c, project));
        names = new LinkNames(tl, words);
        return new Done(true, said, ch);
    }

    /** It stops following and stays where it is. */
    @NonNull
    public Done unlink(@NonNull String childId) { return unlink(childId, playhead(project)); }

    @NonNull
    public Done unlink(@NonNull String childId, long atMs) {
        LinkFollower child = tl.linkFollowerById(childId);
        if (child == null) return new Done(false, c.getString(R.string.link_cant_kind), null);
        String who = label(child);
        LinkPose was = child.getSpaceLink() == null ? null : child.getSpaceLink().activeParent(Math.max(0, atMs));
        String said = was == null ? c.getString(R.string.links_undo_free, who)
                : c.getString(R.string.links_undo_let_go, who, label(was));
        ObjectLinks.Change ch = ObjectLinks.unlink(tl, Collections.singletonList(child), Math.max(0, atMs));
        if (ch == null) return new Done(false, c.getString(R.string.links_follows_nothing, who), null);
        tl.resolveSpaceLinks();
        names = new LinkNames(tl, words);
        return new Done(true, said, ch);
    }

    /** Name a pin ("left hand"); blank takes the name off. An object's own name is its drawer's, or Joybot's rename. */
    @NonNull
    public Done namePin(@NonNull String pinId, @Nullable String name) {
        LinkNames.Entry e = names.byId(pinId);
        if (e == null || e.owner == null) return new Done(false, c.getString(R.string.links_no_such_pin), null);
        String was = e.label;
        ObjectLinks.Change ch = PinNames.rename(e.owner.pose, e.pin, name);
        names = new LinkNames(tl, words);
        LinkNames.Entry now = names.byId(pinId);
        String said = c.getString(R.string.links_undo_named, was, now == null ? was : now.name);
        return new Done(true, said, ch);
    }

    // ── the words ────────────────────────────────────────────────────────────────────────────

    @NonNull
    private static LinkNames.Words words(@NonNull Context c, @NonNull FaditorProject project) {
        return new LinkNames.Words() {
            @NonNull @Override public String kind(@NonNull LinkPose o) {
                int s = R.string.links_kind_sprite;
                if (o instanceof WaveformOverlayInstance) s = R.string.links_kind_visualizer;
                else if (o instanceof TextOverlayItem) {
                    TextOverlayItem t = (TextOverlayItem) o;
                    s = t.isProxy() ? R.string.proxy_kind : t.isImage() ? R.string.links_kind_picture : R.string.links_kind_title;
                }
                return c.getString(s);
            }
            @Nullable @Override public String sheet(@NonNull String id) {
                SpriteSheet s = project.spriteSheetById(id);
                return s == null ? null : s.getName();
            }
            @NonNull @Override public String pin(int n) { return c.getString(R.string.studio_pinpick_pin_n, n); }
            @NonNull @Override public String pinOf(@NonNull String owner, @NonNull String pin) {
                return c.getString(R.string.links_pin_of, owner, pin);
            }
            @NonNull @Override public String numbered(@NonNull String name, int n) {
                return c.getString(R.string.links_numbered, name, n);
            }
        };
    }

    // ── what the open editor knows, for a copy of its project ────────────────────────────────

    @Nullable private static volatile String openId;
    private static volatile float openAspect;
    private static volatile long openAt;

    /** The open editor says what shape its picture has and where its playhead stands. */
    public static void editorIs(@NonNull FaditorProject p, float frameAspect, long playheadMs) {
        openId = p.getId();
        openAspect = frameAspect;
        openAt = playheadMs;
    }

    private static long playhead(@NonNull FaditorProject p) { return p.getId().equals(openId) ? openAt : 0L; }

    /** The picture's width over its height: the open editor's, else the canvas's, else the first clip's. */
    private static float frameAspect(@NonNull Context c, @NonNull FaditorProject p) {
        if (p.getId().equals(openId) && openAspect > 0.01f) return openAspect;
        int[] src = {9, 16};
        for (Clip clip : p.getTimeline().getClips()) {
            int[] is = clip.isImageClip() ? pictureSize(c, p, String.valueOf(clip.getSourceUri())) : filmSize(c, clip.getSourceUri());
            if (is != null) { src = is; break; }
        }
        String canvas = p.getCanvasPreset();
        if (canvas == null || "original".equals(canvas)) return src[0] / (float) src[1];
        int[] d = CanvasPickerBottomSheet.resolveCanvasDimensions(canvas, src[0] * 100, src[1] * 100);
        return d[0] > 0 && d[1] > 0 ? d[0] / (float) d[1] : src[0] / (float) src[1];
    }

    /** A pin is placed on its picture's own shape, which is not known until the picture has been looked at. */
    private void measure(@NonNull LinkPose owner) {
        if (!(owner instanceof TextOverlayItem)) return;
        TextOverlayItem o = (TextOverlayItem) owner;
        if (o.getImageAspect() > 0.01f || o.getImageUri() == null) return;
        int[] is = pictureSize(c, project, o.getImageUri());
        if (is != null) o.setImageAspect(is[0] / (float) is[1]);
    }

    @Nullable
    private static int[] pictureSize(@NonNull Context c, @NonNull FaditorProject p, @NonNull String uri) {
        return LinkPictures.size(c, LinkPictures.where(c, p.getId(), uri));
    }

    @Nullable
    private static int[] filmSize(@NonNull Context c, @Nullable Uri u) {
        if (u == null) return null;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(c, u);
            int w = Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h = Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            String turn = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            if (w <= 0 || h <= 0) return null;
            return "90".equals(turn) || "270".equals(turn) ? new int[]{h, w} : new int[]{w, h};
        } catch (Exception e) {
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }
}
