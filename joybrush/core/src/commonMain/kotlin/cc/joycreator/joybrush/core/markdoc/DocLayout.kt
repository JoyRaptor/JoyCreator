package cc.joycreator.joybrush.core.markdoc

/** One piece of text on a line: drawn at ([x], the line's baseline). */
data class DocRun(val x: Float, val width: Float, val text: String, val font: DocFont, val colour: Int, val flags: Int) {
    companion object {
        const val UNDERLINE = 1      // a link
        const val STRIKE = 2
        const val CODE = 4           // inline code: the drawer puts the code background behind it
        const val IMAGE = 8          // a picture's stand-in (the alt words); A2 draws Joy-folder pictures
        const val MARKER = 16        // a list bullet or number
    }
}

/** A line of the laid-out document. [y] is its top; [baseline] is absolute. */
data class DocLine(val y: Float, val height: Float, val baseline: Float, val runs: List<DocRun>, val heading: Int = 0) {
    /** The line's words (markers included), e.g. the text a heading look is drawn from. */
    val text: String get() = runs.joinToString("") { it.text }
}

/** Something drawn under the text: code and quote backgrounds, rules, table lines, task boxes. */
data class DocShape(val kind: Kind, val left: Float, val top: Float, val right: Float, val bottom: Float, val colour: Int) {
    enum class Kind { CODE_BG, QUOTE_BAR, RULE, TABLE_HEADER_BG, TABLE_LINE, CHECKBOX, CHECKBOX_ON }
}

/** A heading's place: scroll-by-heading and a contents list. */
data class DocAnchor(val level: Int, val text: String, val y: Float)

/**
 * DOC-1 A0: a document laid out at one width. Hosts draw [lines] and [shapes] and never lay text out themselves, so
 * the prompter, the board and Studio's preview and export show the same thing.
 */
class DocLayout private constructor(
    val width: Float,
    val height: Float,
    val lines: List<DocLine>,
    val shapes: List<DocShape>,
    val headings: List<DocAnchor>,
) {
    /** The lines that touch [top, bottom) (the drawer's strip cache asks for one strip at a time). */
    fun linesIn(top: Float, bottom: Float): List<DocLine> {
        if (lines.isEmpty() || bottom <= top) return emptyList()
        var lo = 0; var hi = lines.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (lines[mid].y + lines[mid].height <= top) lo = mid + 1 else hi = mid }
        val out = ArrayList<DocLine>()
        var k = lo
        while (k < lines.size && lines[k].y < bottom) { out.add(lines[k]); k++ }
        return out
    }

    fun shapesIn(top: Float, bottom: Float): List<DocShape> = shapes.filter { it.bottom > top && it.top < bottom }

    companion object {
        @kotlin.jvm.JvmStatic
        fun build(doc: MdDoc, style: DocStyle, widthPx: Float, measurer: TextMeasurer): DocLayout =
            Builder(style, maxOf(widthPx, style.marginX * 2 + style.em * 4), measurer).run(doc)
    }

    private class Atom(val text: String, val font: DocFont, val colour: Int, val flags: Int, val space: Boolean)

    private class Builder(val st: DocStyle, val width: Float, val m: TextMeasurer) {
        val lines = ArrayList<DocLine>()
        val shapes = ArrayList<DocShape>()
        val heads = ArrayList<DocAnchor>()
        var y = 0f
        var first = true

        fun run(doc: MdDoc): DocLayout {
            y = st.marginY
            blocks(doc.blocks, st.marginX, width - st.marginX, 0, null)
            val h = y + st.marginY
            return DocLayout(width, h, lines, shapes, heads)
        }

        fun gap(k: Float = 1f) { if (!first) y += st.blockGap * st.em * k; first = false }

        fun blocks(list: List<MdBlock>, left: Float, right: Float, depth: Int, textColour: Int?, tight: Boolean = false) {
            for ((n, b) in list.withIndex()) {
                if (tight && n > 0) { y += st.blockGap * st.em * 0.35f; first = false } else if (!tight) gap(if (b is MdBlock.Heading) 1.4f else 1f) else first = false
                block(b, left, right, depth, textColour)
            }
        }

        fun block(b: MdBlock, left: Float, right: Float, depth: Int, textColour: Int?) {
            when (b) {
                is MdBlock.Heading -> {
                    val f = st.headingFont(b.level)
                    heads.add(DocAnchor(b.level, MdDoc.plain(b.inlines).trim(), y))
                    val from = lines.size
                    flow(atoms(b.inlines, f, textColour ?: st.heading, 0), left, right, MdBlock.Align.LEFT)
                    for (i in from until lines.size) lines[i] = lines[i].copy(heading = b.level)   // E2: a heading look replaces these
                }
                is MdBlock.Paragraph -> flow(atoms(b.inlines, st.body(), textColour ?: st.text, 0), left, right, MdBlock.Align.LEFT)
                is MdBlock.Quote -> {
                    val top = y
                    val inset = st.quoteIndent * st.em
                    val saveFirst = first; first = true
                    blocks(b.blocks, left + inset, right, depth, st.quoteText)
                    first = saveFirst
                    shapes.add(DocShape(DocShape.Kind.QUOTE_BAR, left, top, left + st.quoteBarWidth, y, st.quoteBar))
                }
                is MdBlock.ListBlock -> list(b, left, right, depth, textColour)
                is MdBlock.Code -> code(b, left, right)
                is MdBlock.Table -> table(b, left, right, textColour)
                MdBlock.Rule -> {
                    val mid = y + st.em * 0.5f
                    shapes.add(DocShape(DocShape.Kind.RULE, left, mid, right, mid + st.ruleWidth, st.rule))
                    y += st.em
                }
            }
        }

        fun list(b: MdBlock.ListBlock, left: Float, right: Float, depth: Int, textColour: Int?) {
            val indent = st.listIndent * st.em
            val body = st.body()
            for ((n, item) in b.items.withIndex()) {
                if (n > 0) y += st.blockGap * st.em * 0.35f
                val top = y
                val saveFirst = first; first = true
                val lineStart = lines.size
                blocks(item.blocks.ifEmpty { listOf(MdBlock.Paragraph(emptyList())) }, left + indent, right, depth + 1, textColour, tight = true)
                first = saveFirst
                // the marker sits on the item's first line
                val firstLine = lines.getOrNull(lineStart)
                val baseline = firstLine?.baseline ?: (top + m.metrics(body).ascent)
                val asc = m.metrics(body).ascent
                if (item.task) {
                    val s = asc * 0.85f
                    val bx = left + (indent - s) / 2f - indent * 0.15f
                    shapes.add(DocShape(if (item.checked) DocShape.Kind.CHECKBOX_ON else DocShape.Kind.CHECKBOX, bx, baseline - s, bx + s, baseline,
                        if (item.checked) st.checkboxOn else st.checkbox))
                } else {
                    val mark = if (b.ordered) "${b.start + n}." else if (depth % 2 == 0) "•" else "◦"
                    val w = m.width(mark, body)
                    val run = DocRun(left + indent - w - st.em * 0.4f, w, mark, body, textColour ?: st.muted, DocRun.MARKER)
                    if (firstLine != null) {
                        lines[lineStart] = firstLine.copy(runs = listOf(run) + firstLine.runs)
                    } else {
                        val h = lineHeight(body); lines.add(DocLine(top, h, baseline, listOf(run))); y = maxOf(y, top + h)
                    }
                }
            }
        }

        fun code(b: MdBlock.Code, left: Float, right: Float) {
            val f = st.codeFont()
            val pad = st.codePad * st.em
            val top = y
            y += pad
            val src = if (b.text.isEmpty()) listOf("") else b.text.split('\n')
            for (l in src) {
                // code keeps its spaces; a line too long for the column wraps by characters (never cut off)
                val atoms = if (l.isEmpty()) emptyList() else listOf(Atom(l, f, st.codeText, 0, false))
                flow(atoms, left + pad, right - pad, MdBlock.Align.LEFT, keepEmpty = true, font = f)
            }
            y += pad
            shapes.add(DocShape(DocShape.Kind.CODE_BG, left, top, right, y, st.codeBg))
        }

        fun table(t: MdBlock.Table, left: Float, right: Float, textColour: Int?) {
            val cols = t.header.size
            if (cols == 0) return
            val pad = st.cellPad * st.em
            val body = st.body()
            val bold = body.copy(bold = true)
            val all = listOf(t.header) + t.rows
            val natural = FloatArray(cols); val minW = FloatArray(cols)
            for ((r, row) in all.withIndex()) for (c in 0 until cols) {
                val a = atoms(row[c], if (r == 0) bold else body, st.text, 0)
                var whole = 0f; var longest = 0f
                for (x in a) { val w = m.width(x.text, x.font); whole += w; if (!x.space) longest = maxOf(longest, w) }
                natural[c] = maxOf(natural[c], whole); minW[c] = maxOf(minW[c], longest)
            }
            val avail = right - left - pad * 2 * cols
            val widths = FloatArray(cols)
            val sumNat = natural.sum(); val sumMin = minW.sum()
            when {
                sumNat <= avail -> for (c in 0 until cols) widths[c] = natural[c]
                sumMin <= avail -> {
                    val extra = avail - sumMin; val want = sumNat - sumMin
                    for (c in 0 until cols) widths[c] = minW[c] + if (want > 0) extra * (natural[c] - minW[c]) / want else 0f
                }
                else -> for (c in 0 until cols) widths[c] = avail * (if (sumMin > 0) minW[c] / sumMin else 1f / cols)
            }
            for (c in 0 until cols) widths[c] = maxOf(widths[c], 1f)
            val xs = FloatArray(cols + 1); xs[0] = left
            for (c in 0 until cols) xs[c + 1] = xs[c] + widths[c] + pad * 2
            val tableRight = xs[cols]
            val top = y
            for ((r, row) in all.withIndex()) {
                val rowTop = y
                var rowBottom = rowTop
                for (c in 0 until cols) {
                    y = rowTop + pad
                    val align = t.aligns.getOrElse(c) { MdBlock.Align.NONE }
                    flow(atoms(row[c], if (r == 0) bold else body, textColour ?: (if (r == 0) st.heading else st.text), 0),
                        xs[c] + pad, xs[c + 1] - pad, if (align == MdBlock.Align.NONE) MdBlock.Align.LEFT else align, keepEmpty = true)
                    rowBottom = maxOf(rowBottom, y + pad)
                }
                y = rowBottom
                if (r == 0) shapes.add(DocShape(DocShape.Kind.TABLE_HEADER_BG, left, rowTop, tableRight, rowBottom, st.tableHeaderBg))
                shapes.add(DocShape(DocShape.Kind.TABLE_LINE, left, rowBottom - st.lineWidth / 2, tableRight, rowBottom + st.lineWidth / 2, st.tableLine))
            }
            shapes.add(DocShape(DocShape.Kind.TABLE_LINE, left, top - st.lineWidth / 2, tableRight, top + st.lineWidth / 2, st.tableLine))
            for (x in xs) shapes.add(DocShape(DocShape.Kind.TABLE_LINE, x - st.lineWidth / 2, top, x + st.lineWidth / 2, y, st.tableLine))
            lines.sortBy { it.y }   // cells were laid out column by column
        }

        // ── inline text to atoms, atoms to lines ─────────────────────────────

        fun atoms(inl: List<MdInline>, font: DocFont, colour: Int, flags: Int): List<Atom> {
            val out = ArrayList<Atom>()
            fun words(s: String, f: DocFont, c: Int, fl: Int) {
                var i = 0
                while (i < s.length) {
                    val sp = s[i] == ' '
                    var j = i; while (j < s.length && (s[j] == ' ') == sp) j++
                    out.add(Atom(if (sp) " " else s.substring(i, j), f, c, fl, sp))
                    i = j
                }
            }
            for (x in inl) when (x) {
                is MdInline.Text -> words(x.text, font, colour, flags)
                is MdInline.Code -> words(x.text, st.codeFont().copy(sizePx = font.sizePx * st.codeScale), st.codeText, flags or DocRun.CODE)
                is MdInline.Styled -> out.addAll(atoms(x.children, when (x.style) {
                    MdInline.Kind.STRONG -> font.copy(bold = true)
                    MdInline.Kind.EMPH -> font.copy(italic = true)
                    MdInline.Kind.STRIKE -> font
                }, colour, if (x.style == MdInline.Kind.STRIKE) flags or DocRun.STRIKE else flags))
                is MdInline.Link -> out.addAll(atoms(x.children, font, st.link, flags or DocRun.UNDERLINE))
                is MdInline.Image -> words(x.alt.ifBlank { "picture" }, font.copy(italic = true), st.muted, flags or DocRun.IMAGE)
                MdInline.Break -> out.add(Atom("\n", font, colour, flags, false))
            }
            return out
        }

        fun lineHeight(f: DocFont): Float { val fm = m.metrics(f); return (fm.ascent + fm.descent) * st.lineSpacing }

        /** Greedy word wrap of [atoms] between [left] and [right], starting at [y]; a word wider than the column breaks by characters. */
        fun flow(atoms: List<Atom>, left: Float, right: Float, align: MdBlock.Align, keepEmpty: Boolean = false, font: DocFont = st.body()) {
            val maxW = maxOf(right - left, 1f)
            val cur = ArrayList<Pair<Atom, Float>>()   // atom and its width
            var x = 0f
            var emitted = 0
            fun emit() {
                while (cur.isNotEmpty() && cur.last().first.space) { x -= cur.last().second; cur.removeAt(cur.size - 1) }
                if (cur.isEmpty() && !keepEmpty && emitted > 0) return
                var asc = 0f; var desc = 0f
                if (cur.isEmpty()) { val fm = m.metrics(font); asc = fm.ascent; desc = fm.descent }
                for ((a, _) in cur) { val fm = m.metrics(a.font); asc = maxOf(asc, fm.ascent); desc = maxOf(desc, fm.descent) }
                val h = (asc + desc) * st.lineSpacing
                val baseline = y + (h - (asc + desc)) / 2f + asc
                val shift = when (align) { MdBlock.Align.RIGHT -> maxW - x; MdBlock.Align.CENTER -> (maxW - x) / 2f; else -> 0f }
                val runs = ArrayList<DocRun>()
                var rx = left + shift
                for ((a, w) in cur) {
                    val last = runs.lastOrNull()
                    if (last != null && last.font == a.font && last.colour == a.colour && last.flags == a.flags) {
                        runs[runs.size - 1] = last.copy(text = last.text + a.text, width = last.width + w)
                    } else runs.add(DocRun(rx, w, a.text, a.font, a.colour, a.flags))
                    rx += w
                }
                lines.add(DocLine(y, h, baseline, runs))
                y += h
                emitted++
                cur.clear(); x = 0f
            }
            for (a in atoms) {
                if (a.text == "\n") { emit(); continue }
                if (a.space && cur.isEmpty()) continue             // no space at a line's start
                var w = m.width(a.text, a.font)
                if (!a.space && x + w > maxW && cur.isNotEmpty()) emit()
                if (!a.space && w > maxW) {
                    // a word wider than the column: break it by characters
                    var rest = a.text
                    while (rest.isNotEmpty()) {
                        var n = rest.length
                        while (n > 1 && x + m.width(rest.substring(0, n), a.font) > maxW) n--
                        val piece = rest.substring(0, n)
                        cur.add(Atom(piece, a.font, a.colour, a.flags, false) to m.width(piece, a.font))
                        x += m.width(piece, a.font)
                        rest = rest.substring(n)
                        if (rest.isNotEmpty()) emit()
                    }
                    continue
                }
                cur.add(a to w); x += w
            }
            if (cur.isNotEmpty() || emitted == 0) emit()
        }
    }
}
