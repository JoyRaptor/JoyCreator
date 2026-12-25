package com.fadcam.ui.faditor.slides;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * How often a card's page is made anew after Android took it away. All web pages of the app share one process, so a card
 * can lose its page through no fault of its own: once is put right quietly. A page that crashes again is not tried over
 * and over; it waits for the person. When the phone was short of memory nobody is at fault, so that may happen a few
 * times more. Remembered by card, not by view: the editor makes its views anew all the time.
 */
final class PageLoss {

    static final long REMEMBER_MS = 10 * 60_000;
    static final int CRASHES = 1, KILLS = 3;

    /** The cards on show, and the cards drawn for the film: a card may fail in one and be fine in the other. */
    static final PageLoss SHOWN = new PageLoss(), FILM = new PageLoss();

    private static final class Card {
        final List<Long> crashes = new ArrayList<>(), kills = new ArrayList<>();
        boolean gaveUp;
    }

    private final Map<String, Card> cards = new HashMap<>();

    /** A card changed by the person is another card, and starts with a clean sheet. */
    static String key(File html) { return html == null ? "" : html.getPath() + "|" + html.lastModified(); }

    /** The page was lost. True: make it anew, quietly. False: that is enough, until {@link #askedFor}. */
    synchronized boolean goesOn(String key, long now, boolean crashed) {
        forget(now);
        Card c = cards.get(key);
        if (c == null) cards.put(key, c = new Card());
        (crashed ? c.crashes : c.kills).add(now);
        c.gaveUp |= c.crashes.size() > CRASHES || c.kills.size() > KILLS;
        return !c.gaveUp;
    }

    synchronized boolean gaveUp(String key, long now) {
        forget(now);
        Card c = cards.get(key);
        return c != null && c.gaveUp;
    }

    /** What stands in a card's place: the card, that it couldn't be drawn, or that its page file isn't there. */
    enum Show { PAGE, STOPPED, MISSING }

    Show show(File html, long now) {
        if (html == null || !html.isFile()) return Show.MISSING;
        return gaveUp(key(html), now) ? Show.STOPPED : Show.PAGE;
    }

    /** The person wants it tried again: once, for what was lost before still counts. */
    synchronized void askedFor(String key) {
        Card c = cards.get(key);
        if (c != null) c.gaveUp = false;
    }

    private void forget(long now) {
        for (Iterator<Card> i = cards.values().iterator(); i.hasNext(); ) {
            Card c = i.next();
            c.crashes.removeIf(at -> now - at >= REMEMBER_MS);
            c.kills.removeIf(at -> now - at >= REMEMBER_MS);
            if (c.crashes.isEmpty() && c.kills.isEmpty()) i.remove();
        }
    }
}
