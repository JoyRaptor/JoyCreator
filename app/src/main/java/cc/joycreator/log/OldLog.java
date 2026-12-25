package cc.joycreator.log;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A log written before this app cleaned its lines, cleaned: each entry read apart, as the plain words it was made from, scrubbed and put
 * together again. What cannot be read as an entry is not kept. Plain Java.
 */
final class OldLog {

    /** How an entry begins. Its end is where the next one begins: a broken file may have no other. */
    private static final Pattern HEAD = Pattern.compile("<font color=\"#?([0-9a-fA-F]{6})\">"
            + "(\\p{Nd}{4}-\\p{Nd}\\p{Nd}-\\p{Nd}\\p{Nd} \\p{Nd}\\p{Nd}:\\p{Nd}\\p{Nd}:\\p{Nd}\\p{Nd}) ([A-Z]{1,10}): \\[([^\\]<\\n]{0,80})\\]");
    /** Older versions wrote their colours without the sign; a message cannot hold this, its "<" is written another way. */
    private static final Pattern THEIRS = Pattern.compile("<font color=\"[0-9a-fA-F]{6}\"");
    private static final int LONGEST = 40_000;

    private OldLog() { }

    /** Whether an older version wrote in this log, after us perhaps. */
    static boolean in(String html) { return THEIRS.matcher(html).find(); }

    /** The last {@code most} entries. */
    static String cleaned(String html, int most) {
        List<int[]> at = new ArrayList<>();
        Matcher m = HEAD.matcher(html);
        while (m.find()) at.add(new int[]{m.start(), m.end()});
        StringBuilder out = new StringBuilder();
        for (int i = Math.max(0, at.size() - most); i < at.size(); i++) {
            int from = at.get(i)[1], end = i + 1 < at.size() ? at.get(i + 1)[0] : html.length();
            if (!m.find(at.get(i)[0])) continue;
            String colour = m.group(1), tag = m.group(4), head = m.group(2) + " " + m.group(3) + ": [" + tag + "] ";
            // an entry of several lines is one piece in an old log, and a piece for each line in ours
            boolean first = true;
            for (String piece : html.substring(from, Math.min(end, from + LONGEST)).split("</font>")) {
                String words = plain(piece);
                if (!first && words.trim().isEmpty()) continue;
                for (String l : Scrub.message(tag, words).split("\n")) {
                    out.append("<font color=\"#").append(colour).append("\">").append(LogLine.escape(head + l)).append("</font>").append(LogLine.END);
                    head = "";
                }
                first = false;
            }
        }
        return out.toString();
    }

    /** The words as they were before they were HTML. */
    private static String plain(String html) {
        return html.replaceAll("(?i)</?br\\s*/?>\\n?", "\n").replaceAll("(?i)<font color=\"[^\"<>]{0,40}\">", "")
                .replaceAll("&#160;|&nbsp;|\u00a0", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
                .replace("\\n", "\n");
    }
}