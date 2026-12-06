package cc.joycreator.avatar.draw;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

import cc.joycreator.avatar.solve.BitmapPics;
import cc.joycreator.avatar.solve.Item;
import cc.joycreator.avatar.solve.SolveOut;

/**
 * The pilot's quiet rings on what a finger can take (hands, feet, pins) in Motion and Perform, drawn on the GPU stage over the
 * character (item 43, lane O): before, a view over the stage drew them, so the character's sway redrew the room's window every
 * frame. The look is the view's, exactly: each ring size is painted once with the same Canvas stroke (1.5 dp, white at 34%,
 * {@code 0x57FFFFFF}, smoothed) into a small picture, and the stage's own character drawing ({@link CharacterGl}) lays that
 * picture at each ring, pixel for pixel. No program of its own: the character's drawing path is the one already proven.
 *
 * <p>{@link RingPlace#place} (pure Java, checked on the JVM) says where each ring lands on the glass. Call {@link #draw} on the
 * GL thread, after the character; {@link #release()} after the surface went away.</p>
 */
public final class RingsGl {
    /** The ring line's colour as the view drew it: white at 0x57 / 255. */
    public static final int COLOUR = 0x57FFFFFF;
    /** The line's width in dp. */
    public static final float LINE_DP = 1.5f;

    private BitmapPics pics;
    private final java.util.Map<Integer, Integer> sizes = new java.util.HashMap<>();   // radius px (rounded) -> picture side px

    /** The picture of a ring of radius {@code r} px: its key, painted the first time it is asked for. */
    private String picture(float r, float density) {
        int key = Math.round(r * 4);
        String img = "lane-o-ring:" + key;
        if (pics == null) pics = new BitmapPics(new org.json.JSONObject(), null);
        if (!sizes.containsKey(key)) {
            float line = LINE_DP * density;
            int side = (int) Math.ceil(2 * (r + line)) + 4;
            Bitmap b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(line);
            p.setColor(COLOUR);
            new Canvas(b).drawCircle(side / 2f, side / 2f, r, p);
            pics.replace(img, b);
            sizes.put(key, side);
        }
        return img;
    }

    /**
     * Draws {@code circles} ({@link RingPlace#place}'s {x, y, radius px} on the glass) over what is on the surface, with the
     * character's drawer {@code gl} and the view the character was drawn with.
     */
    public void draw(CharacterGl gl, CharacterGl.View view, int width, int height, float density, float[] circles) {
        int n = circles == null ? 0 : circles.length / 3;
        if (n == 0 || gl == null || view.s == 0) return;
        SolveOut out = new SolveOut();
        for (int i = 0; i < n; i++) {
            float x = circles[i * 3], y = circles[i * 3 + 1], r = circles[i * 3 + 2];
            String img = picture(r, density);
            float half = sizes.get(Math.round(r * 4)) / 2f;
            // the picture's corners on the glass, put back into the drawing space the view shows (whole pixels: no blur)
            float gx0 = Math.round(x - half), gy0 = Math.round(y - half), gx1 = gx0 + 2 * half, gy1 = gy0 + 2 * half;
            float x0 = (gx0 - view.ox) / view.s, y0 = (gy0 - view.oy) / view.s, x1 = (gx1 - view.ox) / view.s, y1 = (gy1 - view.oy) / view.s;
            Item it = new Item();
            it.id = "ring:" + i;
            it.img = img;
            it.v = new float[]{x0, y0, x1, y0, x0, y1, x1, y1};
            it.uv = new float[]{0, 0, 1, 0, 0, 1, 1, 1};
            it.idx = new int[]{0, 1, 2, 1, 3, 2};
            it.a = 1;
            out.items.add(it);
        }
        gl.keep = true;
        gl.draw(out, pics, view, null, 0, width, height);
    }

    /** The surface went away: the pictures are uploaded again on the next draw (the drawer forgets its textures itself). */
    public void release() {
        pics = null;
        sizes.clear();
    }
}
