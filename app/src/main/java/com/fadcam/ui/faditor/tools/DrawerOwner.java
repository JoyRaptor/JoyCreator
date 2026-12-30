package com.fadcam.ui.faditor.tools;

/**
 * STU-8 A-2: whose drawer is open, and what happens to it when the selection changes.
 *
 * <p>The top drawer shows ONE object's controls. It used to follow the selection only when another lane object was
 * tapped: tapping a film clip, tapping nothing, playing into the next film clip, or an undo that replaced the
 * project's objects all left it open on an object the user was no longer pointing at, and every slider in it then
 * edited that object (owner, 12-12: "the drawer was still the last thing's").</p>
 *
 * <p>The rule, in one place: an open drawer belongs to what is selected, or it goes. A drawer that is not an
 * object's (captions, the word list) has no owner and is left alone. Pure Java, tested off the phone
 * ({@code tools/jvm-harness/run-drawerowner.sh}).</p>
 */
public final class DrawerOwner {

    /** The film clip's own drawer (Effects / Sound). Every other kind is an object on a lane. */
    public static final String FILM = "film";
    public static final String PIP = "pip";
    public static final String AUDIO = "audio";
    public static final String TEXT = "text";
    public static final String IMAGE = "image";
    public static final String DOCUMENT = "document";
    public static final String PROXY = "proxy";
    /** A card that lies on top of the video. */
    public static final String CARD = "card";
    public static final String SPRITE = "sprite";
    public static final String ADJUSTMENT = "adjustment";
    public static final String VISUALISER = "visualiser";

    public final String kind;
    public final String id;
    /** The very object the drawer's controls write to: after an undo the project may hold a NEW object with this id. */
    public final Object object;

    public DrawerOwner(String kind, String id, Object object) {
        this.kind = kind;
        this.id = id;
        this.object = object;
    }

    public boolean isFilm() { return FILM.equals(kind); }

    /** What to do with the open drawer. */
    public enum Move {
        /** It already shows what is selected. */
        KEEP,
        /** Open it again on what is selected now (the drawer keeps its tab). */
        RETARGET,
        /** Nothing it could show is selected: close it. */
        CLOSE
    }

    /**
     * The selection has settled (asked once, at the end of the pass that changed it, so a split or an undo that
     * swaps the selected object for a new one is seen as the swap it is and not as "let go").
     *
     * <p>A selected lane object's drawer is opened by the lane handler, which knows each kind's drawer; this is
     * everything else: the film, and nothing.</p>
     *
     * @param owner          whose drawer is open; null = not an object's drawer
     * @param laneSelected   a lane object is selected now
     * @param selectedFilmId the film clip selected now, or null
     * @param letGo          the user let go of what THIS drawer was showing: its lane object was deselected, or
     *                       the film clip was tapped off, while this very drawer was open
     * @param filmTapped     the user tapped a film clip (as opposed to tapping empty space)
     */
    public static Move whenSelectionSettled(DrawerOwner owner, boolean laneSelected, String selectedFilmId,
                                            boolean letGo, boolean filmTapped) {
        if (owner == null) return Move.KEEP;                 // captions, the word list: not tied to a selection
        if (laneSelected) return Move.KEEP;                  // the lane handler has already aimed it
        if (!owner.isFilm()) {
            if (!letGo) return Move.KEEP;                    // nobody let go of its object (playing across a cut)
            // he tapped a film clip: the drawer shows that clip, as it would for any other object he taps.
            // he tapped empty space: nothing to show.
            return filmTapped && selectedFilmId != null ? Move.RETARGET : Move.CLOSE;
        }
        if (selectedFilmId == null) return letGo ? Move.CLOSE : Move.KEEP;   // a passing "none" is not his tap
        return selectedFilmId.equals(owner.id) ? Move.KEEP : Move.RETARGET;  // tapped, scrubbed onto, played into
    }

    /**
     * The project's objects may have been replaced (an undo that restores a snapshot, a Joybot change).
     *
     * @param owner     whose drawer is open; null = not an object's drawer
     * @param objectNow the object the project holds NOW under the owner's id, or null when it is gone
     */
    public static Move whenProjectReplaced(DrawerOwner owner, Object objectNow) {
        if (owner == null) return Move.KEEP;
        if (objectNow == null) return Move.CLOSE;
        return objectNow == owner.object ? Move.KEEP : Move.RETARGET;
    }

    /**
     * STU-8b: the small film-clip drawers (Loop, Opacity) after the selection settles or the project's objects are
     * replaced. They were opened on one film clip and kept showing its values while their controls wrote to whatever
     * clip was selected later (and Opacity's undo session stayed on the first clip).
     *
     * @param openedOn   the film clip object the drawer was opened on (or last aimed at)
     * @param selectedNow the film clip object selected now, or null
     * @param letGo      the user let go of the selection (tapped it off, tapped empty space): a passing "none"
     *                   while the editor reselects is not a reason to close
     */
    public static Move smallFilmDrawer(Object openedOn, Object selectedNow, boolean letGo) {
        if (selectedNow == null) return letGo ? Move.CLOSE : Move.KEEP;
        return selectedNow == openedOn ? Move.KEEP : Move.RETARGET;   // another clip, or the same id swapped by undo
    }

    /** The rule before STU-8: only ANOTHER lane object ever moved the drawer. The control in the test. */
    public static Move oldRule(DrawerOwner owner) {
        return Move.KEEP;
    }
}
