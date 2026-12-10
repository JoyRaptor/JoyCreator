package cc.joycreator.joybrush.core.markdoc

import cc.joycreator.joybrush.core.markdoc.DocFont
import cc.joycreator.joybrush.core.markdoc.DocLayout
import cc.joycreator.joybrush.core.markdoc.DocRun
import cc.joycreator.joybrush.core.markdoc.DocScroll
import cc.joycreator.joybrush.core.markdoc.DocShape
import cc.joycreator.joybrush.core.markdoc.DocStyle
import cc.joycreator.joybrush.core.markdoc.FontMetrics
import cc.joycreator.joybrush.core.markdoc.MarkDoc
import cc.joycreator.joybrush.core.markdoc.MdBlock
import cc.joycreator.joybrush.core.markdoc.MdDoc
import cc.joycreator.joybrush.core.markdoc.TextMeasurer
import kotlin.math.abs

/** DOC-1 A0: the REAL layout and scroll math, through a fixed-advance fake measurer (every letter half its size wide). */
object DocLayoutTest {
    var pass = 0; var fail = 0
    fun check(what: String, ok: Boolean, detail: Any? = null) {
        if (ok) { pass++; println("PASS  $what") } else { fail++; println("FAIL  $what   ${detail ?: ""}") }
    }

    object Fake : TextMeasurer {
        override fun width(text: String, font: DocFont) = text.length * font.sizePx * 0.5f
        override fun metrics(font: DocFont) = FontMetrics(font.sizePx * 0.8f, font.sizePx * 0.2f)
    }

    fun lay(md: String, w: Float = 220f, st: DocStyle = DocStyle.DEFAULT) = DocLayout.build(MarkDoc.parse(md), st, w, Fake)
    fun texts(l: DocLayout) = l.lines.map { line -> line.runs.filter { it.flags and DocRun.MARKER == 0 }.joinToString("") { it.text } }

    fun run() {
        // wrap: 220 wide, margins 20 each side = 180 for text, 8 px a letter = 22 letters a line
        var l = lay("aaaa bbbb cccc dddd eeee ffff")
        check("greedy wrap at the column edge", texts(l) == listOf("aaaa bbbb cccc dddd", "eeee ffff"), texts(l))
        check("line height = font height x spacing", abs(l.lines[0].height - 16f * 1.35f) < 0.01f, l.lines[0].height)
        check("text starts at the margin", l.lines[0].runs[0].x == 20f && l.lines[0].y == 20f, l.lines[0])
        check("height = margins + lines", abs(l.height - (40f + 2 * 21.6f)) < 0.01f, l.height)
        check("same input, same layout", lay("aaaa bbbb cccc dddd eeee ffff").lines == l.lines)
        check("no run passes the right edge", l.lines.all { line -> line.runs.all { it.x + it.width <= 200.01f } })
        l = lay("x".repeat(50))
        check("a word wider than the column breaks by letters", texts(l).map { it.length } == listOf(22, 22, 6), texts(l))
        l = lay("one  \ntwo")
        check("hard break makes a new line", texts(l) == listOf("one", "two"), texts(l))
        l = lay("plain **bold** [link](u) `code` ~~old~~", 600f)
        val runs = l.lines[0].runs
        check("styles become runs with flags", runs.any { it.font.bold && it.text == "bold" } && runs.any { it.flags and DocRun.UNDERLINE != 0 && it.text == "link" }
                && runs.any { it.flags and DocRun.CODE != 0 && it.text == "code" && it.font.family == DocFont.Family.MONO }
                && runs.any { it.flags and DocRun.STRIKE != 0 && it.text == "old" }, runs)
        check("runs sit end to end", runs.zipWithNext().all { (a, b) -> abs(a.x + a.width - b.x) < 0.01f }, runs)

        // headings and scroll-by-heading
        val md = "# Top\n\n" + (1..30).joinToString("\n\n") { "Paragraph $it with words." } + "\n\n## Middle\n\n" + (1..30).joinToString("\n\n") { "More $it." } + "\n\n## End\n\nlast"
        l = lay(md, 400f)
        check("three heading anchors in order", l.headings.map { it.text } == listOf("Top", "Middle", "End") && l.headings.zipWithNext().all { (a, b) -> a.y < b.y }, l.headings)
        check("heading lines carry their level, body lines 0", l.lines[0].heading == 1 && l.lines[0].text == "Top" && l.lines[1].heading == 0
                && l.lines.single { it.text == "Middle" }.heading == 2, l.lines.take(2))
        check("a wrapped heading marks every line", lay("# " + "word ".repeat(12), 220f).lines.let { ls -> ls.size > 1 && ls.all { it.heading == 1 } })
        check("h1 is bigger than body", l.lines[0].height > 16f * 1.35f * 1.9f, l.lines[0].height)
        val sc = DocScroll(l, 300f)
        val y1 = sc.nextHeading(0f)
        check("next heading lands on Middle", abs(y1 - l.headings[1].y) < 0.01f, y1)
        check("the line at that scroll is the heading's line", texts(l)[sc.lineAt(y1)] == "Middle", texts(l)[sc.lineAt(y1)])
        check("previous heading goes back to the top", sc.prevHeading(y1) == 0f)
        check("past the last heading: the end", sc.nextHeading(l.headings[2].y + 5f) == sc.maxScroll)
        check("clamp and progress", sc.clamp(-50f) == 0f && sc.clamp(1e9f) == sc.maxScroll && sc.progress(sc.maxScroll) == 1f && sc.progress(0f) == 0f)
        val two = sc.byLines(0f, 2)
        check("two lines down lands on the third line's top", abs(two - l.lines[2].y) < 0.01f, two)
        check("lines in a window", l.linesIn(500f, 600f).all { it.y < 600f && it.y + it.height > 500f } && l.linesIn(500f, 600f).isNotEmpty())
        val ol = sc.outline()
        check("outline: titles, levels, in order", ol.map { it.title } == listOf("Top", "Middle", "End") && ol.map { it.level } == listOf(1, 2, 2), ol)
        check("outline: the first heading is the very top, progress 0", ol[0].scroll == 0f && ol[0].progress == 0f, ol[0])
        check("outline: scroll lands the heading (same as next heading)", ol[1].scroll == sc.nextHeading(0f) && abs(ol[1].progress - ol[1].scroll / sc.maxScroll) < 1e-5f, ol[1])
        check("outline: progress is 0..1 and round-trips", ol.all { it.progress in 0f..1f } && ol.all { abs(sc.atProgress(it.progress) - it.scroll) < 0.01f })
        check("a short document cannot scroll", DocScroll(lay("hi"), 2000f).maxScroll == 0f)

        // lists and tasks
        l = lay("- one\n- two\n  - inner\n\n3. three\n4. four\n\n- [ ] todo\n- [x] done", 400f)
        val markers = l.lines.flatMap { line -> line.runs.filter { it.flags and DocRun.MARKER != 0 }.map { it.text } }
        check("bullets, nested bullet, numbers", markers == listOf("•", "•", "◦", "3.", "4."), markers)
        val firstItem = l.lines[0]
        check("marker left of the item text", firstItem.runs[0].x + firstItem.runs[0].width <= firstItem.runs[1].x, firstItem.runs)
        check("task boxes, one ticked", l.shapes.count { it.kind == DocShape.Kind.CHECKBOX } == 1 && l.shapes.count { it.kind == DocShape.Kind.CHECKBOX_ON } == 1)

        // code
        l = lay("```\nshort\n" + "y".repeat(40) + "\n\nend\n```", 220f)
        val bg = l.shapes.single { it.kind == DocShape.Kind.CODE_BG }
        check("code background covers every code line", l.lines.all { it.y >= bg.top && it.y + it.height <= bg.bottom + 0.01f }, bg)
        check("code keeps blank lines and wraps a long line", texts(l) == listOf("short", "y".repeat(22), "y".repeat(18), "", "end"), texts(l))

        // tables
        val tmd = "| Name | Qty |\n|---|--:|\n| apple | 3 |\n| pear | 12 |"
        l = lay(tmd, 400f)
        val cells = texts(l)
        check("every cell's words are laid out (none dropped)", cells.toSet() == setOf("Name", "Qty", "apple", "3", "pear", "12"), cells)
        val qty = l.lines.first { it.runs.any { r -> r.text == "12" } }.runs.first { it.text == "12" }
        val three = l.lines.first { it.runs.any { r -> r.text == "3" } }.runs.first { it.text == "3" }
        check("right-aligned column lines up on the right", abs((qty.x + qty.width) - (three.x + three.width)) < 0.01f, "$qty / $three")
        check("header row is bold with a background", l.lines.first { it.runs.any { r -> r.text == "Name" } }.runs[0].font.bold
                && l.shapes.any { it.kind == DocShape.Kind.TABLE_HEADER_BG })
        check("grid lines: 4 row lines + 3 column lines", l.shapes.count { it.kind == DocShape.Kind.TABLE_LINE } == 7, l.shapes.count { it.kind == DocShape.Kind.TABLE_LINE })
        val wide = "| a | b |\n|---|---|\n| " + "word ".repeat(30) + "| " + "longer ".repeat(30) + "|"
        l = lay(wide, 300f)
        val words = l.lines.sumOf { line -> line.runs.sumOf { r -> r.text.split(' ').count { it.isNotEmpty() } } }
        check("a wide table wraps in its cells and keeps every word", words == 2 + 30 + 30, words)
        check("wrapped cells stay inside the page", l.lines.all { line -> line.runs.all { it.x >= 20f - 0.01f && it.x + it.width <= 280.01f } })

        // style
        val big = lay("aaaa bbbb", 600f, DocStyle.DEFAULT.scaled(2f))
        check("scaled style doubles the line", abs(big.lines[0].height - 2 * 21.6f) < 0.01f, big.lines[0].height)
        check("a quote has its bar", lay("> hi").shapes.any { it.kind == DocShape.Kind.QUOTE_BAR })
        check("a rule is a shape", lay("a\n\n---\n\nb").shapes.any { it.kind == DocShape.Kind.RULE })
        check("empty document lays out", lay("").height > 0f)

        // the strip cache's arithmetic (A1)
        val strips = DocStrips(512, 2000f)
        check("strips: 4 cover 2000 px", strips.count == 4)
        check("strips: a window inside one strip", strips.visible(10f, 300f) == 0..0, strips.visible(10f, 300f))
        check("strips: a window across a seam", strips.visible(400f, 300f) == 0..1, strips.visible(400f, 300f))
        check("strips: the window at the bottom", strips.visible(1700f, 300f) == 3..3 && strips.visible(1900f, 900f) == 3..3)
        check("strips: an exact seam does not pull the next strip", strips.visible(0f, 512f) == 0..0, strips.visible(0f, 512f))
        check("strips: keep one either side", strips.keep(600f, 300f) == 0..2 && strips.keep(0f, 100f) == 0..1)
        check("strips: an empty doc is one strip", DocStrips(512, 0f).count == 1 && DocStrips(512, 0f).visible(0f, 800f) == 0..0)

        // the speed scrubber
        val sp = { o: Float -> DocScroll.speedFromScrubber(o, 100f, 400f) }
        check("scrubber: still in the middle", sp(0f) == 0f && sp(5f) == 0f && sp(-5f) == 0f)
        check("scrubber: sign is the direction, full at the edge", sp(100f) == 400f && sp(-100f) == -400f && sp(300f) == 400f)
        check("scrubber: faster further out", sp(30f) < sp(60f) && sp(60f) < sp(90f) && sp(-30f) > sp(-60f))
    }
}
