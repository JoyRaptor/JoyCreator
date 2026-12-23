package com.fadcam.ui.faditor.doc;

import androidx.annotation.NonNull;

import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.DocScroll;
import com.fadcam.ui.faditor.model.DocObject;

/**
 * DOC-1j/k: which part of a laid-out document a Studio document object shows at one moment, and how big it is drawn. One
 * authority for the preview and the export (and the Outline tab's jump), so the two can only disagree if this does. Pure.
 *
 * <p>The page is always laid out at {@link #REF_WIDTH} / text size px wide, whatever the video's size: the same words wrap the
 * same way on the phone's preview and in a 4K export, and the drawing is scaled to the object's box. Zoom magnifies about the
 * page's top centre, so it never re-wraps (a keyed zoom moves in, it does not reflow every frame).</p>
 */
public final class DocWindow {

    /** Layout width at text size 1 (a 32 px body: about 30 em on a line, the look as made). */
    public static final float REF_WIDTH = 960f;

    /** The page width the document is laid out at for this text size. */
    public static float layoutWidth(float textSize) {
        float t = Float.isNaN(textSize) || textSize <= 0f ? 1f : textSize;
        return REF_WIDTH / Math.max(DocObject.MIN_TEXT, Math.min(DocObject.MAX_TEXT, t));
    }

    /** The window in document px: left, top (the scroll), width and height. */
    public final float x0, scroll, viewW, viewH;
    /** Box px per document px. */
    public final float scale;
    /** The box on the frame, in frame px. */
    public final float boxW, boxH;

    private DocWindow(float x0, float scroll, float viewW, float viewH, float scale, float boxW, float boxH) {
        this.x0 = x0;
        this.scroll = scroll;
        this.viewW = viewW;
        this.viewH = viewH;
        this.scale = scale;
        this.boxW = boxW;
        this.boxH = boxH;
    }

    /**
     * The window of {@code lay} for a box {@code boxH} frame px tall (the item's size fraction of the frame height, as an
     * image's) at the given zoom, aspect and progress.
     */
    @NonNull
    public static DocWindow of(@NonNull DocLayout lay, float boxH, float zoom, float aspect, float progress) {
        return scrolled(lay, boxH, zoom, aspect, DocScroll.atProgress(lay, viewHeight(lay, zoom, aspect),
                DocObject.clamp(DocObject.PROGRESS, progress)));
    }

    private static DocWindow scrolled(DocLayout lay, float boxH, float zoom, float aspect, float at) {
        float z = DocObject.clamp(DocObject.ZOOM, zoom);
        float a = DocObject.clamp(DocObject.ASPECT, aspect);
        float h = Math.max(1f, boxH);
        float w = h * a;
        float viewW = lay.width / z;
        float viewH = viewW / a;
        float x0 = (lay.width - viewW) / 2f;
        // whole page px: the preview's strip drawer places strips at a rounded scroll, so the export must use the same
        // number or the two sit a fraction of a line apart (emulator run 48689395751: 98% identical mid-scroll, 99.9% at 0)
        float scroll = Math.round(at);
        return new DocWindow(x0, scroll, viewW, viewH, w / viewW, w, h);
    }

    /** The window of {@code d} at item-local {@code localMs}. */
    @NonNull
    public static DocWindow at(@NonNull DocLayout lay, @NonNull DocObject d, float boxH, long localMs) {
        float zoom = d.at(DocObject.ZOOM, localMs), aspect = d.at(DocObject.ASPECT, localMs);
        return scrolled(lay, boxH, zoom, aspect, d.scrollOn(lay, viewHeight(lay, zoom, aspect), localMs));
    }

    /** The window height in document px for a zoom and aspect (what {@link DocScroll#outline} needs). */
    public static float viewHeight(@NonNull DocLayout lay, float zoom, float aspect) {
        return lay.width / DocObject.clamp(DocObject.ZOOM, zoom) / DocObject.clamp(DocObject.ASPECT, aspect);
    }
}
