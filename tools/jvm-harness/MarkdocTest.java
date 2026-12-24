import com.fadcam.markdoc.Block;
import com.fadcam.markdoc.DocHit;
import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.DocScroll;
import com.fadcam.markdoc.DocStyle;
import com.fadcam.markdoc.Inline;
import com.fadcam.markdoc.MdParser;
import com.fadcam.markdoc.Span;
import com.fadcam.markdoc.TextMeasurer;

import java.util.List;

/**
 * DOC-1a: the Markdown engine on the PC. Parse (headings, paragraphs, breaks, emphasis, code, links, images, nested lists,
 * task boxes, GFM tables with alignment and escaped pipes, fences, quotes, rules, plain .txt), layout through a fixed fake
 * measurer (wrap, long words, kept breaks, table column widths and wrapping cells, heights stable), and the scroll math
 * (progress both ways, jump to heading, line under a y, by lines, the visible window). Bad input never throws.
 */
public class MarkdocTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what); }
    }

    /** Fixed fake: every character is half the font size wide (mono 0.6, bold +10%); a line is 1.25 x the size. */
    static final TextMeasurer FAKE = new TextMeasurer() {
        @Override public float width(String text, Font f) {
            float k = f.mono ? 0.6f : (f.bold ? 0.55f : 0.5f);
            return text.length() * f.size * k;
        }
        @Override public float lineHeight(Font f) { return f.size * 1.25f; }
    };

    static String spans(List<Span> s) {
        StringBuilder b = new StringBuilder();
        for (Span x : s) b.append('[').append(x).append(']');
        return b.toString();
    }

    static DocStyle style() {
        DocStyle s = new DocStyle();
        s.base = 20;
        s.margin = 10;
        return s;
    }

    /** 12-23: what the owner's Obsidian notes hold, and Hebrew in its own order. */
    private static void obsidian(DocStyle st) {
        check(spans(Inline.parse("see [[Genesis 1|the first page]] and [[Notes#Light]]")).contains("the first page"),
                "note links show their words: " + spans(Inline.parse("see [[Genesis 1|the first page]] and [[Notes#Light]]")));
        String shown = Inline.text(Inline.parse("see [[Genesis 1|the first page]] and [[Notes#Light]]"));
        check(!shown.contains("[[") && !shown.contains("]]") && !shown.contains("|"), "no link signs left over: " + shown);
        boolean mark = false;
        for (Span s : Inline.parse("a ==marked **bold**== b")) if (s.mark && s.text.contains("marked")) mark = true;
        check(mark && Inline.text(Inline.parse("a ==marked **bold**== b")).equals("a marked bold b"), "marked words");
        check(Inline.text(Inline.parse("a %%hidden%% b, 5 == 5, [[ ]] and 10% off")).equals("a  b, 5 == 5, [[ ]] and 10% off"),
                "hidden notes go; loose signs stay: " + Inline.text(Inline.parse("a %%hidden%% b, 5 == 5, [[ ]] and 10% off")));
        List<Block> b = MdParser.parse("---\ntags: [talk]\ndate: 2026\n---\n# T\n\n![[boat.png|300]]\n\n![a *boat*](Pictures/b.jpg)\n\n"
                + "> [!note]- Before you film\n> Slow **down**.\n> - a\n> - b\n\n> [!tip]\n> x\n\n%%\nhidden\n%%\nend");
        StringBuilder k = new StringBuilder();
        for (Block x : b) k.append(x.kind.name(), 0, 2).append(x.box > 0 ? "+" : "").append(' ');
        check(k.toString().trim().equals("HE PI PI PA+ PA+ BU+ BU+ PA+ PA+ PA"), "properties go, pictures and callouts are blocks: " + k);
        check(b.get(3).box == b.get(6).box && b.get(7).box != b.get(6).box, "each callout is a box of its own");
        check(b.get(1).src.equals("boat.png") && b.get(1).askedWidth == 300 && b.get(2).src.equals("Pictures/b.jpg"), "picture sources and size");
        check(b.get(3).calloutTitle && b.get(3).text().equals("Before you film") && b.get(3).callout.equals("note")
                && b.get(7).text().equals("Tip") && !b.get(4).calloutTitle, "a callout's title, or its type's name");
        check(MdParser.parse("---\n\nWords\n\n---").size() == 3, "a rule at the top is not properties");

        DocLayout l = DocLayout.of(b, 600, st, FAKE, src -> src.equals("boat.png") ? new float[]{900, 500} : null);
        DocLayout.Line pic = null, title = null;
        for (DocLayout.Line x : l.lines) { if (x.kind == DocLayout.LineKind.PICTURE) pic = x; if (x.calloutTitle && title == null) title = x; }
        check(pic != null && Math.abs(pic.h / pic.w - 500f / 900f) < 1e-3 && pic.x >= pic.left - .01f && pic.x + pic.w <= pic.right + .01f,
                "a picture keeps its shape inside the page");
        boolean alt = false;
        for (DocLayout.Line x : l.lines) for (DocLayout.Run r : x.runs) if (r.text.contains("boat")) alt = true;
        check(alt, "a picture that is not there shows its words");
        check(title != null && title.left > st.margin && title.right < 600 - st.margin, "a callout's words stand inside its box");

        // three Hebrew words in an English line run right to left; the English around them stays
        String he = "\u05d1\u05e8\u05d0 \u05d0\u05dc \u05d0\u05d5\u05e8";
        DocLayout mixed = DocLayout.of(MdParser.parse("say " + he + ", now"), 900, st, FAKE);
        DocLayout.Run first = null, last = null, say = null, now = null;
        StringBuilder order = new StringBuilder();
        for (DocLayout.Run x : mixed.lines.get(0).runs) {
            order.append(x.text);
            if (x.text.contains("\u05d1\u05e8\u05d0")) first = x;
            if (x.text.contains("\u05d0\u05d5\u05e8")) last = x;
            if (x.text.contains("say")) say = x;
            if (x.text.contains("now")) now = x;
        }
        check(first != null && last != null && first.rtl && say != null && now != null && say.x < last.x && last.x < first.x && first.x < now.x,
                "Hebrew words in an English line run right to left");
        check(order.toString().equals("say " + he + ", now"), "the runs stay in reading order (the ticker reads them): " + order);
        DocLayout all = DocLayout.of(MdParser.parse(he), 900, st, FAKE);
        DocLayout.Run a = all.lines.get(0).runs.get(0);
        check(Math.abs(a.x + FAKE.width(a.text, a.font) - (900 - st.margin)) < .01f, "a Hebrew paragraph begins at the right edge");

        // a Hebrew list and a Hebrew quote begin at the right, their marks with them
        DocLayout rl = DocLayout.of(MdParser.parse("- " + he + "\n  - " + he + "\n\n3. " + he + "\n\n> " + he + "\n\n- one\n\n> two"), 900, st, FAKE);
        float page0 = 900 - st.margin;
        float[] ends = {page0 - st.listIndent, page0 - 2 * st.listIndent, page0 - st.listIndent, page0 - st.quoteIndent};
        for (int i = 0; i < ends.length; i++) {
            DocLayout.Line hl = rl.lines.get(i);
            DocLayout.Run r0 = hl.runs.get(0);
            check(hl.rtl && hl.end == ends[i] && Math.abs(r0.x + FAKE.width(r0.text, r0.font) - ends[i]) < .01f, "Hebrew line " + i + " begins inside its mark: " + hl.end);
        }
        check("•".equals(rl.lines.get(0).marker) && ".3".equals(rl.lines.get(2).marker), "a Hebrew list's number has its dot after it: " + rl.lines.get(2).marker);
        check(!rl.lines.get(4).rtl && rl.lines.get(4).x == st.margin + st.listIndent && rl.lines.get(5).x == st.margin + st.quoteIndent, "English ones stay at the left");

        // a finger on a link
        DocLayout li = DocLayout.of(MdParser.parse("See [[Genesis 1|the first page]] and [this](https://x.y).\n\n" + he + " [[" + he + "]]\n\n![[boat.png]]"),
                600, st, FAKE);
        DocLayout.Line top = li.lines.get(0), heb = li.lines.get(1);
        DocLayout.Run see = null, page = null, web = null, hebLink = null;
        for (DocLayout.Run x : top.runs) {
            if (x.text.equals("See")) see = x;
            if (x.text.equals("page")) page = x;
            if (x.text.equals("this")) web = x;
        }
        for (DocLayout.Run x : heb.runs) if (x.span.link != null) hebLink = x;
        check(see != null && page != null && web != null && hebLink != null, "the links are laid out");
        check(at(li, page, top, 1).equals("Genesis 1") && at(li, web, top, 1).equals("https://x.y"), "a finger on a link's words is on that link");
        check(DocHit.linkAt(li, FAKE, see.x + 1, top.y + 1, 0) == null, "a finger on other words is on none");
        check("Genesis 1".equals(DocHit.linkAt(li, FAKE, page.x + 2, top.y - 6, 8)), "a finger just above it still finds it");
        check(DocHit.linkAt(li, FAKE, page.x + 2, top.y - 20, 8) == null, "but not one far off");
        check(at(li, hebLink, heb, 3).equals(he), "a Hebrew link is where its words stand");
        check(DocHit.linkAt(li, FAKE, st.margin + 2, li.lines.get(2).y + 1, 0) == null, "a missing picture's words are no link");
        java.util.List<DocHit.Link> named = DocHit.links(li, FAKE);
        check(named.size() == 3 && named.get(0).words.equals("the first page") && named.get(0).target.equals("Genesis 1") && named.get(1).words.equals("this")
                && named.get(2).words.equals(he), "the page's links by name, a missing picture not one of them: " + named.size());
        check(named.get(0).left <= page.x && named.get(0).right >= page.x + 1 && named.get(0).top == top.y, "with the box their words stand in");
        java.util.List<DocHit.Link> wraps = DocHit.links(DocLayout.of(MdParser.parse("aaaa [[N|bbbb cccc dddd eeee ffff]] g"), 210, st, FAKE), FAKE);
        check(wraps.size() == 1 && wraps.get(0).words.equals("bbbb cccc dddd eeee ffff"), "a link that wraps is one: " + wraps.get(0).words);
        DocLayout cells = DocLayout.of(MdParser.parse("| A | B |\n|---|---|\n| one | [[Two]] |"), 600, st, FAKE);
        DocLayout.Line row = cells.lines.get(1);
        DocLayout.Run two = row.runs.get(row.runs.size() - 1);
        check("Two".equals(DocHit.linkAt(cells, FAKE, two.x + 2, row.y + two.dy + 2, 0)), "a link in a table's cell");
        check(DocHit.linkAt(DocLayout.of(MdParser.parse(""), 600, st, FAKE), FAKE, 5, 5, 8) == null, "an empty page has none");

        // the words change above and below the reader
        StringBuilder w = new StringBuilder();
        for (int i = 0; i < 40; i++) w.append("Paragraph number ").append(i).append("\n\n");
        DocLayout was = DocLayout.of(MdParser.parse(w.toString()), 600, st, FAKE);
        DocLayout more = DocLayout.of(MdParser.parse("New first\n\n" + w.toString().replace("number 35", "number thirty-five")), 600, st, FAKE);
        float y = was.lines.get(20).y + 5, to = DocScroll.carry(was, more, y);
        check(Math.abs(to - more.lines.get(21).y - 5) < .01f, "the line being read stays when words are added above (and changed below): " + to);
        check(DocScroll.carry(was, was, y) == y && DocScroll.carry(was, more, 0) == 0, "nothing changed, nothing moves; the top stays the top");
        DocLayout gone = DocLayout.of(MdParser.parse("One\n\nTwo"), 600, st, FAKE);
        check(DocScroll.carry(was, gone, y) <= gone.height, "a cut-down document still has a place");
    }

    private static String at(DocLayout l, DocLayout.Run r, DocLayout.Line line, float in) {
        return String.valueOf(DocHit.linkAt(l, FAKE, r.x + in, line.y + line.h / 2f, 0));
    }

    public static void main(String[] a) {
        // ── inline ──
        check(spans(Inline.parse("a **b** c")).equals("[a ][B:b][ c]"), "bold: " + spans(Inline.parse("a **b** c")));
        check(spans(Inline.parse("*i* and _j_")).equals("[I:i][ and ][I:j]"), "italic both ways: " + spans(Inline.parse("*i* and _j_")));
        check(spans(Inline.parse("***both***")).equals("[BI:both]"), "bold italic: " + spans(Inline.parse("***both***")));
        check(spans(Inline.parse("`a*b*c`")).equals("[C:a*b*c]"), "code is literal: " + spans(Inline.parse("`a*b*c`")));
        check(spans(Inline.parse("~~gone~~")).equals("[S:gone]"), "strike");
        check(spans(Inline.parse("see [the site](https://x.y \"t\")")).equals("[see ][@https://x.y:the site]"),
                "link, title dropped: " + spans(Inline.parse("see [the site](https://x.y \"t\")")));
        check(spans(Inline.parse("![cat](pics/cat.png)")).equals("[img@pics/cat.png:cat]"), "image ref");
        check(spans(Inline.parse("2 * 3 * 4")).equals("[2 * 3 * 4]"), "lone stars stay: " + spans(Inline.parse("2 * 3 * 4")));
        check(spans(Inline.parse("snake_case_name")).equals("[snake_case_name]"), "underscores inside words stay");
        check(spans(Inline.parse("**open")).equals("[**open]"), "an opener with no closer stays as typed: " + spans(Inline.parse("**open")));
        check(spans(Inline.parse("\\*not\\*")).equals("[*not*]"), "escapes");
        check(spans(Inline.parse("**bold `code` more**")).equals("[B:bold ][BC:code][B: more]"), "code inside bold: " + spans(Inline.parse("**bold `code` more**")));

        // ── blocks ──
        String doc = "# Title\n\nFirst para line one\nline two.\n\nHard break  \nnext line\n\n## Lists\n\n- one\n- two\n  - nested\n    - deeper\n1. first\n2) second\n"
                + "- [ ] todo\n- [x] done\n\n> quoted *words*\n> more\n>> deeper\n\n---\n\n```kotlin\nval x = 1\n  indented\n```\n\n"
                + "| Name | Qty | Note |\n|:-----|----:|:---:|\n| Apple | 3 | red \\| green |\n| Kiwi | 12 |\n\nSetext\n===\n\nSub\n---\n";
        List<Block> b = MdParser.parse(doc);
        StringBuilder kinds = new StringBuilder();
        for (Block x : b) kinds.append(x.kind.name().charAt(0)).append(x.kind == Block.Kind.HEADING ? String.valueOf(x.level) : "")
                .append(x.kind == Block.Kind.BULLET_ITEM || x.kind == Block.Kind.ORDERED_ITEM ? String.valueOf(x.level) : "").append(' ');
        check(kinds.toString().trim().equals("H1 P P H2 B0 B0 B1 B2 O0 O0 B0 B0 Q Q R C T H1 H2"), "block kinds: " + kinds);
        check(b.get(1).text().equals("First para line one\nline two."), "a line stays a line, as Obsidian shows it: '" + b.get(1).text() + "'");
        check(b.get(2).text().equals("Hard break\nnext line"), "two trailing spaces keep the break: '" + b.get(2).text().replace("\n", "\\n") + "'");
        check(b.get(8).number == 1 && b.get(9).number == 2, "ordered numbers as typed");
        check(b.get(10).checked == Boolean.FALSE && b.get(10).text().equals("todo") && b.get(11).checked == Boolean.TRUE
                && b.get(11).text().equals("done"), "task boxes: '" + b.get(10).text() + "' '" + b.get(11).text() + "'");
        check(b.get(12).level == 1 && b.get(12).text().equals("quoted words\nmore") && b.get(13).level == 2,
                "quote lines keep and nest: '" + b.get(12).text() + "' level " + b.get(13).level);
        check(spans(b.get(12).spans).contains("[I:words]"), "inline marks inside a quote");
        Block code = b.get(15);
        check(code.lang.equals("kotlin") && code.lines.size() == 2 && code.lines.get(1).equals("  indented"), "fenced code keeps lines and indent");
        Block t = b.get(16);
        check(t.header.size() == 3 && t.rows.size() == 2, "table: 3 columns, 2 rows");
        check(t.align.get(0) == Block.Align.LEFT && t.align.get(1) == Block.Align.RIGHT && t.align.get(2) == Block.Align.CENTER, "table alignment");
        check(Inline.text(t.rows.get(0).get(2)).equals("red | green"), "escaped pipe stays in its cell: '" + Inline.text(t.rows.get(0).get(2)) + "'");
        check(t.rows.get(1).size() == 3 && Inline.text(t.rows.get(1).get(2)).isEmpty(), "a short row is padded with empty cells");
        check(b.get(17).text().equals("Setext") && b.get(18).text().equals("Sub"), "setext headings");
        check(MdParser.title(b).equals("Title"), "title is the first heading");
        List<Block> txt = MdParser.parse("Just a note\nfrom a .txt file\n\nSecond paragraph");
        check(txt.size() == 2 && txt.get(0).kind == Block.Kind.PARAGRAPH && MdParser.title(txt).equals("Just a note"),
                "plain text reads as paragraphs, title from the first line: " + MdParser.title(txt));
        check(MdParser.parse("").isEmpty() && MdParser.parse(null).isEmpty(), "empty and null give no blocks");
        boolean threw = false;
        try {
            String[] junk = {"|", "|-|", "```", "> ", "- [", "#######", "1.", "* * *", "[x](", "**", "![", "| a |\n|---|\n|", "~~~\n", "\t- tab", "\r\n\r\n# x\r\n"};
            for (String j : junk) {
                List<Block> jb = MdParser.parse(j);
                DocLayout.of(jb, 200, style(), FAKE);
            }
        } catch (RuntimeException e) {
            threw = true;
            e.printStackTrace();
        }
        check(!threw, "odd input never throws");
        check(MdParser.parse("\r\n# Windows\r\ntext\r\n").get(0).text().equals("Windows"), "Windows line ends");

        // ── layout ──
        DocStyle st = style();
        // width 210: margins 10 each side -> 190 px column; body 20 px -> 10 px a character -> 19 characters a line
        List<Block> p = MdParser.parse("aaaa bbbb cccc dddd eeee ffff");
        DocLayout lp = DocLayout.of(p, 210, st, FAKE);
        check(lp.lines.size() == 2, "29 characters wrap to 2 lines in a 19-character column: " + lp.lines.size());
        check(lp.lines.get(0).runs.get(lp.lines.get(0).runs.size() - 1).text.equals("dddd"), "wrap at a word, no trailing space (19 characters fit exactly)");
        check(lp.lines.get(1).runs.get(0).text.equals("eeee") && lp.lines.get(1).runs.get(0).x == 10, "the next line starts at the margin with a word");
        check(lp.height == 2 * 25 + 2 * 7.5f && lp.lines.get(0).y == 7.5f, "height is two body lines, with room above and below: " + lp.height);
        DocLayout lw = DocLayout.of(MdParser.parse("abcdefghijklmnopqrstuvwxyzabcdefghijklmnop"), 210, st, FAKE);
        check(lw.lines.size() == 3 && lw.lines.get(0).runs.get(0).text.length() == 19, "a 42-letter word breaks by character into 3 lines");
        DocLayout lb = DocLayout.of(MdParser.parse("one  \ntwo"), 210, st, FAKE);
        check(lb.lines.size() == 2, "a kept break makes a new line");

        DocLayout full = DocLayout.of(b, 400, st, FAKE);
        DocLayout again = DocLayout.of(MdParser.parse(doc), 400, st, FAKE);
        check(full.height == again.height && full.lines.size() == again.lines.size(), "same document, same width: same layout");
        boolean ordered = true;
        for (int i = 1; i < full.lines.size(); i++) if (full.lines.get(i).y < full.lines.get(i - 1).y + full.lines.get(i - 1).h - 0.01f) ordered = false;
        check(ordered, "lines never overlap and run top to bottom");
        check(full.headings.size() == 4 && full.headings.get(0).text.equals("Title") && full.headings.get(1).text.equals("Lists"),
                "headings listed for the outline: " + full.headings.size());
        DocLayout.Line h1 = full.lines.get(0);
        check(h1.h == 20 * 2.0f * 1.25f && h1.runs.get(0).font.bold, "h1 is twice the body and bold");
        DocLayout.Line nested = null, task = null;
        for (DocLayout.Line l : full.lines) {
            if (l.marker != null && l.runs.size() > 0 && l.runs.get(0).text.equals("deeper")) nested = l;
            if (l.marker != null && l.runs.size() > 0 && l.runs.get(0).text.equals("done")) task = l;
        }
        check(nested != null && nested.x == 10 + st.listIndent * 3 && "•".equals(nested.marker), "nested list indents per level");
        check(task != null && "☑".equals(task.marker), "a ticked task shows a ticked box");

        // table in a narrow column: every column keeps its widest word, the rest wraps
        List<Block> tb = MdParser.parse("| Word | Long description here |\n|---|---|\n| a | the quick brown fox jumps over |\n");
        DocLayout lt = DocLayout.of(tb, 300, st, FAKE);
        DocLayout.Line row1 = lt.lines.get(1);
        float c0 = row1.cols[1] - row1.cols[0], c1 = row1.cols[2] - row1.cols[1];
        check(Math.abs(row1.cols[2] - 290) < 0.01f, "table fills the column when it does not fit: right edge " + row1.cols[2]);
        check(c0 >= 4 * 11 + 28 - 0.01f, "first column keeps its widest word ('Word', bold header): " + c0);
        check(row1.h > 25 + 28 + 1, "the long cell wraps, so the row is taller than one line: " + row1.h);
        boolean inside = true;
        for (DocLayout.Run r : row1.runs) {
            int col = r.x < row1.cols[1] ? 0 : 1;
            if (r.x + FAKE.width(r.text, r.font) > row1.cols[col + 1] - st.cellPad + 0.01f) inside = false;
        }
        check(inside, "no cell's text runs past its column");
        DocLayout ltw = DocLayout.of(MdParser.parse("| a | b |\n|---|--:|\n| x | 12 |\n"), 600, st, FAKE);
        DocLayout.Line r1 = ltw.lines.get(1);
        check(r1.cols[2] < 590, "a table that fits keeps its natural widths");
        check(r1.runs.size() == 2, "both cells of the row are drawn: " + r1.runs.size());
        DocLayout.Run num = r1.runs.get(r1.runs.size() - 1);
        check(num.text.equals("12") && Math.abs(num.x + FAKE.width(num.text, num.font) - (r1.cols[2] - st.cellPad)) < 0.01f,
                "a right-aligned cell ends at its right padding");

        // ── scroll ──
        float viewH = 120;
        float max = DocScroll.max(full, viewH);
        check(max == full.height - viewH, "max scroll");
        check(DocScroll.atProgress(full, viewH, 0) == 0 && DocScroll.atProgress(full, viewH, 1) == max && DocScroll.atProgress(full, viewH, 2) == max,
                "progress 0 is the top, 1 the end, beyond clamps");
        float half = DocScroll.atProgress(full, viewH, 0.5f);
        check(Math.abs(DocScroll.progress(full, viewH, half) - 0.5f) < 1e-4, "progress round trip");
        check(DocScroll.progress(lp, 500, 30) == 0, "a document that fits has no progress");
        float toLists = DocScroll.toHeading(full, viewH, 1);
        check(toLists == full.headings.get(1).y && DocScroll.headingAt(full, toLists) == 1, "jump to a heading puts it at the top");
        check(DocScroll.toHeading(full, viewH, 3) == Math.min(full.headings.get(3).y, max), "a heading near the end clamps");
        int li = DocScroll.lineAt(full, toLists + 1);
        check(full.lines.get(li).y <= toLists + 1 && (li + 1 == full.lines.size() || full.lines.get(li + 1).y > toLists + 1), "the line under a y");
        float down = DocScroll.byLines(full, viewH, 0, 3);
        check(down == full.lines.get(3).y, "three lines down lands on line 3's top");
        check(DocScroll.byLines(full, viewH, down, -3) == 0, "and back up");
        int[] vis = DocScroll.visible(full, toLists, viewH);
        boolean touches = vis[1] > vis[0];
        for (int i = vis[0]; i < vis[1]; i++) {
            DocLayout.Line l = full.lines.get(i);
            if (l.y >= toLists + viewH || l.y + l.h <= toLists - 0.01f && i != vis[0]) touches = false;
        }
        check(touches && (vis[1] == full.lines.size() || full.lines.get(vis[1]).y >= toLists + viewH), "visible lines are exactly the window's");
        DocLayout empty = DocLayout.of(MdParser.parse(""), 300, st, FAKE);
        check(empty.height == 0 && DocScroll.lineAt(empty, 10) == -1 && DocScroll.byLines(empty, 100, 0, 3) == 0, "an empty document scrolls nowhere");

        obsidian(st);
        System.out.println(fail == 0 ? "MarkdocTest: all " + pass + " passed" : "MarkdocTest: " + fail + " FAILED of " + (pass + fail));
        System.exit(fail == 0 ? 0 : 1);
    }
}
