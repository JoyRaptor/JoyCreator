package cc.joycreator.files;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

import cc.joycreator.files.FilePickRules.Found;

/**
 * One film in the chooser (FILES-1, CHOOSER-NATIVE.md): its still in its own shape with corners
 * of 8, its name and length under it, and when chosen two thin lines around it and its number.
 * The still never shrinks, darkens or moves. One button for the screen reader.
 */
final class FilmTile extends View implements FilmStills.Wanted {

    /** The height of the name and length under a still, in dp. */
    static final float UNDER = 28f;
    private static final int PLAIN = 0xFF15112A;
    private static final int NAME = 0xFFD9D5E8;
    private static final int LENGTH = 0xFFA8A3C0;
    private static final int DIGIT = 0xFF120A1C;

    private final float d;
    private final Paint still = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint plain = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint name = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint length = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint digit = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path corners = new Path();

    @Nullable private Found film;
    @Nullable private Bitmap picture;
    private String wanted = "";
    private String label = "";
    private int side;
    private int place;
    private int number;
    private float grown = 1f;
    @Nullable private ValueAnimator growing;
    @Nullable private Runnable shapeKnown;

    FilmTile(@NonNull Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        float sp = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1f, c.getResources().getDisplayMetrics());
        plain.setColor(PLAIN);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1.5f * d);
        name.setColor(NAME);
        name.setTextSize(12.5f * sp);
        name.setTypeface(Type.body(c, Type.MEDIUM));
        length.setColor(LENGTH);
        length.setTextSize(12.5f * sp);
        length.setTypeface(Type.body(c, Type.MEDIUM));
        length.setFontFeatureSettings("tnum");
        digit.setColor(DIGIT);
        digit.setTextSize(15f * d);
        digit.setTypeface(Type.body(c, Type.EXTRA));
        digit.setTextAlign(Paint.Align.CENTER);
        setFocusable(true);
        setClickable(true);
    }

    /** Shows this film. {@code onShape} is told once when a film of unknown shape turns out to have one. */
    void show(@NonNull Found film, @NonNull String label, int side, int place, @Nullable Runnable onShape) {
        boolean other = this.film == null || !this.film.uri.equals(film.uri);
        this.film = film;
        this.label = label;
        this.side = side;
        this.place = place;
        this.shapeKnown = onShape;
        String key = FilmStills.key(film, side);
        if (other || !key.equals(wanted)) {
            wanted = key;
            picture = FilmStills.now(key);
            if (picture == null && isAttachedToWindow()) FilmStills.want(getContext(), film, side, place, this);
            if (other) {
                if (growing != null) growing.cancel();
                grown = 1f;
            }
        }
        invalidate();
    }

    /** The film this tile shows. */
    @Nullable Found film() {
        return film;
    }

    /** Its number among the chosen, from 1; 0 takes the lines and the number away. */
    void number(int number) {
        if (number == this.number) return;
        boolean comesIn = this.number == 0 && number > 0;
        this.number = number;
        if (growing != null) growing.cancel();
        grown = 1f;
        if (comesIn && isAttachedToWindow() && ValueAnimator.areAnimatorsEnabled()) {
            // The number comes in over 120 ms, from 80% to its full size. The still does not move.
            growing = ValueAnimator.ofFloat(0.8f, 1f).setDuration(120);
            growing.addUpdateListener(a -> {
                grown = (float) a.getAnimatedValue();
                invalidate();
            });
            growing.start();
        }
        invalidate();
    }

    @Override public boolean still(@NonNull String key) {
        return key.equals(wanted) && isAttachedToWindow();
    }

    @Override public void ready(@NonNull String key, @Nullable Bitmap still) {
        if (!key.equals(wanted) || still == null) return;
        picture = still;
        invalidate();
        Found f = film;
        Runnable told = shapeKnown;
        if (f != null && f.ratio <= 0f && told != null) {
            shapeKnown = null;
            told.run();
        }
    }

    /** The shape of the still that came, for a film whose shape the phone's library did not know. 0 until then. */
    float shapeOfStill() {
        Bitmap p = picture;
        return p == null || p.getHeight() == 0 ? 0f : (float) p.getWidth() / p.getHeight();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // Now it is on the screen: a still that is not there yet is asked for (again, after it scrolled away and back).
        Found f = film;
        if (f != null && picture == null) FilmStills.want(getContext(), f, side, place, this);
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (growing != null) growing.cancel();
        grown = 1f;
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        float w = getWidth(), h = getHeight() - UNDER * d;
        if (w <= 0 || h <= 0) return;
        box.set(0, 0, w, h);
        float r = 8f * d;
        Bitmap p = picture;
        if (p == null || p.isRecycled()) {
            canvas.drawRoundRect(box, r, r, plain);
        } else {
            corners.rewind();
            corners.addRoundRect(box, r, r, Path.Direction.CW);
            int save = canvas.save();
            canvas.clipPath(corners);
            canvas.drawBitmap(p, null, box, still);
            canvas.restoreToCount(save);
        }
        if (number > 0) {
            Shader go = new LinearGradient(0, 0, w, h, Studio.GO, Studio.GO_END, Shader.TileMode.CLAMP);
            line.setShader(go);
            // Two thin lines, 3 and 6 outside the still, with corners of 11 and 14.
            for (int i = 1; i <= 2; i++) {
                float out = 3f * i * d;
                box.set(-out, -out, w + out, h + out);
                float corner = (8f + 3f * i) * d;
                canvas.drawRoundRect(box, corner, corner, line);
            }
            // The number: a disc of 28, 8 in from the top right.
            float radius = 14f * d * grown;
            float cx = w - (8f + 14f) * d, cy = (8f + 14f) * d;
            disc.setShader(new LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius, Studio.GO, Studio.GO_END,
                    Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, disc);
            float size = digit.getTextSize();
            digit.setTextSize(size * grown);
            canvas.drawText(String.valueOf(number), cx, cy - (digit.ascent() + digit.descent()) / 2f, digit);
            digit.setTextSize(size);
        }
        Found f = film;
        if (f == null) return;
        // Under the still: the name at the left, cut with "…", the length at the right.
        String time = FilePickRules.length(f.lengthMs);
        float base = h + (UNDER * d - (name.ascent() + name.descent())) / 2f;
        float timeWidth = time.isEmpty() ? 0f : length.measureText(time);
        if (!time.isEmpty()) canvas.drawText(time, w - timeWidth, base, length);
        // A narrow film shows only its length.
        if (w < 100f * d) return;
        float room = w - timeWidth - (time.isEmpty() ? 0f : 8f * d);
        if (room <= 0) return;
        CharSequence shown = TextUtils.ellipsize(label, name, room, TextUtils.TruncateAt.END);
        canvas.drawText(shown, 0, shown.length(), 0, base, name);
    }
}
