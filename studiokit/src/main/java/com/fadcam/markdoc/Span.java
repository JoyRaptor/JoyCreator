package com.fadcam.markdoc;

/**
 * DOC-1a: a run of inline text with one set of marks. Bold, italic, code and strike are flags; a link or image carries its
 * target (shown, never followed by the engine). Pure Java.
 */
public final class Span {

    public final String text;
    public final boolean bold, italic, code, strike;
    /** A link's target, or null. */
    public final String link;
    /** True when this span stands for an image reference: {@link #text} is its alt text, {@link #link} its source. */
    public final boolean image;
    /** ==marked== words (Obsidian's highlight). */
    public final boolean mark;

    public Span(String text, boolean bold, boolean italic, boolean code, boolean strike, String link, boolean image) {
        this(text, bold, italic, code, strike, link, image, false);
    }

    public Span(String text, boolean bold, boolean italic, boolean code, boolean strike, String link, boolean image, boolean mark) {
        this.text = text;
        this.bold = bold;
        this.italic = italic;
        this.code = code;
        this.strike = strike;
        this.link = link;
        this.image = image;
        this.mark = mark;
    }

    public static Span plain(String text) {
        return new Span(text, false, false, false, false, null, false);
    }

    /** True when both spans would draw the same way (so they can be joined). */
    boolean sameMarks(Span o) {
        return bold == o.bold && italic == o.italic && code == o.code && strike == o.strike && image == o.image && mark == o.mark
                && (link == null ? o.link == null : link.equals(o.link));
    }

    @Override
    public String toString() {
        StringBuilder b = new StringBuilder();
        if (bold) b.append('B');
        if (italic) b.append('I');
        if (code) b.append('C');
        if (strike) b.append('S');
        if (mark) b.append('M');
        if (image) b.append("img");
        if (link != null) b.append('@').append(link);
        return (b.length() == 0 ? "" : b + ":") + text;
    }
}
