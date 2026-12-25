package cc.joycreator.joybrush.android

/** Joybot's hands on the Export menu: it starts what a row of the menu starts. Not for the main thread. */
object JoybotExport {

    /** What the menu can make: pictures and layered files of a board or the drawing, and what moves of an animation board. */
    @JvmField val FORMATS = listOf("png", "jpeg", "webp", "svg", "psd", "ora", "gif", "frames", "sheet")

    @JvmStatic @Throws(HandsException::class)
    fun start(format: String, whole: Boolean, board: String?, paper: Boolean?): String {
        val kind = if (format == "jpg") "jpeg" else format
        if (kind !in FORMATS) throw HandsException("I can export: ${FORMATS.joinToString()}.")
        return JoybotHands.onUi(null, group = false) { e ->
            if (e.canvas.strokeInProgress) throw HandsException("A stroke is in progress; lift the pen first.")
            val doc = e.canvas.boardDocument ?: throw HandsException("The drawing is still opening; try again in a moment.")
            JoybotAsk.more(e).settle()   // paint still in hand is part of the picture
            JoybotAsk.more(e).export(kind, whole, if (board.isNullOrBlank()) null else JoybotAsk.board(doc, e.selectedBoardId(), board), paper)
        }
    }
}
