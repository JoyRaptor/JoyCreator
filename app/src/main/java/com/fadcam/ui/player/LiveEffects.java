package com.fadcam.ui.player;

import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import com.fadcam.ui.player.edit.LiveLook;

/**
 * The live end of a quick-edit recipe drawn on the player's picture (PTK-r): a turn, straighten or crop as the
 * TextureView's content matrix with its clip bounds, a colour look as its layer paint. Nothing is rendered and the
 * picture is the same one the render of those steps makes ({@link LiveLook#affine} is FFmpeg's geometry, tested).
 * media3's own {@code setVideoEffects} does not draw in this app (Studio measured it, see
 * {@code FaditorEditorActivity.gradedPreviewClip}; the Note 9 bench showed it again 12-18), hence the view. The
 * player's zoom and the straighten slider's preview use the view's own scale and turn, which sit on top of this.
 * Main thread.
 */
@UnstableApi
final class LiveEffects {

    private final PlayerView picture;
    private int resizeMode;
    @Nullable private LiveLook look;
    private boolean on;

    /** PlayerView puts its own matrix on the TextureView when the video's size changes or it lays out: ours goes back on. */
    private final View.OnLayoutChangeListener relayout = (v, l, t, r, b, ol, ot, or, ob) -> v.post(this::draw);
    private final Player.Listener sized = new Player.Listener() {
        @Override public void onVideoSizeChanged(@NonNull VideoSize s) { picture.post(LiveEffects.this::draw); }
    };

    LiveEffects(@NonNull PlayerView picture) {
        this.picture = picture;
        this.resizeMode = picture.getResizeMode();
    }

    /** The whole film, or filled to the screen's edges (the player's Fill button). */
    void fit(int mode) {
        resizeMode = mode;
        show(look);
    }

    /** Draws this look from now on (null or empty: the plain picture). */
    void show(@Nullable LiveLook l) {
        look = l != null && (l.moves() || l.colour() != null) ? l : null;
        TextureView tv = texture();
        Player p = picture.getPlayer();
        if (look != null && !on && tv != null) {
            tv.addOnLayoutChangeListener(relayout);
            if (p != null) p.addListener(sized);
            on = true;
        } else if (look == null && on) {
            if (tv != null) tv.removeOnLayoutChangeListener(relayout);
            if (p != null) p.removeListener(sized);
            on = false;
        }
        picture.setResizeMode(look != null && look.moves() ? AspectRatioFrameLayout.RESIZE_MODE_FILL : resizeMode);
        draw();
    }

    private void draw() {
        TextureView tv = texture();
        if (tv == null) return;
        LiveLook l = look;
        if (l == null) {
            tv.setTransform(null);
            tv.setClipBounds(null);
            tv.setLayerPaint(null);
            return;
        }
        if (l.moves()) {
            int w = tv.getWidth(), h = tv.getHeight();
            if (w <= 0 || h <= 0 || l.baseW <= 0 || l.baseH <= 0 || l.out.width <= 0 || l.out.height <= 0) return;
            // the texture is stretched over the view: back to the picture's pixels, the recipe's steps, then fitted
            double[] a = l.affine();
            float across = (float) w / l.out.width, down = (float) h / l.out.height;
            float fit = resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM ? Math.max(across, down) : Math.min(across, down);
            float ox = (w - l.out.width * fit) / 2f, oy = (h - l.out.height * fit) / 2f;
            Matrix m = new Matrix();
            m.setScale((float) l.baseW / w, (float) l.baseH / h);
            Matrix steps = new Matrix();
            steps.setValues(new float[]{(float) a[0], (float) a[1], (float) a[2], (float) a[3], (float) a[4], (float) a[5], 0, 0, 1});
            m.postConcat(steps);
            m.postScale(fit, fit);
            m.postTranslate(ox, oy);
            tv.setTransform(m);
            tv.setClipBounds(new Rect(Math.round(ox), Math.round(oy), Math.round(w - ox), Math.round(h - oy)));
        } else {
            tv.setTransform(null);
            tv.setClipBounds(null);
        }
        double[] c = l.colour();
        if (c != null) {
            tv.setLayerPaint(paint(c));
        } else {
            tv.setLayerPaint(null);
        }
    }

    /** A look's colours as a paint. */
    @NonNull
    static Paint paint(@NonNull double[] c) {
        float[] v = new float[20];
        for (int r = 0; r < 3; r++) {
            for (int i = 0; i < 3; i++) v[r * 5 + i] = (float) c[r * 4 + i];
            v[r * 5 + 4] = (float) (c[r * 4 + 3] * 255);
        }
        v[18] = 1;
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(v)));
        return p;
    }

    @Nullable
    private TextureView texture() {
        View v = picture.getVideoSurfaceView();
        return v instanceof TextureView ? (TextureView) v : null;
    }
}
