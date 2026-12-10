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

    public Span(String text, boolean bold, boolean italic, boolean code, boolean strike, String link, boolean image) {
        this.text = text;
        this.bold = bold;
        this.italic = italic;
        this.code = code;
        this.strike = strike;
        this.link = link;
        this.image = image;
    }

    public static Span plain(String text) {
        return new Span(text, false, false, false, false, null, false);
    }

    /** True when both spans would draw the same way (so they can be joined). */
    boolean sameMarks(Span o) {
        return bold == o.bold && italic == o.italic && code == o.code && strike == o.strike && image == o.image
                && (link == null ? o.link == null : link.equals(o.link));
    }

    @Override
    public String toString() {
        StringBuilder b = new StringBuilder();
        if (bold) b.append('B');
        if (italic) b.append('I');
        if (code) b.append('C');
        if (strike) b.append('S');
        if (image) b.append("img");
        if (link != null) b.append('@').append(link);
        return (b.length() == 0 ? "" : b + ":") + text;
    }
}
