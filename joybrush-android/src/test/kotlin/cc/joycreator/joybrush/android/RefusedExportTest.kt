package cc.joycreator.joybrush.android

import android.content.Intent
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** An export the Joy Creator folder refuses is offered another home, not dropped. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RefusedExportTest {
    /** A page made from a 12-megapixel photo is past what a layered file holds; a 4 megapixel one is not. */
    @Test fun aDrawingTooBigForLayersIsSaidBeforeTheSaveScreen() {
        val activity = Robolectric.buildActivity(JoyBrushActivity::class.java).setup().get()
        val check = JoyBrushActivity::class.java.declaredMethods.single { it.name == "tooBigForLayers" }.also { it.isAccessible = true }
        fun page(w: Int, h: Int) = cc.joycreator.joybrush.core.doc.DocOps.newDocument("d", "Photo", w, h) { java.util.UUID.randomUUID().toString() }
        assertEquals(true, check.invoke(activity, page(4000, 3000), null))
        assertEquals(false, check.invoke(activity, page(2048, 2048), null))
    }

    @Test fun theSaveScreenIsAskedFor() {
        val activity = Robolectric.buildActivity(JoyBrushActivity::class.java).setup().get()
        val staged = cc.joycreator.joybrush.android.board.FolderExport.stage(activity.cacheDir, "Board 1.psd")
        staged.writeBytes(ByteArray(64) { 1 })
        JoyBrushActivity::class.java.getDeclaredField("stagedToSave").also { it.isAccessible = true }.set(activity, staged.path)
        JoyBrushActivity::class.java.getDeclaredMethod("askWhereForStaged", String::class.java)
            .also { it.isAccessible = true }.invoke(activity, "gone")
        shadowOf(Looper.getMainLooper()).idle()
        val asked = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, asked?.action)
        assertEquals("Board 1.psd", asked?.getStringExtra(Intent.EXTRA_TITLE))
    }
}
