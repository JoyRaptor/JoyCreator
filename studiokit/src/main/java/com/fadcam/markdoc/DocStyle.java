package com.fadcam.markdoc;

/**
 * DOC-1a: the sizes and spacing a document is laid out with, in px at the host's scale. Colours and faces belong to the drawer
 * and to the looks (slice E1 fills this from a default look or an Obsidian-style CSS subset); layout needs only sizes. Pure Java.
 */
public final class DocStyle {

    /** Body text size. */
    public float base = 32f;
    /** Heading sizes as a multiple of {@link #base}, h1 to h6. */
    public float[] heading = {2.0f, 1.6f, 1.3f, 1.15f, 1.0f, 0.9f};
    /** Code size as a multiple of {@link #base}. */
    public float code = 0.88f;
    /** Space after a block, as a multiple of {@link #base}. */
    public float blockGap = 0.6f;
    /** Extra space above a heading, as a multiple of {@link #base}. */
    public float headingGapAbove = 0.6f;
    /** Indent per list level, and the gutter a bullet or number sits in, in px. */
    public float listIndent = 44f;
    /** Indent per quote level, in px (the bar is drawn in it). */
    public float quoteIndent = 36f;
    /** Padding inside a code block and inside a table cell, in px. */
    public float codePad = 18f, cellPad = 14f;
    /** Height a rule takes, in px. */
    public float rule = 28f;
    /** Left and right page margins, in px. */
    public float margin = 24f;
    /** Families for body text and headings (DOC-1 E1 looks: Paper is serif, Typewriter mono); code stays mono. */
    public TextMeasurer.Face bodyFace = TextMeasurer.Face.SANS, headingFace = TextMeasurer.Face.SANS;
    /** Whether headings are bold (a theme may set {@code --h1-weight: normal}). */
    public boolean headingBold = true;

    /** A default style for a page {@code width} px wide (the body grows a little on wide pages). */
    public static DocStyle forWidth(float width) {
        DocStyle s = new DocStyle();
        s.base = Math.max(24f, Math.min(40f, width / 30f));
        s.margin = Math.max(16f, width * 0.04f);
        return s;
    }

    TextMeasurer.Font body(Span sp) {
        return new TextMeasurer.Font(sp != null && sp.code ? base * code : base, sp != null && sp.bold, sp != null && sp.italic,
                sp != null && sp.code, bodyFace);
    }

    TextMeasurer.Font heading(int level, Span sp) {
        float size = base * heading[Math.max(1, Math.min(6, level)) - 1];
        return new TextMeasurer.Font(sp != null && sp.code ? size * code : size, headingBold || (sp != null && sp.bold),
                sp != null && sp.italic, sp != null && sp.code, headingFace);
    }

    /** A table header cell: body size and face, bold. */
    TextMeasurer.Font tableHead(Span sp) {
        return new TextMeasurer.Font(body(sp).size, true, sp != null && sp.italic, sp != null && sp.code, bodyFace);
    }

    TextMeasurer.Font codeBlock() {
        return new TextMeasurer.Font(base * code, false, false, true);
    }
}
