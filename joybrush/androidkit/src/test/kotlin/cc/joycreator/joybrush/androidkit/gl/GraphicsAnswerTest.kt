package cc.joycreator.joybrush.androidkit.gl

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A graphics chip that stopped answering (seen on the Note 9, 2026-12-25) must not be read into the drawing's file. */
class GraphicsAnswerTest {
    @Test fun aChipThatReadsBackWhatItWasGivenAnswers() {
        val answer = GraphicsAnswer { it }
        repeat(500) { assertTrue(answer.answers()) }
    }

    @Test fun aDeadChipReadsBackNothing() {
        assertFalse(GraphicsAnswer { 0 }.answers())
    }

    @Test fun aChipStuckOnItsLastAnswerIsNotAnswering() {
        var first = -1
        val answer = GraphicsAnswer { if (first < 0) first = it; first }
        assertTrue(answer.answers())
        assertFalse(answer.answers())
    }
}
