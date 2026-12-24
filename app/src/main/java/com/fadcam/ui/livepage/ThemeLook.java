package com.fadcam.ui.livepage;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.theme.ThemeColors;
import com.fadcam.ui.type.Type;

/** A phone with one of Joy Creator's screens in a theme's own colours or, beside it, the home screen with its icon and name. */
@SuppressLint("ViewConstructor")
final class ThemeLook extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), words = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path cut = new Path();
    private final Typeface strong, plain;
    private final boolean small;
    private ThemeColors colours = ThemeColors.JOY;
    @Nullable private Drawable icon;
    private CharSequence name = "";

    /** @param small only the screen, as one of a row to choose from */
    ThemeLook(@NonNull Context c, boolean small) {
        super(c);
        this.small = small;
        TextView t = new TextView(c);
        Type.body(t, Type.BOLD);
        strong = t.getTypeface();
        Type.body(t, Type.MEDIUM);
        plain = t.getTypeface();
        words.setTextAlign(Paint.Align.CENTER);
    }

    void show(@NonNull ThemeColors c) {
        colours = c;
        invalidate();
    }

    void home(int picture, @NonNull CharSequence under) {
        icon = AppCompatResources.getDrawable(getContext(), picture);
        name = under;
        invalidate();
    }

    private float dp(float v) {
        return SheetKit.dp(getContext(), v);
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        if (small) {
            phone(c, getWidth() / 2f, dp(2), getWidth() - dp(4), getHeight() - dp(4));
            screen(c);
            c.restore();
            return;
        }
        float top = dp(14), tall = getHeight() - 2 * top, room = getWidth() / 2f, wide = Math.min(tall * 0.54f, room - dp(28));
        phone(c, room / 2f + dp(8), top, wide, tall);
        screen(c);
        c.restore();
        phone(c, room + room / 2f - dp(8), top, wide, tall);
        home(c);
        c.restore();
    }

    /** Its edge and glass; leaves the canvas cut to the glass, for {@link Canvas#restore}. */
    private void phone(Canvas c, float x, float top, float wide, float tall) {
        float r = small ? dp(9) : dp(16), edge = small ? dp(1.5f) : dp(3);
        box.set(x - wide / 2f, top, x + wide / 2f, top + tall);
        paint.setShader(null);
        paint.setColor(Studio.OFF);
        c.drawRoundRect(box, r, r, paint);
        box.inset(edge, edge);
        cut.rewind();
        cut.addRoundRect(box, r - edge, r - edge, Path.Direction.CW);
        c.save();
        c.clipPath(cut);
    }

    private void bar(Canvas c, float x, float y, float w, float h, int colour) {
        paint.setColor(colour);
        c.drawRoundRect(x, y, x + w, y + h, h / 2f, h / 2f, paint);
    }

    /** Title, two rows and a button, each in the colour the theme gives such a thing. */
    private void screen(Canvas c) {
        paint.setColor(colours.ground());
        c.drawRect(box, paint);
        float u = box.width() / 100f, l = box.left + 9 * u, w = 82 * u, y = box.top + 13 * u;
        bar(c, l, y, 46 * u, 7 * u, colours.heading());
        y += 16 * u;
        for (int i = 0; i < 3; i++, y += 31 * u) {
            paint.setColor(i == 0 ? colours.panel() : colours.surface());
            c.drawRoundRect(l, y, l + w, y + 26 * u, 6 * u, 6 * u, paint);
            paint.setColor(i == 0 ? colours.accent() : colours.inkDim());
            c.drawCircle(l + 12 * u, y + 13 * u, 5 * u, paint);
            bar(c, l + 23 * u, y + 7 * u, (i == 1 ? 34 : 46) * u, 4.5f * u, colours.ink());
            bar(c, l + 23 * u, y + 15.5f * u, (i == 1 ? 46 : 32) * u, 3.5f * u, colours.inkDim());
        }
        float h = 17 * u;
        y = Math.max(y + 2 * u, box.bottom - h - 12 * u);
        bar(c, l + 11 * u, y, 60 * u, h, colours.accent());
        bar(c, l + 26 * u, y + h / 2f - 2.2f * u, 30 * u, 4.4f * u, colours.onAccent());
    }

    private void home(Canvas c) {
        paint.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom, HomeLook.PAPER, null, Shader.TileMode.CLAMP));
        c.drawRect(box, paint);
        paint.setShader(null);
        float side = Math.min(dp(58), box.width() * 0.46f), x = box.centerX(), y = box.centerY() - side * 0.62f;
        paint.setColor(0x26FFFFFF);
        float s = side * 0.42f;
        for (int i = 0; i < 6; i++) {                               // the other apps
            float px = box.left + box.width() * (0.2f + 0.3f * (i % 3)), py = i < 3 ? box.top + dp(22) + s / 2f : box.bottom - dp(16) - s / 2f;
            c.drawRoundRect(px - s / 2f, py - s / 2f, px + s / 2f, py + s / 2f, s * 0.28f, s * 0.28f, paint);
        }
        if (icon == null) return;
        c.save();
        cut.rewind();
        cut.addRoundRect(x - side / 2f, y, x + side / 2f, y + side, side * 0.26f, side * 0.26f, Path.Direction.CW);
        c.clipPath(cut);
        icon.setBounds(Math.round(x - side / 2f), Math.round(y), Math.round(x + side / 2f), Math.round(y + side));
        icon.draw(c);
        c.restore();
        words.setTypeface(name.length() == 0 ? plain : strong);
        words.setColor(0xFFFFFFFF);
        words.setTextSize(dp(12));
        while (words.measureText(name, 0, name.length()) > box.width() - dp(10) && words.getTextSize() > dp(8)) words.setTextSize(words.getTextSize() - 1f);
        c.drawText(name, 0, name.length(), x, y + side + dp(18), words);
    }
}
