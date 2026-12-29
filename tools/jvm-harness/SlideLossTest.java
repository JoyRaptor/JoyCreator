package com.fadcam.ui.faditor.slides;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Off device: what happens when Android takes a card's page away. How often it is made anew (PageLoss), and what is asked
 * before a film when cards could not be drawn (FilmCards). Run: tools/jvm-harness/run-slideloss.sh
 */
public final class SlideLossTest {

    private static int ok, bad;

    private static void check(String what, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) { ok++; return; }
        bad++;
        System.out.println("FAILED " + what + ": wanted " + want + ", got " + got);
    }

    private static final long MIN = 60_000, T = 5_000_000;

    public static void main(String[] a) throws Exception {
        crashes();
        lowMemory();
        cards();
        changed();
        shows();
        asks();
        draws();
        System.out.println("SlideLossTest: " + ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }

    private static void crashes() {
        PageLoss p = new PageLoss();
        check("never lost", false, p.gaveUp("a", T));
        check("the first crash is put right quietly", true, p.goesOn("a", T, true));
        check("and nothing is said", false, p.gaveUp("a", T));
        check("the second is not", false, p.goesOn("a", T + 3000, true));
        check("it stays so, also for a view made anew", true, p.gaveUp("a", T + 4000));
        p.askedFor("a");
        check("the person asks: it is tried", false, p.gaveUp("a", T + 5000));
        check("once: it crashes, and that is that", false, p.goesOn("a", T + 6000, true));
        check("given up again", true, p.gaveUp("a", T + 6000));
        p.askedFor("a");
        check("a kill after the person asked doesn't blame, but the crashes still count", false, p.goesOn("a", T + 7000, false));
        check("ten quiet minutes later it starts afresh", false, p.gaveUp("a", T + 7000 + 10 * MIN));
        check("and gets its quiet try again", true, p.goesOn("a", T + 7000 + 10 * MIN, true));
        PageLoss q = new PageLoss();
        int tries = 0;
        for (long at = T; at < T + 9 * MIN; at += 1000) if (!q.gaveUp("a", at) && q.goesOn("a", at, true)) tries++;
        check("a page that always crashes is made anew once in nine minutes", 1, tries);
    }

    private static void lowMemory() {
        PageLoss p = new PageLoss();
        check("short of memory 1", true, p.goesOn("a", T, false));
        check("short of memory 2", true, p.goesOn("a", T + 1000, false));
        check("short of memory 3", true, p.goesOn("a", T + 2000, false));
        check("a crash among them still gets its one try", true, p.goesOn("a", T + 2500, true));
        check("short of memory 4: enough", false, p.goesOn("a", T + 3000, false));
        check("the calm card", true, p.gaveUp("a", T + 3000));
        PageLoss q = new PageLoss();
        boolean all = true;
        for (int i = 0; i < 50; i++) all &= q.goesOn("a", T + i * 5 * MIN, false);
        check("now and then through a long day is no reason to stop", true, all);
        PageLoss r = new PageLoss();
        int tries = 0;
        for (long at = T; at < T + 9 * MIN; at += 1000) if (!r.gaveUp("a", at) && r.goesOn("a", at, false)) tries++;
        check("a phone truly short of memory: three times, not for ever", 3, tries);
    }

    private static void cards() {
        PageLoss p = new PageLoss();
        p.goesOn("bad", T, true);
        p.goesOn("good", T, true);
        p.goesOn("bad", T + 1000, true);
        check("one card's end is not another's", false, p.gaveUp("good", T + 1000));
        check("the shown and the filmed don't mix", true, PageLoss.SHOWN != PageLoss.FILM);
    }

    private static void changed() throws Exception {
        File f = File.createTempFile("card", ".html");
        f.setLastModified(1_000_000_000_000L);
        String was = PageLoss.key(f);
        check("the same card, the same key", was, PageLoss.key(new File(f.getPath())));
        f.setLastModified(1_000_000_060_000L);
        check("changed by the person: a clean sheet", false, was.equals(PageLoss.key(f)));
        check("no file", "", PageLoss.key(null));
        f.delete();
    }

    private static void shows() throws Exception {
        PageLoss p = new PageLoss();
        File f = File.createTempFile("card", ".html");
        check("a card with its page", PageLoss.Show.PAGE, p.show(f, T));
        p.goesOn(PageLoss.key(f), T, true);
        p.goesOn(PageLoss.key(f), T + 1000, true);
        check("it crashed twice: couldn't be drawn, try again", PageLoss.Show.STOPPED, p.show(f, T + 1000));
        f.delete();
        check("no page file: that is what is said, and there is nothing to try", PageLoss.Show.MISSING, p.show(f, T + 1000));
        check("nor for a card that names none", PageLoss.Show.MISSING, p.show(new File(""), T));
        check("a folder is no page", PageLoss.Show.MISSING, p.show(new File(System.getProperty("java.io.tmpdir")), T));
        PageLoss q = new PageLoss();
        check("gone", PageLoss.Show.MISSING, q.show(f, T));
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { o.write(1); }
        check("the file is back: so is the card", PageLoss.Show.PAGE, q.show(f, T));
        f.delete();
    }

    private static FilmCards.Card top(String name, long at) { return new FilmCards.Card("top" + at, false, name, at); }
    private static FilmCards.Card full(String name, long at) { return new FilmCards.Card("full" + at, true, name, at); }
    private static FilmCards of(FilmCards.Card... c) { return new FilmCards(Arrays.asList(c)); }

    private static void asks() {
        check("all drawn: nothing to ask", FilmCards.Ask.NOTHING, of().ask(false));
        check("a card on top: without it, or again", FilmCards.Ask.TRY_AGAIN_OR_WITHOUT, of(top(null, 0)).ask(false));
        check("a full-screen card: again, or back; never without", FilmCards.Ask.TRY_AGAIN_OR_BACK, of(full(null, 0)).ask(false));
        check("both kinds: never without", FilmCards.Ask.TRY_AGAIN_OR_BACK, of(top(null, 0), full(null, 9)).ask(false));
        check("sound alone doesn't need a card on top", FilmCards.Ask.NOTHING, of(top(null, 0)).ask(true));
        check("but a full-screen card is a piece of it", FilmCards.Ask.TRY_AGAIN_OR_BACK, of(full(null, 0)).ask(true));
        check("back to the first full-screen one", 4000L, of(full("c", 9000), top("a", 0), full("b", 4000)).backToMs());
        check("or the first of all", 2000L, of(top("a", 7000), top("b", 2000)).backToMs());
        check("named in the film's order", "[b, c, a]", names(of(top("a", 9000), full("b", 100), top("c", 4000))));
        check("a blank name is no name", null, top("  ", 0).name);
    }

    private static List<String> names(FilmCards f) {
        List<String> n = new ArrayList<>();
        for (FilmCards.Card c : f.all) n.add(c.name);
        return n;
    }

    private static void draws() {
        List<String> tried = new ArrayList<>();
        FilmCards all = of(top("a", 0), full("b", 1000), top("c", 2000), full("d", 3000));
        FilmCards left = all.draw(c -> { tried.add(c.name); return c.name.equals("a") || c.name.equals("d") ? "no" : null; });
        check("one that fails doesn't stop the others", "[a, b, c, d]", tried);
        check("only those are left", "[a, d]", names(left));
        tried.clear();
        FilmCards again = left.draw(c -> { tried.add(c.name); return c.name.equals("d") ? "no" : null; });
        check("trying again draws only what failed", "[a, d]", tried);
        check("the same question once more", FilmCards.Ask.TRY_AGAIN_OR_BACK, again.ask(false));
        check("until all are drawn", FilmCards.Ask.NOTHING, again.draw(c -> null).ask(false));
    }
}
