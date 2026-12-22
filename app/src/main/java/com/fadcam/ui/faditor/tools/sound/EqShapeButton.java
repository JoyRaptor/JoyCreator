package com.fadcam.ui.faditor.tools.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.audio.fx.EqBand;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

/** EQ-1: a button that draws the shape it gives a point (hill, shelves, cuts), lit when it is the one in use. */
@SuppressLint("ViewConstructor")
final class EqShapeButton extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int type;

    EqShapeButton(@NonNull Context ctx, int type) {
        super(ctx);
        this.type = type;
    }

    void set(boolean lit) {
        if (lit == isSelected()) return;
        setSelected(lit);
        invalidate();
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight(), m = 5 * d;
        int accent = ObjectDrawer.Kit.accent();
        p.setStyle(Paint.Style.FILL);
        p.setColor(isSelected() ? ObjectDrawer.Kit.onFill(accent) : ObjectDrawer.Kit.CTL);
        c.drawRoundRect(0, m, w, h - m, 8 * d, 8 * d, p);
        float l = w * 0.24f, r = w * 0.76f, hi = h * 0.39f, lo = h * 0.61f, cx = w / 2;
        path.reset();
        switch (type) {
            case EqBand.LOW_SHELF:
                path.moveTo(l, hi);
                path.cubicTo(cx, hi, cx, lo, r, lo);
                break;
            case EqBand.HIGH_SHELF:
                path.moveTo(l, lo);
                path.cubicTo(cx, lo, cx, hi, r, hi);
                break;
            case EqBand.LOW_CUT:
                path.moveTo(l, h * 0.68f);
                path.cubicTo(l + (cx - l) * 0.6f, hi, cx, hi, r, hi);
                break;
            case EqBand.HIGH_CUT:
                path.moveTo(l, hi);
                path.cubicTo(cx, hi, r - (r - cx) * 0.6f, hi, r, h * 0.68f);
                break;
            default:
                path.moveTo(l, lo);
                path.cubicTo(cx - w * 0.08f, lo, cx - w * 0.08f, hi - d, cx, hi - d);
                path.cubicTo(cx + w * 0.08f, hi - d, cx + w * 0.08f, lo, r, lo);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(2 * d);
        p.setColor(isSelected() ? ObjectDrawer.Kit.inkOn(accent) : Studio.DRAWER_DIM);
        c.drawPath(path, p);
    }
}
