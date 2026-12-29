package cc.joycreator.joybrush.android

import android.graphics.Bitmap
import android.os.Looper
import cc.joycreator.joybrush.android.picture.PictureImport
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.doc.RectPx
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** Everyday ways bringing a picture in went wrong. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImportBreakagesTest {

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
