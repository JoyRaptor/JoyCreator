package cc.joycreator.joybrush.core.markdoc

import cc.joycreator.joybrush.core.markdoc.MarkDoc
import cc.joycreator.joybrush.core.markdoc.MdBlock
import cc.joycreator.joybrush.core.markdoc.MdDoc
import cc.joycreator.joybrush.core.markdoc.MdInline

/** DOC-1 A0: the REAL Markdown reader. Run: bash tools/jvm-harness/run-markdoc.sh */
object MarkDocParseTest {
    var pass = 0; var fail = 0
    fun check(what: String, ok: Boolean, detail: Any? = null) {
        if (ok) { pass++; println("PASS  $what") } else { fail++; println("FAIL  $what   ${detail ?: ""}") }
    }
    fun plain(i: List<MdInline>) = MdDoc.plain(i)

    fun run() {
        // headings
        var d = MarkDoc.parse("# One\n## Two ##\n###### Six\n####### seven\n\nTitle\n=====\nSub\n---\n")
        check("ATX levels 1, 2, 6", d.blocks.take(3).map { (it as MdBlock.Heading).level } == listOf(1, 2, 6), d.blocks)
        check("closing hashes dropped", plain((d.blocks[1] as MdBlock.Heading).inlines) == "Two")
        check("seven hashes is a paragraph", d.blocks[3] is MdBlock.Paragraph)
        check("setext = and - headings", (d.blocks[4] as? MdBlock.Heading)?.level == 1 && (d.blocks[5] as? MdBlock.Heading)?.level == 2, d.blocks)
        check("title is the first heading", d.title == "One")

        // paragraphs and breaks
        d = MarkDoc.parse("one\ntwo  \nthree\\\nfour\n\nnext")
        val p = (d.blocks[0] as MdBlock.Paragraph).inlines
        check("soft break reads as a space, hard breaks kept", plain(p) == "one two three four" && p.count { it == MdInline.Break } == 2, p)
        check("blank line splits paragraphs", d.blocks.size == 2)

        // inline styles
        d = MarkDoc.parse("a **bold** and *it* and __b2__ _i2_ ~~gone~~ `co*de*` ***both*** snake_case_word \\*lit\\*")
        val inl = (d.blocks[0] as MdBlock.Paragraph).inlines
        fun kinds(k: MdInline.Kind) = inl.filterIsInstance<MdInline.Styled>().filter { it.style == k }.map { plain(it.children) }
        check("strong", kinds(MdInline.Kind.STRONG).containsAll(listOf("bold", "b2")), inl)
        check("emphasis", kinds(MdInline.Kind.EMPH).containsAll(listOf("it", "i2")), inl)
        check("strike", kinds(MdInline.Kind.STRIKE) == listOf("gone"), inl)
        check("code span keeps its stars", inl.filterIsInstance<MdInline.Code>().map { it.text } == listOf("co*de*"), inl)
        val both = inl.filterIsInstance<MdInline.Styled>().firstOrNull { plain(it.children) == "both" }
        check("***both*** is strong around emphasis", both?.style == MdInline.Kind.STRONG && (both.children.singleOrNull() as? MdInline.Styled)?.style == MdInline.Kind.EMPH, both)
        check("no emphasis inside snake_case_word, escapes are literal", plain(inl).contains("snake_case_word") && plain(inl).endsWith("*lit*"), plain(inl))
        check("a lone star stays a star", plain((MarkDoc.parse("2 * 3 = 6").blocks[0] as MdBlock.Paragraph).inlines) == "2 * 3 = 6")

        // links and images
        d = MarkDoc.parse("see [the *site*](https://a.b/c \"t\") and ![cat](pics/cat.png) and <https://x.y> [no](bad url)")
        val li = (d.blocks[0] as MdBlock.Paragraph).inlines
        val link = li.filterIsInstance<MdInline.Link>()
        check("link url and styled text", link.firstOrNull()?.url == "https://a.b/c" && plain(link[0].children) == "the site", li)
        check("image keeps url and alt", li.filterIsInstance<MdInline.Image>().singleOrNull()?.let { it.url == "pics/cat.png" && it.alt == "cat" } == true, li)
        check("autolink", link.any { it.url == "https://x.y" }, link)
        check("a space in the url is not a link", plain(li).endsWith("[no](bad url)"), plain(li))

        // lists
        d = MarkDoc.parse("- one\n- two\n  - nested a\n  - nested b\n- three\n  more of three\n\n3. c\n4. d\n\n* [ ] todo\n* [x] done\n")
        val ul = d.blocks[0] as MdBlock.ListBlock
        check("bullet list of 3", !ul.ordered && ul.items.size == 3, ul)
        val nested = ul.items[1].blocks.filterIsInstance<MdBlock.ListBlock>().singleOrNull()
        check("nested list of 2 inside item two", nested?.items?.size == 2, ul.items[1])
        check("lazy continuation joins item three", plain((ul.items[2].blocks[0] as MdBlock.Paragraph).inlines) == "three more of three", ul.items[2])
        val ol = d.blocks[1] as MdBlock.ListBlock
        check("ordered list keeps its start", ol.ordered && ol.start == 3 && ol.items.size == 2, ol)
        val tasks = d.blocks[2] as MdBlock.ListBlock
        check("task boxes", tasks.items.map { it.task to it.checked } == listOf(true to false, true to true)
                && plain((tasks.items[0].blocks[0] as MdBlock.Paragraph).inlines) == "todo", tasks)
        check("a different bullet starts a new list", MarkDoc.parse("- a\n+ b").blocks.size == 2)

        // code
        d = MarkDoc.parse("```kotlin\nval x = 1 // **not bold**\n\n  indented\n```\nafter\n\n    four space code\n")
        val code = d.blocks[0] as MdBlock.Code
        check("fenced code: language and text verbatim", code.lang == "kotlin" && code.text == "val x = 1 // **not bold**\n\n  indented", code)
        check("indented code", (d.blocks[2] as? MdBlock.Code)?.text == "four space code", d.blocks)
        check("an unclosed fence runs to the end", (MarkDoc.parse("~~~\nopen\nstill").blocks[0] as MdBlock.Code).text == "open\nstill")

        // quotes and rules
        d = MarkDoc.parse("> quoted **line**\nlazy line\n> # inner\n\n---\n***\n")
        val q = d.blocks[0] as MdBlock.Quote
        check("quote with lazy continuation and a heading inside", plain((q.blocks[0] as MdBlock.Paragraph).inlines) == "quoted line lazy line" && q.blocks[1] is MdBlock.Heading, q)
        check("two rules", d.blocks.count { it == MdBlock.Rule } == 2, d.blocks)

        // tables
        d = MarkDoc.parse("| Name | Qty | Note |\n|:-----|----:|:----:|\n| apple | 3 | a \\| pipe |\n| pear |\n| plum | 9 | x | extra |\nnot a row? no: a row\n\nafter")
        val t = d.blocks[0] as MdBlock.Table
        check("table header of 3", t.header.map { plain(it) } == listOf("Name", "Qty", "Note"), t.header)
        check("alignments", t.aligns == listOf(MdBlock.Align.LEFT, MdBlock.Align.RIGHT, MdBlock.Align.CENTER), t.aligns)
        check("escaped pipe stays in the cell", plain(t.rows[0][2]) == "a | pipe", t.rows[0])
        check("short row padded, long row cut to the header", t.rows[1].size == 3 && plain(t.rows[1][1]) == "" && t.rows[2].size == 3, t.rows)
        check("rows run until a blank line", t.rows.size == 4 && d.blocks[1] is MdBlock.Paragraph, t.rows.size)
        check("no delimiter row: not a table", MarkDoc.parse("a | b\nc | d").blocks.single() is MdBlock.Paragraph)
        check("mismatched delimiter count: not a table", MarkDoc.parse("| a | b |\n|---|\n| 1 | 2 |").blocks.none { it is MdBlock.Table })
        check("inline code with a pipe stays in one cell", plain((MarkDoc.parse("| x |\n|---|\n| `a|b` |").blocks[0] as MdBlock.Table).rows[0][0]) == "a|b")

        // never throws, plain text, CRLF
        val junk = listOf("", "\n\n", "[", "![", "`", "**", "| |\n|-|", "- ", "1.", "> ", "```", "<", "[a](", "*a **b* c**", "\t\tx", "#")
        check("odd inputs never throw", junk.all { runCatching { MarkDoc.parse(it) }.isSuccess }, junk.firstOrNull { runCatching { MarkDoc.parse(it) }.isFailure })
        check("CRLF reads like LF", MarkDoc.parse("# A\r\nb\r\n").blocks == MarkDoc.parse("# A\nb\n").blocks)
        check("plainText: one line per block, no marks", MarkDoc.parse("# Hi\nsome **bold**\n\n- item").plainText() == "Hi\nsome bold\nitem", MarkDoc.parse("# Hi\nsome **bold**\n\n- item").plainText())
        check("HTML is text, never run", plain((MarkDoc.parse("<script>alert(1)</script>").blocks[0] as MdBlock.Paragraph).inlines) == "<script>alert(1)</script>")
    }
}
