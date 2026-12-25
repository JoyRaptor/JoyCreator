package cc.joycreator.log;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** One entry of the debug log as it stands in the file: every line of it a coloured line of HTML. Plain Java. */
public final class LogLine {

    /** What an entry is, the colour it has and the word for it. */
    public enum Kind {
        DEBUG("34495e", "INFO"), INFO("2c3e50", "INFO"), VERBOSE("7f8c8d", "VERBOSE"), WARN("f1c40f", "WARNING"), ERROR("e74c3c", "ERROR"),
        NOTE("8e44ad", "INFO");

        final String colour, word;

        Kind(String colour, String word) {
            this.colour = colour;
            this.word = word;
        }
    }

    /** The first line of every log this app writes: a file without it was made by an older one and is cleaned first. */
    static final String CLEAN = "<!-- joy log 2 -->";
    static final String END = "<br>\n";

    private LogLine() { }

    /** An entry whose words are already clean ({@link Scrub}); each of its lines ends in a break. */
    static String of(Kind kind, long when, String tag, String words) {
        StringBuilder out = new StringBuilder();
        String head = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(when)) + " " + kind.word + ": [" + tag + "] ";
        for (String l : words.split("\n")) {
            out.append("<font color=\"#").append(kind.colour).append("\">").append(escape(head + l)).append("</font>").append(END);
            head = "";
        }
        return out.toString();
    }

    /** Letters that mean something in HTML shown as themselves, and the space a line begins with kept. */
    static String escape(String s) {
        StringBuilder out = new StringBuilder(s.length() + 16);
        boolean start = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (start && c == '\t') out.append("&#160;&#160;&#160;&#160;");
            else if (start && c == ' ') out.append("&#160;");
            else {
                start = false;
                if (c == '<') out.append("&lt;");
                else if (c == '>') out.append("&gt;");
                else if (c == '&') out.append("&amp;");
                else out.append(c < ' ' ? ' ' : c);
            }
        }
        return out.toString();
    }

    static int count(String html) {
        int n = 0;
        for (int at = html.indexOf(END); at >= 0; at = html.indexOf(END, at + END.length())) n++;
        return n;
    }

    /** The last {@code most} lines of a log, and no more letters than {@code letters}. */
    static String last(String html, int most, int letters) {
        if (html.startsWith(CLEAN)) html = html.substring(CLEAN.length()).trim() + "\n";
        int from = html.length();
        for (int n = 0; n < most && from > 0; n++) {
            int before = html.lastIndexOf(END, from - END.length() - 1), start = before < 0 ? 0 : before + END.length();
            if (html.length() - start > letters) break;
            from = start;
        }
        return html.substring(from);
    }
}