package cc.joycreator.wiki;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * An article's main points by a plain rule, in its own words: the first sentence of the opening, then the first sentence of
 * each section in turn, then more of the opening when the sections gave too little. Sentences are taken whole and never
 * rewritten. Only an opening sentence too long for any card is cut, at a word, with "…".
 */
public final class MainPoints {

    private MainPoints() { }

    public static final int MOST = 4;
    private static final int LONGEST = 220, LONGEST_OPENING = 360;

    /** Short words with a stop after them that do not end a sentence. */
    private static final Set<String> SHORT = new HashSet<>(Arrays.asList(
            "mr", "mrs", "ms", "dr", "st", "jr", "sr", "prof", "gen", "col", "no", "vol", "vs", "ca", "cf", "etc", "al", "approx", "inc",
            "ltd", "co", "bzw", "nr", "ing", "hl", "usw", "sog", "geb", "gest", "sra", "dra", "art", "av", "ste", "mme", "др", "св", "им", "г", "гг", "в", "вв", "т", "д", "т.е", "т.н"));

    /** Sections that are about the article, not its subject. After the first of them nothing else is read. */
    private static final Set<String> BACK_MATTER = new HashSet<>(Arrays.asList(
            "see also", "references", "notes", "footnotes", "further reading", "external links", "bibliography", "sources", "gallery",
            "siehe auch", "einzelnachweise", "literatur", "weblinks", "anmerkungen", "véase también", "referencias", "notas", "bibliografía", "enlaces externos",
            "voir aussi", "notes et références", "références", "bibliographie", "liens externes", "annexes", "note", "bibliografia", "voci correlate", "altri progetti", "collegamenti esterni",
            "ver também", "referências", "ligações externas", "см. также", "примечания", "литература", "ссылки", "δείτε επίσης", "παραπομπές", "σημειώσεις", "πηγές", "εξωτερικοί σύνδεσμοι",
            "vaata ka", "viited", "kirjandus", "välislingid", "ayrıca bakınız", "kaynakça", "notlar", "dış bağlantılar", "lihat pula", "lihat juga", "referensi", "catatan", "pranala luar",
            "انظر أيضا", "انظر أيضًا", "الحواشي", "المراجع", "مراجع", "وصلات خارجية", "للقراءة الإضافية", "سرچينې", "باندنۍ تړنې", "جستارهای وابسته", "منابع", "پیوند به بیرون",
            "ראו גם", "הערות שוליים", "לקריאה נוספת", "קישורים חיצוניים", "参见", "參見", "参考文献", "參考文獻", "外部链接", "外部連結", "注释", "註釋",
            "脚注", "関連項目", "外部リンク", "注釈", "出典", "같이 보기", "각주", "외부 링크", "참고 문헌", "इन्हें भी देखें", "सन्दर्भ", "बाहरी कड़ियाँ"));

    @NonNull
    public static List<String> of(@NonNull String words) {
        List<String> opening = new ArrayList<>();
        List<String> sections = new ArrayList<>();
        boolean inOpening = true, wants = false;
        for (String raw : words.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("==") && line.endsWith("==")) {
                String name = line.replaceAll("^=+|=+$", "").trim().toLowerCase(Locale.ROOT);
                if (line.startsWith("===")) continue;   // part of the section it stands in
                if (BACK_MATTER.contains(name)) break;
                inOpening = false;
                wants = true;
                continue;
            }
            if (inOpening) {
                opening.addAll(sentences(line));
            } else if (wants) {
                List<String> s = sentences(line);
                if (!s.isEmpty() && fits(s.get(0), LONGEST)) {
                    sections.add(s.get(0));
                    wants = false;
                }
            }
        }
        List<String> out = new ArrayList<>();
        int next = 0;
        if (!opening.isEmpty()) {
            String first = opening.get(0);
            next = 1;
            out.add(WikiRead.shorten(first, LONGEST_OPENING));
        }
        for (String s : sections) if (out.size() < MOST && !out.contains(s)) out.add(s);
        // A short article has few sections: go on with its opening, before what the sections said.
        int at = Math.min(1, out.size());
        for (; next < opening.size() && out.size() < 3; next++) {
            if (fits(opening.get(next), LONGEST)) out.add(at++, opening.get(next));
        }
        return out;
    }

    /** A real sentence of a size a card can hold; a heading's "refers to:" and the bits of a list are not. */
    private static boolean fits(String s, int most) {
        int n = weight(s);
        return n >= 25 && n <= most && isEnd(s.charAt(lastMark(s)));
    }

    /** Letters, a Chinese, Japanese or Korean one counting double: it is as wide as two and says as much. */
    static int weight(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) n += wide(s.charAt(i)) ? 2 : 1;
        return n;
    }

    private static boolean wide(char c) { return c >= 0x2E80 && c <= 0xD7A3 || c >= 0xFF00 && c <= 0xFF60; }

    /** The sentences of one paragraph, exactly as written. */
    @NonNull
    static List<String> sentences(@NonNull String paragraph) {
        List<String> out = new ArrayList<>();
        int from = 0, open = 0;
        for (int i = 0; i < paragraph.length(); i++) {
            char c = paragraph.charAt(i);
            if (c == '(' || c == '\uff08') open++;
            if ((c == ')' || c == '\uff09') && open > 0) open--;
            if (!isEnd(c) || open > 0) continue;
            int end = i + 1;
            while (end < paragraph.length() && (isEnd(paragraph.charAt(end)) || "\"'\u201d\u2019\u00bb)\u300d\u300f".indexOf(paragraph.charAt(end)) >= 0)) end++;
            boolean fullWidth = c == '\u3002' || c == '\uff01' || c == '\uff1f';
            if (!fullWidth && end < paragraph.length() && !Character.isWhitespace(paragraph.charAt(end))) continue;   // 3.5, example.org
            if (c == '.' && end < paragraph.length() && !endsHere(paragraph, from, i)) continue;
            add(out, paragraph.substring(from, end));
            from = end;
            i = end - 1;
        }
        add(out, paragraph.substring(from));
        return out;
    }

    /** Is the stop at {@code dot} the end of a sentence, not of "Dr.", "A. mexicanum", "e.g." or "3. Oktober"? */
    private static boolean endsHere(String p, int from, int dot) {
        int w = dot;
        while (w > from && !Character.isWhitespace(p.charAt(w - 1)) && p.charAt(w - 1) != '(') w--;
        String word = p.substring(w, dot);
        if (word.isEmpty()) return true;
        if (word.length() == 1 && Character.isLetter(word.charAt(0))) return false;
        if (word.length() <= 2 && Character.isDigit(word.charAt(0))) return false;
        if (word.indexOf('.') >= 0 && word.length() <= 5 && !Character.isDigit(word.charAt(0))) return false;
        return !SHORT.contains(word.toLowerCase(Locale.ROOT));
    }

    private static boolean isEnd(char c) { return ".!?\u3002\uff01\uff1f\u061f\u06d4\u0964".indexOf(c) >= 0; }

    private static int lastMark(String s) {
        int i = s.length() - 1;
        while (i > 0 && "\"'\u201d\u2019\u00bb)\u300d\u300f".indexOf(s.charAt(i)) >= 0) i--;
        return i;
    }

    private static void add(List<String> out, String s) {
        // The plain text drops the sound of a name but keeps its semicolon: "The axolotl ( ; from ...".
        String t = s.trim().replaceAll("[ \u00a0]{2,}", " ").replaceAll("\\( ?[;,] ?", "(").replace(" ()", "");
        if (!t.isEmpty()) out.add(t);
    }
}
