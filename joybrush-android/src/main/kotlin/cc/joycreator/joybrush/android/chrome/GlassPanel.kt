package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import java.lang.ref.WeakReference

/**
 * A JoyBrush panel's skin (UI-JBRAND §K "Panels" and "Lift"): the shared see-through drawer fill (it is still a
 * [GradientDrawable], so `DrawerFill.follow` keeps it on the app's see-through slider), the pop-up kit's graffiti over
 * it, and a soft shadow drawn **outside** the panel only, so it never darkens the glass. No edge line (owner, 12-04: no
 * keyline anywhere). "Light-catch" is a Look setting: a super subtle lit top edge, off by default.
 *
 * The shadow falls outside the view's own bounds, so the panel's parent must not clip its children (Popovers sees to
 * that for its host). The graffiti lives in the app's resources, which this library cannot name at compile time; it is
 * found by name, and a panel without it is simply the plain fill.
 */
class GlassPanel(context: Context, private val radii: FloatArray, private val look: JbLook = JbLook.of(context)) : GradientDrawable() {

    private val density = context.resources.displayMetrics.density
    private val graffiti: Bitmap? = graffiti(context)
    private val art = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    init {
        cornerRadii = radii
        shade.color = SHADOW_COLOUR
        // The page's soft lift: 3 dp down, 6 dp blur, 30 % black. Hardware drawing renders a shape's shadow layer from
        // API 28; older phones simply go without the lift.
        shade.setShadowLayer(SHADOW_BLUR_DP * density, 0f, SHADOW_DY_DP * density, SHADOW_COLOUR)
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        rect.set(b)
        path.reset()
        path.addRoundRect(rect, radii, Path.Direction.CW)
        if (Build.VERSION.SDK_INT >= 28) {
            val save = canvas.save()
            // Outside only: the shape that casts the shadow is cut out of the canvas before it is drawn.
            if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(path)
            canvas.drawPath(path, shade)
            canvas.restoreToCount(save)
        }
        super.draw(canvas)
        val g = graffiti ?: return
        // The pop-up kit's wallpaper: tiled 420 dp across, at 30 % over the glass.
        val scale = 420f * density / g.width
        val m = Matrix().apply { setScale(scale, scale); postTranslate(rect.left, rect.top) }
        art.shader = BitmapShader(g, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(m) }
        art.alpha = GRAFFITI_ALPHA
        canvas.drawPath(path, art)
        if (look.lightCatch) {
            // Super subtle: a few per cent of white fading out over the top 18 dp.
            art.shader = LinearGradient(0f, rect.top, 0f, rect.top + 18f * density, LIGHT_TOP, 0, Shader.TileMode.CLAMP)
            art.alpha = 255
            canvas.drawPath(path, art)
        }
    }

    companion object {
        const val SHADOW_DY_DP = 3f
        const val SHADOW_BLUR_DP = 6f
        /** 30 % black. */
        const val SHADOW_COLOUR = 0x4D000000
        /** 30 % (0.3 × 255), the pop-up kit's glass graffiti. */
        const val GRAFFITI_ALPHA = 77
        private const val LIGHT_TOP = 0x14FFFFFF

        private var cache = WeakReference<Bitmap?>(null)

        /** The pop-up kit's graffiti (`studio_backdrop_graffiti`), opened once and shared, a quarter of its pixels. */
        @Synchronized
        fun graffiti(c: Context): Bitmap? {
            cache.get()?.takeIf { !it.isRecycled }?.let { return it }
            val id = c.resources.getIdentifier("studio_backdrop_graffiti", "drawable", c.packageName)
            if (id == 0) return null
            val b = try {
                BitmapFactory.decodeResource(c.resources, id, BitmapFactory.Options().apply {
                    inSampleSize = 2
                    inPreferredConfig = Bitmap.Config.RGB_565
                })
            } catch (e: OutOfMemoryError) {
                null
            } catch (e: RuntimeException) {
                null
            }
            cache = WeakReference(b)
            return b
        }
    }
}
