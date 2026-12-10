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

    /** A face and size. Mono is the code face. */
    final class Font {
        public final float size;
        public final boolean bold, italic, mono;

        public Font(float size, boolean bold, boolean italic, boolean mono) {
            this.size = size;
            this.bold = bold;
            this.italic = italic;
            this.mono = mono;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Font)) return false;
            Font f = (Font) o;
            return f.size == size && f.bold == bold && f.italic == italic && f.mono == mono;
        }

        @Override
        public int hashCode() {
            return Float.floatToIntBits(size) * 31 + (bold ? 1 : 0) + (italic ? 2 : 0) + (mono ? 4 : 0);
        }
    }
}
