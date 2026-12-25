package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.androidkit.io.DrawingVersions
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.doc.DocOps
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.Executor

/**
 * A drawing's Library pictures took 16 s on the Note 9 (12-25), on the thread that saves and opens drawings: reopened
 * straight away it stayed blank until they were done. They are drawn elsewhere; the list is still told at once, and
 * the version kept at that save gets the picture once there is one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LibraryPicturesLaterTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val dir get() = DrawingLibrary.dir(app)!!
    private var n = 0
    private fun blank() = JbContents(DocOps.newDocument("d", "Drawing", 100, 100) { "id${n++}" }, emptyMap(), emptyMap())

    @Before fun clean() { dir.listFiles()?.forEach { it.deleteRecursively() }; DrawingLibrary.forgetThisRun() }

    @Test fun thePicturesWaitButTheListDoesNot() {
        val name = DrawingLibrary.create(app)!!
        val file = File(dir, name)
        JbArchive.save(file, blank())
        val version = DrawingVersions.keep(file)!!
        assertNull("kept before any picture", DrawingVersions.thumbnail(version))
        val waiting = ArrayList<Runnable>()
        DrawingLibrary.onSaved(app, file, blank(), leaving = true, pictures = Executor { waiting.add(it) }) {
            DrawingVersions.keepPicture(file, version)
        }
        val thumb = File(File(dir, "thumbs"), "$name.png")
        assertFalse("not drawn on the saving thread", thumb.isFile)
        assertTrue("the list already knows it was saved", !DrawingLibrary.dropUntouched(app, name))
        waiting.single().run()
        assertTrue(thumb.isFile)
        assertNotNull("the version has its picture", DrawingVersions.thumbnail(version))
    }
}
