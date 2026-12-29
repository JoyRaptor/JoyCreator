package cc.joycreator.joybrush.android.select

import android.graphics.Bitmap
import cc.joycreator.joybrush.android.picture.PictureImport
import cc.joycreator.joybrush.android.picture.PicturePlacement
import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.androidkit.select.PaintLift
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.select.Homography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** DAY-6: a photo just brought in stays sharp when it is made larger. Before 12-25 it was read in only as large as its place. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class SharpPictureTest {
    /** Black and white stripes, 2 px each: grey once it is made small. */
    private val stripes = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until 800) for (y in 0 until 400) setPixel(x, y, if (x / 2 % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
    }
    private val cell = RectPx(100, 100, 200, 100)
    private fun FakePaintGl.red(x: Int, y: Int): Int {
        val t = tiles[Tiles.key(x.floorDiv(256), y.floorDiv(256))] ?: return -1
        return t[(y.mod(256) * 256 + x.mod(256)) * 4].toInt() and 255
    }
    private fun FakePaintGl.contrast(y: Int, xs: IntRange) = xs.map { red(it, y) }.let { it.max() - it.min() }

    @Test fun enlargedInTheHandItShowsWhatThePhotoHas() {
        val said = ArrayList<String>()
        fun enlarged(sharp: Boolean): Int {
            val large = PictureImport.fromBitmap(stripes, "s", cell, sharp = true).clip!!
            val clip = if (sharp) large else PaintClip(large.tiles, large.cover).moved(large.laid!!)!!
            assertEquals(sharp, clip.laid != null)
            val gl = FakePaintGl()
            val lift = PaintLift.paste(gl, "L", clip, Homography.IDENTITY) { said += it }
            assertEquals("one step", 1, gl.steps)
            assertEquals("it lies in its place", setOf(Tiles.key(0, 0), Tiles.key(1, 0)), gl.tiles.keys)
            // four times as large from its corner, back to the photo's own size
            lift.setTransform(Homography(doubleArrayOf(4.0, 0.0, -300.0, 0.0, 4.0, -300.0, 0.0, 0.0, 1.0)))
            lift.commit()
            assertEquals(2, gl.steps)
            return gl.contrast(300, 300..340)
        }
        assertTrue("small first, then enlarged: grey", enlarged(false) < 120)
        assertTrue("kept large: the stripes are there", enlarged(true) > 200)
        assertTrue("$said", said.isEmpty())
    }

    private val half = Homography(doubleArrayOf(.25, 0.0, 0.0, 0.0, .25, 0.0, 0.0, 0.0, 1.0))
    private val back = Homography(doubleArrayOf(4.0, 0.0, 0.0, 0.0, 4.0, 0.0, 0.0, 0.0, 1.0))

    /** Made small, let go, [between], picked up again and made as large as it was: how much of the stripes is left. */
    private fun smallAndBack(between: (FakePaintGl) -> Unit): Int {
        val large = PictureImport.fromBitmap(stripes, "s", cell, sharp = true).clip!!
        val gl = FakePaintGl()
        val all = cc.joycreator.joybrush.core.select.SelectionMask.rect(RectPx(0, 0, 800, 400))
        val first = PaintLift.paste(gl, "L", PaintClip(large.tiles, large.cover), Homography.IDENTITY) { error(it) }
        first.setTransform(half); first.commit(); first.release()
        between(gl)
        val steps = gl.steps
        val again = PaintLift.lift(gl, "L", all, keepSource = false) { error(it) }
        assertEquals("picking up writes nothing", steps, gl.steps)
        again.setTransform(back); again.commit()
        assertEquals(steps + 1, gl.steps)
        return gl.contrast(200, 300..340)
    }

    @Test fun letGoAndPickedUpAgainItIsAsSharpUnlessItWasPaintedOn() {
        assertTrue("sized from the large one", smallAndBack {} > 200)
        val touched = smallAndBack { gl -> gl.tiles.getValue(Tiles.key(0, 0)).let { t -> t[0] = 77; t[3] = -1 } }
        assertTrue("what was painted since is what counts: $touched", touched < 120)
    }

    @Test fun howLargeItIsReadGoesByThePlaceAndTheMemory() {
        val place = RectPx(0, 0, 1000, 700)
        assertEquals(2000, PicturePlacement.sharpSide(place, 5000, 4L shl 30, PaintLift.PLAN_BYTES_PER_TILE))
        assertEquals("a phone short of memory reads it as before", 1000, PicturePlacement.sharpSide(place, 5000, 20L shl 20, PaintLift.PLAN_BYTES_PER_TILE))
        assertEquals(3072, PicturePlacement.sharpSide(RectPx(0, 0, 2500, 2500), 5000, 4L shl 30, PaintLift.PLAN_BYTES_PER_TILE))
        assertEquals(4000, PicturePlacement.sharpSide(RectPx(0, 0, 4000, 3000), 5000, 4L shl 30, PaintLift.PLAN_BYTES_PER_TILE))
    }
}
