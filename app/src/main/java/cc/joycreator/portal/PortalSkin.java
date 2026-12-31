package cc.joycreator.portal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatButton;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;

import java.io.IOException;
import java.io.InputStream;

/** The room's look for its native screens: black, the faint graffiti wall, double-line rounded buttons, violet. */
final class PortalSkin {

    static final int GROUND = 0xFF05030F;
    static final int INK = 0xFFF2F0FB;
    static final int DIM = 0xFFC3BFDA;
    static final int FAINT = 0xFF8F8AAB;
    static final int PINK = 0xFFFF4F9A;
    static final int VIOLET = 0xFFB14DFF, BLUE = 0xFF38C8FF;
    private static final int INDIGO = 0xFF5C43FD, PLUM = 0xFFCC27FF;

    /** What a button draws in place of words. */
    enum Icon { NONE, LEFT, UP, DOWN, RIGHT, BACKSPACE }

    private PortalSkin() { }

    static Typeface plex(Context c) {
        return font(c, R.font.plex_sans_variable);
    }

    static Typeface archivo(Context c) {
        return font(c, R.font.archivo_variable);
    }

    static void title(TextView v) {
        v.setTypeface(archivo(v.getContext()));
        v.setFontVariationSettings("'wdth' 120, 'wght' 850");
        v.setTextColor(0xFFFFFFFF);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
    }

    private static Typeface font(Context c, int id) {
        Typeface f = ResourcesCompat.getFont(c, id);
        return f != null ? f : Typeface.DEFAULT;
    }

    /** A button of at least 48 dp. With an icon its words are only for the screen reader. */
    static AppCompatButton button(Context c, String words, Icon icon, boolean primary) {
        AppCompatButton b = new AppCompatButton(c);
        b.setAllCaps(false);
        b.setText(icon == Icon.NONE ? words : "");
        b.setContentDescription(words);
        b.setTooltipText(words);
        b.setTypeface(plex(c));
        b.setTextColor(INK);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setGravity(Gravity.CENTER);
        b.setStateListAnimator(null);
        int dp = dp(c, 1);
        b.setMinimumWidth(48 * dp);
        b.setMinWidth(48 * dp);
        b.setMinimumHeight(48 * dp);
        b.setMinHeight(48 * dp);
        b.setPadding(10 * dp, 8 * dp, 10 * dp, 8 * dp);
        b.setBackground(new Lines(c, icon, primary));
        return b;
    }

    static int dp(Context c, int n) {
        return Math.round(n * c.getResources().getDisplayMetrics().density);
    }

    /** The double line of the owner's look; pressed or switched on, the inner line lights up violet. */
    static final class Lines extends Drawable {
        private final float dp;
        private final Icon icon;
        private final boolean primary;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private boolean lit;
        /** A box to write in stays dark when it has the cursor: only its inner line lights. */
        boolean field;

        Lines(Context c, Icon icon, boolean primary) {
            dp = c.getResources().getDisplayMetrics().density;
            this.icon = icon;
            this.primary = primary;
        }

        @Override public boolean isStateful() {
            return true;
        }

        @Override protected boolean onStateChange(@NonNull int[] state) {
            boolean now = false;
            for (int s : state) {
                now |= s == android.R.attr.state_pressed || s == android.R.attr.state_selected
                        || s == android.R.attr.state_focused;
            }
            if (now == lit) return false;
            lit = now;
            invalidateSelf();
            return true;
        }

        @Override public void draw(@NonNull Canvas canvas) {
            RectF out = new RectF(getBounds());
            out.inset(dp, dp);
            RectF in = new RectF(out);
            in.inset(4 * dp, 4 * dp);
            float r = Math.min(16 * dp, out.height() / 2);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(null);
            paint.setColor(0xCC0D0A19);
            canvas.drawRoundRect(out, r, r, paint);
            Shader violet = new LinearGradient(in.left, in.top, in.right, in.bottom, PLUM, INDIGO, Shader.TileMode.CLAMP);
            if ((lit && !field) || primary) {
                paint.setShader(violet);
                paint.setAlpha(lit ? 210 : 120);
                canvas.drawRoundRect(in, r - 3 * dp, r - 3 * dp, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setShader(null);
            paint.setStrokeWidth(1.1f * dp);
            paint.setColor(0x59D6D1FF);
            canvas.drawRoundRect(out, r, r, paint);
            paint.setStrokeWidth(1.4f * dp);
            if (lit || primary) {
                paint.setShader(new LinearGradient(in.left, in.top, in.right, in.bottom,
                        new int[]{PINK, VIOLET, INDIGO}, null, Shader.TileMode.CLAMP));
                paint.setAlpha(255);
            } else {
                paint.setColor(0x80B9A6FF);
            }
            canvas.drawRoundRect(in, r - 3 * dp, r - 3 * dp, paint);
            paint.setShader(null);
            if (icon != Icon.NONE) icon(canvas, out.centerX(), out.centerY());
        }

        private void icon(Canvas canvas, float x, float y) {
            float u = dp;
            path.reset();
            if (icon == Icon.BACKSPACE) {
                path.moveTo(x - 13 * u, y);
                path.lineTo(x - 6 * u, y - 8 * u);
                path.lineTo(x + 12 * u, y - 8 * u);
                path.lineTo(x + 12 * u, y + 8 * u);
                path.lineTo(x - 6 * u, y + 8 * u);
                path.close();
                path.moveTo(x - u, y - 4 * u);
                path.lineTo(x + 7 * u, y + 4 * u);
                path.moveTo(x + 7 * u, y - 4 * u);
                path.lineTo(x - u, y + 4 * u);
            } else {
                // An arrow pointing right, turned to the way it means.
                path.moveTo(x - 9 * u, y);
                path.lineTo(x + 9 * u, y);
                path.moveTo(x + 2 * u, y - 7 * u);
                path.lineTo(x + 9 * u, y);
                path.lineTo(x + 2 * u, y + 7 * u);
                Matrix turn = new Matrix();
                turn.setRotate(icon == Icon.LEFT ? 180 : icon == Icon.UP ? 270 : icon == Icon.DOWN ? 90 : 0, x, y);
                path.transform(turn);
            }
            paint.setColor(0xFFFFFFFF);
            paint.setStrokeWidth(2.2f * u);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            canvas.drawPath(path, paint);
        }

        @Override public void setAlpha(int alpha) { }

        @Override public void setColorFilter(@Nullable ColorFilter filter) { }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** The strip with the clock, and the one under the page, in the wall's own black: the theme's gray stands out beside it. */
    @SuppressWarnings("deprecation")    // Android 15 on draws no strip of its own there
    static void night(android.view.Window w) {
        w.setStatusBarColor(android.graphics.Color.BLACK);
        w.setNavigationBarColor(android.graphics.Color.BLACK);
    }

    /** Black with the room's graffiti wall, faint and in the room's blue, violet and pink; plain black if the picture cannot be read. */
    static Drawable wall(Context c) {
        Bitmap picture = null;
        try (InputStream in = c.getAssets().open("portalui/art/wall.webp")) {
            picture = BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            com.fadcam.FLog.w("Portal", "no wall picture");
        }
        final Paint tile = new Paint(Paint.FILTER_BITMAP_FLAG);
        final BitmapShader lines = picture == null ? null
                : new BitmapShader(picture, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        if (lines != null) {
            Matrix size = new Matrix();                      // as large as on the pages
            size.setScale(dp(c, 430) / (float) picture.getWidth(), dp(c, 430) / (float) picture.getHeight());
            lines.setLocalMatrix(size);
            tile.setAlpha(62);
        }
        return new Drawable() {
            @Override public void draw(@NonNull Canvas canvas) {
                canvas.drawColor(GROUND);
                if (lines != null) canvas.drawRect(getBounds(), tile);
            }

            @Override protected void onBoundsChange(@NonNull android.graphics.Rect b) {
                if (lines == null || b.isEmpty()) return;
                tile.setShader(new ComposeShader(lines, new LinearGradient(b.left, b.top, b.right, b.bottom,
                        new int[]{BLUE, 0xFF8C86FF, VIOLET, 0xFFE44BD0, PINK}, null, Shader.TileMode.CLAMP),
                        PorterDuff.Mode.SRC_IN));
            }

            @Override public void setAlpha(int alpha) { }

            @Override public void setColorFilter(@Nullable ColorFilter filter) { }

            @Override public int getOpacity() {
                return PixelFormat.OPAQUE;
            }
        };
    }

    /** The touchpad: a double-line field with its name in it, lit where a finger is. */
    static final class Pad extends View {
        private final float dp;
        private final Paint words = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float x = -1, y = -1;
        /** Another light shines where he touches it. */
        boolean lit;

        Pad(Context c) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
            setBackground(new Lines(c, Icon.NONE, false));
            words.setTypeface(plex(c));
            words.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14,
                    c.getResources().getDisplayMetrics()));
            words.setTextAlign(Paint.Align.CENTER);
            words.setColor(FAINT);
            setContentDescription(c.getString(R.string.portal_type_pad));
        }

        void at(float nx, float ny) {
            x = nx;
            y = ny;
            invalidate();
        }

        @Override protected void onDraw(@NonNull Canvas canvas) {
            if (x >= 0) {
                if (lit) return;
                glow.setShader(new android.graphics.RadialGradient(x, y, 56 * dp, 0xB0B14DFF, 0x00B14DFF,
                        Shader.TileMode.CLAMP));
                canvas.drawCircle(x, y, 56 * dp, glow);
            } else {
                canvas.drawText(getContext().getString(R.string.portal_type_pad), getWidth() / 2f,
                        getHeight() / 2f - (words.ascent() + words.descent()) / 2, words);
            }
        }
    }
}
