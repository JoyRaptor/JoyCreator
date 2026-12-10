package cc.joycreator.joybrush.core.markdoc

/** DOC-1 E1: the shipped looks and the Obsidian CSS subset (nothing loaded from anywhere). */
object DocCssTest {
    var pass = 0; var fail = 0
    fun check(what: String, ok: Boolean, detail: Any? = null) {
        if (ok) { pass++; println("PASS  $what") } else { fail++; println("FAIL  $what   ${detail ?: ""}") }
    }

    fun run() {
        check("colour: #rgb, #rrggbb, #rrggbbaa", DocCss.colour("#fff") == 0xFFFFFFFF.toInt() && DocCss.colour("#102030") == 0xFF102030.toInt() && DocCss.colour("#10203080") == 0x80102030.toInt())
        check("colour: rgb(), rgba(), hsl(), names", DocCss.colour("rgb(16, 32, 48)") == 0xFF102030.toInt() && DocCss.colour("rgba(255,0,0,0.5)") == 0x80FF0000.toInt()
                && DocCss.colour("hsl(0, 100%, 50%)") == 0xFFFF0000.toInt() && DocCss.colour("white") == 0xFFFFFFFF.toInt())
        check("colour: junk is null", DocCss.colour("#ggg") == null && DocCss.colour("banana") == null && DocCss.colour("rgb(1,2)") == null)

        val theme = """
            @import url("https://fonts.example/x.css");
            @font-face { font-family: X; src: url(x.woff2); }
            /* a comment { with braces } */
            .theme-light { --background-primary: #ffffff; --text-normal: #111111; }
            .theme-dark {
              --background-primary: #1b1b1f;
              --text-normal: rgb(220, 221, 222);
              --text-accent: #ff77aa;
              --h1-size: 2.5em;
              --h2-size: 32px;
              --font-text: "Georgia", serif;
              --code-background: var(--missing, #222222);
              --hr-color: var(--text-accent);
              --line-height-normal: 1.6;
            }
            body { background-image: url(evil.png); }
            .markdown-preview-view blockquote { border-left: 3px solid #00ff00 !important; }
            .workspace-ribbon { color: red; }
            @media (min-width: 400px) { h3 { font-size: 20px; } }
        """.trimIndent()
        val r = DocCss.parse(theme)
        val s = r.style
        check("css: dark theme taken, light skipped", s.background == 0xFF1B1B1F.toInt() && s.text == 0xFFDCDDDE.toInt(), Integer.toHexString(s.background))
        check("css: accent becomes link colour", s.link == 0xFFFF77AA.toInt())
        check("css: h1 in em and h2 in px become heading scales", kotlin.math.abs(s.headingScale[0] - 2.5f) < 0.01f && kotlin.math.abs(s.headingScale[1] - 2f) < 0.01f, s.headingScale)
        check("css: h3 inside @media read", kotlin.math.abs(s.headingScale[2] - 1.25f) < 0.01f, s.headingScale)
        check("css: var() fallback and var() chain", s.codeBg == 0xFF222222.toInt() && s.rule == 0xFFFF77AA.toInt())
        check("css: serif family", s.bodyFamily == DocFont.Family.SERIF && s.headingFamily == DocFont.Family.SERIF)
        check("css: blockquote border shorthand colour, !important dropped", s.quoteBar == 0xFF00FF00.toInt(), Integer.toHexString(s.quoteBar))
        check("css: line height read", kotlin.math.abs(s.lineSpacing - 1.6f / 1.17f) < 0.01f, s.lineSpacing)
        check("css: @import, @font-face and url() refused, nothing loaded", r.refused.any { it.startsWith("@import") } && r.refused.contains("@font-face") && r.refused.any { it.startsWith("background-image: url(") }, r.refused)
        val sneaky = DocCss.parse(":root { --background-primary: url(https://x.example/a.png); --text-normal: #123456 }")
        check("css: a url() in a theme variable is refused, never stored", sneaky.refused.size == 1 && sneaky.style.background == DocStyle.DEFAULT.background
                && sneaky.style.text == 0xFF123456.toInt(), sneaky.refused)
        check("css: unknown selectors ignored", r.ignored >= 1)
        val light = DocCss.parse(theme, dark = false).style
        check("css: the light half when asked", light.background == 0xFFFFFFFF.toInt() && light.text == 0xFF111111.toInt())
        check("css: junk never throws, keeps the base", DocCss.parse("}}{{;;: :{ @@@ url(").style.background == DocStyle.DEFAULT.background
                && DocCss.parse("").style == DocStyle.DEFAULT)
        check("css: a var loop resolves to nothing", DocCss.parse(":root{--a:var(--b);--b:var(--a);--text-normal:var(--a)}").style.text == DocStyle.DEFAULT.text)

        check("looks: five, unique ids, Clean dark first", DocLooks.ALL.size == 5 && DocLooks.ALL.map { it.id }.toSet().size == 5 && DocLooks.ALL[0] === DocLooks.CLEAN_DARK)
        check("looks: Typewriter is monospaced", DocLooks.byId("typewriter").style.body().family == DocFont.Family.MONO)
        check("looks: unknown id opens Clean dark", DocLooks.byId("gone") === DocLooks.CLEAN_DARK && DocLooks.byId(null) === DocLooks.CLEAN_DARK)
        check("looks: every look's text reads on its background", DocLooks.ALL.all { contrast(it.style.text, it.style.background) >= 7.0 }, DocLooks.ALL.map { it.id to contrast(it.style.text, it.style.background) })
        check("looks: links and headings readable too", DocLooks.ALL.all { contrast(it.style.link, it.style.background) >= 4.5 && contrast(it.style.heading, it.style.background) >= 4.5 })
        val sample = MarkDoc.parse("# T\n\ntext\n\n| a | b |\n|---|---|\n| 1 | 2 |")
        check("looks: every look lays out", DocLooks.ALL.all { DocLayout.build(sample, it.style, 400f, DocLayoutTest.Fake).lines.isNotEmpty() })
    }

    private fun lum(c: Int): Double {
        fun ch(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch((c shr 16) and 255) + 0.7152 * ch((c shr 8) and 255) + 0.0722 * ch(c and 255)
    }
    fun contrast(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
}
