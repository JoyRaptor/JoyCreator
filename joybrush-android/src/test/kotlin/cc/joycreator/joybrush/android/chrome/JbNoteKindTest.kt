package cc.joycreator.joybrush.android.chrome

import org.junit.Assert.assertEquals
import org.junit.Test

/** JoyBrush's real sentences (from JoyBrushActivity, the board controller, Select and the canvas) and the kind each reads as. */
class JbNoteKindTest {

    private fun reads(kind: JbNoteKind, vararg sentences: String) {
        for (s in sentences) assertEquals("\"$s\"", kind, JbNoteKind.guess(s))
    }

    @Test fun failuresAboutAFileAreFileErrors() = reads(
        JbNoteKind.FILE_ERROR,
        "That picture could not be opened",
        "This drawing didn't open. Your saved drawing is safe. Close Joy Brush and open it again.",
        "That file isn't a drawing Joy Brush can open",
        "Your saved files are safe. Restoration timed out; close and reopen Joy Brush.",
        "That export was interrupted; choose the board again",
        "Couldn't prepare the picture",
    )

    @Test fun otherFailuresAreErrors() = reads(
        JbNoteKind.ERROR,
        "Those lines couldn't be cut. Nothing was taken away.",
        "12 squares of this drawing were lost by the graphics chip and are blank",
    )

    @Test fun limitsAreWarnings() = reads(
        JbNoteKind.WARN,
        "Paint selections can't be copied yet.",
        "The tile can't be larger than this on this phone.",
        "Realistic pencil, watercolour and oil do not wrap yet.",
        "Only Sketch animates here. Tap the runner on a layer to add it.",
        "Enter a positive whole number",
        "That board no longer exists",
        "This device has nowhere to save or open files",
        "Lock the board to rearrange cells",
        "No brush in the library can be kept as a line yet.",
    )

    @Test fun doThisFirstPoints() = reads(
        JbNoteKind.SELECT_FIRST,
        "Choose a board to export",
        "Drag a rectangle for the new board",
        "Add an Animation clip to play",
    )

    @Test fun finishedThingsAreDone() = reads(
        JbNoteKind.DONE,
        "Copy saved",
        "Vector file exported",
        "Recovered your drawing from its backup",
        "Reloaded Soft pencil",
        "Moved to Trash.",
        "Lines copied. Paste now, or later from Select settings or More.",
    )

    @Test fun everythingElseIsInformationWithoutJoybot() = reads(
        JbNoteKind.INFO,
        "Preparing board…",
        "Restoring your drawing…",
        "Paint bucket: tap inside a closed shape to fill it. Drag to move the page.",
        "Painting on the mask: dark hides, light shows",
        "This brush keeps eligible strokes as editable lines",
        "",
    )
}
