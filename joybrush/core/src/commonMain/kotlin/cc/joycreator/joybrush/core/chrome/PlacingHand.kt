package cc.joycreator.joybrush.core.chrome

/**
 * JB-sel2: something brought in (a photo, words, a paste) is put in place with Select, whatever was in the hand. Once it
 * is down, that earlier tool comes back, so the next stroke paints. Select stays only when the person took it themselves.
 * Pure: the screen says what happens, and asks [back] once a selection has ended.
 */
class PlacingHand {
    private var before: LastTool.Hand? = null
    private var held = false

    /** Select is taken up for placing; [hand] is what it takes the place of (Select itself: nothing to go back to). */
    fun begin(hand: LastTool.Hand) {
        if (hand.kind == LastTool.Kind.SELECT) return
        before = hand; held = false
    }

    /** The thing being placed is selected now. Until then a selection that ends is an older one. */
    fun holding() { if (before != null) held = true }

    /** The person chose a tool (Select too): nothing to go back to. */
    fun forget() { before = null; held = false }

    /** Nothing is selected any more: the tool to take up again, once; null = the hand stays as it is. [nothingPlaced]: it could not be put down at all. */
    fun back(nothingPlaced: Boolean = false): LastTool.Hand? {
        if (!held && !nothingPlaced) return null
        return before.also { forget() }
    }
}
