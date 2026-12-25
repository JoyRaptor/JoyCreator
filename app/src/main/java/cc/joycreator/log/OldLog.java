package cc.joycreator.log;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A log written before this app cleaned its lines, cleaned: each line read apart, scrubbed and put together again. Plain Java. */
final class OldLog {

    private static final Pattern LINE = Pattern.compile(
            "(?s)<font color=\"#?([0-9a-fA-F]{6})\">(\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d) ([A-Z]+): \\[([^\\]]*)\\](.*?)</font>\\s*(?:<br\\s*/?>|</br>|$)");

    private OldLog() { }

    static String cleaned(String html) {
        StringBuilder out = new StringBuilder();
        Matcher m = LINE.matcher(html);
        while (m.find()) {
            String words = Scrub.message(m.group(4), m.group(5).replace("\\n", "\n").trim());
            StringBuilder one = new StringBuilder();
            String head = m.group(2) + " " + m.group(3) + ": [" + m.group(4) + "] ";
            for (String l : words.split("\n")) {
                one.append("<font color=\"#").append(m.group(1)).append("\">").append(LogLine.escape(head + l)).append("</font>").append(LogLine.END);
                head = "";
            }
            out.append(one);
        }
        return out.toString();
    }
}