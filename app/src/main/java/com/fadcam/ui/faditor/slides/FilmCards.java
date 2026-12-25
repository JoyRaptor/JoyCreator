package com.fadcam.ui.faditor.slides;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The cards a film still needs drawn, and what to ask when some could not be. A card on top of the video can be left out,
 * if the person says so. A full-screen card is a piece of the film itself, so there is no film without it.
 */
public final class FilmCards {

    public enum Ask {
        /** Nothing to ask: make the film. */
        NOTHING,
        /** Try again, or make the film without them. */
        TRY_AGAIN_OR_WITHOUT,
        /** Try again, or go back to the card. */
        TRY_AGAIN_OR_BACK
    }

    public static final class Card {
        /** The clip or the layer. */
        final Object what;
        final boolean fullScreen;
        /** The person's own name for it, or null. */
        public final String name;
        public final long atMs;

        Card(Object what, boolean fullScreen, String name, long atMs) {
            this.what = what;
            this.fullScreen = fullScreen;
            this.name = name == null || name.trim().isEmpty() ? null : name.trim();
            this.atMs = Math.max(0, atMs);
        }
    }

    interface Draws {
        /** Null when it was drawn, else why not. */
        String draw(Card card);
    }

    /** In the film's own order. */
    public final List<Card> all;

    FilmCards(List<Card> cards) {
        List<Card> sorted = new ArrayList<>(cards);
        sorted.sort((a, b) -> Long.compare(a.atMs, b.atMs));
        all = Collections.unmodifiableList(sorted);
    }

    /** Draws every card, each on its own: one that fails doesn't stop the others. Returns those that were not drawn. */
    FilmCards draw(Draws how) {
        List<Card> left = new ArrayList<>();
        for (Card c : all) if (how.draw(c) != null) left.add(c);
        return new FilmCards(left);
    }

    /** What to ask when these could not be drawn. A film of sound alone doesn't show the cards on top. */
    public Ask ask(boolean soundOnly) {
        boolean top = false;
        for (Card c : all) {
            if (c.fullScreen) return Ask.TRY_AGAIN_OR_BACK;
            top = true;
        }
        return top && !soundOnly ? Ask.TRY_AGAIN_OR_WITHOUT : Ask.NOTHING;
    }

    /** Where the person goes back to: the first card the film can't be made without. */
    public long backToMs() {
        for (Card c : all) if (c.fullScreen) return c.atMs;
        return all.isEmpty() ? 0 : all.get(0).atMs;
    }
}
