package cc.joycreator.textlab;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Where the light is, -1..1 each way: a little pad with a cyan dot to drag (Studio's Look row and the TextLab room).
 * Without a finger it moves a step at a time: a screen reader's actions, or a keyboard's arrows. */
public final class TlLightPad extends View {
    public interface Moved {
        void moved(float x, float y, boolean done);
    }

    @Nullable public Moved onMoved;
    private static final float STEP = 0.25f;
    /** The reader's actions: its id, its name, and the way it goes. */
    private static final int[][] WAYS = {
            {com.fadcam.R.id.textlab_light_left, com.fadcam.R.string.textlab_light_left, -1, 0},
            {com.fadcam.R.id.textlab_light_right, com.fadcam.R.string.textlab_light_right, 1, 0},
            {com.fadcam.R.id.textlab_light_up, com.fadcam.R.string.textlab_light_up, 0, 1},
            {com.fadcam.R.id.textlab_light_down, com.fadcam.R.string.textlab_light_down, 0, -1}};
    private float x, y;
    private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);

    public TlLightPad(Context c) {
        super(c);
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1, c.getResources().getDisplayMetrics()));
        frame.setColor(0xFF3F3F46);
        dot.setColor(com.fadcam.ui.faditor.Studio.ARMED);
        setContentDescription(c.getString(com.fadcam.R.string.textlab_light_pad));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setTooltipText(c.getString(com.fadcam.R.string.textlab_light_pad));
        setFocusable(true);
    }

    public void set(float x, float y) {
        this.x = x;
        this.y = y;
        invalidate();
    }

    /** One step that way, kept inside the pad. False at the edge. */
    private boolean step(int dx, int dy) {
        float nx = Math.max(-1, Math.min(1, x + dx * STEP)), ny = Math.max(-1, Math.min(1, y + dy * STEP));
        if (nx == x && ny == y) return false;
        set(nx, ny);
        if (onMoved != null) onMoved.moved(nx, ny, true);
        announceForAccessibility(where());
        return true;
    }

    /** "Light 50% to the right, 25% up", said by a reader. */
    private String where() {
        int h = Math.round(x * 100), v = Math.round(y * 100);
        String side = h == 0 ? null : getContext().getString(h < 0 ? com.fadcam.R.string.textlab_light_at_left : com.fadcam.R.string.textlab_light_at_right, Math.abs(h));
        String tall = v == 0 ? null : getContext().getString(v < 0 ? com.fadcam.R.string.textlab_light_at_down : com.fadcam.R.string.textlab_light_at_up, Math.abs(v));
        if (side == null && tall == null) return getContext().getString(com.fadcam.R.string.textlab_light_at_middle);
        return side == null ? tall : tall == null ? side : side + ", " + tall;
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setContentDescription(getContext().getString(com.fadcam.R.string.textlab_light) + ", " + where());
        for (int[] w : WAYS) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(w[0], getContext().getString(w[1])));
    }

    @Override
    public boolean performAccessibilityAction(int action, @Nullable Bundle args) {
        for (int[] w : WAYS) if (w[0] == action) return step(w[2], w[3]);
        return super.performAccessibilityAction(action, args);
    }

    /** The arrows move the dot; at the edge they go on to the next control. */
    @Override
    public boolean onKeyDown(int key, KeyEvent e) {
        boolean moved = key == KeyEvent.KEYCODE_DPAD_LEFT ? step(-1, 0) : key == KeyEvent.KEYCODE_DPAD_RIGHT ? step(1, 0)
                : key == KeyEvent.KEYCODE_DPAD_UP ? step(0, 1) : key == KeyEvent.KEYCODE_DPAD_DOWN && step(0, -1);
        return moved || super.onKeyDown(key, e);
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float r = getHeight() * 0.12f;
        c.drawRoundRect(1, 1, getWidth() - 1, getHeight() - 1, r, r, frame);
        float cx = (x + 1) / 2 * getWidth(), cy = (1 - (y + 1) / 2) * getHeight();
        c.drawCircle(cx, cy, Math.max(4, getHeight() * 0.11f), dot);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float nx = Math.max(-1, Math.min(1, e.getX() / Math.max(1, getWidth()) * 2 - 1));
        float ny = Math.max(-1, Math.min(1, 1 - e.getY() / Math.max(1, getHeight()) * 2));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                // fall through
            case MotionEvent.ACTION_MOVE:
                set(nx, ny);
                if (onMoved != null) onMoved.moved(nx, ny, false);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                set(nx, ny);
                if (onMoved != null) onMoved.moved(nx, ny, true);
                return true;
            default:
                return true;
        }
    }
}
