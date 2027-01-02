package cc.joycreator.portal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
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
    @Nullable private static Bitmap graffiti;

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
        v.setTextColor(0xFFFFFFFF);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        PortalLook.of(v.getContext()).title(v, false);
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
        PortalLook look = PortalLook.of(c);
        look.letters(c, b.getPaint());
        b.setTextColor("full".equals(look.finish) ? 0xFF0B0714 : INK);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16 * look.letters());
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

    /** A button in the look he made; pressed or switched on, it lights up in his colors. */
    static final class Lines extends Drawable {
        private final float dp;
        private final Icon icon;
        private final boolean primary;
        private final PortalLook look;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private boolean lit;
        /** A box to write in stays dark when it has the cursor: only its inner line lights. */
        boolean field;

        Lines(Context c, Icon icon, boolean primary) {
            dp = c.getResources().getDisplayMetrics().density;
            this.icon = icon;
            this.primary = primary;
            look = PortalLook.of(c);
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
            if (!field) {
                look.button(canvas, dp, out, lit ? 1 : primary ? .6f : 0, 0, null);
            } else {                                // words are written in it: calm, whatever the buttons' finish
                float r = Math.min(16 * dp, out.height() / 2);
                paint.setStyle(Paint.Style.FILL);
                paint.setShader(null);
                paint.setColor(0xCC0D0A19);
                canvas.drawRoundRect(out, r, r, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.1f * dp);
                paint.setColor(0x59D6D1FF);
                canvas.drawRoundRect(out, r, r, paint);
                paint.setStrokeWidth(1.4f * dp);
                paint.setColor(0x80B9A6FF);
                if (lit) {
                    paint.setShader(new LinearGradient(in.left, in.top, in.right + .1f, in.bottom, look.colors, null, Shader.TileMode.CLAMP));
                    paint.setAlpha(255);
                }
                canvas.drawRoundRect(in, r - 3 * dp, r - 3 * dp, paint);
                paint.setShader(null);
            }
            paint.setStyle(Paint.Style.STROKE);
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

    /** The graffiti's lines; null if the picture cannot be read. */
    @Nullable static Bitmap graffiti(Context c) {
        if (graffiti != null) return graffiti;
        try (InputStream in = c.getAssets().open("portalui/art/wall.webp")) {
            graffiti = BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            com.fadcam.FLog.w("Portal", "no wall picture");
        }
        return graffiti;
    }

    /** The background he made, as it is behind the pages: the graffiti wall, night sky, sunset, circuits and all. */
    static Drawable wall(Context c) {
        final Bitmap lines = graffiti(c);
        final PortalLook look = PortalLook.of(c);
        final float dp = c.getResources().getDisplayMetrics().density;
        return new Drawable() {
            private final Paint paint = new Paint();
            private Bitmap made;

            @Override public void draw(@NonNull Canvas canvas) {
                android.graphics.Rect b = getBounds();
                if (b.isEmpty()) return;
                if (made == null || made.getWidth() != b.width() || made.getHeight() != b.height()) {
                    made = Bitmap.createBitmap(b.width(), b.height(), Bitmap.Config.ARGB_8888);
                    look.backdrop(new Canvas(made), dp, b.width() / dp, b.height() / dp, lines);
                    made.prepareToDraw();
                }
                canvas.drawBitmap(made, b.left, b.top, paint);
            }

            @Override public void setAlpha(int alpha) { }

            @Override public void setColorFilter(@Nullable ColorFilter filter) { }

            @Override public int getOpacity() {
                return PixelFormat.OPAQUE;
            }
        };
    }

    /** The wall beside a far screen: the lines on nearly black, hardly more than a texture. How dark is set here alone. */
    private static final int STILL_LINES = 0xFF131317, STILL_GROUND = 0xFF020203;

    /** The same lines in the same places as on {@link #wall}, without its colours, so that the one can turn into the other. */
    static Drawable still(Context c) {
        final Bitmap lines = graffiti(c);
        final float dp = c.getResources().getDisplayMetrics().density;
        final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        if (lines != null) {
            android.graphics.BitmapShader tile = new android.graphics.BitmapShader(lines, android.graphics.Shader.TileMode.REPEAT,
                    android.graphics.Shader.TileMode.REPEAT);
            android.graphics.Matrix size = new android.graphics.Matrix();
            size.setScale(430 * dp / lines.getWidth(), 430 * dp / lines.getHeight());
            size.postTranslate(-60 * dp, -40 * dp);
            tile.setLocalMatrix(size);
            paint.setShader(tile);
            paint.setColorFilter(new android.graphics.PorterDuffColorFilter(STILL_LINES, android.graphics.PorterDuff.Mode.SRC_IN));
        }
        return new Drawable() {
            @Override public void draw(@NonNull Canvas canvas) {
                canvas.save();
                canvas.clipRect(getBounds());
                canvas.drawColor(STILL_GROUND);
                if (lines != null) canvas.drawRect(getBounds(), paint);
                canvas.restore();
            }

            @Override public void setAlpha(int alpha) { }

            @Override public void setColorFilter(@Nullable ColorFilter filter) { }

            @Override public int getOpacity() {
                return PixelFormat.OPAQUE;
            }
        };
    }

    /** The touchpad, in the style he chose for it. */
    static final class Pad extends View {
        private final float dp;
        private final PortalLook look;
        private final Paint words = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF at = new RectF();
        private final boolean still;
        private float x, y, on;
        private boolean held;

        Pad(Context c) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
            look = PortalLook.of(c).part("pad");
            still = PortalOmniNames.still(c);
            look.letters(c, words);
            words.setTextSize(look.letters() * TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14,
                    c.getResources().getDisplayMetrics()));
            words.setTextAlign(Paint.Align.CENTER);
            words.setColor(DIM);
            setContentDescription(c.getString(R.string.portal_type_pad));
        }

        private String says = "";

        /** Something short in its middle in place of its name, also under a finger; "" when it is over. */
        void say(String words) {
            says = words;
            invalidate();
        }

        void at(float nx, float ny) {
            held = nx >= 0;
            if (held) {
                x = nx;
                y = ny;
            }
            invalidate();
        }

        @Override protected void onDraw(@NonNull Canvas canvas) {
            on += ((held ? 1 : 0) - on) * (still ? 1 : held ? .3f : .12f);
            if (Math.abs((held ? 1 : 0) - on) < .01f) on = held ? 1 : 0;
            else postInvalidateOnAnimation();
            at.set(dp, dp, getWidth() - dp, getHeight() - dp);
            look.pad(canvas, dp, at, on, x, y);
            if (!says.isEmpty() || on < 1 && !"open".equals(look.pad)) {
                words.setColor(says.isEmpty() ? DIM : INK);
                words.setAlpha(says.isEmpty() ? Math.round(200 * (1 - on)) : 255);
                canvas.drawText(says.isEmpty() ? getContext().getString(R.string.portal_type_pad) : says, getWidth() / 2f,
                        getHeight() / 2f - (words.ascent() + words.descent()) / 2, words);
            }
        }
    }
}
