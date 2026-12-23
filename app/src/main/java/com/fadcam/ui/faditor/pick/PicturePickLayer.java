package com.fadcam.ui.faditor.pick;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Picking on the picture (UX-GRP). There only while picking: it lies over the preview and takes every touch, so a
 * tap picks or lets go, a drag from something picked moves everything picked that shows, a drag from something else
 * moves only that, and a drag from the bare picture draws a box. It keeps nothing: what is picked is the shared
 * {@link PickedSet}, and where things are comes from the same boxes the ordinary handles use.
 */
@SuppressLint("ViewConstructor")
public final class PicturePickLayer extends View {

    /** What is on the picture now. All pixels are this view's. */
    public interface Source {
        /** Objects showing at the playhead, back to front; the film clip is not among them. */
        @NonNull List<String> showing();
        /** Its drawn box before turning; false when it does not show. The film clip answers too. */
        boolean box(@NonNull String id, @NonNull RectF out);
        float rotation(@NonNull String id);
        boolean hit(@NonNull String id, float x, float y);
        /** The live object or film clip behind an id, or null. */
        @Nullable com.fadcam.ui.faditor.layers.TimedItem item(@NonNull String id);
        /** The film clip at the playhead when the point is on the picture, or null. */
        @Nullable String filmAt(float x, float y);
        void beginMove(@NonNull Set<String> ids);
        void moveBy(float dxPx, float dyPx);
        void endMove();
    }

    interface OnMoving { void moving(boolean on); }

    private enum Mode { NONE, MOVE, BOX }

    private final PickedSet picked;
    private final Source source;
    private final OnMoving onMoving;
    private final float slop;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), halo = new Paint(Paint.ANTI_ALIAS_FLAG),
            wash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF(), ropeBox = new RectF();
    private final Matrix turn = new Matrix();
    private Mode mode = Mode.NONE;
    private boolean down;
    /** This touch began before the layer was there: its lift is not a tap. */
    private boolean adopted;
    private float downX, downY;
    @Nullable private String downId;
    private final Set<String> boxBase = new LinkedHashSet<>();

    PicturePickLayer(@NonNull Context c, @NonNull PickedSet picked, @NonNull Source source, @NonNull OnMoving m) {
        super(c);
        this.picked = picked;
        this.source = source;
        this.onMoving = m;
        float density = c.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        halo.setStyle(Paint.Style.STROKE);
        halo.setStrokeWidth(4f * density);
        halo.setColor(Studio.alpha(Studio.GROUND, 0x99));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2f * density);
        line.setColor(Studio.ARMED);
        wash.setColor(Studio.alpha(Studio.ARMED, 0x26));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        for (String id : picked.ids()) {
            if (!source.box(id, r)) continue;
            canvas.save();
            canvas.rotate(source.rotation(id), r.centerX(), r.centerY());
            canvas.drawRect(r, halo);
            canvas.drawRect(r, line);
            canvas.restore();
        }
        if (mode == Mode.BOX) {
            canvas.drawRect(ropeBox, wash);
            canvas.drawRect(ropeBox, line);
        }
    }

    /** {@link #r} = the upright box round {@code id} as drawn; false when it does not show. */
    private boolean bounds(@NonNull String id) {
        if (!source.box(id, r)) return false;
        turn.setRotate(source.rotation(id), r.centerX(), r.centerY());
        turn.mapRect(r);
        return true;
    }

    /** The box round everything picked that shows; false when none of it does. */
    boolean pickedBounds(@NonNull RectF out) {
        boolean any = false;
        for (String id : picked.ids()) {
            if (!bounds(id)) continue;
            if (any) out.union(r); else out.set(r);
            any = true;
        }
        return any;
    }

    @Nullable
    private String at(float x, float y) {
        List<String> ids = source.showing();
        for (int i = ids.size() - 1; i >= 0; i--) if (source.hit(ids.get(i), x, y)) return ids.get(i);
        return null;
    }

    void adopt() { adopted = true; }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down = true;
                mode = Mode.NONE;
                downX = x;
                downY = y;
                downId = at(x, y);
                if (downId == null) {
                    // The film clip lies behind everything: only once it is picked does a drag from it move it.
                    String film = source.filmAt(x, y);
                    if (film != null && picked.contains(film)) downId = film;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!down) return true;
                if (mode == Mode.NONE && Math.hypot(x - downX, y - downY) > slop) startDrag();
                if (mode == Mode.MOVE) {
                    source.moveBy(x - downX, y - downY);
                    invalidate();
                } else if (mode == Mode.BOX) {
                    ropeBox.set(Math.min(downX, x), Math.min(downY, y), Math.max(downX, x), Math.max(downY, y));
                    Set<String> now = new LinkedHashSet<>(boxBase);
                    now.addAll(picked.whole(inBox()));
                    picked.replaceAll(now);
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (down && mode == Mode.NONE && !adopted) {
                    String id = downId != null ? downId : source.filmAt(x, y);
                    picked.tap(id);
                }
                finish();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                finish();
                return true;
            default:
                return true;
        }
    }

    private void startDrag() {
        if (downId == null) {
            mode = Mode.BOX;
            boxBase.clear();
            boxBase.addAll(picked.ids());      // a box adds
        } else {
            mode = Mode.MOVE;
            source.beginMove(picked.contains(downId) ? new LinkedHashSet<>(picked.ids())
                    : picked.whole(Collections.singleton(downId)));
        }
        onMoving.moving(true);
    }

    /** The finger lifted, or a second one took over: what moved stays where it is, as one Undo. */
    private void finish() {
        Mode was = mode;
        mode = Mode.NONE;
        down = adopted = false;
        if (was == Mode.MOVE) source.endMove();
        if (was != Mode.NONE) onMoving.moving(false);
        invalidate();
    }

    @NonNull
    private Set<String> inBox() {
        Set<String> out = new LinkedHashSet<>();
        boolean full = PickSettings.boxFullOnly(getContext());
        for (String id : source.showing()) {
            if (bounds(id) && (full ? ropeBox.contains(r) : RectF.intersects(ropeBox, r))) out.add(id);
        }
        return out;
    }
}
