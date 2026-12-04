package com.fadcam.ui.dialogkit;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

import java.lang.ref.WeakReference;

/**
 * Paints a kit card's frame (UI-DIALOGS §K): the wall, the edge and the title tab.
 *
 * <ul>
 *   <li><b>Glass</b> (blur available): the frosted picture of the app is drawn under this by the card; here goes
 *       {@code #0D0D10} at 50% and the graffiti at 30%.</li>
 *   <li><b>Solid</b> (older Android, or blur switched off by the phone): {@code #0D0D10}, the graffiti at 45% fading
 *       out toward the edge (radial mask). Never a see-through card without blur.</li>
 *   <li><b>Edge</b>: a 2 dp black gap, then a 1 dp keyline. <b>Tab</b>: magenta to violet, 132 × 9 dp, leaning
 *       8 dp, 18 dp from the left, rising 7 dp above the top edge. Every pop-up has it, toasts and menus included.</li>
 * </ul>
 * Geometry is passed in pixels: {@code wall} is the card's own rectangle; the edge is drawn outside it.
 */
final class CardWall {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint art = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path tab = new Path();
    private final RectF r = new RectF();
    private final float d;
    private final int surface, glass, dim, keyline, tabA, tabB;
    @Nullable private final Bitmap graffiti;
    private boolean solid;
    private float radius;

    private static WeakReference<Bitmap> cache = new WeakReference<>(null);

    CardWall(@NonNull Context c) {
        d = c.getResources().getDisplayMetrics().density;
        surface = ContextCompat.getColor(c, R.color.s_surface);
        glass = ContextCompat.getColor(c, R.color.s_glass);
        dim = ContextCompat.getColor(c, R.color.s_scrim_55);
        keyline = ContextCompat.getColor(c, R.color.s_keyline);
        tabA = ContextCompat.getColor(c, R.color.s_room_sprite);
        tabB = ContextCompat.getColor(c, R.color.s_room_avatar);
        graffiti = graffiti(c);
        radius = DialogGeometry.CARD_RADIUS * d;
    }

    /** The graffiti, opened once and shared while any card holds it (a quarter size: it sits at 30-45% behind words). */
    @Nullable
    private static synchronized Bitmap graffiti(@NonNull Context c) {
        Bitmap b = cache.get();
        if (b != null && !b.isRecycled()) return b;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            b = BitmapFactory.decodeResource(c.getResources(), R.drawable.studio_backdrop_graffiti, o);
        } catch (OutOfMemoryError | RuntimeException e) {
            b = null;
        }
        cache = new WeakReference<>(b);
        return b;
    }

    void setSolid(boolean on) { solid = on; }

    void setRadius(float px) { radius = px; }

    boolean solid() { return solid; }

    /** Edge, wall and art. Call before the card's children draw (the glass picture is a child, drawn after the edge). */
    void drawEdge(@NonNull Canvas c, @NonNull RectF wall) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        float k = (DialogGeometry.EDGE_GAP + DialogGeometry.KEYLINE) * d;
        r.set(wall.left - k, wall.top - k, wall.right + k, wall.bottom + k);
        paint.setColor(keyline);
        c.drawRoundRect(r, radius + k, radius + k, paint);
        float g = DialogGeometry.EDGE_GAP * d;
        r.set(wall.left - g, wall.top - g, wall.right + g, wall.bottom + g);
        paint.setColor(Color.BLACK);
        c.drawRoundRect(r, radius + g, radius + g, paint);
        if (solid) {
            paint.setColor(surface);
            c.drawRoundRect(wall, radius, radius, paint);
        }
    }

    /** The wall's tint and graffiti, over the glass picture (or over the solid fill). */
    void drawWall(@NonNull Canvas c, @NonNull RectF wall) {
        if (!solid) {
            // The picture under the glass is the app as the scrim leaves it (dimmed 55%), then the wall's own tint.
            paint.setShader(null);
            paint.setColor(dim);
            c.drawRoundRect(wall, radius, radius, paint);
            paint.setColor(glass);
            c.drawRoundRect(wall, radius, radius, paint);
        }
        if (graffiti == null) return;
        // Tiled at 420 dp across, like the page; centred on the card.
        float scale = 420f * d / graffiti.getWidth();
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate(wall.centerX() - graffiti.getWidth() * scale / 2f, wall.centerY() - graffiti.getHeight() * scale / 2f);
        BitmapShader tile = new BitmapShader(graffiti, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        tile.setLocalMatrix(m);
        if (solid) {
            // Older Android: 45%, fading out toward the edge (page: radial 120% × 110% at 50% 40%, solid to 35%, gone by 92%).
            float rx = wall.width() * 1.2f / 2f, ry = wall.height() * 1.1f / 2f;
            RadialGradient fade = new RadialGradient(0f, 0f, 1f,
                    new int[] {0xFF000000, 0xFF000000, 0x00000000}, new float[] {0f, .35f, .92f}, Shader.TileMode.CLAMP);
            Matrix fm = new Matrix();
            fm.setScale(rx, ry);
            fm.postTranslate(wall.centerX(), wall.top + wall.height() * .4f);
            fade.setLocalMatrix(fm);
            art.setShader(new ComposeShader(tile, fade, PorterDuff.Mode.DST_IN));
            art.setAlpha(Math.round(255 * .45f));
        } else {
            art.setShader(tile);
            art.setAlpha(Math.round(255 * .30f));
        }
        c.drawRoundRect(wall, radius, radius, art);
    }

    /** The slanted title tab on the top edge. */
    void drawTab(@NonNull Canvas c, @NonNull RectF wall) {
        float l = wall.left + DialogGeometry.TAB_LEFT * d, t = wall.top - DialogGeometry.TAB_RISE * d;
        float w = DialogGeometry.TAB_W * d, h = DialogGeometry.TAB_H * d, lean = DialogGeometry.TAB_LEAN * d;
        if (l + w > wall.right - radius) w = Math.max(0f, wall.right - radius - l);   // a narrow banner
        tab.reset();
        tab.moveTo(l, t);
        tab.lineTo(l + w, t);
        tab.lineTo(l + w - lean, t + h);
        tab.lineTo(l, t + h);
        tab.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(l, t, l + w, t + h, tabA, tabB, Shader.TileMode.CLAMP));
        c.drawPath(tab, paint);
        paint.setShader(null);
    }
}
