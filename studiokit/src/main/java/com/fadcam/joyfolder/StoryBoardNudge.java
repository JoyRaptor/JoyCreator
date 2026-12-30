package com.fadcam.joyfolder;

/**
 * FLD-d3 (suggested to the owner 12-29, his answer still open): when a Story Board seems done, the Send to Studio
 * button in the top bar gives one short shake, so that nothing more than that small button is needed to say "this is
 * the next step". A board seems done when the person has gone to its end, it holds at least two pieces (clips, photos,
 * drawings: notes are not pieces), and it is not as it was when it was last sent. Once for each change, and never with
 * reduced motion. Plain values, no screen: so the rule can be tested.
 */
public final class StoryBoardNudge {

    /** The board's state the button last shook for. */
    private String shookFor;

    /**
     * @param state         the board as it is now (any text that differs when the board does)
     * @param sent          the board as it was when last sent to Studio, or null when it never was
     * @param pieces        the cards that are not notes
     * @param atEnd         the person has scrolled to the board's end, and it is the whole board (no search, no tag)
     * @param reducedMotion the phone asks for no movement
     * @return true when the button should shake now; it will not say so again until the board changes
     */
    public boolean shake(String state, String sent, int pieces, boolean atEnd, boolean reducedMotion) {
        if (reducedMotion || !atEnd || pieces < 2 || state == null) return false;
        if (state.equals(sent) || state.equals(shookFor)) return false;
        shookFor = state;
        return true;
    }
}
