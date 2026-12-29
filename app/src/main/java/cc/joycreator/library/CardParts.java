package cc.joycreator.library;

import androidx.annotation.NonNull;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Puts a picked style, picture or font into a card's page, always by its file's name: what the file says never becomes
 * part of the page. A card wears one of each from the library: the next one takes the last one's place. Everything else
 * in the page stays as it was written.
 */
public final class CardParts {

    private static final String MARK = "data-joy-library=";
    private static final Pattern HEAD_END = Pattern.compile("(?i)</head\\s*>");
    private static final Pattern DOCTYPE = Pattern.compile("(?is)\\A\\s*(?:<!--.*?-->\\s*)*<!doctype[^>]*>");
    private static final Pattern STAGE = Pattern.compile("(?i)<[a-z][^>]*\\sid\\s*=\\s*(?:\"stage\"|'stage'|stage(?=[\\s>]))[^>]*>");
    private static final Pattern BODY = Pattern.compile("(?i)<body\\b[^>]*>");
    /** What only talks about the page: a tag written in one of these is not a tag. */
    private static final Pattern TALK = Pattern.compile("(?is)<!--.*?-->|<script\\b.*?</script\\s*>|<style\\b.*?</style\\s*>");

    private CardParts() { }

    /** Whether the card shows something from the library, so a film must wait until it is drawn in. */
    public static boolean uses(@NonNull String html) { return html.contains(MARK); }

    /** {@code html} with {@code file} (its name beside the card) in it. */
    @NonNull
    public static String with(@NonNull String html, @NonNull LibraryItem.Kind kind, @NonNull String file) {
        String mark = MARK + "\"" + kind.name().toLowerCase(Locale.ROOT) + "\"";
        String page = html.replaceAll("<style " + mark + ">[^<]*</style>\\n?|<(?:link|img) " + mark + "[^>]*>\\n?", "");
        switch (kind) {
            case STYLE: {
                // Before the library's own pieces: a picked font was chosen on its own and must win.
                int ours = page.indexOf("<style " + MARK);
                return put(page, ours >= 0 ? ours : headEnd(page), "<link " + mark + " rel=\"stylesheet\" href=\"" + file + "\">\n");
            }
            case FONT: {
                // A name of its own for each file, or the page would go on drawing with the last one.
                String name = "joy-" + file.replaceAll("[^A-Za-z0-9]+", "-");
                return put(page, headEnd(page), "<style " + mark + ">@font-face{font-family:\"" + name + "\";src:url(\"" + file + "\")}"
                        + "body,#stage,#stage *{font-family:\"" + name + "\",sans-serif !important}</style>\n");
            }
            default: {
                // Behind the words and in front of the card's own background, wherever the card puts its layers.
                int font = page.indexOf("<style " + MARK + "\"font\"");
                String withPlace = put(page, font >= 0 ? font : headEnd(page), "<style " + mark + ">#stage{isolation:isolate}</style>\n");
                return put(withPlace, stageStart(withPlace), "<img " + mark + " alt=\"\" src=\"" + file
                        + "\" style=\"position:absolute;left:0;top:0;width:100%;height:100%;object-fit:cover;z-index:-1\">\n");
            }
        }
    }

    @NonNull
    private static String put(@NonNull String page, int at, @NonNull String what) { return page.substring(0, at) + what + page.substring(at); }

    private static int headEnd(@NonNull String page) {
        Matcher m = HEAD_END.matcher(quiet(page));
        if (m.find()) return m.start();
        Matcher first = DOCTYPE.matcher(page);
        return first.find() ? first.end() : 0;
    }

    private static int stageStart(@NonNull String page) {
        String quiet = quiet(page);
        Matcher m = STAGE.matcher(quiet);
        if (m.find()) return m.end();
        m = BODY.matcher(quiet);
        return m.find() ? m.end() : headEnd(page);
    }

    /** The page with scripts, styles and notes blanked out, every place where it was. */
    @NonNull
    private static String quiet(@NonNull String page) {
        StringBuilder b = new StringBuilder(page);
        Matcher m = TALK.matcher(page);
        while (m.find()) for (int i = m.start(); i < m.end(); i++) b.setCharAt(i, ' ');
        return b.toString();
    }
}
