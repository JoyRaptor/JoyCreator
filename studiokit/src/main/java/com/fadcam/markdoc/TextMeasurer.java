package com.fadcam.markdoc;

/**
 * DOC-1a: how wide text is and how tall a line is, in one font. The Android drawer answers with a Paint; the PC tests answer with a
 * fixed fake, so layout is tested without a phone and every host lays out the same way. Pure Java.
 */
public interface TextMeasurer {

    /** Width of {@code text} in {@code font}, in px. */
    float width(String text, Font font);

    /** Height of one line of {@code font} (ascent + descent + leading), in px. */
    float lineHeight(Font font);

    /** The family a look sets for body or heading text (DOC-1 E1). Code is always {@link Font#mono}, whatever the look. */
    enum Face { SANS, SERIF, MONO }

    /** A face and size. Mono is the code face. */
    final class Font {
        public final float size;
        public final boolean bold, italic, mono;
        /** The look's family for this text (SANS unless a look says otherwise); ignored when {@link #mono}. */
        public final Face face;

        public Font(float size, boolean bold, boolean italic, boolean mono) {
            this(size, bold, italic, mono, Face.SANS);
        }

        public Font(float size, boolean bold, boolean italic, boolean mono, Face face) {
            this.size = size;
            this.bold = bold;
            this.italic = italic;
            this.mono = mono;
            this.face = face == null ? Face.SANS : face;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Font)) return false;
            Font f = (Font) o;
            return f.size == size && f.bold == bold && f.italic == italic && f.mono == mono && f.face == face;
        }

        @Override
        public int hashCode() {
            return Float.floatToIntBits(size) * 31 + (bold ? 1 : 0) + (italic ? 2 : 0) + (mono ? 4 : 0) + face.ordinal() * 8;
        }
    }
}
