package com.fadcam.ui.about;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The text of a licence notice, read and cut into pieces for {@link LongNotice}. Tested on the PC with every notice (AboutLibrariesTest). */
final class NoticeText {
    private static final int PIECE = 1500;       // letters, or a little more: a piece ends at an empty line

    private NoticeText() { }

    static String read(InputStream from) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] some = new byte[16384];
        for (int n; (n = from.read(some)) > 0; ) all.write(some, 0, n);
        return new String(all.toByteArray(), StandardCharsets.UTF_8).replace("\r", "");
    }

    /** All of the text, in order: joined by a line break it is the same again, but for the text's own last one. */
    static List<String> pieces(String text) {
        List<String> out = new ArrayList<>();
        String t = text.endsWith("\n") ? text.substring(0, text.length() - 1) : text;
        for (int from = 0; from < t.length(); ) {
            int end = t.indexOf("\n\n", from + PIECE);
            if (end < 0) end = t.length();
            out.add(t.substring(from, end));
            from = end + 1;
        }
        return out;
    }
}
