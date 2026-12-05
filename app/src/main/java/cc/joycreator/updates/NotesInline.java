package cc.joycreator.updates;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The styles inside one line: {@code **bold**} and {@code [text](http...)} links. */
final class NotesInline {

    // The address may hold one level of brackets, as wiki addresses do.
    private static final Pattern LINK = Pattern.compile(
            "\\[([^\\[\\]]*)\\]\\(((?i:https?)://(?:[^\\s()]++|\\([^\\s()]*+\\))++)\\)");
    private static final String STARS = "**";

    private NotesInline() { }

    static List<NotesSpan> parse(String line) {
        List<Piece> pieces = new ArrayList<>();
        Matcher link = LINK.matcher(line);
        int from = 0;
        while (link.find()) {
            split(pieces, line.substring(from, link.start()), null);
            split(pieces, link.group(1), link.group(2));
            from = link.end();
        }
        split(pieces, line.substring(from), null);

        // An unpaired ** is just two stars.
        int marks = 0;
        Piece lastMark = null;
        for (Piece p : pieces) {
            if (p.mark) { marks++; lastMark = p; }
        }
        if (marks % 2 == 1) lastMark.mark = false;

        List<NotesSpan> spans = new ArrayList<>();
        StringBuilder run = new StringBuilder();
        boolean bold = false;
        String url = null;
        for (Piece p : pieces) {
            if (p.mark || !same(url, p.url)) {
                flush(spans, run, bold, url);
                url = p.url;
            }
            if (p.mark) bold = !bold;
            else run.append(p.text);
        }
        flush(spans, run, bold, url);
        return spans;
    }

    private static void split(List<Piece> into, String text, String url) {
        int from = 0;
        int at;
        while ((at = text.indexOf(STARS, from)) >= 0) {
            if (at > from) into.add(new Piece(text.substring(from, at), url, false));
            into.add(new Piece(STARS, url, true));
            from = at + STARS.length();
        }
        if (from < text.length()) into.add(new Piece(text.substring(from), url, false));
    }

    private static void flush(List<NotesSpan> spans, StringBuilder run, boolean bold, String url) {
        if (run.length() == 0) return;
        spans.add(new NotesSpan(run.toString(), bold, url));
        run.setLength(0);
    }

    private static boolean same(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static final class Piece {
        final String text;
        final String url;
        boolean mark;

        Piece(String text, String url, boolean mark) {
            this.text = text;
            this.url = url;
            this.mark = mark;
        }
    }
}
