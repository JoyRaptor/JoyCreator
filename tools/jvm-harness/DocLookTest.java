import com.fadcam.markdoc.Block;
import com.fadcam.markdoc.DocCss;
import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.DocLooks;
import com.fadcam.markdoc.DocScroll;
import com.fadcam.markdoc.DocStrips;
import com.fadcam.markdoc.DocStyle;
import com.fadcam.markdoc.MdParser;
import com.fadcam.markdoc.TextMeasurer;

import java.util.List;

/**
 * DOC-1 A1/E1 on the PC, over the DOC-1a engine: the five shipped looks (Clean dark default, all readable, all lay out, faces
 * reach the fonts), an imported Obsidian theme file read safely (dark/light halves, var() chains and fallbacks, sizes in em and
 * px, @media, nothing loaded: @import, @font-face and url() refused even inside a variable), the strip cache's arithmetic, the
 * Outline tab's rows and the 0..1 position Studio keys, and the prompter's speed scrubber.
 */
public class DocLookTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what); }
    }

    static boolean near(float a, float b) { return Math.abs(a - b) < 0.01f; }

    /** Same fixed fake as MarkdocTest; records the faces it was asked about. */
    static final java.util.Set<TextMeasurer.Face> seen = java.util.EnumSet.noneOf(TextMeasurer.Face.class);
    static final TextMeasurer FAKE = new TextMeasurer() {
        @Override public float width(String text, Font f) {
            if (!f.mono) seen.add(f.face);
            float k = f.mono ? 0.6f : (f.bold ? 0.55f : 0.5f);
            return text.length() * f.size * k;
        }
        @Override public float lineHeight(Font f) { return f.size * 1.25f; }
    };

    public static void main(String[] args) {
        css();
        modernTheme();
        looks();
        strips();
        outline();
        scrubber();
        System.out.println(fail == 0 ? "DocLookTest: all " + pass + " passed" : "DocLookTest: " + pass + " passed, " + fail + " FAILED");
        if (fail > 0) System.exit(1);
    }

    /** Each channel (and alpha) within 2 steps: CSS rounding differs a step between readers. */
    static boolean nearColour(Integer a, int b) {
        if (a == null) return false;
        for (int sh = 0; sh <= 24; sh += 8) if (Math.abs(((a >>> sh) & 0xFF) - ((b >>> sh) & 0xFF)) > 2) return false;
        return true;
    }

    /**
     * DOC-1l: a theme file laid out like current Obsidian community themes (tools/jvm-harness/fixtures/obsidian-theme-modern.css):
     * colours built from hue/saturation/lightness numbers with hsl(var()) and calc(), var() fallbacks that hold brackets,
     * color-mix, rgb() with a slash, light and dark halves on body.theme-*, rules behind :is(), CSS nesting, a Style Settings
     * block, keyframes, a data: font and a remote import.
     */
    static void modernTheme() {
        String css;
        try {
            css = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/jvm-harness/fixtures/obsidian-theme-modern.css")),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) { check(false, "modern theme: fixture file read " + e); return; }
        long t0 = System.nanoTime();
        DocCss.Result r = DocCss.parse(css);
        double ms = (System.nanoTime() - t0) / 1e6;
        DocLook d = r.look, base = DocLooks.cleanDark();
        check(nearColour(d.background, 0xFF181B20), "modern theme: page colour from hsl(var(--base-h), var(--base-s), var(--base-l)) " + Integer.toHexString(d.background));
        check(nearColour(d.text, 0xFFD5DAE2), "modern theme: text colour " + Integer.toHexString(d.text));
        check(nearColour(d.muted, 0xFF8A929E), "modern theme: muted colour " + Integer.toHexString(d.muted));
        check(nearColour(d.link, 0xFF39AEE1), "modern theme: link from an accent built with calc() on each hsl part " + Integer.toHexString(d.link));
        check(nearColour(d.codeBg, 0xFF21252C), "modern theme: code box from calc(var(--base-l) + 4%) " + Integer.toHexString(d.codeBg));
        check(nearColour(d.codeText, 0xFFEAB886), "modern theme: code text from a var() fallback holding hsl(...) " + Integer.toHexString(d.codeText));
        check(nearColour(d.quoteBar, 0xFF39AEE1), "modern theme: quote bar from var(--unset, var(--text-accent)) " + Integer.toHexString(d.quoteBar));
        check(nearColour(d.rule, 0x1FD5DAE2), "modern theme: rule from color-mix(in srgb, text 12%, transparent) " + Integer.toHexString(d.rule));
        check(nearColour(d.tableLine, 0x1AFFFFFF), "modern theme: table lines from rgb(255 255 255 / 10%) " + Integer.toHexString(d.tableLine));
        check(nearColour(d.tableHeaderBg, 0xFF252A31), "modern theme: table header from space-separated hsl with calc " + Integer.toHexString(d.tableHeaderBg));
        check(d.heading == d.text, "modern theme: headings take the text colour (no --h1-color)");
        check(near(d.headingScale[0], 2.1f) && near(d.headingScale[1], 1.6f) && near(d.headingScale[5], 0.92f),
                "modern theme: heading sizes from --hN-size " + java.util.Arrays.toString(d.headingScale));
        check(d.headingBold, "modern theme: --h1-weight 700 is bold");
        check(d.bodyFace == TextMeasurer.Face.SERIF && d.headingFace == TextMeasurer.Face.SERIF, "modern theme: Literata/Georgia serif text and headings");
        check(d.bodyScale >= 16f / 16f - 0.01f && d.bodyScale <= 17f / 16f + 0.01f, "modern theme: body size 16-17 px " + d.bodyScale);
        check(near(d.lineSpacing, 1.55f / 1.17f), "modern theme: line height " + d.lineSpacing);
        String refused = String.join(" | ", r.refused);
        check(refused.contains("@import") && refused.contains("@font-face"), "modern theme: the import and the data: font refused, nothing loaded " + refused);
        check(d.background != 0xFF000000, "modern theme: an opt-in class (.theme-dark.harbour-oled) does not take over the page colour");
        check(ms < 200, "modern theme: read in " + ms + " ms");
        DocLook light = DocCss.parse(css, base, "h", "Harbour", false).look;
        check(nearColour(light.background, 0xFFF9F8F6) && nearColour(light.text, 0xFF28251F) && nearColour(light.codeBg, 0xFFEEECE7)
                        && nearColour(light.link, 0xFF2295D3),
                "modern theme: the light half " + Integer.toHexString(light.background) + " " + Integer.toHexString(light.text) + " "
                        + Integer.toHexString(light.codeBg) + " " + Integer.toHexString(light.link));
        check(contrast(d.text, d.background) >= 7 && contrast(light.text, light.background) >= 7, "modern theme: both halves read (contrast 7:1 or more)");
        // the pieces on their own
        check(nearColour(DocCss.colour("color-mix(in srgb, #ff0000 25%, #0000ff)"), 0xFF4000BF), "color-mix: 25% red into blue");
        check(nearColour(DocCss.colour("color-mix(in srgb, white, black)"), 0xFF808080), "color-mix: no shares is half and half");
        check(DocCss.colour("color-mix(in oklch, white, black)") == null, "color-mix: other colour spaces are not guessed");
        DocLook bad = DocCss.parse(":root{--background-primary: hsl(10, 10%, calc(5% + 3px)); --text-normal: hsl(0,0%,calc(100% / 0))}").look;
        check(bad.background == base.background && bad.text == base.text, "calc: mixed units and dividing by zero are unreadable, not wrong");
        DocLook nest = DocCss.parse(":root{--l: 40%; --background-primary: hsl(0, 0%, calc((var(--l) + 10%) * 2))}").look;
        check(nearColour(nest.background, 0xFFFFFFFF), "calc: brackets inside, 100% lightness is white " + Integer.toHexString(nest.background));
    }

    static void css() {
        check(DocCss.colour("#fff") == 0xFFFFFFFF && DocCss.colour("#102030") == 0xFF102030 && DocCss.colour("#10203080") == 0x80102030,
                "colour: #rgb, #rrggbb, #rrggbbaa");
        check(DocCss.colour("rgb(16, 32, 48)") == 0xFF102030 && DocCss.colour("rgba(255,0,0,0.5)") == 0x80FF0000
                && DocCss.colour("hsl(0, 100%, 50%)") == 0xFFFF0000 && DocCss.colour("white") == 0xFFFFFFFF, "colour: rgb(), rgba(), hsl(), names");
        check(DocCss.colour("#ggg") == null && DocCss.colour("banana") == null && DocCss.colour("rgb(1,2)") == null, "colour: junk is null");

        String theme = String.join("\n",
                "@import url(\"https://fonts.example/x.css\");",
                "@font-face { font-family: X; src: url(x.woff2); }",
                "/* a comment { with braces } */",
                ".theme-light { --background-primary: #ffffff; --text-normal: #111111; }",
                ".theme-dark {",
                "  --background-primary: #1b1b1f;",
                "  --text-normal: rgb(220, 221, 222);",
                "  --text-accent: #ff77aa;",
                "  --h1-size: 2.5em;",
                "  --h2-size: 32px;",
                "  --font-text: \"Georgia\", serif;",
                "  --code-background: var(--missing, #222222);",
                "  --hr-color: var(--text-accent);",
                "  --line-height-normal: 1.6;",
                "}",
                "body { background-image: url(evil.png); }",
                ".markdown-preview-view blockquote { border-left: 3px solid #00ff00 !important; }",
                ".workspace-ribbon { color: red; }",
                "@media (min-width: 400px) { h3 { font-size: 20px; } }");
        DocCss.Result r = DocCss.parse(theme);
        DocLook s = r.look;
        check(s.background == 0xFF1B1B1F && s.text == 0xFFDCDDDE, "css: dark theme taken, light skipped " + Integer.toHexString(s.background));
        check(s.link == 0xFFFF77AA, "css: accent becomes link colour");
        check(near(s.headingScale[0], 2.5f) && near(s.headingScale[1], 2f), "css: h1 in em and h2 in px become heading scales");
        check(near(s.headingScale[2], 1.25f), "css: h3 inside @media read");
        check(s.codeBg == 0xFF222222 && s.rule == 0xFFFF77AA, "css: var() fallback and var() chain");
        check(s.bodyFace == TextMeasurer.Face.SERIF && s.headingFace == TextMeasurer.Face.SERIF, "css: serif family, headings follow");
        check(s.quoteBar == 0xFF00FF00, "css: blockquote border shorthand colour, !important dropped " + Integer.toHexString(s.quoteBar));
        check(near(s.lineSpacing, 1.6f / 1.17f), "css: line height read " + s.lineSpacing);
        boolean imp = false, ff = r.refused.contains("@font-face"), bg = false;
        for (String x : r.refused) { imp |= x.startsWith("@import"); bg |= x.startsWith("background-image: url("); }
        check(imp && ff && bg, "css: @import, @font-face and url() refused, nothing loaded " + r.refused);
        DocCss.Result sneaky = DocCss.parse(":root { --background-primary: url(https://x.example/a.png); --text-normal: #123456 }");
        check(sneaky.refused.size() == 1 && sneaky.look.background == DocLooks.cleanDark().background && sneaky.look.text == 0xFF123456,
                "css: a url() in a theme variable is refused, never stored " + sneaky.refused);
        check(r.ignored >= 1, "css: unknown selectors ignored");
        DocLook light = DocCss.parse(theme, DocLooks.cleanDark(), "t", "T", false).look;
        check(light.background == 0xFFFFFFFF && light.text == 0xFF111111, "css: the light half when asked");
        check(DocCss.parse("}}{{;;: :{ @@@ url(").look.background == DocLooks.cleanDark().background, "css: junk never throws, keeps the base");
        DocLook empty = DocCss.parse("").look, base = DocLooks.cleanDark();
        check(empty.background == base.background && empty.text == base.text && empty.lineSpacing == base.lineSpacing
                && empty.bodyFace == base.bodyFace, "css: an empty file is the base look");
        check(DocCss.parse(":root{--a:var(--b);--b:var(--a);--text-normal:var(--a)}").look.text == base.text, "css: a var loop resolves to nothing");
        DocLook paper = DocLooks.byId(DocLooks.PAPER);
        DocLook over = DocCss.parse(":root{--text-normal:#010203}", paper, "p2", "P2", true).look;
        check(over.text == 0xFF010203 && over.bodyFace == TextMeasurer.Face.SERIF && paper.text != 0xFF010203,
                "css: read over another look keeps the rest of it and never changes the original");
        DocLook big = DocCss.parse("body { font-size: 24px } h1 { font-weight: 400; font-family: 'JetBrains Mono' }").look;
        check(near(big.bodyScale, 1.5f) && !big.headingBold && big.headingFace == TextMeasurer.Face.MONO && big.bodyFace == TextMeasurer.Face.SANS,
                "css: body size, heading weight and a heading face of its own");
    }

    static void looks() {
        List<DocLook> all = DocLooks.all();
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (DocLook l : all) ids.add(l.id);
        check(all.size() == 5 && ids.size() == 5 && all.get(0).id.equals(DocLooks.CLEAN_DARK), "looks: five, unique ids, Clean dark first");
        check(DocLooks.byId("gone").id.equals(DocLooks.CLEAN_DARK) && DocLooks.byId(null).id.equals(DocLooks.CLEAN_DARK), "looks: unknown id opens Clean dark");
        DocLook a = DocLooks.byId(DocLooks.OBSIDIAN);
        a.text = 0;
        check(DocLooks.byId(DocLooks.OBSIDIAN).text != 0, "looks: each call is a fresh copy");
        for (DocLook l : all) {
            check(contrast(l.text, l.background) >= 7.0, "looks: " + l.id + " text reads on its background " + contrast(l.text, l.background));
            check(contrast(l.link, l.background) >= 4.5 && contrast(l.heading, l.background) >= 4.5, "looks: " + l.id + " links and headings readable");
            check(contrast(l.codeText, l.codeBg) >= 4.5, "looks: " + l.id + " code readable on its box");
        }
        List<Block> sample = MdParser.parse("# Title\n\ntext with **bold**\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n- [x] done\n\n```\ncode\n```");
        for (DocLook l : all) {
            seen.clear();
            DocLayout d = DocLayout.of(sample, 800f, l.style(800f), l.measurer(FAKE));
            check(!d.lines.isEmpty() && d.height > 0, "looks: " + l.id + " lays out");
            check(seen.size() == 1 && seen.contains(l.bodyFace), "looks: " + l.id + " faces reach the measurer " + seen);
        }
        check(DocLooks.byId(DocLooks.TYPEWRITER).bodyFace == TextMeasurer.Face.MONO && DocLooks.byId(DocLooks.PAPER).bodyFace == TextMeasurer.Face.SERIF,
                "looks: Typewriter is monospaced, Paper serif");
        DocLook plain = DocLooks.cleanDark();
        DocLook airy = DocLooks.cleanDark();
        airy.lineSpacing = plain.lineSpacing * 2;
        float h1 = DocLayout.of(sample, 800f, plain.style(800f), plain.measurer(FAKE)).height;
        float h2 = DocLayout.of(sample, 800f, airy.style(800f), airy.measurer(FAKE)).height;
        check(h2 > h1 * 1.3f, "looks: line spacing makes a taller page " + h1 + " -> " + h2);
        DocStyle bs = DocLooks.byId(DocLooks.BIG_PROMPTER).style(800f), cs = plain.style(800f);
        check(bs.base > cs.base * 1.5f && bs.listIndent > cs.listIndent && bs.margin > cs.margin, "looks: Big prompter is bigger, indents and margins grow with it");
        check(plain.measurer(FAKE) != FAKE && copyAt1().measurer(FAKE) == FAKE, "looks: spacing 1 hands back the host's own measurer");
    }

    static DocLook copyAt1() {
        DocLook l = DocLooks.cleanDark();
        l.lineSpacing = 1f;
        return l;
    }

    static void strips() {
        DocStrips s = new DocStrips(512, 2000f);
        check(s.count() == 4 && s.top(3) == 1536f, "strips: count and tops");
        int[] v = s.visible(0, 600);
        check(v[0] == 0 && v[1] == 1, "strips: window at the top overlaps two");
        v = s.visible(1500, 800);
        check(v[0] == 2 && v[1] == 3, "strips: window past the end is clamped");
        v = s.visible(512, 512);
        check(v[0] == 1 && v[1] == 1, "strips: a window exactly on one strip is one strip");
        int[] k = s.keep(1024, 300);
        check(k[0] == 1 && k[1] == 3, "strips: keep one either side");
        k = s.keep(0, 100);
        check(k[0] == 0 && k[1] == 1, "strips: keep clamps at the top");
        check(s.visible(0, 0) == null && s.keep(10, -1) == null, "strips: no window, no strips");
        check(new DocStrips(512, 0f).count() == 1, "strips: an empty document is one strip");
        boolean threw = false;
        try { new DocStrips(0, 10f); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "strips: zero strip height refused");
    }

    static void outline() {
        StringBuilder md = new StringBuilder("# One\n\n");
        for (int i = 0; i < 30; i++) md.append("line ").append(i).append("\n\n");
        md.append("## Two\n\n");
        for (int i = 0; i < 30; i++) md.append("more ").append(i).append("\n\n");
        md.append("### Three\n\nend");
        DocLook l = DocLooks.cleanDark();
        DocLayout d = DocLayout.of(MdParser.parse(md.toString()), 600f, l.style(600f), l.measurer(FAKE));
        float view = 400f;
        List<DocScroll.OutlineEntry> o = DocScroll.outline(d, view);
        check(o.size() == 3 && o.get(0).title.equals("One") && o.get(1).level == 2 && o.get(2).title.equals("Three"), "outline: titles and levels in order");
        check(o.get(0).scroll == 0f && o.get(0).progress == 0f, "outline: the first heading opens at the very top");
        boolean same = true, back = true;
        for (int i = 0; i < o.size(); i++) {
            same &= o.get(i).scroll == DocScroll.toHeading(d, view, i);
            back &= Math.abs(DocScroll.atProgress(d, view, o.get(i).progress) - o.get(i).scroll) < 0.5f;
        }
        check(same, "outline: each row's scroll is the jump to that heading");
        check(back, "outline: each row's 0..1 goes back to its scroll exactly");
        check(o.get(1).progress > 0f && o.get(1).progress < 1f && o.get(2).progress >= o.get(1).progress, "outline: progress climbs down the page");
        check(DocScroll.outline(DocLayout.of(MdParser.parse("no headings"), 600f, l.style(600f), FAKE), view).isEmpty(), "outline: none without headings");
    }

    static void scrubber() {
        check(DocScroll.speedFromScrubber(0, 100, 500, 0.08f) == 0 && DocScroll.speedFromScrubber(5, 100, 500, 0.08f) == 0, "scrubber: dead zone");
        check(DocScroll.speedFromScrubber(100, 100, 500, 0.08f) == 500 && DocScroll.speedFromScrubber(-300, 100, 500, 0.08f) == -500, "scrubber: full push, clamped");
        float half = DocScroll.speedFromScrubber(54, 100, 500, 0.08f);
        check(half > 0 && half < 250, "scrubber: halfway is under half speed " + half);
        check(DocScroll.speedFromScrubber(10, 0, 500, 0.08f) == 0, "scrubber: no range, no speed");
    }

    static double lum(int c) {
        double r = chan((c >> 16) & 255), g = chan((c >> 8) & 255), b = chan(c & 255);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    static double chan(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    static double contrast(int a, int b) {
        double x = lum(a), y = lum(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }
}
