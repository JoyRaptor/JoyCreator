package cc.joycreator.joybrush.core.markdoc

/**
 * DOC-1 A0: the Markdown reader. Exactly the subset the hosts draw: ATX and setext headings, paragraphs (soft and hard
 * breaks), block quotes, bullet and numbered lists (nested, task boxes), fenced and indented code, GFM tables,
 * thematic breaks; inline strong, emphasis, ~~strike~~, `code`, links, autolinks, images, backslash escapes.
 * HTML is shown as text (never run). Hand-written on purpose: no library in the build, nothing remote, and a parse
 * that cannot throw on any input (a malformed line reads as a paragraph).
 */
object MarkDoc {

    @kotlin.jvm.JvmStatic
    fun parse(text: String): MdDoc {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n').map { expandTabs(it) }
        return MdDoc(Blocks(lines).parseAll())
    }

    private fun expandTabs(s: String): String {
        if ('\t' !in s) return s
        val sb = StringBuilder()
        for (c in s) {
            if (c == '\t') { do sb.append(' ') while (sb.length % 4 != 0) } else sb.append(c)
        }
        return sb.toString()
    }

    // ── blocks ───────────────────────────────────────────────────────────────

    private val ATX = Regex("^ {0,3}(#{1,6})(?:[ ]+(.*?))?(?:[ ]+#+)?[ ]*$")
    private val RULE = Regex("^ {0,3}([-*_])(?:[ ]*\\1){2,}[ ]*$")
    private val SETEXT1 = Regex("^ {0,3}=+[ ]*$")
    private val SETEXT2 = Regex("^ {0,3}-+[ ]*$")
    private val FENCE = Regex("^( {0,3})(`{3,}|~{3,})[ ]*([^`]*?)[ ]*$")
    private val QUOTE = Regex("^ {0,3}> ?(.*)$")
    private val BULLET = Regex("^( {0,3})([-+*])( {1,4}|$)(.*)$")
    private val ORDERED = Regex("^( {0,3})(\\d{1,9})([.)])( {1,4}|$)(.*)$")
    private val DELIM_CELL = Regex("^[ ]*:?-+:?[ ]*$")
    private val TASK = Regex("^\\[([ xX])\\](?:[ ]+|$)(.*)$", RegexOption.DOT_MATCHES_ALL)

    private fun isBlank(s: String) = s.isBlank()
    private fun indentOf(s: String): Int { var i = 0; while (i < s.length && s[i] == ' ') i++; return i }

    private class ListMark(val ordered: Boolean, val bullet: Char, val number: Int, val contentIndent: Int, val rest: String)

    private fun listMark(line: String): ListMark? {
        BULLET.find(line)?.let { m ->
            if (RULE.matches(line)) return null
            val gap = m.groupValues[3]
            val ind = m.groupValues[1].length + 1 + (if (gap.isEmpty()) 1 else gap.length)
            return ListMark(false, m.groupValues[2][0], 0, ind, m.groupValues[4])
        }
        ORDERED.find(line)?.let { m ->
            val gap = m.groupValues[4]
            val ind = m.groupValues[1].length + m.groupValues[2].length + 1 + (if (gap.isEmpty()) 1 else gap.length)
            return ListMark(true, m.groupValues[3][0], m.groupValues[2].toIntOrNull() ?: 1, ind, m.groupValues[5])
        }
        return null
    }

    private fun splitRow(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.substring(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.substring(0, s.length - 1)
        val cells = ArrayList<String>()
        val cur = StringBuilder()
        var i = 0
        var inCode = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length && s[i + 1] == '|') { cur.append('|'); i += 2; continue }
            if (c == '`') {
                var n = 0; while (i < s.length && s[i] == '`') { n++; i++ }
                cur.append("`".repeat(n))
                inCode = if (inCode == 0) n else if (inCode == n) 0 else inCode
                continue
            }
            if (c == '|' && inCode == 0) { cells.add(cur.toString().trim()); cur.setLength(0) } else cur.append(c)
            i++
        }
        cells.add(cur.toString().trim())
        return cells
    }

    private fun isDelimRow(line: String): Boolean {
        if ('-' !in line) return false
        val t = line.trim()
        if (!t.contains('|') && !t.startsWith(":") && !t.contains('-')) return false
        val cells = splitRow(line)
        return cells.isNotEmpty() && cells.all { DELIM_CELL.matches(it) } && (t.contains('|') || cells.size == 1 && t.contains(':'))
    }

    private fun alignOf(cell: String): MdBlock.Align {
        val c = cell.trim()
        val l = c.startsWith(":"); val r = c.endsWith(":")
        return when { l && r -> MdBlock.Align.CENTER; r -> MdBlock.Align.RIGHT; l -> MdBlock.Align.LEFT; else -> MdBlock.Align.NONE }
    }

    /** Would this line start a block of its own (so it ends a paragraph instead of continuing it)? */
    private fun startsBlock(line: String): Boolean =
        ATX.matches(line) || RULE.matches(line) || FENCE.matches(line) || QUOTE.matches(line) ||
            (listMark(line)?.let { it.rest.isNotBlank() && (!it.ordered || it.number == 1) } ?: false)

    private class Blocks(private val lines: List<String>) {
        private var i = 0

        fun parseAll(): List<MdBlock> {
            val out = ArrayList<MdBlock>()
            val para = ArrayList<String>()
            fun flush() {
                if (para.isNotEmpty()) { out.add(MdBlock.Paragraph(Inlines.parse(para.joinToString("\n") { it.trimStart() }.trimEnd()))); para.clear() }
            }
            while (i < lines.size) {
                val line = lines[i]
                if (isBlank(line)) { flush(); i++; continue }
                // setext underline under an open paragraph
                if (para.isNotEmpty() && (SETEXT1.matches(line) || SETEXT2.matches(line))) {
                    val level = if (SETEXT1.matches(line)) 1 else 2
                    out.add(MdBlock.Heading(level, Inlines.parse(para.joinToString("\n") { it.trim() })))
                    para.clear(); i++; continue
                }
                // a table: a header row with pipes, then a delimiter row with the same number of cells
                if (para.isEmpty() && line.contains('|') && i + 1 < lines.size && isDelimRow(lines[i + 1])) {
                    val header = splitRow(line)
                    val delim = splitRow(lines[i + 1])
                    if (header.size == delim.size) {
                        out.add(table(header, delim)); continue
                    }
                }
                if (para.isEmpty() && indentOf(line) >= 4) { out.add(indentedCode()); continue }
                ATX.find(line)?.let { m ->
                    flush()
                    out.add(MdBlock.Heading(m.groupValues[1].length, Inlines.parse(m.groupValues[2].trim())))
                    i++
                    return@let
                }?.also { continue }
                if (RULE.matches(line)) { flush(); out.add(MdBlock.Rule); i++; continue }
                FENCE.find(line)?.let { m -> flush(); out.add(fenced(m)); return@let }?.also { continue }
                if (QUOTE.matches(line)) { flush(); out.add(quote()); continue }
                val mark = listMark(line)
                if (mark != null && (para.isEmpty() || (mark.rest.isNotBlank() && (!mark.ordered || mark.number == 1)))) {
                    flush(); out.add(list(mark)); continue
                }
                para.add(line); i++
            }
            flush()
            return out
        }

        private fun table(header: List<String>, delim: List<String>): MdBlock.Table {
            val aligns = delim.map { alignOf(it) }
            i += 2
            val rows = ArrayList<List<List<MdInline>>>()
            while (i < lines.size && !isBlank(lines[i]) && !startsBlock(lines[i])) {
                val cells = splitRow(lines[i])
                rows.add(List(header.size) { c -> Inlines.parse(cells.getOrElse(c) { "" }) })   // GFM: pad or cut to the header
                i++
            }
            return MdBlock.Table(aligns, header.map { Inlines.parse(it) }, rows)
        }

        private fun indentedCode(): MdBlock.Code {
            val body = ArrayList<String>()
            while (i < lines.size && (indentOf(lines[i]) >= 4 || isBlank(lines[i]))) {
                body.add(if (lines[i].length >= 4) lines[i].substring(4) else ""); i++
            }
            while (body.isNotEmpty() && body.last().isBlank()) body.removeAt(body.size - 1)
            return MdBlock.Code("", body.joinToString("\n"))
        }

        private fun fenced(m: MatchResult): MdBlock.Code {
            val indent = m.groupValues[1].length
            val fence = m.groupValues[2]
            val lang = m.groupValues[3].trim().split(' ').firstOrNull().orEmpty()
            i++
            val body = ArrayList<String>()
            val close = Regex("^ {0,3}" + Regex.escape(fence[0].toString()) + "{" + fence.length + ",}[ ]*$")
            while (i < lines.size && !close.matches(lines[i])) {
                val l = lines[i]
                body.add(l.substring(minOf(indent, indentOf(l))))
                i++
            }
            if (i < lines.size) i++   // the closing fence (an unclosed fence runs to the end, as CommonMark says)
            return MdBlock.Code(lang, body.joinToString("\n"))
        }

        private fun quote(): MdBlock.Quote {
            val inner = ArrayList<String>()
            var lastWasText = false
            while (i < lines.size) {
                val l = lines[i]
                val m = QUOTE.find(l)
                if (m != null) { inner.add(m.groupValues[1]); lastWasText = m.groupValues[1].isNotBlank(); i++; continue }
                // lazy continuation: a plain line straight after quoted text stays in the quote
                if (lastWasText && !isBlank(l) && !startsBlock(l)) { inner.add(l); i++; continue }
                break
            }
            return MdBlock.Quote(Blocks(inner).parseAll())
        }

        private fun list(first: ListMark): MdBlock.ListBlock {
            val items = ArrayList<MdBlock.ListItem>()
            var mark: ListMark? = first
            while (mark != null) {
                val body = ArrayList<String>()
                body.add(mark.rest)
                i++
                var blankRun = 0
                while (i < lines.size) {
                    val l = lines[i]
                    if (isBlank(l)) { blankRun++; body.add(""); i++; continue }
                    if (indentOf(l) >= mark.contentIndent) { blankRun = 0; body.add(l.substring(mark.contentIndent)); i++; continue }
                    // lazy continuation of the item's paragraph
                    if (blankRun == 0 && !startsBlock(l) && listMark(l) == null) { body.add(l.trimStart()); i++; continue }
                    break
                }
                while (body.isNotEmpty() && body.last().isBlank()) body.removeAt(body.size - 1)
                if (body.isEmpty()) body.add("")   // an empty item ("- " alone)
                var task = false; var checked = false
                TASK.find(body[0])?.let { t -> task = true; checked = t.groupValues[1] != " "; body[0] = t.groupValues[2] }
                items.add(MdBlock.ListItem(task, checked, Blocks(body).parseAll()))
                // the next item of the same list: same kind and same bullet or delimiter
                val nextLine = if (i < lines.size) lines[i] else null
                val next = nextLine?.let { listMark(it) }
                mark = if (next != null && next.ordered == first.ordered && next.bullet == first.bullet
                    && indentOf(nextLine) < first.contentIndent) next else null
            }
            return MdBlock.ListBlock(first.ordered, if (first.ordered) first.number else 1, items)
        }
    }

    // ── inlines ──────────────────────────────────────────────────────────────

    internal object Inlines {
        private const val PUNCT = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

        fun parse(s: String): List<MdInline> = merge(Scan(s).run(0, s.length))

        private fun merge(list: List<MdInline>): List<MdInline> {
            val out = ArrayList<MdInline>()
            for (x in list) {
                val last = out.lastOrNull()
                if (x is MdInline.Text && last is MdInline.Text) out[out.size - 1] = MdInline.Text(last.text + x.text)
                else if (x is MdInline.Text && x.text.isEmpty()) continue
                else out.add(x)
            }
            return out
        }

        private class Scan(val s: String) {
            fun run(from: Int, to: Int): List<MdInline> {
                val out = ArrayList<MdInline>()
                val text = StringBuilder()
                fun flushText() { if (text.isNotEmpty()) { out.add(MdInline.Text(text.toString())); text.setLength(0) } }
                var p = from
                while (p < to) {
                    val c = s[p]
                    // escapes and hard breaks
                    if (c == '\\' && p + 1 < to) {
                        val n = s[p + 1]
                        if (n == '\n') { flushText(); out.add(MdInline.Break); p += 2; continue }
                        if (n in PUNCT) { text.append(n); p += 2; continue }
                    }
                    if (c == '\n') {
                        // two or more spaces before the line end: a hard break; else a soft break reads as a space
                        var k = text.length; var sp = 0
                        while (k > 0 && text[k - 1] == ' ') { k--; sp++ }
                        text.setLength(k)
                        if (sp >= 2) { flushText(); out.add(MdInline.Break) } else text.append(' ')
                        p++
                        while (p < to && s[p] == ' ') p++
                        continue
                    }
                    if (c == '`') {
                        var n = 0; while (p + n < to && s[p + n] == '`') n++
                        val close = findRun(p + n, to, '`', n)
                        if (close >= 0) {
                            var code = s.substring(p + n, close).replace('\n', ' ')
                            if (code.length >= 2 && code.startsWith(" ") && code.endsWith(" ") && code.isNotBlank()) code = code.substring(1, code.length - 1)
                            flushText(); out.add(MdInline.Code(code)); p = close + n; continue
                        }
                        text.append("`".repeat(n)); p += n; continue
                    }
                    if (c == '<') {
                        val end = s.indexOf('>', p + 1)
                        if (end in (p + 1) until to) {
                            val inner = s.substring(p + 1, end)
                            if (Regex("^[A-Za-z][A-Za-z0-9+.-]{1,31}:[^\\s<>]*$").matches(inner) || Regex("^[^\\s@<>]+@[^\\s@<>]+\\.[^\\s@<>]+$").matches(inner)) {
                                flushText()
                                out.add(MdInline.Link(if ('@' in inner && ':' !in inner) "mailto:$inner" else inner, listOf(MdInline.Text(inner))))
                                p = end + 1; continue
                            }
                        }
                    }
                    if (c == '!' && p + 1 < to && s[p + 1] == '[') {
                        val link = linkAt(p + 1, to)
                        if (link != null) {
                            flushText(); out.add(MdInline.Image(link.url, MdDoc.plain(run(link.textFrom, link.textTo)))); p = link.end; continue
                        }
                    }
                    if (c == '[') {
                        val link = linkAt(p, to)
                        if (link != null) {
                            flushText(); out.add(MdInline.Link(link.url, run(link.textFrom, link.textTo))); p = link.end; continue
                        }
                    }
                    if (c == '*' || c == '_' || (c == '~' && p + 1 < to && s[p + 1] == '~')) {
                        val styled = emphasisAt(p, to)
                        if (styled != null) { flushText(); out.add(styled.first); p = styled.second; continue }
                        var n = 0; while (p + n < to && s[p + n] == c) n++
                        text.append(s, p, p + n); p += n; continue
                    }
                    text.append(c); p++
                }
                flushText()
                return out
            }

            /** The next run of exactly [n] [ch]s in [from, to), or -1. */
            private fun findRun(from: Int, to: Int, ch: Char, n: Int): Int {
                var q = from
                while (q < to) {
                    if (s[q] == ch) {
                        var m = 0; while (q + m < to && s[q + m] == ch) m++
                        if (m == n) return q
                        q += m
                    } else q++
                }
                return -1
            }

            private class LinkSpan(val textFrom: Int, val textTo: Int, val url: String, val end: Int)

            /** `[text](url "title")` starting at the '['; brackets may nest; null when it is not a link. */
            private fun linkAt(open: Int, to: Int): LinkSpan? {
                var depth = 0; var q = open
                while (q < to) {
                    val c = s[q]
                    if (c == '\\') { q += 2; continue }
                    if (c == '`') { val n = runLen(q, to, '`'); val cl = findRun(q + n, to, '`', n); q = if (cl >= 0) cl + n else q + n; continue }
                    if (c == '[') depth++
                    if (c == ']') { depth--; if (depth == 0) break }
                    q++
                }
                if (q >= to || s[q] != ']' || q + 1 >= to || s[q + 1] != '(') return null
                val close = run {
                    var r = q + 2; var paren = 0
                    while (r < to) {
                        val c = s[r]
                        if (c == '\\') { r += 2; continue }
                        if (c == '(') paren++
                        if (c == ')') { if (paren == 0) break; paren-- }
                        r++
                    }
                    if (r < to) r else -1
                }
                if (close < 0) return null
                var dest = s.substring(q + 2, close).trim()
                val title = Regex("^(\\S+)\\s+(\"[^\"]*\"|'[^']*'|\\([^)]*\\))$").find(dest)
                if (title != null) dest = title.groupValues[1]
                if (dest.startsWith("<") && dest.endsWith(">")) dest = dest.substring(1, dest.length - 1)
                if (dest.contains(' ') || dest.contains('\n')) return null
                return LinkSpan(open + 1, q, dest, close + 1)
            }

            private fun runLen(at: Int, to: Int, ch: Char): Int { var n = 0; while (at + n < to && s[at + n] == ch) n++; return n }

            /** `**x**`, `*x*`, `__x__`, `_x_`, `~~x~~` starting at [p]: the styled run and where it ends, or null. */
            private fun emphasisAt(p: Int, to: Int): Pair<MdInline, Int>? {
                val ch = s[p]
                val len = runLen(p, to, ch)
                val tries = when {
                    ch == '~' -> if (len == 2) listOf(2) else emptyList()
                    len >= 2 -> listOf(2, 1)
                    else -> listOf(1)
                }
                for (n in tries) {
                    val innerFrom = p + n
                    if (innerFrom >= to || s[innerFrom].isWhitespace()) continue        // an opener is followed by text
                    if (ch == '_' && p > 0 && s[p - 1].isLetterOrDigit()) continue      // no intraword underscores
                    var q = innerFrom + (if (len > n && ch != '~') len - n else 0)
                    while (q < to) {
                        val c = s[q]
                        if (c == '\\') { q += 2; continue }
                        if (c == '`') { val m = runLen(q, to, '`'); val cl = findRun(q + m, to, '`', m); q = if (cl >= 0) cl + m else q + m; continue }
                        if (c == ch) {
                            val m = runLen(q, to, ch)
                            val closeAt = q + m - n                                   // use the end of a longer run
                            val okLen = if (ch == '~') m == 2 else m >= n
                            if (okLen && closeAt > innerFrom && !s[q - 1].isWhitespace()
                                && !(ch == '_' && q + m < to && s[q + m].isLetterOrDigit())) {
                                val kind = when { ch == '~' -> MdInline.Kind.STRIKE; n == 2 -> MdInline.Kind.STRONG; else -> MdInline.Kind.EMPH }
                                return MdInline.Styled(kind, merge(run(innerFrom, closeAt))) to closeAt + n
                            }
                            q += m; continue
                        }
                        q++
                    }
                }
                return null
            }
        }
    }
}
