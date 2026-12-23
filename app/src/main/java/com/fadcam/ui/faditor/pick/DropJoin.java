package com.fadcam.ui.faditor.pick;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

/**
 * Drop one thing on another to keep them together (UX-GRP C3). While something is dragged, the finger resting half a
 * second on a thing in another lane lights that thing yellow and says what letting go will do; moving on takes the
 * light away. Letting go while it is lit joins them, and what was dragged goes back to where it was.
 */
public final class DropJoin {

    public interface Host {
        /** The thing under a view point that is not being dragged and lies in another lane; null = none. */
        @Nullable String under(float x, float y);
        /** Its drawn bar in the view's own pixels, or null. */
        @Nullable RectF bar(@NonNull String id);
        @NonNull String name(@NonNull String id);
    }

    private static final long REST_MS = 500L;

    private final View view;
    private final Host host;
    private final float density, still;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint words = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float restX = Float.NaN, restY;
    @Nullable private String over, lit;
    private final Runnable light = this::light;

    public DropJoin(@NonNull View view, @NonNull Host host) {
        this.view = view;
        this.host = host;
        density = view.getResources().getDisplayMetrics().density;
        still = 8f * density;
        words.setTextSize(13f * density);
    }

    /** The dragging finger is here now. */
    public void at(float x, float y) {
        if (!Float.isNaN(restX) && Math.hypot(x - restX, y - restY) <= still) return;
        restX = x;
        restY = y;
        view.removeCallbacks(light);
        if (lit != null) view.invalidate();
        lit = null;
        over = host.under(x, y);
        if (over != null) view.postDelayed(light, REST_MS);
    }

    private void light() {
        if (over == null) return;
        lit = over;
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        view.announceForAccessibility(says());
        view.invalidate();
    }

    /** The drag is over. What it was let go on, if that was lit. */
    @Nullable
    public String end() {
        String id = lit;
        view.removeCallbacks(light);
        restX = Float.NaN;
        over = lit = null;
        return id;
    }

    @NonNull
    private String says() { return view.getContext().getString(R.string.pick_drop_says, host.name(over)); }

    /** On top of everything, in the view's own pixels. */
    public void draw(@NonNull Canvas canvas) {
        RectF bar = lit == null ? null : host.bar(lit);
        if (bar == null) return;
        float round = 5f * density;
        r.set(bar);
        r.inset(-2f * density, -2f * density);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Studio.alpha(Studio.CAREFUL, 0x40));
        canvas.drawRoundRect(r, round, round, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Studio.alpha(Studio.CAREFUL, 0x59));
        paint.setStrokeWidth(8f * density);
        canvas.drawRoundRect(r, round, round, paint);
        paint.setColor(Studio.CAREFUL);
        paint.setStrokeWidth(2.5f * density);
        canvas.drawRoundRect(r, round, round, paint);

        float pad = 12f * density, tall = 32f * density, side = 8f * density;
        CharSequence said = TextUtils.ellipsize(says(), words, view.getWidth() - 2f * (pad + side), TextUtils.TruncateAt.END);
        float wide = words.measureText(said, 0, said.length()) + 2f * pad;
        float x = Math.max(side, Math.min(restX - wide / 2f, view.getWidth() - wide - side));
        // Above the thumb and the thing; under it when there is no room.
        float y = Math.min(bar.top, restY) - tall - 28f * density;
        if (y < side) y = Math.max(bar.bottom, restY) + 28f * density;
        r.set(x, y, x + wide, y + tall);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Studio.CAREFUL);
        canvas.drawRoundRect(r, tall / 2f, tall / 2f, paint);
        words.setColor(Studio.GROUND);
        canvas.drawText(said, 0, said.length(), x + pad, r.centerY() - (words.ascent() + words.descent()) / 2f, words);
    }
}
