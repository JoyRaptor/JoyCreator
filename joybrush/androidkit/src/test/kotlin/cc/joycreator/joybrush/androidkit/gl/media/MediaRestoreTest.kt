package cc.joycreator.joybrush.androidkit.gl.media

import org.junit.Assert.assertEquals
import org.junit.Test

/** JB-2.11c: a stroke taken back reads only the tiles it reached, unless water is about. */
class MediaRestoreTest {
    private val held = (1L..40L).toList()
    private val app = MediaRestore.Mode.CHANGED

    @Test fun onlyWhatTheStrokeReachedIsReadAgain() =
        assertEquals(listOf(3L, 4L), MediaRestore.tiles(held, setOf(3L, 4L, 99L), emptySet(), water = false, mode = app))

    @Test fun paintNotYetWrittenIsReadAgainToo() =
        assertEquals(listOf(3L, 7L), MediaRestore.tiles(held, setOf(3L), setOf(7L), water = false, mode = app))

    @Test fun withWaterAboutEveryTileIs() =
        assertEquals(held, MediaRestore.tiles(held, setOf(3L), emptySet(), water = true, mode = app))

    @Test fun theOldWayIsStillThereForTheBench() =
        assertEquals(held, MediaRestore.tiles(held, setOf(3L), emptySet(), water = false, mode = MediaRestore.Mode.ALL))
}
