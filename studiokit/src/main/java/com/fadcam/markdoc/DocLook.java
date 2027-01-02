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

    /** A soft edge round every letter, for words that stand on a moving picture; 0 = none. Set by the host, not by a look. */
    public int halo = 0;

    /** Behind ==marked== words; see-through, so it sits on any page. */
    public int mark = 0x66FFD54A;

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
        l.mark = mark;
        l.halo = halo;
        l.bodyFace = bodyFace; l.headingFace = headingFace; l.headingBold = headingBold; l.bodyScale = bodyScale;
        l.headingScale = headingScale.clone(); l.code = code; l.lineSpacing = lineSpacing; l.blockGap = blockGap; l.marginScale = marginScale;
        return l;
    }

    /** True when letters are dark on a light page. */
    public boolean light() {
        return luminance(text) < 0.4f;
    }

    /** How bright a colour is, 0 black to 1 white (the measure contrast is told by). */
    public static float luminance(int argb) {
        return 0.2126f * linear(argb >> 16 & 255) + 0.7152f * linear(argb >> 8 & 255) + 0.0722f * linear(argb & 255);
    }

    private static float linear(int c) {
        float v = c / 255f;
        return v <= 0.04045f ? v / 12.92f : (float) Math.pow((v + 0.055f) / 1.055f, 2.4f);
    }

    /** How well two brightnesses tell apart, 1 (not at all) to 21. */
    public static float contrast(float a, float b) {
        return (Math.max(a, b) + 0.05f) / (Math.min(a, b) + 0.05f);
    }

    /** A callout's colour by its Obsidian type; words and bar wear it, its box a breath of it. */
    public int calloutColour(String type) {
        int c;
        switch (type == null ? "" : type) {
            case "tip": case "hint": case "important": case "abstract": case "summary": case "tldr": c = 0x22B8C8; break;
            case "success": case "check": case "done": c = 0x3DB56A; break;
            case "question": case "help": case "faq": case "warning": case "caution": case "attention": c = 0xF0A020; break;
            case "failure": case "fail": case "missing": case "danger": case "error": case "bug": c = 0xF0555A; break;
            case "example": c = 0x9A7BFF; break;
            case "quote": case "cite": c = 0x9A9AA2; break;
            default: c = 0x5B9DFF; break;
        }
        return 0xFF000000 | (light() ? mix(c, 0x000000, 0.42f) : c);
    }

    /** {@code a} with {@code k} of {@code b} in it (colours without alpha). */
    static int mix(int a, int b, float k) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return out;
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
