package com.fadcam.fadrec.ui.fan;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

/** One round button of the fan: an icon, a colour, or a dot as thick as the line it draws. On = solid cyan, icon cut out. */
final class FanButton extends View {

    private static final int[] RAINBOW = {0xFFF43F3F, 0xFFFFE03A, 0xFF35D07F, 0xFF22D3EE, 0xFF6B5CFF, 0xFFFF2FA8, 0xFFF43F3F};

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private final int ink, armed, black, line, glass;
    @Nullable private FanIcon icon;
    private int colour;
    private boolean swatch, rainbow, on, hit;
    private float dot;
    private CharSequence words = "";

    private FanButton(@NonNull Context c, int id, int name) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        ink = ContextCompat.getColor(c, R.color.s_ink);
        armed = ContextCompat.getColor(c, R.color.s_armed);
        black = ContextCompat.getColor(c, R.color.s_ground);
        line = ContextCompat.getColor(c, R.color.s_ink_off);
        glass = ContextCompat.getColor(c, R.color.s_surface) & 0x00FFFFFF | 0xE0000000;
        setId(id);
        setClickable(true);
        say(c.getString(name));
    }

    static FanButton icon(Context c, int id, int name, FanIcon icon) {
        FanButton b = new FanButton(c, id, name);
        b.icon = icon;
        return b;
    }

    static FanButton colour(Context c, int id, int name, int colour) {
        FanButton b = new FanButton(c, id, name);
        b.swatch = true;
        b.colour = colour;
        return b;
    }

    static FanButton rainbow(Context c, int id, int name) {
        FanButton b = colour(c, id, name, 0);
        b.rainbow = true;
        return b;
    }

    static FanButton dot(Context c, int id, int name, float dp) {
        FanButton b = new FanButton(c, id, name);
        b.dot = dp;
        return b;
    }

    /** What it is called: read out, shown on hover, and beside the finger that slides over it. */
    void say(CharSequence w) {
        if (words.toString().contentEquals(w)) return;
        words = w;
        setContentDescription(w);
        TooltipCompat.setTooltipText(this, w);
    }

    void show(FanIcon i) {
        if (i == icon) return;
        icon = i;
        invalidate();
    }

    void on(boolean v) {
        if (v == on) return;
        on = v;
        setSelected(v);
        invalidate();
    }

    /** A finger slid here. */
    void hit(boolean v) {
        if (v == hit) return;
        hit = v;
        invalidate();
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float x = getWidth() / 2f, y = getHeight() / 2f, r = Math.min(x, y);
        boolean lit = on || hit;
        if (swatch) {       // drawn smaller than it is caught
            r = 15f * d;
            disc(c, x, y, r + (lit ? 4.5f : 2f) * d, lit ? armed : black);
            if (lit) disc(c, x, y, r + 2f * d, black);
            if (rainbow) p.setShader(new SweepGradient(x, y, RAINBOW, null));
            disc(c, x, y, r, rainbow ? black : colour);
            p.setShader(null);
            if (colour == 0xFF000000) ring(c, x, y, r - 0.5f * d);
            return;
        }
        disc(c, x, y, r, black);
        disc(c, x, y, r - 1.5f * d, lit ? armed : glass);
        if (!lit) ring(c, x, y, r - 1.5f * d);
        if (dot > 0) disc(c, x, y, dot / 2f * d, lit ? black : ink);
        if (icon == null) return;
        float s = 22f * d / 24f;
        p.setColor(lit ? black : ink);
        c.save();
        c.translate(x - 12f * s, y - 12f * s);
        c.scale(s, s);
        c.drawPath(icon.path(), p);
        c.restore();
    }

    private void disc(Canvas c, float x, float y, float r, int colour) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(colour);
        c.drawCircle(x, y, r, p);
    }

    private void ring(Canvas c, float x, float y, float r) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d);
        p.setColor(line);
        c.drawCircle(x, y, r, p);
        p.setStyle(Paint.Style.FILL);
    }

    @Override public CharSequence getAccessibilityClassName() { return android.widget.Button.class.getName(); }
}
