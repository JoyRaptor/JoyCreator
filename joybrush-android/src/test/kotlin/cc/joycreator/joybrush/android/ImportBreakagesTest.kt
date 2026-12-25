package cc.joycreator.joybrush.android

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorSpace
import android.net.Uri
import android.os.Looper
import cc.joycreator.joybrush.android.picture.PictureDecode
import cc.joycreator.joybrush.android.picture.PictureImport
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.doc.RectPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.nio.ByteBuffer

/** Everyday ways bringing a picture in went wrong. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImportBreakagesTest {

    /** A phone's wide-colour photo keeps its colour: the paint is sRGB, so the picture is turned into sRGB as it is read. */
    @Test fun aWideColourPhotoKeepsItsRed() {
        val app = RuntimeEnvironment.getApplication()
        val wide = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888, true, ColorSpace.get(ColorSpace.Named.DISPLAY_P3))
        wide.eraseColor(Color.RED)
        val file = File(app.cacheDir, "wide.png")
        file.outputStream().use { wide.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val read = PictureDecode.decode(app.contentResolver, Uri.fromFile(file), 100)!!
        // the bytes as the paint takes them (SizedDrawing copies them into tiles)
        val bytes = ByteBuffer.allocate(read.byteCount).also { read.copyPixelsToBuffer(it) }.array()
        val rgb = IntArray(3) { bytes[it].toInt() and 0xFF }
        assertTrue("read as ${rgb.toList()}", rgb[0] >= 252 && rgb[1] <= 4 && rgb[2] <= 4)
    }

    /** A photo that finishes loading while the pen is down waits for the stroke to end; it is not dropped with a reason. */
    @Test fun aPictureThatArrivesMidStrokeWaits() {
        val activity = Robolectric.buildActivity(JoyBrushActivity::class.java).setup().get()
        val view = JoyBrushActivity::class.java.getDeclaredField("canvas")
            .also { it.isAccessible = true }.get(activity) as JbCanvasView
        view.preset = BrushPreset(id = "fill", name = "Fill", engine = "fill", size = Param(12f), smoothing = 0f)
        JbCanvasView::class.java.declaredMethods.single { it.name == "startStroke" && it.parameterCount == 2 }
            .also { it.isAccessible = true }.invoke(view, false, null)
        shadowOf(Looper.getMainLooper()).idle()
        ShadowToast.reset()
        val photo = PictureImport.fromBitmap(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), "photo", RectPx(0, 0, 40, 40))
        JoyBrushActivity::class.java.getDeclaredMethod("layDownPictures", List::class.java, Int::class.javaPrimitiveType)
            .also { it.isAccessible = true }.invoke(activity, listOf(photo), 1)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("nothing is said or decided while the pen is down", 0, ShadowToast.shownToastCount())
    }
}
