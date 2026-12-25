package com.fadcam.doc;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.markdoc.Block;
import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.DocStyle;
import com.fadcam.markdoc.MdParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * DOC-1 A1: one document ready to draw: its layout in a look at a width, plus what the drawer needs that a line alone does
 * not say (which block is a heading of what level, where each code box starts and ends). Hosts build one per text, look or
 * width change and hand it to {@link DocDrawer}; scrolling never builds one.
 */
public final class DocPage {

    @NonNull public final DocLayout layout;
    @NonNull public final DocLook look;
    @NonNull public final DocStyle style;
    @NonNull public final AndroidTextMeasurer measurer;
    /** Heading level by block index (absent: not a heading). */
    final Map<Integer, Integer> headingLevel = new HashMap<>();
    /** The document's pictures, already read (none when the host gave none). */
    @NonNull public final DocPictures pictures;
    /** The page's own pictures when it is one already ({@link DocLayout#ofStrips}), else null. */
    @Nullable public final Strips strips;

    /** Strip {@code i} of a page that is a picture, its size the line's; null when it cannot be read. Any thread. */
    public interface Strips {
        @Nullable Bitmap strip(int i);
    }

    /** Callout boxes, top to bottom: {top, bottom, left, right} and their type. */
    final List<float[]> callouts = new ArrayList<>();
    final List<String> calloutTypes = new ArrayList<>();
    /** Code boxes, top to bottom: {top, bottom, left, right} in document px. */
    final List<float[]> codeBoxes = new ArrayList<>();

    private DocPage(@NonNull DocLayout layout, @NonNull DocLook look, @NonNull DocStyle style, @NonNull AndroidTextMeasurer m,
                    @NonNull DocPictures pictures, @Nullable Strips strips) {
        this.strips = strips;
        this.pictures = pictures;
        this.layout = layout;
        this.look = look;
        this.style = style;
        this.measurer = m;
        for (DocLayout.Heading h : layout.headings) headingLevel.put(h.block, h.level);
        float[] box = null;
        int boxBlock = -1;
        int calloutBox = 0;
        for (DocLayout.Line l : layout.lines) {
            if (l.box > 0) {
                if (l.box != calloutBox) {
                    callouts.add(new float[]{l.y - style.codePad, 0f, l.left - style.codePad * 1.4f, l.right + style.codePad});   // its title line: the box's own room
                    calloutTypes.add(l.callout);
                }
                float[] cb = callouts.get(callouts.size() - 1);
                cb[1] = Math.max(cb[1], l.y + l.h + style.codePad + (l.kind == DocLayout.LineKind.CODE ? style.codePad : 0f));
            }
            calloutBox = l.box;
            if (l.kind != DocLayout.LineKind.CODE) continue;
            if (box == null || l.block != boxBlock) {
                box = new float[]{l.y - style.codePad, l.y + l.h + style.codePad, l.left, l.right};
                boxBlock = l.block;
                codeBoxes.add(box);
            } else {
                box[1] = l.y + l.h + style.codePad;
            }
        }
    }

    /** Lay out {@code blocks} at {@code widthPx} in {@code look}, measuring with {@code m} (the drawer paints with its Paints). */
    @NonNull
    public static DocPage of(@NonNull List<Block> blocks, float widthPx, @NonNull DocLook look, @NonNull AndroidTextMeasurer m) {
        return of(blocks, widthPx, widthPx, look, m, DocPictures.NONE);
    }

    /**
     * Lay out at {@code widthPx} with the sizes the look gives a page {@code styleWidthPx} wide (Studio's text size: a narrower
     * page with the same letters, so the words re-wrap bigger relative to the page; {@link DocLook#style} alone would shrink them).
     */
    @NonNull
    public static DocPage of(@NonNull List<Block> blocks, float widthPx, float styleWidthPx, @NonNull DocLook look,
                             @NonNull AndroidTextMeasurer m) {
        return of(blocks, widthPx, styleWidthPx, look, m, DocPictures.NONE);
    }

    /** As above with the document's pictures ({@link DocPictures#read}). */
    @NonNull
    public static DocPage of(@NonNull List<Block> blocks, float widthPx, float styleWidthPx, @NonNull DocLook look,
                             @NonNull AndroidTextMeasurer m, @NonNull DocPictures pictures) {
        DocStyle st = look.style(styleWidthPx);
        synchronized (m) {                                             // a page being left may still have strips painted with it
            return new DocPage(DocLayout.of(blocks, widthPx, st, look.measurer(m), pictures), look, st, m, pictures, null);
        }
    }

    /** A page that is a picture already: {@code layout} from {@link DocLayout#ofStrips}, on {@code look}'s background. */
    @NonNull
    public static DocPage ofStrips(@NonNull DocLayout layout, @NonNull Strips strips, @NonNull DocLook look, @NonNull AndroidTextMeasurer m) {
        return new DocPage(layout, look, look.style(layout.width), m, DocPictures.NONE, strips);
    }

    /** Parse and lay out Markdown or plain text with its pictures. */
    @NonNull
    public static DocPage of(@NonNull String markdown, float widthPx, @NonNull DocLook look, @NonNull AndroidTextMeasurer m,
                             @NonNull DocPictures pictures) {
        return of(MdParser.parse(markdown), widthPx, widthPx, look, m, pictures);
    }

    /** Parse and lay out Markdown or plain text. */
    @NonNull
    public static DocPage of(@NonNull String markdown, float widthPx, @NonNull DocLook look, @NonNull AndroidTextMeasurer m) {
        return of(MdParser.parse(markdown), widthPx, look, m);
    }

    /** The heading level of a line's block, 0 when it is not a heading. */
    public int headingLevel(@NonNull DocLayout.Line line) {
        Integer l = headingLevel.get(line.block);
        return l == null ? 0 : l;
    }
}
