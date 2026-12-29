package cc.joycreator.log;

import java.util.ArrayList;
import java.util.List;

/** The log as rows to look at, and where words stand in them. Plain Java. */
public final class LogRows {

    private LogRows() { }

    /** A place where the looked-for words stand: which row, and from which letter. */
    public static final class Hit {
        public final int row, at;

        Hit(int row, int at) {
            this.row = row;
            this.at = at;
        }
    }

    /** The last {@code most} rows of a log, this app's or an older one's, still in HTML. */
    public static List<String> split(String html, int most) {
        List<String> out = new ArrayList<>();
        for (String l : html.split("(?i)<br\\s*/?>\\n?|</br>\\n?|\\n")) {
            if (!l.trim().isEmpty() && !l.equals(LogLine.CLEAN)) out.add(l.replaceAll("color=\"([0-9a-fA-F]{6})\"", "color=\"#$1\""));
        }
        return out.size() <= most ? out : new ArrayList<>(out.subList(out.size() - most, out.size()));
    }

    /** Every place of {@code words} in the rows as they are shown, big or small letters alike. */
    public static List<Hit> find(List<? extends CharSequence> shown, String words) {
        List<Hit> out = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) for (int at : find(shown.get(i), words)) out.add(new Hit(i, at));
        return out;
    }

    /** In the text itself, never in a small-letter copy: a letter can be longer there, and the places would not fit. */
    public static List<Integer> find(CharSequence shown, String words) {
        List<Integer> out = new ArrayList<>();
        if (words.isEmpty()) return out;
        String s = shown.toString();
        for (int at = 0; at + words.length() <= s.length(); ) {
            if (s.regionMatches(true, at, words, 0, words.length())) {
                out.add(at);
                at += words.length();
            } else at++;
        }
        return out;
    }
}