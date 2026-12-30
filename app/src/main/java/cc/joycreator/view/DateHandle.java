package cc.joycreator.view;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/**
 * A handle at the edge of a long list: it shows while the list moves, and pulled it runs through all of it, telling
 * where one is. A list of less than {@link #WORTH} screens needs none. Only the handle itself takes a finger; the
 * cards beside and under its way keep their taps.
 */
public final class DateHandle extends View {

    /** What stands above the row at this place in the list, such as its day. */
    public interface Words {
        @Nullable CharSequence at(int place);
    }

    private static final float WORTH = 2.5f;
    private static final long STAYS_MS = 1400;

    private final RecyclerView list;
    private final Words words;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final float dp;
    private final Runnable leave = () -> animate().alpha(0f).setDuration(220).withEndAction(() -> setVisibility(INVISIBLE));

    /** How far down the handle stands, 0 to 1, and where in the handle the finger took it. */
    private float down, grip;
    private boolean held;

    private final RecyclerView.OnScrollListener moved = new RecyclerView.OnScrollListener() {
        @Override public void onScrolled(@NonNull RecyclerView l, int dx, int dy) {
            if (dy == 0 && !held) return;                 // laid out again, not moved
            if (!held) down = share();
            come();
        }
    };

    public DateHandle(@NonNull Context c, @NonNull RecyclerView list, @NonNull Words words) {
        super(c);
        this.list = list;
        this.words = words;
        dp = c.getResources().getDisplayMetrics().density;
        ink.setTypeface(Type.body(c, Type.SEMIBOLD));
        ink.setTextSize(13 * c.getResources().getDisplayMetrics().scaledDensity);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);     // a screen reader scrolls the list itself
        setAlpha(0f);
        setVisibility(INVISIBLE);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        list.addOnScrollListener(moved);
    }

    @Override protected void onDetachedFromWindow() {
        list.removeOnScrollListener(moved);
        removeCallbacks(leave);
        animate().cancel();
        held = false;
        super.onDetachedFromWindow();
    }

    private int hidden() {
        return list.computeVerticalScrollRange() - list.computeVerticalScrollExtent();
    }

    private float share() {
        int far = hidden();
        return far <= 0 ? 0 : Math.max(0, Math.min(1, list.computeVerticalScrollOffset() / (float) far));
    }

    private void come() {
        if (!held && hidden() < (WORTH - 1) * list.computeVerticalScrollExtent()) return;
        removeCallbacks(leave);
        if (getVisibility() != VISIBLE || getAlpha() < 1) {
            setVisibility(VISIBLE);
            animate().cancel();
            animate().alpha(1f).setDuration(120).withEndAction(null);
        }
        if (!held) postDelayed(leave, STAYS_MS);
        invalidate();
    }

    private float tall() {
        return 48 * dp;
    }

    private float top() {
        return list.getPaddingTop() + down * way();
    }

    private float way() {
        return Math.max(1, getHeight() - list.getPaddingTop() - list.getPaddingBottom() - tall());
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        float wide = (held ? 26 : 18) * dp, right = getWidth(), top = top(), mid = top + tall() / 2;
        fill.setColor(held ? Studio.ARMED : Studio.INK_OFF);
        slant(right - wide, top, right + 8 * dp, top + tall());
        canvas.drawPath(shape, fill);

        // Up and down, cut out of the handle.
        ink.setColor(held ? Studio.ON_GO : Studio.INK);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(1.8f * dp);
        ink.setStrokeCap(Paint.Cap.ROUND);
        float x = right - wide / 2 + dp, r = 3.5f * dp;
        for (int way = -1; way <= 1; way += 2) {
            float tip = mid + way * 9 * dp;
            canvas.drawLine(x - r, tip - way * r, x, tip, ink);
            canvas.drawLine(x, tip, x + r, tip - way * r, ink);
        }
        if (!held) return;
        CharSequence said = words();
        if (said == null || said.length() == 0) return;
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(Studio.INK);
        String text = said.toString();
        float broad = ink.measureText(text), end = right - wide - 20 * dp, half = 18 * dp;
        fill.setColor(Studio.RAISED);
        slant(end - broad - 32 * dp, mid - half, end, mid + half);
        canvas.drawPath(shape, fill);
        canvas.drawText(text, end - broad - 16 * dp, mid - (ink.ascent() + ink.descent()) / 2, ink);
    }

    private void slant(float l, float t, float r, float b) {
        float lean = Math.min(8 * dp, (b - t) * 0.17f);
        shape.rewind();
        shape.moveTo(l + lean, t);
        shape.lineTo(r, t);
        shape.lineTo(r - lean, b);
        shape.lineTo(l, b);
        shape.close();
    }

    @Nullable private CharSequence words() {
        RecyclerView.LayoutManager rows = list.getLayoutManager();
        int first = rows instanceof LinearLayoutManager ? ((LinearLayoutManager) rows).findFirstVisibleItemPosition() : -1;
        return first < 0 ? null : words.at(first);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(@NonNull MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                float in = e.getY() - top();
                if (getVisibility() != VISIBLE || getAlpha() < 0.5f || e.getX() < getWidth() - 40 * dp || in < -8 * dp || in > tall() + 8 * dp) return false;
                grip = in;
                held = true;
                list.stopScroll();
                getParent().requestDisallowInterceptTouchEvent(true);
                come();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!held) return false;
                down = Math.max(0, Math.min(1, (e.getY() - grip - list.getPaddingTop()) / way()));
                pull();
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!held) return false;
                held = false;
                come();
                return true;
            default:
                return held;
        }
    }

    /** Near: slides there. Far: jumps, so a wall of thousands does not have to be laid out on the way. */
    private void pull() {
        RecyclerView.Adapter<?> all = list.getAdapter();
        if (all == null || all.getItemCount() == 0) return;
        int by = Math.round(down * hidden()) - list.computeVerticalScrollOffset();
        if (down == 0 || down == 1) list.scrollToPosition(down == 0 ? 0 : all.getItemCount() - 1);
        else if (Math.abs(by) <= 2 * list.getHeight()) list.scrollBy(0, by);
        else if (list.getLayoutManager() instanceof LinearLayoutManager)
            ((LinearLayoutManager) list.getLayoutManager()).scrollToPositionWithOffset(Math.round(down * (all.getItemCount() - 1)), 0);
    }
}
