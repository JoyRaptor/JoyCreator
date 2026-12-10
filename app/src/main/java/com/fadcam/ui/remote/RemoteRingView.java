package com.fadcam.ui.remote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StorageGauge;

/**
 * The one ring of the Remote screen. Off: a calm grey ring with a power mark; a tap turns Remote on. On: the same ring
 * becomes the readout (battery, storage, memory as three arcs in the level colours, rings B) around a solid cyan
 * disc with the power mark knocked out; a tap turns it off. Greys fade, colour guides.
 */
public class RemoteRingView extends View {

    public interface Listener {
        void onToggle(boolean turnOn);
    }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    private boolean on;
    private float battery, storage, memory;
    @Nullable private Listener listener;

    public RemoteRingView(@NonNull Context c) {
        this(c, null);
    }

    public RemoteRingView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        mark.setStyle(Paint.Style.STROKE);
        mark.setStrokeCap(Paint.Cap.ROUND);
        cut.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        cut.setStyle(Paint.Style.STROKE);
        cut.setStrokeCap(Paint.Cap.ROUND);
        setClickable(true);
        setFocusable(true);
        setOnClickListener(v -> {
            if (listener != null) listener.onToggle(!on);
        });
        applyLabel();
    }

    public void setListener(@Nullable Listener l) {
        listener = l;
    }

    public boolean isOn() {
        return on;
    }

    public void setOn(boolean value) {
        if (value == on) return;
        on = value;
        applyLabel();
        invalidate();
    }

    /** The readout: battery level, storage used, memory used (all 0 to 1). */
    public void setLevels(float batteryLeft, float storageUsed, float memoryUsed) {
        battery = batteryLeft;
        storage = storageUsed;
        memory = memoryUsed;
        invalidate();
    }

    private void applyLabel() {
        CharSequence w = getContext().getString(on ? R.string.remote_card_ring_off : R.string.remote_card_ring_on);
        setContentDescription(w);
        TooltipCompat.setTooltipText(this, w);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return android.widget.Button.class.getName();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int size = Math.min(MeasureSpec.getSize(w), MeasureSpec.getSize(h) > 0 && MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED
                ? MeasureSpec.getSize(h) : MeasureSpec.getSize(w));
        setMeasuredDimension(resolveSize(size, w), resolveSize(size, h));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float d = Math.min(getWidth(), getHeight());
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float stroke = d * 0.075f;
        float r = d / 2f - stroke;
        box.set(cx - r, cy - r, cx + r, cy + r);
        track.setStrokeWidth(stroke);
        track.setColor(Studio.LINE);
        arc.setStrokeWidth(stroke);

        if (!on) {
            canvas.drawCircle(cx, cy, r, track);
            drawMark(canvas, cx, cy, d * 0.16f, Studio.INK_FAINT, false);
            return;
        }
        RemoteRingArcs.Arc[] arcs = RemoteRingArcs.arcs(battery, storage, memory);
        for (RemoteRingArcs.Arc a : arcs) {
            canvas.drawArc(box, a.startDeg, a.fullSweepDeg, false, track);
            if (a.filledSweepDeg > 1f) {
                arc.setColor(StorageGauge.colour(a.good));
                canvas.drawArc(box, a.startDeg, a.filledSweepDeg, false, arc);
            }
        }
        // The solid cyan disc with the power mark knocked out of it.
        float dr = r * 0.58f;
        int save = canvas.saveLayer(0, 0, getWidth(), getHeight(), null);
        disc.setColor(Studio.ARMED);
        canvas.drawCircle(cx, cy, dr, disc);
        drawMark(canvas, cx, cy, dr * 0.5f, 0, true);
        canvas.restoreToCount(save);
    }

    /** The power mark: an open ring with a stroke through its top. */
    private void drawMark(Canvas canvas, float cx, float cy, float rad, int colour, boolean knockOut) {
        Paint p = knockOut ? cut : mark;
        p.setStrokeWidth(Math.max(2f, rad * 0.28f));
        if (!knockOut) p.setColor(colour);
        RectF m = new RectF(cx - rad, cy - rad, cx + rad, cy + rad);
        canvas.drawArc(m, -60f, 300f, false, p);
        canvas.drawLine(cx, cy - rad * 1.05f, cx, cy - rad * 0.1f, p);
    }
}
