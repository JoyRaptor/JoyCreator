package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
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

    private static final int KEY = 50, TALL = 46, GAP = 2, DOWN = 8, LEAST = 46, ROW = 44;
    private final PortalOmnibar bar;
    private final TextView name;
    private final Dots dots;
    private final PortalSides.Sign back;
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
        setPadding(dp(10), dp(4), dp(10), dp(9));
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
        addView(name, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(27)));
        dots = new Dots(c);
        addView(dots, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(14)));

        grid = new Grid(c);
        scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        scroll.addView(grid);
        LayoutParams g = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        g.topMargin = dp(5);
        addView(scroll, g);

        enter = new PortalOmnibar.Cap(c, "enter");
        enter.quiet();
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
        type.quiet();
        type.set(new PortalKeys.Key(PortalKeys.Do.KEY, "Abc", "", ""), null);
        type.setContentDescription(c.getString(R.string.portal_omni_write));
        type.setOnClickListener(v -> {
            hit(v);
            write.run();
        });
        back = new PortalSides.Sign(c);
        back.says(R.drawable.ic_side_away, R.string.portal_side_keys_away);
        back.setOnClickListener(v -> {
            hit(v);
            away.run();
        });
        foot.addView(type, new LayoutParams(dp(96), dp(TALL)));
        foot.addView(back, new LayoutParams(0, dp(48), 1));
        LayoutParams f = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        f.topMargin = dp(8);
        addView(foot, f);
    }

    private int dp(int n) {
        return PortalSkin.dp(getContext(), n);
    }

    private void hit(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if (v == back) glow.flash(v);               // a key has its own light
        else ((PortalOmnibar.Cap) v).flash();
    }

    /** The sign that puts them away is at the outer edge, as the one that brought them. */
    void lefty(boolean on) {
        back.setScaleX(on ? -1 : 1);                // it points to the edge they go to
        foot.removeView(back);
        foot.addView(back, on ? 0 : 1);
    }

    /** Something has to be said: in the place of the row's name for a moment, never over the desktop. */
    void say(String words) {
        said = words;
        main.removeCallbacks(quiet);
        main.postDelayed(quiet, 4000);
        show();
    }

    private final Runnable quiet = () -> {
        said = "";
        show();
    };
    private String said = "";

    /** As the bar has them now. */
    void show() {
        if (getVisibility() != VISIBLE) return;
        String now = bar.page();
        boolean says = !said.isEmpty();
        name.setText(says ? said : now);
        name.setSingleLine(!says);
        name.setMaxLines(says ? 2 : 1);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, says ? 11.5f : 13);
        name.getLayoutParams().height = dp(says ? 41 : 27);
        dots.setVisibility(says ? GONE : VISIBLE);
        dots.at(bar.where());
        name.setContentDescription(says ? said : now);
        bar.end(enter);
        PortalKeys.Row r = bar.keys.row(SystemClock.uptimeMillis());
        List<PortalKeys.Key> all = new ArrayList<>(r.pinned);
        all.addAll(r.keys);
        if (bar.keys.page() == PortalKeys.Page.KEYS && all.size() >= 12) lie(all);
        grid.fill(all);
        if (!now.equals(page)) scroll.scrollTo(0, 0);
        page = now;
    }

    /** Three in a row: Up stands over Down, between Left and Right. In the bar they lie in one line: Esc, the arrows, Del. */
    private static void lie(List<PortalKeys.Key> all) {
        int esc = all.size() - 6;
        List<PortalKeys.Key> last = new ArrayList<>(all.subList(esc, all.size()));
        int[] order = {0, 2, 5, 1, 3, 4};
        for (int i = 0; i < 6; i++) all.set(esc + i, last.get(order[i]));
    }

    /** How many rows there are, and which this is. */
    private static final class Dots extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int[] at = {0, 1};

        Dots(Context c) {
            super(c);
        }

        void at(int[] now) {
            at = now;
            invalidate();
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            float dp = getResources().getDisplayMetrics().density, x = getWidth() / 2f - (at[1] * 9 + 4) * dp / 2, y = getHeight() / 2f;
            for (int i = 0; i < at[1]; i++) {
                float w = (i == at[0] ? 13 : 4) * dp;
                paint.setColor(i == at[0] ? 0xFF000000 : 0x42FFFFFF);
                paint.setShader(i != at[0] ? null : new LinearGradient(x, y, x + w, y, new int[]{PortalLook.tones()[0], PortalLook.tones()[1]}, null, Shader.TileMode.CLAMP));
                c.drawRoundRect(x, y - 2 * dp, x + w, y + 2 * dp, 2 * dp, 2 * dp, paint);
                x += w + 5 * dp;
            }
            paint.setShader(null);
        }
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
            setClipChildren(false);                 // the light behind a word is a little larger than its key
        }

        void fill(List<PortalKeys.Key> keys) {
            while (getChildCount() > keys.size()) removeViewAt(getChildCount() - 1);
            boolean names = false;
            for (PortalKeys.Key k : keys) names |= !k.icon.isEmpty();
            if (names != named) requestLayout();
            named = names;
            for (int i = 0; i < keys.size(); i++) {
                PortalOmnibar.Cap cap;
                if (i < getChildCount()) {
                    cap = (PortalOmnibar.Cap) getChildAt(i);
                } else {
                    cap = new PortalOmnibar.Cap(getContext());
                    cap.quiet();
                    new Press(cap);
                    addView(cap);
                }
                bar.dress(cap, keys.get(i));
                cap.roomy(names);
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
            int all = MeasureSpec.getSize(w), gap = dp(GAP), down = dp(named ? 4 : DOWN);
            columns = named ? 1 : Math.max(1, Math.min(3, (all + gap) / (dp(LEAST) + gap)));
            int now = (all - (columns - 1) * gap) / columns;
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(now, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(named ? ROW : KEY), MeasureSpec.EXACTLY));
            }
            if (now != wide) {
                wide = now;
                post(this::even);
            }
            int rows = (getChildCount() + columns - 1) / columns;
            setMeasuredDimension(all, Math.max(0, rows * (dp(named ? ROW : KEY) + down) - down));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int gap = dp(GAP), down = dp(named ? 4 : DOWN);
            for (int i = 0; i < getChildCount(); i++) {
                int x = i % columns * (wide + gap), y = i / columns * (dp(named ? ROW : KEY) + down);
                getChildAt(i).layout(x, y, x + wide, y + dp(named ? ROW : KEY));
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
