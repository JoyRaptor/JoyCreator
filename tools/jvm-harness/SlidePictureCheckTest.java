package com.fadcam.ui.faditor.slides;

import java.util.Base64;
import java.util.Random;

/**
 * The check of a card with pictures and fonts inside it: quick, and as strict as without them.
 * Run: bash tools/jvm-harness/run-slidepictures.sh
 */
public final class SlidePictureCheckTest {

    private static int passed, failed;

    private static void same(String what, String want, String got) {
        if (want == null ? got == null : want.equals(got)) passed++;
        else {
            failed++;
            System.out.println("FAIL " + what + ": " + got + ", not " + want);
        }
    }

    private static String data(int bytes) {
        byte[] b = new byte[bytes];
        new Random(7).nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
    }

    private static String card(String inBody, String inScript) {
        return "<!doctype html><html><head><meta charset=\"utf-8\"></head><body><div id=\"stage\"><div id=\"p\">Hi</div>" + inBody
                + "</div><script>const tl = gsap.timeline({ paused: true });" + inScript + "tl.to('#p', { x: 40, duration: 1 });Faditor.register(tl, 1000);</script></body></html>";
    }

    public static void main(String[] a) {
        String many = data(3000), late = "contains forbidden token: setTimeout(";
        String png = "data:image/png;base64,", one = "<img src=\"" + png + many + "\">";
        same("a picture", null, SlideContract.validate(card(one, "")));
        same("a font", null, SlideContract.validate(card("<style>@font-face{font-family:x;src:url(data:font/woff2;base64," + many + ")}</style>", "")));

        for (String kind : new String[]{png, "data:image/jpeg;name=a.jpg;base64,", "data:font/ttf;charset=utf-8;base64,", "data:application/font-woff;base64,",
                "data:application/x-font-ttf;base64,", "data:text/html;base64,", "data:image/svg+xml;base64,", "data:application/javascript;base64,"}) {
            String it = "'" + kind + many + "'";
            same("before " + kind, late, SlideContract.validate(card("", "setTimeout(f, 1);var x=" + it + ";")));
            same("after " + kind, late, SlideContract.validate(card("", "var x=" + it + ";setTimeout(f, 1);")));
            same("right after " + kind, late, SlideContract.validate(card("", "var x=" + it + "+setTimeout(f, 1);")));
            same("between two of " + kind, late, SlideContract.validate(card("", "var x=" + it + ",z=setTimeout(f, 1),y=" + it + ";")));
            // As script this is a label, a division and a call; its letters could all be a picture's.
            same("grown onto " + kind, late, SlideContract.validate(card("", "var image=1,png=1,base64=1;" + kind + many.replace("=", "") + "+setTimeout(f, 1);")));
            same("straight after " + kind, late, SlideContract.validate(card("", kind + "setTimeout(f, 1);")));
            same("the clock grown onto " + kind, "contains forbidden token: Date.now(", SlideContract.validate(card("", kind + many.replace("=", "") + "/Date.now();")));
        }
        same("half of it before, half after: no word is made", null, SlideContract.validate(card("", "var x='setTime" + png + many + "\"out('; ")));
        same("a page inside, in plain letters", late, SlideContract.validate(card("<iframe src=\"data:text/html,<script>setTimeout(f, 1)</script>\"></iframe>", "")));
        same("a drawing with a script", late, SlideContract.validate(card("<img src=\"data:image/svg+xml,<svg><script>setTimeout(f, 1)</script></svg>\">", "")));
        same("said to be a picture, but in plain letters", late, SlideContract.validate(card("<img src=\"data:image/png," + many + "setTimeout(\">", "")));
        same("two registers with a picture between", "must call Faditor.register(...) exactly once", SlideContract.validate(card(one, "Faditor.register(tl, 5);var x='" + png + many + "';")));
        same("an id behind a picture is found", null, SlideContract.validate(card(one + "<b id=\"q\">x</b>", "tl.to('#q', { x: 1 });")));
        same("a timeline's name grown onto a picture still counts", null, SlideContract.validateContent("<div id=\"stage\">x</div><script>data:image/png;base64," + many.replace("=", "") + "/tl.to(x)</script>"));
        same("a loose gsap.to grown onto one still doesn't", "true", String.valueOf(String.valueOf(SlideContract.validateContent("<div id=\"stage\">x</div><script>" + png + many.replace("=", "") + "/gsap.to(x)</script>")).startsWith("no animation is on the timeline")));
        same("one that isn't there is missed", "the script animates #q but no element has id=\"q\"", SlideContract.validate(card(one, "tl.to('#q', { x: 1 });")));

        for (String kind : SlideDesigns.KINDS) for (String mood : SlideDesigns.MOODS) for (boolean over : new boolean[]{false, true}) {
            same("our own " + kind + ", " + mood, null, SlideContract.validate(SlideDesigns.build(1080, 1920, kind, mood, "One\nTwo\nThree", 3000, over)));
        }
        same("our smallest", null, SlideContract.validate(SlideContract.buildFallbackHtml(1080, 1920, SlideContract.MODE_FULLSCREEN, "Hello", 3000)));

        long began = System.nanoTime();
        same("16 MB of pictures", null, SlideContract.validate(card("<img src=\"" + png + data(6 << 20) + "\"><img src=\"" + png + data(6 << 20) + "\">", "")));
        long ms = (System.nanoTime() - began) / 1_000_000;
        System.out.println("16 MB of pictures checked in " + ms + " ms");
        same("in under 8 seconds", "true", String.valueOf(ms < 8000));
        began = System.nanoTime();
        StringBuilder starts = new StringBuilder();
        for (int i = 0; i < 100_000; i++) starts.append(png).append("A ");
        same("a hundred thousand beginnings and no picture", null, SlideContract.validate(card("<pre>" + starts + "</pre>", "")));
        same("in under 8 seconds too", "true", String.valueOf((System.nanoTime() - began) / 1_000_000 < 8000));

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
