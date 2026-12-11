package cc.joycreator.joybrush.core.doc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * DOC-1i (owner E1): with the UI hidden, an animation board either starts and stops on a tap (the default) or plays only
 * while a finger holds it, set per board while the UI shows. Saved as `holdToPlay` from document version 16, only on
 * ANIMATION boards, and never written while false, so an older drawing is byte-for-byte the same.
 */
class HoldToPlayTest {
    private var serial = 0
    private fun ids() = "hold-${serial++}"
    private fun withClip(): Pair<JbDocument, String> {
        val doc = BoardDocumentOps.createAnimation(DocOps.newDocument("drawing", "Test", 2, 1, ::ids), "Walk", RectPx(0, 0, 4, 4), ::ids).doc
        return doc to doc.boards.last().id
    }

    @Test fun offByDefaultAndNeverWrittenWhileOff() {
        val (doc, id) = withClip()
        assertFalse(doc.boards.single { it.id == id }.holdToPlay)
        assertFalse(Regex("\"holdToPlay\"\\s*:").containsMatchIn(DocJson.encode(doc)))
    }

    @Test fun switchedOnItRoundTripsAndRaisesTheVersion() {
        val (doc, id) = withClip()
        val old = doc.copy(version = 15)
        val on = BoardDocumentOps.setHoldToPlay(old, id, true)
        assertTrue(on.boards.single { it.id == id }.holdToPlay)
        assertEquals(HOLD_PLAY_DOC_VERSION, on.version, "switching it on makes the drawing a version 16 file")
        assertEquals(emptyList(), DocOps.validate(on))
        assertEquals(on, DocJson.decode(DocJson.encode(on)))
        val off = BoardDocumentOps.setHoldToPlay(on, id, false)
        assertFalse(off.boards.single { it.id == id }.holdToPlay)
    }

    @Test fun onlyAnAnimationBoardHoldsToPlay() {
        val doc = DocOps.newDocument("drawing", "Test", 2, 1, ::ids)
        val image = doc.boards.single()
        val bad = doc.copy(boards = listOf(image.copy(holdToPlay = true)))
        assertTrue(DocOps.validate(bad).any { "only an animation board" in it }, DocOps.validate(bad).toString())
        val refused = runCatching { BoardDocumentOps.setHoldToPlay(doc, image.id, true) }
        assertTrue(refused.isFailure, "the op refuses a board that is not an animation")
    }

    @Test fun aVersion15DrawingCannotCarryIt() {
        val (doc, id) = withClip()
        val bad = doc.copy(version = 15, boards = doc.boards.map { if (it.id == id) it.copy(holdToPlay = true) else it })
        assertTrue(DocOps.validate(bad).any { "needs document version 16" in it }, DocOps.validate(bad).toString())
    }
}
