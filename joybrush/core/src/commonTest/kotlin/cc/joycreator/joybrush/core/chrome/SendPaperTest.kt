package cc.joycreator.joybrush.core.chrome

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SendPaperTest {
    @Test fun aSendToStudioTakesThePaperSoDarkLinesCanBeSeen() {
        assertTrue(SendPaper.ticked(toStudio = true, drawingIncludesPaper = false, screenTransparent = false,
            menuChoice = true, cameFromStudio = false))
    }

    @Test fun thePersonsOwnChoiceAndATransparentSheetStillWin() {
        assertFalse(SendPaper.ticked(true, false, false, menuChoice = false, cameFromStudio = false))
        assertFalse(SendPaper.ticked(true, true, screenTransparent = true, menuChoice = true, cameFromStudio = false))
    }

    @Test fun aFileAndAReturnToStudioFollowTheDrawing() {
        assertFalse(SendPaper.ticked(false, false, false, menuChoice = true, cameFromStudio = false))
        assertTrue(SendPaper.ticked(false, true, false, menuChoice = false, cameFromStudio = false))
        assertFalse(SendPaper.ticked(true, false, false, menuChoice = true, cameFromStudio = true))
    }
}
