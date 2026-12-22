package cc.joycreator.joybrush.androidkit.tools

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * JBO-16: the paint bucket works its shape out on a 2048 px picture (16 MB), and clone and heal copy every layer under the
 * brush. On a phone with no room for that they closed JoyBrush (emulator run 51175520018); both do that work before any
 * paint changes, so they can say so instead and leave the drawing as it was.
 */
class OutOfMemoryIsSaidTest {
    private val source = File("src/main/kotlin/cc/joycreator/joybrush/androidkit/JbCanvasView.kt").readText().replace("\r\n", "\n")

    /** The function's text, up to the next one at the class's own indent. */
    private fun body(name: String): String {
        val from = source.indexOf("\n    fun $name(")
        assertTrue(from >= 0, "$name is in the canvas")
        return source.substring(from, source.indexOf("\n    fun ", from + 10))
    }

    @Test fun theBucketSaysWhenThereIsNoRoom() =
        assertTrue("catch (_: OutOfMemoryError)" in body("tapFill"), "a bucket tap with no memory left says so")

    @Test fun cloneAndHealSayWhenThereIsNoRoom() {
        val clone = body("cloneStroke")
        assertTrue(Regex("catch \\(_: OutOfMemoryError\\)").findAll(clone).count() == 2,
            "both the copying and the working out say so")
    }
}
