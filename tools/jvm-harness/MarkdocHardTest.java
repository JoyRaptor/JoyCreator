import com.fadcam.markdoc.*;

import java.util.List;

/**
 * DOC-1 (12-24): documents that are not tidy. A very long one, broken marks, broken and very wide tables, pictures that are
 * not there. Nothing may vanish, hang, or run off the page. Pure Java.
 */
public class MarkdocHardTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what); }
    }

    static final TextMeasurer FAKE = new TextMeasurer() {
        @Override public float width(String text, Font f) { return text.length() * f.size * (f.mono ? 0.6f : (f.bold ? 0.55f : 0.5f)); }
        @Override public float lineHeight(Font f) { return f.size * 1.25f; }
    };

    static DocStyle style() {
        DocStyle s = new DocStyle();
        s.base = 20;
        s.margin = 10;
        return s;
    }

    static String kinds(List<Block> b) {
        StringBuilder k = new StringBuilder();
        for (Block x : b) k.append(x.kind).append(x.kind == Block.Kind.BULLET_ITEM || x.kind == Block.Kind.ORDERED_ITEM ? x.level + "" : "").append(' ');
        return k.toString().trim();
    }

    static String all(List<Block> b) {
        StringBuilder s = new StringBuilder();
        for (Block x : b) {
            s.append(x.text()).append('\n');
            for (String l : x.lines) s.append(l).append('\n');
            for (List<Span> c : x.header) s.append(Inline.text(c)).append(" | ");
            for (List<List<Span>> r : x.rows) for (List<Span> c : r) s.append(Inline.text(c)).append(" | ");
        }
        return s.toString();
    }

    static String repeat(String s, int n) {
        StringBuilder b = new StringBuilder(s.length() * n);
        for (int i = 0; i < n; i++) b.append(s);
        return b.toString();
    }

    /** Runs {@code r} with a small stack, as a phone's thread has; ms, or -1 when it threw, -2 when it is still at it after {@code limit}. */
    static long time(long limit, Runnable r) {
        Throwable[] threw = {null};
        Thread t = new Thread(null, r, "doc", 512 * 1024);
        t.setDaemon(true);
        t.setUncaughtExceptionHandler((x, e) -> threw[0] = e);
        long at = System.nanoTime();
        t.start();
        try { t.join(limit); } catch (InterruptedException ignored) { }
        if (t.isAlive()) return -2;
        if (threw[0] != null) { System.out.println("     threw " + threw[0].getClass().getSimpleName()); return -1; }
        return (System.nanoTime() - at) / 1_000_000;
    }

    static void quick(String what, String doc) {
        long ms = time(4000, () -> DocLayout.of(MdParser.parse(doc), 600, style(), FAKE));
        check(ms >= 0, what + ": " + (ms == -1 ? "crashed" : "still busy after 4 s"));
    }

    static void inPage(String what, String doc, float width) {
        DocLayout l = DocLayout.of(MdParser.parse(doc), width, style(), FAKE);
        float worst = 0;
        int letters = 0, runs = 0;
        for (DocLayout.Line x : l.lines) for (DocLayout.Run r : x.runs) {
            worst = Math.max(worst, r.x + FAKE.width(r.text, r.font));
            if (r.text.trim().isEmpty()) continue;
            letters += r.text.length();
            runs++;
        }
        check(worst <= width - style().margin + 0.5f, what + " stays on the page: reaches " + worst + " of " + (width - style().margin));
        check(runs == 0 || letters / (float) runs > 1.6f, what + " is not one letter to a line: " + letters + " letters in " + runs + " pieces");
    }

    static void longOnes() {
        String line = "The quick brown fox jumps over the lazy dog, and then it sits down for a while.\n";
        quick("a 2 MB script with no empty line in it", repeat(line, 25000));
        quick("a 2 MB document of paragraphs", repeat(line + "\n", 25000));
        quick("2 MB of loose stars", repeat("a *b c ", 280000));
        quick("2 MB of loose backticks", repeat("a ` b `` c ", 180000));
        quick("300 KB of open brackets", repeat("[", 300000));
        quick("300 KB of ![[ with no end", repeat("![[ a ", 50000));
        quick("300 KB of == and ~~ and %% with no end", repeat("==a ~~b %%c ", 25000) + "x");
        quick("marks inside marks inside marks", repeat("*_", 20000) + "a" + repeat("_*", 20000));
        quick("links inside links", repeat("[", 20000) + "a" + repeat("](b)", 20000));
        quick("a million > signs", repeat(">", 1000000) + " deep");
        quick("callouts inside callouts", callouts(300));
        quick("a table of 5000 rows", "| a | b | c |\n|---|---|---|\n" + repeat("| one | two words | three more words |\n", 5000));
        quick("a word of a million letters", repeat("x", 1000000));
        quick("50,000 comments never closed", repeat("<!-- a\n\n", 50000));
        quick("50,000 lines of %%", repeat("%% \n\nb\n\n", 25001));
    }

    static String callouts(int depth) {
        StringBuilder b = new StringBuilder();
        for (int d = 1; d <= depth; d++) b.append(repeat("> ", d)).append("[!note] Box ").append(d).append('\n');
        return b.toString();
    }

    static void brokenMarks() {
        List<Block> b = MdParser.parse("```just this```\n\nThe rest of the page.\n\n# And a title");
        check(kinds(b).equals("PARAGRAPH PARAGRAPH HEADING") && b.get(0).spans.get(0).code, "```words``` on one line are code, and the page goes on: " + kinds(b));
        b = MdParser.parse("<!-- to self --> Words after it.\n\nMore.");
        check(all(b).contains("Words after it.") && !all(b).contains("to self"), "words after a comment on its line stay: " + all(b).trim());
        b = MdParser.parse("Before <!-- to self --> after");
        check(!all(b).contains("self") && all(b).contains("Before") && all(b).contains("after"), "a comment inside a line is hidden: " + all(b).trim());

        List<Span> s = Inline.parse("See [Mercury](https://en.wikipedia.org/wiki/Mercury_(planet)) now");
        check(s.size() == 3 && "https://en.wikipedia.org/wiki/Mercury_(planet)".equals(s.get(1).link) && s.get(2).text.equals(" now"),
                "a link with brackets in its address is whole: " + s);
        s = Inline.parse("[a](<my notes.md>)");
        check(s.size() == 1 && "my notes.md".equals(s.get(0).link), "an address in < >: " + s);
        s = Inline.parse("[a](b \"the title\") [c](d 'e')");
        check(s.size() == 3 && "b".equals(s.get(0).link) && "d".equals(s.get(2).link), "a link's title is dropped: " + s);
        s = Inline.parse("a [b](c\nd) e");
        check(Inline.text(s).contains("d) e"), "a link that never closed on its line does not swallow the next: " + s);
        s = Inline.parse("one<br>two<br/>three<BR />four");
        check(Inline.text(s).equals("one\ntwo\nthree\nfour"), "<br> breaks the line: " + s);
        for (String odd : new String[]{"**a", "a**", "**a*", "*a**", "`a", "~~a~", "==a=", "[a", "[a]", "[a](", "[[a", "[[a]", "![", "![[]]", "<br", "%%a", "**", "* * *a", "_", "a]b", "](x)"}) {
            String t = Inline.text(Inline.parse(odd));
            String words = odd.replaceAll("[^a-z]", "");
            check(!t.isEmpty() && t.contains(words.isEmpty() ? "" : words.substring(0, 1)), "nothing vanishes from " + odd + ": '" + t + "'");
        }

        b = MdParser.parse("- one\n\t- two\n\t\t- three\n- four\n    - five\n\n1. six\n   - seven\n      1. eight");
        check(kinds(b).equals("BULLET_ITEM0 BULLET_ITEM1 BULLET_ITEM2 BULLET_ITEM0 BULLET_ITEM1 ORDERED_ITEM0 BULLET_ITEM1 ORDERED_ITEM2"),
                "a tab, three or four spaces are one step in: " + kinds(b));
        b = MdParser.parse("- a\n  - b\n    - c\n  - d\n- e");
        check(kinds(b).equals("BULLET_ITEM0 BULLET_ITEM1 BULLET_ITEM2 BULLET_ITEM1 BULLET_ITEM0"), "two spaces too, and back out: " + kinds(b));
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 12; i++) deep.append(repeat("  ", i)).append("- some words here\n");
        inPage("a list twelve deep", deep.toString(), 260);
        inPage("a quote thirty deep", repeat(">", 30) + " some words here", 260);
    }

    static void tables() {
        List<Block> b = MdParser.parse("A title with a | in it\n---\n\nWords");
        check(kinds(b).equals("HEADING PARAGRAPH"), "a line with a bar over --- is a title, not a table: " + kinds(b));
        b = MdParser.parse("| Name | Qty | Note |\n|---|---|\n| Apple | 3 | red |\n| Kiwi | 12 | green | and more |");
        check(all(b).contains("red") && all(b).contains("Name") && all(b).contains("Note"), "a table short of a dash cell keeps its words: " + all(b));
        check(all(b).contains("and more"), "a row with a cell too many keeps its words: " + all(b));
        b = MdParser.parse("| a | b |\n| 1 | 2 |\n");
        check(all(b).contains("| a | b |") && all(b).contains("| 1 | 2 |"), "a table with no dashes stays as typed: " + all(b));
        b = MdParser.parse("| a | b |\n|---|---|");
        check(kinds(b).equals("TABLE") && b.get(0).rows.isEmpty(), "a table of only a header");
        b = MdParser.parse("| a | b |\n|---|---|\n| one<br>two | [[Note\\|words]] |");
        check(Inline.text(b.get(0).rows.get(0).get(0)).equals("one\ntwo") && Inline.text(b.get(0).rows.get(0).get(1)).equals("words"), "a break and a note link in cells");

        StringBuilder head = new StringBuilder("|"), dash = new StringBuilder("|"), row = new StringBuilder("|");
        for (int i = 0; i < 12; i++) { head.append(" Column ").append(i).append(" |"); dash.append("---|"); row.append(" words here |"); }
        inPage("a table of twelve columns", head + "\n" + dash + "\n" + row, 420);
        inPage("a table with one very long word", "| a | b |\n|---|---|\n| " + repeat("abcdefghij", 12) + " | some words here |", 420);
    }

    /** What Obsidian shows inside a quote: tables, lists, titles, code and callouts, not their marks. */
    static void quotes() {
        List<Block> b = MdParser.parse("> # A title\n> words\n>\n> - one\n>   - two\n>\n> | a | b |\n> |---|---|\n> | 1 | 2 |\n>\n> ```\n> code\n> ```\n\nAfter");
        check(kinds(b).equals("HEADING QUOTE BULLET_ITEM0 BULLET_ITEM1 TABLE CODE PARAGRAPH"), "a quote holds more than words: " + kinds(b));
        DocLayout l = DocLayout.of(b, 600, style(), FAKE);
        boolean bars = true, in = true;
        for (DocLayout.Line x : l.lines) {
            if (x.block == b.size() - 1) { bars &= x.quote == 0; continue; }
            bars &= x.quote == 1;
            in &= x.x >= style().margin + style().quoteIndent - .01f;
        }
        check(bars && in, "its bar runs beside all of it, and stops with it: " + bars + " " + in);
        b = MdParser.parse("> a\n>> - b\n>> - c\n> d");
        l = DocLayout.of(b, 600, style(), FAKE);
        check(kinds(b).equals("QUOTE BULLET_ITEM0 BULLET_ITEM0 QUOTE") && l.lines.get(1).quote == 2 && l.lines.get(3).quote == 1, "a list two quotes deep: " + kinds(b));
        b = MdParser.parse("> [!note] First\n> x\n\n> said\n>> [!tip] Second\n>> y");
        check(b.size() == 5 && b.get(0).box > 0 && b.get(3).box > 0 && b.get(0).box != b.get(3).box && b.get(2).box == 0, "a callout inside a quote is a box of its own: " + kinds(b));
        l = DocLayout.of(b, 600, style(), FAKE);
        DocLayout.Line in2 = l.lines.get(l.lines.size() - 1), in1 = l.lines.get(0);
        check(in2.outside == 1 && in1.outside == 0 && in2.quote == 0 && Math.abs(in2.left - in1.left - style().quoteIndent) < .01f,
                "the quote's bar runs beside that box: " + in2.outside + " " + in2.quote + " " + in1.left + " " + in2.left);
        inPage("a table six quotes deep", ">>>>>> | one | two |\n>>>>>> |---|---|\n>>>>>> | some words | more words |", 300);
    }

    /** Letters on a phone are never a whole number wide: a word must fit the cell that was made for it. */
    static void cells() {
        int split = 0, tables = 0;
        for (int i = 0; i < 400; i++) {
            final float wide = 7.013f + i * .0237f;
            TextMeasurer odd = new TextMeasurer() {
                public float width(String t, Font f) { return t.length() * wide * f.size / 16f; }
                public float lineHeight(Font f) { return f.size * 1.2f; }
            };
            for (String t : new String[]{"| Name | Qty | Brush |\n|---|---|---|\n| Apple | 3 | Mop |",
                    "| Mon | Tue | Wed | Thu | Fri | Sat | Sun | Week | Total | Notes |\n|---|---|---|---|---|---|---|---|---|---|\n| paint | paint | rest | ink | ink | film | rest | first | seven | went well |"}) {
                tables++;
                boolean cut = false;
                for (DocLayout.Line l : DocLayout.of(MdParser.parse(t), 1017f, style(), odd).lines)
                    for (DocLayout.Run r : l.runs) cut |= !(" " + t.replace("|", " ").replace("\n", " ") + " ").contains(" " + r.text.trim() + " ");
                if (cut) split++;
            }
        }
        check(split == 0, "no short word is cut in two in a table with room: " + split + " of " + tables);
    }

    /** A phone's worker has a small stack: no page may go one step deeper for every mark. */
    static void smallStack() {
        StringBuilder q = new StringBuilder(), i = new StringBuilder(), n = new StringBuilder();
        for (int k = 0; k < 20000; k++) { q.append(k % 2 == 0 ? "> " : ">"); i.append("[*"); }
        for (int k = 1; k < 400; k++) { for (int j = 0; j < k; j++) n.append('>'); n.append(" - x\n"); }
        StringBuilder c = new StringBuilder();
        for (int k = 1; k < 1500; k++) { for (int j = 0; j < k; j++) c.append('>'); c.append(" [!note] x\n"); }
        String[] pages = {c.toString(), q + "- deep", q + "# deep\n" + q + "| a |\n", i.toString(), n.toString()};
        for (int k = 0; k < pages.length; k++) {
            final String page = pages[k];
            final Throwable[] why = {null};
            Thread t = new Thread(null, () -> {
                try { DocLayout.of(MdParser.parse(page), 600, style(), FAKE); } catch (Throwable e) { why[0] = e; }
            }, "small", 160 * 1024);
            t.start();
            try { t.join(); } catch (InterruptedException e) { why[0] = e; }
            check(why[0] == null, "a small stack is enough for deep marks " + k + ": " + why[0]);
        }
    }

    /** Every link of a line: words>address. */
    static String links(String text) {
        StringBuilder b = new StringBuilder();
        for (Span x : Inline.parse(text)) if (x.link != null) b.append(b.length() > 0 ? " " : "").append(x.text).append('>').append(x.link);
        return b.toString();
    }

    static void link(String text, String want) {
        String got = links(text);
        check(got.equals(want), "addresses in: " + text + " -> " + got);
    }

    /** A web address typed as it is. */
    static void addresses() {
        link("See https://joy.example/a?b=1&c=2#d now", "https://joy.example/a?b=1&c=2#d>https://joy.example/a?b=1&c=2#d");
        link("www.joy.example/x and HTTP://Joy.example", "www.joy.example/x>www.joy.example/x HTTP://Joy.example>HTTP://Joy.example");
        for (String end : new String[]{".", ",", "!", "?", ";", ":", "...", "\"", "'", ")", ").", "\u201d", "\u2026", "*", "**", "]"})
            link("at https://joy.example/a" + end, "https://joy.example/a>https://joy.example/a");
        link("(https://joy.example/a_(b))", "https://joy.example/a_(b)>https://joy.example/a_(b)");
        link("(see https://en.wikipedia.org/wiki/Mercury_(planet).)", "https://en.wikipedia.org/wiki/Mercury_(planet)>https://en.wikipedia.org/wiki/Mercury_(planet)");
        link("https://joy.example/snake_case_name/*x*~~y", "https://joy.example/snake_case_name/*x*~~y>https://joy.example/snake_case_name/*x*~~y");
        link("<https://joy.example/a b> <https://joy.example/a>", "https://joy.example/a>https://joy.example/a https://joy.example/a>https://joy.example/a");
        check(Inline.text(Inline.parse("a <https://joy.example/a>, b")).equals("a https://joy.example/a, b"), "the < > round an address are not shown");
        link("**https://joy.example** and *www.joy.example*", "https://joy.example>https://joy.example www.joy.example>www.joy.example");
        link("==https://joy.example/a== ~~https://joy.example/b~~", "https://joy.example/a>https://joy.example/a https://joy.example/b>https://joy.example/b");
        link("`https://joy.example` ``www.joy.example``", "");
        link("[https://joy.example/words](https://joy.example/there)", "https://joy.example/words>https://joy.example/there");
        link("[the site www.joy.example](note.md)", "the site www.joy.example>note.md");
        link("https:// http://. www. www.x https://? awww.joy.example xhttps://joy.example www..com www.-", "");
        link("\\https://joy.example", "https://joy.example>https://joy.example");
        link("file:///sdcard/a javascript:alert(1) content://a/b ftp://joy.example", "");
        String he = "\u05e9\u05dc\u05d5\u05dd";
        link(he + " https://joy.example/" + he + ", " + he, "https://joy.example/" + he + ">https://joy.example/" + he);
        link("\u898b\u3066https://joy.example/a\u3002\u305d\u3057\u3066", "https://joy.example/a>https://joy.example/a");
        link("https://joy.example/a|https://joy.example/b", "https://joy.example/a|https://joy.example/b>https://joy.example/a|https://joy.example/b");
        List<Block> b = MdParser.parse("```\nhttps://joy.example\n```\n\n- https://joy.example/a\n\n| at |\n|---|\n| www.joy.example |\n\n# https://joy.example/h");
        int n = 0;
        DocLayout l = DocLayout.of(b, 300, style(), FAKE);
        java.util.Set<String> to = new java.util.TreeSet<>();
        for (DocLayout.Line x : l.lines) for (DocLayout.Run r : x.runs) if (r.span.link != null) to.add(r.span.link);
        check(to.toString().equals("[https://joy.example/a, https://joy.example/h, www.joy.example]"), "in a list, a table and a title, not in code: " + to);
        StringBuilder many = new StringBuilder();
        for (int k = 0; k < 40000; k++) many.append("https://a.b/((((").append(k % 3 == 0 ? " " : "").append("www.");
        quick("a wall of addresses", many.toString());
    }

    static void pictures() {
        String t = Inline.text(Inline.parse("Look ![](pics/cat.png) here"));
        check(t.equals("Look pics/cat.png here"), "a picture in a line with no words shows its name: " + t);
        t = Inline.text(Inline.parse("Look ![[cat.png|300]] here"));
        check(t.equals("Look cat.png here"), "and never its size: " + t);
        t = Inline.text(Inline.parse("Look ![cat|300](cat.png) here"));
        check(t.equals("Look cat here"), "nor beside its words: " + t);
        List<Block> b = MdParser.parse("![the cat](my pictures/cat 1.png)");
        check(kinds(b).equals("PICTURE") && "my pictures/cat 1.png".equals(b.get(0).src), "a picture's name with spaces: " + kinds(b) + " " + b.get(0).src);
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 300; i++) many.append("![[missing ").append(i).append(".png]]\n\n");
        DocLayout l = DocLayout.of(MdParser.parse(many.toString()), 600, style(), FAKE, src -> null);
        check(l.lines.size() == 300, "300 missing pictures are 300 names: " + l.lines.size());
        l = DocLayout.of(MdParser.parse("![[a.png]]\n\nWords"), 600, style(), FAKE, src -> new float[]{0, 0});
        check(l.height > 0 && l.lines.size() == 2, "a picture of no size is as one that is not there");
    }

    public static void main(String[] a) {
        longOnes();
        brokenMarks();
        tables();
        quotes();
        cells();
        smallStack();
        addresses();
        pictures();
        System.out.println(fail == 0 ? "MarkdocHardTest: all " + pass + " passed" : "MarkdocHardTest: " + fail + " FAILED of " + (pass + fail));
        System.exit(fail == 0 ? 0 : 1);
    }
}
