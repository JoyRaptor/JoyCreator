package com.fadcam.doc;

import androidx.annotation.NonNull;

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
    /** Code boxes, top to bottom: {top, bottom} in document y. */
    final List<float[]> codeBoxes = new ArrayList<>();

    private DocPage(@NonNull DocLayout layout, @NonNull DocLook look, @NonNull DocStyle style, @NonNull AndroidTextMeasurer m) {
        this.layout = layout;
        this.look = look;
        this.style = style;
        this.measurer = m;
        for (DocLayout.Heading h : layout.headings) headingLevel.put(h.block, h.level);
        float[] box = null;
        int boxBlock = -1;
        for (DocLayout.Line l : layout.lines) {
            if (l.kind != DocLayout.LineKind.CODE) continue;
            if (box == null || l.block != boxBlock) {
                box = new float[]{l.y - style.codePad, l.y + l.h + style.codePad};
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
        DocStyle st = look.style(widthPx);
        return new DocPage(DocLayout.of(blocks, widthPx, st, look.measurer(m)), look, st, m);
    }

    /**
     * Lay out at {@code widthPx} with the sizes the look gives a page {@code styleWidthPx} wide (Studio's text size: a narrower
     * page with the same letters, so the words re-wrap bigger relative to the page; {@link DocLook#style} alone would shrink them).
     */
    @NonNull
    public static DocPage of(@NonNull List<Block> blocks, float widthPx, float styleWidthPx, @NonNull DocLook look,
                             @NonNull AndroidTextMeasurer m) {
        DocStyle st = look.style(styleWidthPx);
        return new DocPage(DocLayout.of(blocks, widthPx, st, look.measurer(m)), look, st, m);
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
