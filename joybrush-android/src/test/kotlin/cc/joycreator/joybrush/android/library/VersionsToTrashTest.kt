package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.androidkit.io.DrawingHistory
import cc.joycreator.joybrush.androidkit.io.DrawingVersions
import com.fadcam.joyfolder.FileJoyFs
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.Versions
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A deleted drawing's earlier versions go to Trash with it and come back with it (2026-12-23): they used to be deleted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class VersionsToTrashTest {
    @get:Rule val temp = TemporaryFolder()

    private val rel = "Dino.joybrush"
    private val day = 1_765_000_000_000L
    private lateinit var dir: File
    private lateinit var jf: JoyFolder

    @Before fun setUp() {
        dir = temp.newFolder("joybrush")
        jf = JoyFolder.open(FileJoyFs(temp.newFolder("Joy Creator")))
        jf.writeAtomic(rel, "the drawing".toByteArray())
    }

    private fun version(working: File, at: Long, paint: String) =
        File(DrawingVersions.directory(working).apply { mkdirs() }, "$at-x$paint.joybrush").writeText(paint)

    private fun paints(working: File) = DrawingHistory.list(DrawingVersions.directory(working)).map { it.readText() }

    @Test fun theyGoToTrashWithTheDrawingAndComeBackToJoyBrush() {
        val working = File(dir, "a.joybrush")
        version(working, day, "older")
        version(working, day + 600_000, "newer")
        File(DrawingVersions.directory(working), "$day-xolder.joybrush.png").writeText("picture")
        PutAwayVersions.toFolder(jf, rel, working)
        assertFalse("the app's own copies are gone", DrawingVersions.directory(working).exists())
        assertEquals(listOf("newer", "older"), Versions.list(jf.fs, rel).map { jf.fs.open(it.rel).reader().use { r -> r.readText() } })

        val trashed = jf.trash(rel, day)
        assertTrue(Versions.list(jf.fs, rel).isEmpty())
        val back = jf.restore(trashed)

        val again = File(dir, "b.joybrush")
        PutAwayVersions.fromFolder(jf, back, again)
        assertEquals(listOf("newer", "older"), paints(again))
        assertEquals("the folder keeps its own", 2, Versions.list(jf.fs, back).size)
    }

    @Test fun oneThatCannotBeCopiedIsNotDeleted() {
        val working = File(dir, "a.joybrush")
        version(working, day, "only")
        File(temp.root, "Joy Creator/.joycreator/Versions").apply { parentFile!!.mkdirs() }.writeText("a file in the way")
        assertThrows(Exception::class.java) { PutAwayVersions.toFolder(jf, rel, working) }
        assertEquals(listOf("only"), paints(working))
    }

    @Test fun onlyADrawingDeletedHereGetsThemBack() {
        val index = JSONObject()
        PutAwayVersions.note(index, "jb-1")
        PutAwayVersions.note(index, null)
        val kept = JSONObject(index.toString())
        assertFalse(PutAwayVersions.wasPutAway(kept, "jb-2"))
        assertTrue(PutAwayVersions.wasPutAway(kept, "jb-1"))
        repeat(300) { PutAwayVersions.note(kept, "n$it") }
        assertTrue("the list stays short", kept.getJSONArray(PutAwayVersions.KEY).length() <= 200)
        assertTrue(PutAwayVersions.wasPutAway(kept, "n299"))
        assertFalse(PutAwayVersions.wasPutAway(JSONObject().put(PutAwayVersions.KEY, JSONArray()), "jb-1"))
    }
}
