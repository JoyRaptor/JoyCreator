package cc.joycreator.joybrush.androidkit.gl

/**
 * Whether the graphics chip still does what it is told. After a fault the Adreno driver can leave the context standing and
 * silently do nothing: every tile then reads as lost or as whatever the buffer held, and a save made from that wrote over
 * a good drawing (Note 9, 2026-12-25). [paint] colours one dot with the given red and returns what reads back; a new
 * colour each time, so an untouched buffer never passes.
 */
class GraphicsAnswer(private val paint: (red: Int) -> Int) {
    private var round = 0
    fun answers(): Boolean {
        round = round % 200 + 1
        val red = 40 + round
        return paint(red) == red
    }
}
