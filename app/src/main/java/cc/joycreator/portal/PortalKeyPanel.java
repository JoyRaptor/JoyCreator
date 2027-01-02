package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;

import java.util.ArrayList;
import java.util.List;

/**
 * The omnibar's keys in columns, standing in the room beside the picture while the phone lies on its side: the picture has leaned
 * out of their way. The same keys as on the bar ({@link PortalOmnibar}), a swipe sideways or a tap on the name for the next row.
 * At the foot Enter, the phone's own keyboard, and where the sign was that brought them the one that puts them away.
 */
@SuppressLint("ViewConstructor")
final class PortalKeyPanel extends LinearLayout {

    private static final int TALL = 46, GAP = 4, LEAST = 46;
    private final PortalOmnibar bar;
    private final TextView name;
    private final Grid grid;
    private final ScrollView scroll;
    private final PortalOmnibar.Cap enter, type;
    private final LinearLayout foot;
    private final PortalGlow glow = new PortalGlow(this);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final int slop;
    private float x0, y0;
    private String page = "";

    PortalKeyPanel(Context c, PortalOmnibar bar, Runnable write, Runnable away) {
        super(c);
        this.bar = bar;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setOrientation(VERTICAL);
        setPadding(dp(3), dp(4), dp(3), dp(6));
        name = new TextView(c);
        name.setTypeface(PortalSkin.archivo(c));
        name.setTextColor(PortalSkin.INK);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        name.setShadowLayer(dp(3), 0, 0, 0xFF000000);
        name.setOnClickListener(v -> bar.step(1));
        name.setOnLongClickListener(v -> {
            bar.whose();
            return true;
        });
        addView(name, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

        grid = new Grid(c);
        scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        scroll.addView(grid);
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        enter = new PortalOmnibar.Cap(c, "enter");
        enter.share(dp(16), dp(12), dp(14));
        enter.setOnClickListener(v -> {
            hit(v);
            bar.keys.right();
        });
        LayoutParams e = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(TALL));
        e.topMargin = dp(8);
        addView(enter, e);

        foot = new LinearLayout(c);
        type = new PortalOmnibar.Cap(c);
        type.set(new PortalKeys.Key(PortalKeys.Do.KEY, "Abc", "", ""), null);
        type.setContentDescription(c.getString(R.string.portal_omni_write));
        type.setOnClickListener(v -> {
            hit(v);
            write.run();
        });
        PortalSides.Sign back = new PortalSides.Sign(c);
        back.says(R.drawable.ic_portal_keys, R.string.portal_side_keys_away);
        back.setOnClickListener(v -> {
            hit(v);
            away.run();
        });
        foot.addView(type, new LayoutParams(0, dp(TALL), 1));
        foot.addView(back, new LayoutParams(dp(46), dp(48)));
        LayoutParams f = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        f.topMargin = dp(4);
        addView(foot, f);
    }

    private int dp(int n) {
        return PortalSkin.dp(getContext(), n);
    }

    private void hit(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        glow.flash(v);
    }

    /** The sign that puts them away is at the outer edge, as the one that brought them. */
    void lefty(boolean on) {
        View back = foot.getChildAt(0) == type ? foot.getChildAt(1) : foot.getChildAt(0);
        foot.removeView(back);
        foot.addView(back, on ? 0 : 1);
    }

    /** As the bar has them now. */
    void show() {
        if (getVisibility() != VISIBLE) return;
        String now = bar.page();
        name.setText(now);
        name.setContentDescription(now);
        bar.end(enter);
        PortalKeys.Row r = bar.keys.row(SystemClock.uptimeMillis());
        List<PortalKeys.Key> all = new ArrayList<>(r.pinned);
        all.addAll(r.keys);
        grid.fill(all);
        if (!now.equals(page)) scroll.scrollTo(0, 0);
        page = now;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            x0 = e.getX();
            y0 = e.getY();
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            float dx = Math.abs(e.getX() - x0);
            return dx > 2 * slop && dx > 1.5f * Math.abs(e.getY() - y0);
        }
        return false;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(e.getX() - x0) > 2 * slop) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            bar.step(e.getX() < x0 == !bar.reversed ? 1 : -1);
        }
        return true;                                    // what is between two keys is no click over there
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        glow.touch(e, grid.all());
        return super.dispatchTouchEvent(e);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        glow.attached();
    }

    @Override protected void onDetachedFromWindow() {
        glow.detached();
        main.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    /** As many columns as a finger can hit, the keys as wide as that lets them. */
    private final class Grid extends ViewGroup {
        private int columns = 1, wide;
        /** Pictures with names, as programs are: a name needs the whole width. */
        private boolean named;

        Grid(Context c) {
            super(c);
        }

        View[] all() {
            View[] v = new View[getChildCount()];
            for (int i = 0; i < v.length; i++) v[i] = getChildAt(i);
            return v;
        }

        void fill(List<PortalKeys.Key> keys) {
            while (getChildCount() > keys.size()) removeViewAt(getChildCount() - 1);
            boolean names = false;
            for (PortalKeys.Key k : keys) names |= !k.icon.isEmpty() && !k.label.isEmpty();
            if (names != named) requestLayout();
            named = names;
            for (int i = 0; i < keys.size(); i++) {
                PortalOmnibar.Cap cap;
                if (i < getChildCount()) {
                    cap = (PortalOmnibar.Cap) getChildAt(i);
                } else {
                    cap = new PortalOmnibar.Cap(getContext());
                    cap.over(true);                     // the picture may come under it while it is enlarged
                    new Press(cap);
                    addView(cap);
                }
                bar.dress(cap, keys.get(i));
            }
            even();
        }

        /** Words of one size on all of them. */
        private void even() {
            if (wide <= 0) return;
            float[] most = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
            for (int i = 0; i < getChildCount(); i++)
                for (int part = 0; part < 3; part++) most[part] = Math.min(most[part], ((PortalOmnibar.Cap) getChildAt(i)).fits(part, wide));
            for (int i = 0; i < getChildCount(); i++) ((PortalOmnibar.Cap) getChildAt(i)).share(most[0], most[1], most[2]);
        }

        @Override protected void onMeasure(int w, int h) {
            int all = MeasureSpec.getSize(w), gap = dp(GAP);
            columns = named ? 1 : Math.max(1, (all + gap) / (dp(LEAST) + gap));
            int now = (all - (columns - 1) * gap) / columns;
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(now, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(TALL), MeasureSpec.EXACTLY));
            }
            if (now != wide) {
                wide = now;
                post(this::even);
            }
            int rows = (getChildCount() + columns - 1) / columns;
            setMeasuredDimension(all, Math.max(0, rows * (dp(TALL) + gap) - gap));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int gap = dp(GAP);
            for (int i = 0; i < getChildCount(); i++) {
                int x = i % columns * (wide + gap), y = i / columns * (dp(TALL) + gap);
                getChildAt(i).layout(x, y, x + wide, y + dp(TALL));
            }
        }
    }

    /** One key under a finger: a tap, held for more, or held to repeat. */
    private final class Press implements View.OnTouchListener {
        private final PortalOmnibar.Cap cap;
        private PortalKeys.Key repeated;
        private boolean spent;
        private final Runnable longer = this::longer;
        private final Runnable again = this::again;

        Press(PortalOmnibar.Cap cap) {
            this.cap = cap;
            cap.setOnClickListener(v -> {
                hit(cap);
                bar.pressed(cap.key);
            });
            cap.setOnTouchListener(this);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    spent = false;
                    repeated = null;
                    cap.setPressed(true);
                    glow.behind(cap);
                    main.postDelayed(longer, PortalKeys.REPEAT_AFTER_MS);
                    return true;
                case MotionEvent.ACTION_UP:
                    boolean tap = !spent && e.getX() >= 0 && e.getY() >= 0 && e.getX() < cap.getWidth() && e.getY() < cap.getHeight();
                    let();
                    if (tap) cap.performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    let();
                    return true;
                default:
                    return true;
            }
        }

        private void let() {
            main.removeCallbacks(longer);
            main.removeCallbacks(again);
            cap.setPressed(false);
            if (repeated != null) bar.keys.repeated();
            repeated = null;
        }

        private void longer() {
            spent = true;
            PortalKeys.Key k = cap.key;
            cap.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            if (k.repeat) {
                cap.getParent().requestDisallowInterceptTouchEvent(true);
                repeated = k;
                again();
            } else if (k.what == PortalKeys.Do.WINDOW) {
                name.setText(k.sub);
                main.postDelayed(PortalKeyPanel.this::show, 2000);
            } else if (k.what != PortalKeys.Do.ADD_KEY && k.what != PortalKeys.Do.ADD_FAVORITE) {
                bar.more(k);
            } else {
                spent = false;
            }
        }

        private void again() {
            bar.keys.repeat(repeated, SystemClock.uptimeMillis());
            main.postDelayed(again, PortalKeys.REPEAT_MS);
        }
    }
}
