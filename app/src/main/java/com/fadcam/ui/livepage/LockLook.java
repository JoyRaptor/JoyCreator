package com.fadcam.ui.livepage;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/**
 * What somebody else sees with your phone in their hand: the Library as it opens, and Joy Creator among the open apps.
 * Both pictures change as the ticks under them do.
 */
@SuppressLint("ViewConstructor")
final class LockLook extends View {
    /** The films in the picture, in the rooms' own colours. */
    private static final int[] FILMS = {Studio.ROOM_CAPTURE, Studio.ROOM_VIZ, Studio.ROOM_STUDIO, Studio.ROOM_TEXTLAB,
            Studio.ROOM_AVATAR, Studio.SLICE};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), icon = new Paint(Paint.ANTI_ALIAS_FLAG),
            words = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path cut = new Path();
    private final Typeface plain, strong;
    private boolean locked, hidden;
    /** 0 open, 1 shut: they move there. */
    private float lock, veil;
    private ValueAnimator move;

    LockLook(@NonNull Context c) {
        super(c);
        icon.setTypeface(SheetKit.icons(c));
        icon.setTextAlign(Paint.Align.CENTER);
        words.setTextAlign(Paint.Align.CENTER);
        android.widget.TextView t = new android.widget.TextView(c);     // the app's own letters
        Type.body(t, Type.MEDIUM);
        plain = t.getTypeface();
        Type.body(t, Type.BOLD);
        strong = t.getTypeface();
    }

    void set(boolean nowLocked, boolean nowHidden, boolean gently) {
        boolean same = nowLocked == locked && nowHidden == hidden;
        locked = nowLocked;
        hidden = nowHidden;
        SheetKit.label(this, getContext().getString(locked ? R.string.lock_page_look_locked : R.string.lock_page_look_open) + ". "
                + getContext().getString(hidden ? R.string.lock_page_look_hidden : R.string.lock_page_look_shown));
        if (move != null) move.cancel();
        float a = lock, b = veil, toA = locked ? 1f : 0f, toB = hidden ? 1f : 0f;
        if (!gently || same) {
            lock = toA;
            veil = toB;
            invalidate();
            return;
        }
        move = ValueAnimator.ofFloat(0f, 1f).setDuration(260);
        move.addUpdateListener(v -> {
            float k = v.getAnimatedFraction();
            lock = a + (toA - a) * k;
            veil = b + (toB - b) * k;
            invalidate();
        });
        move.start();
    }

    private float dp(float v) { return SheetKit.dp(getContext(), v); }

    @Override protected void onDraw(@NonNull Canvas c) {
        float foot = dp(44), top = dp(14), tall = getHeight() - foot - top, wide = tall * 0.52f;
        float room = getWidth() / 2f;
        wide = Math.min(wide, room - dp(28));
        phone(c, room / 2f + dp(6), top, wide, tall);
        library(c);
        c.restore();
        phone(c, room + room / 2f - dp(6), top, wide, tall);
        apps(c);
        c.restore();
        said(c, room / 2f + dp(6), locked ? R.string.lock_page_look_locked : R.string.lock_page_look_open, locked);
        said(c, room + room / 2f - dp(6), hidden ? R.string.lock_page_look_hidden : R.string.lock_page_look_shown, hidden);
    }

    private void said(Canvas c, float x, int text, boolean safe) {
        words.setTypeface(safe ? strong : plain);
        words.setTextSize(dp(12));
        words.setColor(safe ? Studio.ARMED : Studio.INK_DIM);
        String s = getContext().getString(text);
        while (words.measureText(s) > getWidth() / 2f - dp(14) && words.getTextSize() > dp(9)) words.setTextSize(words.getTextSize() - 1f);
        c.drawText(s, x, getHeight() - dp(17), words);
    }

    /** Its edge and glass; leaves the canvas cut to the glass, for {@link Canvas#restore}. */
    private void phone(Canvas c, float x, float top, float wide, float tall) {
        box.set(x - wide / 2f, top, x + wide / 2f, top + tall);
        float r = dp(16);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Studio.GROUND);
        c.drawRoundRect(box, r, r, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setColor(Studio.OFF);
        c.drawRoundRect(box, r, r, paint);
        paint.setStyle(Paint.Style.FILL);
        box.inset(dp(3), dp(3));
        cut.rewind();
        cut.addRoundRect(box, r - dp(3), r - dp(3), Path.Direction.CW);
        c.save();
        c.clipPath(cut);
    }

    /** Two films to a line, filling {@code in}. */
    private void films(Canvas c, RectF in, float gap, float corner, float shown) {
        float w = (in.width() - 3 * gap) / 2f, h = w * 0.68f, y = in.top + gap;
        for (int i = 0; y < in.bottom; i++) {
            float x = in.left + gap + (i % 2) * (w + gap);
            paint.setColor(FILMS[i % FILMS.length]);
            paint.setAlpha(Math.round(200 * shown));
            c.drawRoundRect(x, y, x + w, y + h, corner, corner, paint);
            glyph(c, "play_arrow", x + w / 2f, y + h / 2f, h * 0.6f, Studio.ON_GO, shown * 0.65f);
            if (i % 2 == 1) y += h + gap;
        }
    }

    private void glyph(Canvas c, String name, float x, float y, float size, int colour, float shown) {
        icon.setTextSize(size);
        icon.setColor(colour);
        icon.setAlpha(Math.round(Color.alpha(colour) * shown));
        c.drawText(name, x, y + size / 2f, icon);
    }

    private void library(Canvas c) {
        RectF in = new RectF(box);
        in.top += dp(26);
        words.setTypeface(strong);
        words.setTextSize(dp(9.5f));
        words.setColor(Studio.INK);
        words.setAlpha(Math.round(255 * (1f - 0.75f * lock)));
        c.drawText(getContext().getString(R.string.lock_page_library), box.centerX(), box.top + dp(18), words);
        films(c, in, dp(5), dp(4), 1f - 0.88f * lock);
        if (lock <= 0f) return;
        float r = Math.min(dp(26), box.width() * 0.26f) * (0.7f + 0.3f * lock);
        paint.setColor(Studio.ARMED);
        paint.setAlpha(Math.round(255 * lock));
        c.drawCircle(box.centerX(), box.centerY(), r, paint);
        glyph(c, "lock", box.centerX(), box.centerY(), r * 1.05f, Studio.ON_GO, lock);
        paint.setColor(Studio.INK);
        for (int i = 0; i < 4; i++) {
            paint.setAlpha(Math.round((i < 2 ? 255 : 90) * lock));
            c.drawCircle(box.centerX() + (i - 1.5f) * dp(11), box.centerY() + r + dp(18), dp(3), paint);
        }
    }

    private void apps(Canvas c) {
        float w = box.width() * 0.68f, h = box.height() * 0.6f, y = box.centerY() - h / 2f + dp(4);
        for (int side = -1; side <= 1; side += 2) {                     // the apps beside it
            float x = box.centerX() + side * (w + dp(7)) - w / 2f;
            paint.setColor(Studio.RAISED);
            c.drawRoundRect(x, y + dp(8), x + w, y + h - dp(8), dp(7), dp(7), paint);
        }
        RectF card = new RectF(box.centerX() - w / 2f, y, box.centerX() + w / 2f, y + h);
        paint.setColor(Studio.PANEL);
        c.drawRoundRect(card, dp(7), dp(7), paint);
        c.save();
        cut.rewind();
        cut.addRoundRect(card, dp(7), dp(7), Path.Direction.CW);
        c.clipPath(cut);
        films(c, card, dp(4), dp(3), 1f - veil);
        glyph(c, "visibility_off", card.centerX(), card.centerY(), Math.min(dp(30), w * 0.4f), Studio.ARMED, veil);
        c.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(Studio.OFF);
        c.drawRoundRect(card, dp(7), dp(7), paint);
        paint.setStyle(Paint.Style.FILL);
        words.setTypeface(plain);
        words.setTextSize(dp(8.5f));
        words.setColor(Studio.INK_DIM);
        c.drawText(getContext().getString(R.string.app_name), box.centerX(), y - dp(7), words);
    }
}
