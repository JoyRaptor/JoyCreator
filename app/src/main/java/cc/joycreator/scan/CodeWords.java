package cc.joycreator.scan;

import java.util.Locale;

/** What is made of the words in a code: the badge over them, the link they are, and how they are kept. */
public final class CodeWords {

    private CodeWords() { }

    /** "EAN_13" as people write it. */
    public static String badge(String format) { return format.replace('_', ' '); }

    /** The web page to open when the words are one and nothing else; null when not. Only the web, never another app. */
    public static String link(String words) {
        String s = words.trim();
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) <= ' ') return null;
        String low = s.toLowerCase(Locale.ROOT);
        if (low.startsWith("www.") && s.length() > 4) return "https://" + s;
        int at = low.startsWith("https://") ? 8 : low.startsWith("http://") ? 7 : 0;
        return at > 0 && s.length() > at ? s : null;
    }

    /** What the Library reads beside the picture of a scan. */
    public static String kept(String words, String format, String when) {
        StringBuilder b = new StringBuilder("{\"rawValue\":\"");
        for (int i = 0; i < words.length(); i++) {
            char c = words.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c < ' ') b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append("\",\"format\":\"").append(format).append("\",\"timestamp\":\"").append(when).append("\"}").toString();
    }
}
