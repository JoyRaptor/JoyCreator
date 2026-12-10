package com.fadcam.markdoc;

/**
 * DOC-1 E1: how a document looks: its colours (the drawer's) and its faces and proportions (laid onto a {@link DocStyle}
 * for a page width). A look never holds a px size, so the same look reads the same on a phone, a tablet and a 4K export.
 * The shipped looks are in {@link DocLooks}; a user's Obsidian theme file becomes one through {@link DocCss}. Pure Java.
 */
public final class DocLook {

    public final String id, name;

    // colours, ARGB
    public int background = 0xFF101114, text = 0xFFE8E8EA, heading = 0xFFFFFFFF, link = 0xFF5CD6FF, muted = 0xFF9A9AA2;
    public int codeText = 0xFFE8E8EA, codeBg = 0xFF1E2026, quoteBar = 0xFF5CD6FF, quoteText = 0xFFC4C4CA;
    public int rule = 0xFF3A3B42, tableLine = 0xFF3A3B42, tableHeaderBg = 0xFF1A1B20, checkbox = 0xFF9A9AA2, checkboxOn = 0xFF5CD6FF;

    // faces and proportions
    public TextMeasurer.Face bodyFace = TextMeasurer.Face.SANS, headingFace = TextMeasurer.Face.SANS;
    public boolean headingBold = true;
    /** Body size against {@link DocStyle#forWidth}'s (a theme's 16 px body is 1). */
    public float bodyScale = 1f;
    /** h1..h6 as multiples of the body size. */
    public float[] headingScale = {2.0f, 1.6f, 1.3f, 1.15f, 1.0f, 0.9f};
    public float code = 0.88f;
    /** Line height as a multiple of the font's own (ascent + descent). */
    public float lineSpacing = 1.35f;
    /** Space after a block, in body sizes. */
    public float blockGap = 0.75f;
    /** Page margins against {@link DocStyle#forWidth}'s. */
    public float marginScale = 1f;

    public DocLook(String id, String name) {
        this.id = id;
        this.name = name;
    }

    /** A copy under a new id and name (a theme file starts from the look it is read over). */
    public DocLook copy(String id, String name) {
        DocLook l = new DocLook(id, name);
        l.background = background; l.text = text; l.heading = heading; l.link = link; l.muted = muted;
        l.codeText = codeText; l.codeBg = codeBg; l.quoteBar = quoteBar; l.quoteText = quoteText;
        l.rule = rule; l.tableLine = tableLine; l.tableHeaderBg = tableHeaderBg; l.checkbox = checkbox; l.checkboxOn = checkboxOn;
        l.bodyFace = bodyFace; l.headingFace = headingFace; l.headingBold = headingBold; l.bodyScale = bodyScale;
        l.headingScale = headingScale.clone(); l.code = code; l.lineSpacing = lineSpacing; l.blockGap = blockGap; l.marginScale = marginScale;
        return l;
    }

    /** The sizes for a page {@code width} px wide in this look: indents and paddings grow with the body. */
    public DocStyle style(float width) {
        DocStyle s = DocStyle.forWidth(width);
        float k0 = s.base;
        s.base = k0 * bodyScale;
        float k = s.base / 32f;                                                          // DocStyle's spacings are drawn for a 32 px body
        s.heading = headingScale.clone();
        s.code = code;
        s.blockGap = blockGap;
        s.listIndent *= k;
        s.quoteIndent *= k;
        s.codePad *= k;
        s.cellPad *= k;
        s.rule *= k;
        s.margin *= marginScale;
        s.bodyFace = bodyFace;
        s.headingFace = headingFace;
        s.headingBold = headingBold;
        return s;
    }

    /** The host's measurer with this look's line spacing (layout reads line heights only through it). */
    public TextMeasurer measurer(final TextMeasurer m) {
        if (Math.abs(lineSpacing - 1f) < 1e-4f) return m;
        final float k = lineSpacing;
        return new TextMeasurer() {
            @Override public float width(String text, Font font) { return m.width(text, font); }
            @Override public float lineHeight(Font font) { return m.lineHeight(font) * k; }
        };
    }
}
