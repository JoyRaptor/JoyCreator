package cc.joycreator.updates;

import java.util.Collections;
import java.util.List;

/** One piece of the release notes, top to bottom. */
public final class NotesBlock {

    public enum Kind { HEADING, BULLET, PARAGRAPH, DIVIDER, PICTURE }

    public final Kind kind;
    /** 1 to 3 for a heading, otherwise 0. */
    public final int level;
    /** The words of a heading, bullet or paragraph; empty for the rest. */
    public final List<NotesSpan> spans;
    /** A file name inside {@code assets/changelog/}, for a picture only. */
    public final String picture;
    /** What the picture shows, for a picture only. */
    public final String alt;

    private NotesBlock(Kind kind, int level, List<NotesSpan> spans, String picture, String alt) {
        this.kind = kind;
        this.level = level;
        this.spans = Collections.unmodifiableList(spans);
        this.picture = picture;
        this.alt = alt;
    }

    static NotesBlock words(Kind kind, int level, List<NotesSpan> spans) {
        return new NotesBlock(kind, level, spans, null, null);
    }

    static NotesBlock divider() {
        return new NotesBlock(Kind.DIVIDER, 0, Collections.<NotesSpan>emptyList(), null, null);
    }

    static NotesBlock picture(String file, String alt) {
        return new NotesBlock(Kind.PICTURE, 0, Collections.<NotesSpan>emptyList(), file, alt);
    }

    /** The words without their styles. */
    public String text() {
        StringBuilder b = new StringBuilder();
        for (NotesSpan s : spans) b.append(s.text);
        return b.toString();
    }
}
