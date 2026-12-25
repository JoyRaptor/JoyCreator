package cc.joycreator.wiki;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Reads Wikipedia's answers. An answer it cannot make sense of throws, and the caller says the site is in trouble. */
final class WikiRead {

    private WikiRead() { }

    /** One line of a list to choose from. */
    static final class Hit {
        @NonNull final String title, about;
        final boolean manyMeanings;

        Hit(@NonNull String title, @NonNull String about, boolean manyMeanings) {
            this.title = title;
            this.about = about;
            this.manyMeanings = manyMeanings;
        }
    }

    /** An article as it came: its words, and the name of its picture (null: none that is free). */
    static final class Page {
        boolean missing, manyMeanings, rightToLeft;
        String title = "", words = "", licence = "", licenceUrl = "";
        long revision;
        @Nullable String picture;
    }

    @NonNull
    static List<Hit> hits(@NonNull byte[] body) {
        List<JsonObject> pages = pages(root(body));
        // The answer is in order of age; "index" is the order of the search.
        Collections.sort(pages, (a, b) -> Integer.compare(a.get("index").getAsInt(), b.get("index").getAsInt()));
        List<Hit> out = new ArrayList<>();
        for (JsonObject p : pages) out.add(new Hit(str(p, "title"), str(p, "description"), isMeanings(p)));
        return out;
    }

    @NonNull
    static Page page(@NonNull byte[] body) {
        JsonObject root = root(body);
        JsonObject p = pages(root).get(0);
        Page out = new Page();
        out.title = str(p, "title");
        out.missing = p.has("missing") || p.has("invalid");
        if (out.missing) return out;
        out.manyMeanings = isMeanings(p);
        out.rightToLeft = "rtl".equals(str(p, "pagelanguagedir"));
        out.words = str(p, "extract");
        out.revision = p.get("lastrevid").getAsLong();
        out.picture = p.has("pageimage") ? str(p, "pageimage") : null;
        JsonObject rights = root.getAsJsonObject("query").getAsJsonObject("rightsinfo");
        out.licenceUrl = shortAddress(str(rights, "url"));
        out.licence = shortLicence(out.licenceUrl);
        return out;
    }

    /** What a page of several meanings leads to, in the order that page names them, each with its own line from it. */
    @NonNull
    static List<Hit> meanings(@NonNull byte[] body, @NonNull String words) {
        JsonObject root = root(body);
        Map<String, List<String>> alsoCalled = new HashMap<>();
        JsonObject query = root.getAsJsonObject("query");
        if (query != null && query.has("redirects")) {
            for (JsonElement e : query.getAsJsonArray("redirects")) {
                String to = str(e.getAsJsonObject(), "to");
                if (!alsoCalled.containsKey(to)) alsoCalled.put(to, new ArrayList<>());
                alsoCalled.get(to).add(str(e.getAsJsonObject(), "from"));
            }
        }
        String[] lines = words.split("\n");
        final Map<Hit, Integer> place = new HashMap<>();
        List<Hit> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonObject p : pages(root)) {
            String title = str(p, "title");
            if (p.has("missing") || !seen.add(title)) continue;
            List<String> names = new ArrayList<>();
            names.add(title);
            if (alsoCalled.containsKey(title)) names.addAll(alsoCalled.get(title));
            int at = Integer.MAX_VALUE;
            String about = "";
            for (int i = 0; i < lines.length && at == Integer.MAX_VALUE; i++) {
                for (String n : names) {
                    if (!lines[i].startsWith(n)) continue;
                    String rest = lines[i].substring(n.length());
                    if (!rest.isEmpty() && Character.isLetterOrDigit(rest.charAt(0))) continue;
                    if (rest.startsWith(" (") && !n.endsWith(")")) continue;   // "Mercury (planet)" is not "Mercury"
                    at = i;
                    about = rest.replaceFirst("^[\\s,،、:\u2013\u2014-]+", "").trim();
                    break;
                }
            }
            Hit h = new Hit(title, about, false);
            place.put(h, at);
            out.add(h);
        }
        Collections.sort(out, (a, b) -> Integer.compare(place.get(a), place.get(b)));
        return out;
    }

    @Nullable
    static WikiPicture picture(@NonNull byte[] body) {
        List<JsonObject> pages = pages(root(body));
        return pages.isEmpty() ? null : WikiPicture.read(pages.get(0));
    }

    /** "CC BY-SA 4.0" from the licence's own address, which is the same in every language; "" for any other licence. */
    @NonNull
    static String shortLicence(@NonNull String address) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("creativecommons\\.org/licenses/(by|by-sa)/([0-9.]+)").matcher(address);
        return m.matches() ? "CC " + m.group(1).toUpperCase(java.util.Locale.ROOT) + " " + m.group(2) : "";
    }

    /** As a person can read and type it from a film: no "https://", no "/deed.en", nothing after "?utm". */
    @NonNull
    static String shortAddress(@NonNull String url) {
        return url.trim().replaceFirst("^(https?:)?//", "").replaceFirst("[?&]utm_.*$", "")
                .replaceFirst("/(deed|legalcode)(\\.[A-Za-z-]+)?$", "").replaceFirst("/$", "");
    }

    /** The words of a piece of HTML. */
    @NonNull
    static String plain(@NonNull String html) {
        String s = html.replaceAll("(?is)<(style|script)[^>]*>.*?</\\1>", " ").replaceAll("(?s)<[^>]*>", "");
        s = s.replace("&nbsp;", " ").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("&#(x?)([0-9A-Fa-f]{1,6});").matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String c = "";
            try {
                c = new String(Character.toChars(Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16)));
            } catch (IllegalArgumentException ignored) { }
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(c));
        }
        m.appendTail(out);
        return out.toString().replace("&amp;", "&").replaceAll("[\\s\u00a0]+", " ").trim();
    }

    /** Whole words up to about {@code most} letters, with "…" when something was left out. */
    @NonNull
    static String shorten(@NonNull String s, int most) {
        if (s.codePointCount(0, s.length()) <= most) return s;
        int room = s.offsetByCodePoints(0, most - 1);
        BreakIterator at = BreakIterator.getLineInstance(Locale.ROOT);   // also for languages written without spaces
        at.setText(s);
        int end = at.isBoundary(room) ? room : at.preceding(room);
        if (end <= room / 2) end = at.following(room);   // a very long word is kept whole
        if (end == s.length()) return s;
        if (end > 2 * room) end = room;
        return s.substring(0, end).trim() + "\u2026";
    }

    private static boolean isMeanings(JsonObject page) {
        return page.has("pageprops") && page.getAsJsonObject("pageprops").has("disambiguation");
    }

    private static JsonObject root(byte[] body) {
        JsonObject o = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
        if (o.has("error")) throw new IllegalStateException("the site answered with an error");
        return o;
    }

    /** Nothing found is an answer without a "query" at all. */
    private static List<JsonObject> pages(JsonObject root) {
        List<JsonObject> out = new ArrayList<>();
        if (!root.has("query") || !root.getAsJsonObject("query").has("pages")) return out;
        JsonArray a = root.getAsJsonObject("query").getAsJsonArray("pages");
        for (JsonElement e : a) out.add(e.getAsJsonObject());
        return out;
    }

    private static String str(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }
}
