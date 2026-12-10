package cc.joycreator.joybrush.core.markdoc

/**
 * DOC-1 E1: an Obsidian-style CSS file read into a [DocStyle]. Only a safe subset is mapped: theme variables
 * (`--text-normal`, `--background-primary`, `--h1-size`, `--font-text`...) on `:root`, `body`, `.theme-dark` /
 * `.theme-light` and the reading view, plus colour, size, weight and family on `h1`-`h6`, `p`, `a`, `code`, `pre`,
 * `blockquote`, `hr`, `table`, `th`, `td`. Nothing is ever loaded: `@import`, `@font-face`, and any `url(...)` are
 * dropped and reported (DOC-1 gap 9). Unknown rules are ignored; the reader never throws.
 */
object DocCss {

    class Result(val style: DocStyle, val refused: List<String>, val ignored: Int)

    /** [dark]: which of `.theme-dark` / `.theme-light` to take when a theme has both. */
    @kotlin.jvm.JvmStatic
    fun parse(css: String, base: DocStyle = DocStyle.DEFAULT, dark: Boolean = true): Result {
        val refused = ArrayList<String>()
        var ignored = 0
        val src = stripComments(css)
        val vars = LinkedHashMap<String, String>()
        val elem = LinkedHashMap<String, MutableMap<String, String>>()

        for (rule in rules(src, refused)) {
            val decls = declarations(rule.body, refused)
            for (sel in rule.selectors) {
                val s = sel.trim().lowercase()
                val themeOk = when {
                    s.contains(".theme-dark") -> dark
                    s.contains(".theme-light") -> !dark
                    else -> true
                }
                if (!themeOk) continue
                val isRoot = s == ":root" || s == "body" || s == "html" || s == ".theme-dark" || s == ".theme-light" ||
                    s.endsWith(".markdown-preview-view") || s.endsWith(".markdown-rendered") || s == "body.theme-dark" || s == "body.theme-light"
                val tag = s.substringAfterLast(' ').substringAfterLast('>').trim()
                val known = tag in TAGS
                if (!isRoot && !known) { ignored++; continue }
                for ((k, v) in decls) {
                    if (k.startsWith("--")) vars[k] = v
                    else elem.getOrPut(if (isRoot) "body" else tag) { LinkedHashMap() }[k] = v
                }
            }
        }

        fun v(name: String): String? = vars[name]?.let { resolve(it, vars, 0) }
        fun e(tag: String, prop: String): String? = elem[tag]?.get(prop)?.let { resolve(it, vars, 0) }

        var st = base
        // body size first: em sizes below are relative to it
        val bodyPx = (v("--font-text-size") ?: e("body", "font-size") ?: e("p", "font-size"))?.let { length(it, base.bodySize, 16f) }
        if (bodyPx != null && bodyPx in 6f..96f) st = st.copy(bodySize = bodyPx)
        val em = st.bodySize

        fun col(vararg tries: String?): Int? = tries.firstNotNullOfOrNull { it?.let { c -> colour(c) } }

        col(v("--background-primary"), e("body", "background-color"), e("body", "background"))?.let { st = st.copy(background = it) }
        col(v("--text-normal"), e("body", "color"), e("p", "color"))?.let { st = st.copy(text = it, codeText = it) }
        col(v("--text-muted"))?.let { st = st.copy(muted = it, checkbox = it) }
        col(e("a", "color"), v("--link-color"), v("--text-accent"), v("--interactive-accent"))?.let { st = st.copy(link = it, checkboxOn = it, quoteBar = it) }
        col(v("--h1-color"), v("--text-title-h1"), e("h1", "color"), v("--text-normal"))?.let { st = st.copy(heading = it) }
        col(v("--code-background"), e("code", "background-color"), e("code", "background"), e("pre", "background-color"), e("pre", "background"))?.let { st = st.copy(codeBg = it) }
        col(v("--code-normal"), e("code", "color"))?.let { st = st.copy(codeText = it) }
        col(v("--blockquote-border-color"), e("blockquote", "border-left-color"), borderColour(e("blockquote", "border-left")))?.let { st = st.copy(quoteBar = it) }
        col(v("--blockquote-color"), e("blockquote", "color"))?.let { st = st.copy(quoteText = it) }
        col(v("--hr-color"), e("hr", "border-color"), e("hr", "border-top-color"), borderColour(e("hr", "border-top")), borderColour(e("hr", "border")))?.let { st = st.copy(rule = it) }
        col(v("--table-border-color"), e("table", "border-color"), e("td", "border-color"), e("th", "border-color"), borderColour(e("td", "border")))?.let { st = st.copy(tableLine = it) }
        col(v("--table-header-background"), e("th", "background-color"), e("th", "background"))?.let { st = st.copy(tableHeaderBg = it) }
        col(v("--checkbox-color"))?.let { st = st.copy(checkboxOn = it) }

        val scale = st.headingScale.toMutableList()
        for (n in 1..6) {
            val raw = v("--h$n-size") ?: e("h$n", "font-size") ?: continue
            val px = length(raw, em, 16f) ?: continue
            if (px in 4f..400f) scale[n - 1] = px / em
        }
        st = st.copy(headingScale = scale)
        (v("--h1-weight") ?: e("h1", "font-weight"))?.let { w -> weight(w)?.let { st = st.copy(headingBold = it) } }
        (v("--line-height-normal") ?: e("body", "line-height") ?: e("p", "line-height"))?.let { lh ->
            lineHeight(lh, em)?.let { if (it in 0.9f..3f) st = st.copy(lineSpacing = it / 1.17f) }   // CSS line-height is over the em box; ours is over ascent+descent (~1.17 em)
        }
        (v("--font-text") ?: v("--font-text-theme") ?: e("body", "font-family") ?: e("p", "font-family"))?.let { st = st.copy(bodyFamily = family(it)) }
        // headings follow the text's family unless the theme names their own
        val headFont = v("--h1-font") ?: e("h1", "font-family")
        if (headFont != null) st = st.copy(headingFamily = family(headFont))
        else if (v("--font-text") != null || v("--font-text-theme") != null || e("body", "font-family") != null || e("p", "font-family") != null) st = st.copy(headingFamily = st.bodyFamily)
        return Result(st, refused, ignored)
    }

    private val TAGS = setOf("h1", "h2", "h3", "h4", "h5", "h6", "p", "a", "code", "pre", "blockquote", "hr", "table", "th", "td", "body")

    private class Rule(val selectors: List<String>, val body: String)

    private fun stripComments(s: String): String = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL).replace(s, " ")

    /** Top-level rules; at-rules are dropped (an @media block's rules are read too, as most themes put nothing risky there). */
    private fun rules(src: String, refused: MutableList<String>): List<Rule> {
        val out = ArrayList<Rule>()
        var i = 0
        while (i < src.length) {
            val brace = src.indexOf('{', i)
            val semi = src.indexOf(';', i)
            if (semi in i until (if (brace < 0) src.length else brace)) {
                // a statement at-rule: @import, @charset, @namespace
                val stmt = src.substring(i, semi).trim()
                if (stmt.startsWith("@")) refused.add(stmt.take(80))
                i = semi + 1; continue
            }
            if (brace < 0) break
            val head = src.substring(i, brace).trim()
            val close = matching(src, brace)
            val body = src.substring(brace + 1, if (close < 0) src.length else close)
            i = if (close < 0) src.length else close + 1
            when {
                head.startsWith("@font-face", true) -> refused.add("@font-face")
                head.startsWith("@media", true) || head.startsWith("@supports", true) -> out.addAll(rules(body, refused))
                head.startsWith("@") -> refused.add(head.take(80))
                head.isNotEmpty() -> out.add(Rule(head.split(','), body))
            }
        }
        return out
    }

    private fun matching(s: String, open: Int): Int {
        var depth = 0
        for (k in open until s.length) {
            if (s[k] == '{') depth++
            if (s[k] == '}') { depth--; if (depth == 0) return k }
        }
        return -1
    }

    private fun declarations(body: String, refused: MutableList<String>): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for (d in body.split(';')) {
            val c = d.indexOf(':')
            if (c <= 0) continue
            val k = d.substring(0, c).trim().lowercase()
            var v = d.substring(c + 1).trim().removeSuffix("!important").trim()
            if (k.isEmpty() || v.isEmpty() || '{' in k) continue
            if (Regex("url\\s*\\(", RegexOption.IGNORE_CASE).containsMatchIn(v) || v.contains("expression(", true)) {
                refused.add("$k: ${v.take(60)}"); continue
            }
            out.add(k to v)
        }
        return out
    }

    /** var(--x, fallback), up to a few levels deep (a loop resolves to nothing). */
    private fun resolve(v: String, vars: Map<String, String>, depth: Int): String? {
        if (depth > 8) return null
        val m = Regex("var\\(\\s*(--[A-Za-z0-9_-]+)\\s*(?:,\\s*([^)]*))?\\)").find(v) ?: return v
        val sub = vars[m.groupValues[1]]?.let { resolve(it, vars, depth + 1) } ?: m.groupValues[2].ifBlank { null }?.let { resolve(it, vars, depth + 1) } ?: return null
        return resolve(v.replaceRange(m.range, sub), vars, depth + 1)
    }

    // ── values ───────────────────────────────────────────────────────────────

    private val NAMED = mapOf(
        "black" to 0xFF000000.toInt(), "white" to 0xFFFFFFFF.toInt(), "transparent" to 0x00000000,
        "red" to 0xFFFF0000.toInt(), "green" to 0xFF008000.toInt(), "blue" to 0xFF0000FF.toInt(), "gray" to 0xFF808080.toInt(),
        "grey" to 0xFF808080.toInt(), "silver" to 0xFFC0C0C0.toInt(), "navy" to 0xFF000080.toInt(), "teal" to 0xFF008080.toInt(),
        "purple" to 0xFF800080.toInt(), "orange" to 0xFFFFA500.toInt(), "yellow" to 0xFFFFFF00.toInt(), "cyan" to 0xFF00FFFF.toInt(),
        "magenta" to 0xFFFF00FF.toInt(), "ivory" to 0xFFFFFFF0.toInt(), "beige" to 0xFFF5F5DC.toInt(), "wheat" to 0xFFF5DEB3.toInt(),
    )

    /** #rgb, #rgba, #rrggbb, #rrggbbaa, rgb(a)(), hsl(a)(), the plain colour names; null for anything else. */
    @kotlin.jvm.JvmStatic
    fun colour(raw: String): Int? {
        val s = raw.trim().lowercase()
        NAMED[s]?.let { return it }
        if (s.startsWith("#")) {
            val h = s.substring(1)
            if (!h.all { it in "0123456789abcdef" }) return null
            fun hx(t: String) = t.toLong(16).toInt()
            return when (h.length) {
                3 -> argb(255, hx("${h[0]}${h[0]}"), hx("${h[1]}${h[1]}"), hx("${h[2]}${h[2]}"))
                4 -> argb(hx("${h[3]}${h[3]}"), hx("${h[0]}${h[0]}"), hx("${h[1]}${h[1]}"), hx("${h[2]}${h[2]}"))
                6 -> argb(255, hx(h.substring(0, 2)), hx(h.substring(2, 4)), hx(h.substring(4, 6)))
                8 -> argb(hx(h.substring(6, 8)), hx(h.substring(0, 2)), hx(h.substring(2, 4)), hx(h.substring(4, 6)))
                else -> null
            }
        }
        val fn = Regex("^(rgba?|hsla?)\\(([^)]*)\\)$").find(s) ?: return null
        val parts = fn.groupValues[2].split(Regex("[,/\\s]+")).filter { it.isNotEmpty() }
        if (parts.size < 3) return null
        fun num(t: String, full: Float): Float? = if (t.endsWith("%")) t.dropLast(1).toFloatOrNull()?.let { it / 100f * full } else t.toFloatOrNull()
        val alpha = parts.getOrNull(3)?.let { num(it, 1f) }?.coerceIn(0f, 1f) ?: 1f
        return if (fn.groupValues[1].startsWith("rgb")) {
            val r = num(parts[0], 255f) ?: return null; val g = num(parts[1], 255f) ?: return null; val b = num(parts[2], 255f) ?: return null
            argb((alpha * 255 + 0.5f).toInt(), r.toInt().coerceIn(0, 255), g.toInt().coerceIn(0, 255), b.toInt().coerceIn(0, 255))
        } else {
            val hDeg = parts[0].removeSuffix("deg").toFloatOrNull() ?: return null
            val sat = num(parts[1], 1f) ?: return null; val lig = num(parts[2], 1f) ?: return null
            hsl(hDeg, sat.coerceIn(0f, 1f), lig.coerceIn(0f, 1f), alpha)
        }
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun hsl(h: Float, s: Float, l: Float, a: Float): Int {
        val c = (1 - kotlin.math.abs(2 * l - 1)) * s
        val hp = ((h % 360 + 360) % 360) / 60f
        val x = c * (1 - kotlin.math.abs(hp % 2 - 1))
        val (r1, g1, b1) = when {
            hp < 1 -> Triple(c, x, 0f); hp < 2 -> Triple(x, c, 0f); hp < 3 -> Triple(0f, c, x)
            hp < 4 -> Triple(0f, x, c); hp < 5 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        val m = l - c / 2
        fun ch(v: Float) = ((v + m) * 255 + 0.5f).toInt().coerceIn(0, 255)
        return argb((a * 255 + 0.5f).toInt(), ch(r1), ch(g1), ch(b1))
    }

    private fun borderColour(shorthand: String?): String? = shorthand?.split(Regex("\\s+"))?.firstOrNull { colour(it) != null }

    /** px, em, rem, %, pt; [em] is the body size, [rem] the root's. */
    private fun length(raw: String, em: Float, rem: Float): Float? {
        val s = raw.trim().lowercase()
        val m = Regex("^(-?[0-9]*\\.?[0-9]+)(px|em|rem|%|pt)?$").find(s) ?: return null
        val n = m.groupValues[1].toFloatOrNull() ?: return null
        return when (m.groupValues[2]) {
            "px", "" -> n
            "em" -> n * em
            "rem" -> n * rem
            "%" -> n / 100f * em
            "pt" -> n * 4f / 3f
            else -> null
        }
    }

    /** Line height as a multiple of the em: unitless, %, em or px. */
    private fun lineHeight(raw: String, em: Float): Float? {
        val s = raw.trim().lowercase()
        if (s == "normal") return 1.2f
        s.toFloatOrNull()?.let { return it }
        return length(s, em, 16f)?.let { if (s.endsWith("px") || s.endsWith("rem") || s.endsWith("pt")) it / em else it / em }
    }

    private fun weight(raw: String): Boolean? {
        val s = raw.trim().lowercase()
        return when (s) { "bold", "bolder" -> true; "normal", "lighter" -> false; else -> s.toIntOrNull()?.let { it >= 600 } }
    }

    private fun family(raw: String): DocFont.Family {
        val s = raw.lowercase()
        val first = s.split(',').map { it.trim().trim('"', '\'') }
        for (f in first) {
            if (f == "monospace" || "mono" in f || "code" in f || "courier" in f || "consol" in f || "menlo" in f) return DocFont.Family.MONO
            if (f == "serif" || "georgia" in f || "times" in f || "garamond" in f || "merriweather" in f || "lora" in f || "baskerville" in f || "palatino" in f || ("serif" in f && "sans" !in f)) return DocFont.Family.SERIF
            if (f == "sans-serif" || "sans" in f || "inter" in f || "helvetica" in f || "arial" in f || "roboto" in f || "system-ui" in f || "-apple-system" in f) return DocFont.Family.SANS
        }
        return DocFont.Family.SANS
    }
}
