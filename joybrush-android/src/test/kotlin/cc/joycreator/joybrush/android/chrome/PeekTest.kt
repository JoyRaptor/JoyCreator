package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper

/** UI-JBRAND Peek: the sheet fades to the held slider's row, which borrows the sheet's glass, and comes back whole. */
@RunWith(RobolectricTestRunner::class)
class PeekTest {

    private lateinit var ctx: Context
    private lateinit var sheet: FrameLayout
    private lateinit var glass: GlassPanel
    private lateinit var column: LinearLayout
    private lateinit var held: View
    private lateinit var other: View
    private lateinit var preview: View

    @Before fun build() {
        ctx = RuntimeEnvironment.getApplication()
        glass = GlassPanel(ctx, FloatArray(8) { 12f })
        sheet = FrameLayout(ctx).apply { background = glass }
        column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        preview = View(ctx)
        held = View(ctx)
        other = View(ctx).apply { alpha = 0.7f }
        column.addView(preview); column.addView(held); column.addView(other)
        sheet.addView(column)
    }

    private fun settle() = ShadowLooper.idleMainLooper(1000, java.util.concurrent.TimeUnit.MILLISECONDS)

    @Test fun theHeldRowWearsTheSheetsGlassAndTheRestFades() {
        val peek = Peek.begin(held)!!
        settle()
        assertSame(glass, held.background)
        assertNull(sheet.background)
        assertEquals(0f, preview.alpha, 0.001f)
        assertEquals(0f, other.alpha, 0.001f)
        assertEquals(1f, held.alpha, 0.001f)
        peek.end()
        settle()
        assertSame(glass, sheet.background)
        assertNull(held.background)
        assertEquals(1f, preview.alpha, 0.001f)
        assertEquals(0.7f, other.alpha, 0.001f)
    }

    @Test fun aSecondPeekMidFadeStillComesBackWhole() {
        Peek.begin(held)!!.end()       // no settle: the fade back is still under way
        val again = Peek.begin(held)!!
        again.end()
        settle()
        assertEquals(1f, preview.alpha, 0.001f)
        assertEquals(0.7f, other.alpha, 0.001f)
    }

    @Test fun noGlassAboveMeansNoPeek() {
        val bare = LinearLayout(ctx)
        val row = View(ctx)
        bare.addView(row)
        assertNull(Peek.begin(row))
    }
}
