package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatEditText;

import com.fadcam.R;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The omnibar: a row of keys that is also the box one types into, Enter at its right, and under it the name of the
 * mode. What it does is {@link PortalKeys}'s; here is how it looks and what fingers and keyboards do to it. No ground of
 * its own: the wall shows between the keys.
 */
final class PortalOmnibar extends LinearLayout {

    interface Host {
        /** Swiped up or down. */
        void keyboard(boolean out);

        /** A key of the program in front, or a favorite, was held. */
        void more(PortalKeys.Key key);

        void addKey();

        void addFavorite();

        /** The name of the mode was held: whose keys these are. */
        void pick();

        /** Something worth keeping was chosen. */
        void keep();
    }

    private static final int TALL = 46, LABEL = 44, GAP = 4;

    final PortalKeys keys;
    final Box box;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final FrameLayout slot;
    private final LinearLayout strip, write;
    private final LinearLayout pinned, row;
    private final Scroller scroller;
    private final Cap right, back;
    private final TextView before, name, after, typing;
    private final Map<String, Bitmap> icons = new HashMap<>();
    private final PortalKeyFeed feed;
    boolean reversed;
    private boolean secret, taking, wasSecret;
    private String shown = "", told = "";
    private final Runnable settle = this::settle;
    private final Runnable forget = () -> {
        told = "";
        label();
    };

    PortalOmnibar(Context c, PortalKeys keys, Host host) {
        super(c);
        this.keys = keys;
        this.host = host;
        setOrientation(VERTICAL);
        setPadding(dp(8), dp(4), dp(8), 0);
        feed = new PortalKeyFeed(new PortalKeyFeed.Out() {
            @Override public void typed(String character) {
                keys.typed(character);
            }

            @Override public void text(String words) {
                keys.text(words);
            }

            @Override public void backspace() {
                keys.backspace();
            }
        });

        LinearLayout line = new LinearLayout(c);
        slot = new FrameLayout(c);
        write = new LinearLayout(c);
        write.setGravity(Gravity.CENTER_VERTICAL);
        PortalSkin.Lines edge = new PortalSkin.Lines(c, PortalSkin.Icon.NONE, false);
        edge.field = true;
        write.setBackground(edge);
        box = new Box(c);
        write.addView(box, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        back = new Cap(c);
        back.set(new PortalKeys.Key(PortalKeys.Do.KEY, "⌨", "", ""), null);
        back.setContentDescription(c.getString(R.string.portal_omni_back_to_keys));
        back.setOnClickListener(v -> keys.park());
        LayoutParams b = new LayoutParams(dp(44), dp(TALL - 8));
        b.setMarginEnd(dp(5));
        write.addView(back, b);
        slot.addView(write, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(TALL)));

        strip = new Strip(c);
        pinned = new LinearLayout(c);
        row = new LinearLayout(c);
        scroller = new Scroller(c);
        scroller.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(TALL)));
        strip.addView(pinned, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(TALL)));
        strip.addView(scroller, new LayoutParams(0, dp(TALL), 1));
        slot.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(TALL)));
        line.addView(slot, new LayoutParams(0, dp(TALL), 1));

        right = new Cap(c);
        right.setOnClickListener(v -> {
            right.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            keys.right();
        });
        LayoutParams r = new LayoutParams(dp(56), dp(TALL));
        r.setMarginStart(dp(6));
        line.addView(right, r);
        addView(line, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(TALL)));

        LinearLayout under = new Label(c);
        under.setGravity(Gravity.CENTER_VERTICAL);
        before = words(13, PortalSkin.DIM);
        before.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        name = words(13, PortalSkin.INK);
        name.setTypeface(Typeface.create(PortalSkin.plex(c), Typeface.BOLD));
        after = words(13, PortalSkin.DIM);
        typing = words(12, PortalSkin.DIM);
        before.setOnClickListener(v -> keys.go(keys.near(-1)));
        name.setOnClickListener(v -> keys.go(PortalKeys.Page.KEYS));
        after.setOnClickListener(v -> keys.go(keys.near(1)));
        typing.setOnClickListener(v -> {
            keys.direct(!keys.direct());
            host.keep();
            tell(c.getString(keys.direct() ? R.string.portal_omni_direct : R.string.portal_omni_box));
        });
        under.addView(before, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        under.addView(name, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        under.addView(after, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        under.addView(typing, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(under, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(LABEL)));
        show();
    }

    private int dp(int n) {
        return PortalSkin.dp(getContext(), n);
    }

    private TextView words(int sp, int colour) {
        TextView v = new TextView(getContext());
        v.setTypeface(PortalSkin.plex(getContext()));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(colour);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(5), 0, dp(5), 0);
        v.setShadowLayer(dp(3), 0, 0, 0xFF000000);
        return v;
    }

    // ---------------------------------------------------------------- showing

    void icon(String app, Bitmap picture) {
        icons.put(app, picture);
        for (int i = 0; i < row.getChildCount(); i++) row.getChildAt(i).invalidate();
    }

    /** What stands in the box is a password: nothing keeps or shows it. */
    void secret(boolean on) {
        secret = on;
        show();
    }

    /** A short word in place of the mode's name. */
    void tell(String words) {
        told = words;
        main.removeCallbacks(forget);
        main.postDelayed(forget, 1600);
        label();
    }

    /** Draw what {@link PortalKeys} says now. */
    void show() {
        long now = SystemClock.uptimeMillis();
        boolean draft = keys.showsDraft();
        strip.setVisibility(draft ? INVISIBLE : VISIBLE);
        write.setAlpha(draft ? 1 : 0);
        write.setImportantForAccessibility(draft ? IMPORTANT_FOR_ACCESSIBILITY_YES
                : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        back.setEnabled(draft);

        boolean esc = keys.escape();
        right.set(new PortalKeys.Key(PortalKeys.Do.KEY, getContext().getString(esc ? R.string.portal_omni_esc
                : R.string.portal_omni_enter), "", ""), null);

        PortalKeys.Row r = keys.row(now);
        String place = keys.page() + "|" + keys.busy() + "|" + r.pinned.size() + "|" + keys.profile();
        fill(pinned, r.pinned);
        fill(row, r.keys);
        size();
        if (!place.equals(shown)) scroller.home();
        shown = place;
        label();
        box.follow();
        if (keys.busy() || keys.page() == PortalKeys.Page.APP || keys.page() == PortalKeys.Page.PC) {
            main.removeCallbacks(settle);
            main.postDelayed(settle, PortalKeys.SURE_MS + 50);
        }
    }

    /** "Sure?" goes back to the key's name when its time is over. */
    private void settle() {
        for (int i = 0; i < row.getChildCount(); i++) {
            Cap cap = (Cap) row.getChildAt(i);
            if ("Sure?".equals(cap.key.label)) {
                show();
                return;
            }
        }
    }

    private void fill(LinearLayout into, List<PortalKeys.Key> list) {
        while (into.getChildCount() > list.size()) into.removeViewAt(into.getChildCount() - 1);
        for (int i = 0; i < list.size(); i++) {
            Cap cap;
            if (i < into.getChildCount()) {
                cap = (Cap) into.getChildAt(i);
            } else {
                cap = new Cap(getContext());
                LayoutParams p = new LayoutParams(0, dp(TALL));
                p.setMarginEnd(dp(GAP));
                into.addView(cap, p);
                Cap made = cap;
                cap.setOnClickListener(v -> press(made));       // for screen readers: fingers go by the strip
            }
            cap.set(list.get(i), icons.get(list.get(i).icon));
        }
    }

    /** Six keys and the edge of the next; a shorter row fills the whole width. */
    private void size() {
        int wide = slot.getWidth();
        if (wide == 0) return;
        int fixed = 0;
        for (int i = 0; i < pinned.getChildCount(); i++) {
            wide(pinned.getChildAt(i), dp(36));
            fixed += dp(36 + GAP);
        }
        int left = wide - fixed, n = row.getChildCount();
        int each;
        if (fixed == 0) each = n > 6 ? (int) ((left - 6 * dp(GAP)) / 6.4) : (left - (n - 1) * dp(GAP)) / Math.max(1, n);
        else each = Math.max(dp(46), (left - (n - 1) * dp(GAP)) / Math.max(1, n));
        for (int i = 0; i < n; i++) wide(row.getChildAt(i), each);
        scroller.end = Math.max(0, n * (each + dp(GAP)) - dp(GAP) - left);
        scroller.clamp();
    }

    private static void wide(View v, int px) {
        if (v.getLayoutParams().width == px) return;
        v.getLayoutParams().width = px;
        v.requestLayout();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        post(this::size);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        // A swipe along the edge is ours, not the phone's Back.
        if (Build.VERSION.SDK_INT >= 29) {
            setSystemGestureExclusionRects(List.of(new Rect(0, 0, r - l, dp(TALL + 8))));
        }
    }

    private String title(PortalKeys.Page p) {
        Context c = getContext();
        switch (p) {
            case MEDIA:
                return c.getString(R.string.portal_omni_media);
            case PC:
                return c.getString(R.string.portal_omni_pc);
            case NAV:
                return c.getString(R.string.portal_omni_nav);
            case APP:
                return keys.app().isEmpty() ? c.getString(R.string.portal_omni_app) : keys.app();
            case TASKBAR:
                return c.getString(R.string.portal_omni_taskbar);
            case FAVORITES:
                return c.getString(R.string.portal_omni_favorites);
            default:
                return c.getString(R.string.portal_omni_keys);
        }
    }

    private void label() {
        boolean busy = keys.busy(), plain = told.isEmpty() && !busy;
        before.setText(plain ? "‹ " + title(keys.near(-1)) : "");
        after.setText(plain ? title(keys.near(1)) + " ›" : "");
        String hint = keys.hint();
        name.setText(!told.isEmpty() ? told : !busy ? title(keys.page())
                : hint.isEmpty() ? getContext().getString(R.string.portal_omni_more) : hint);
        name.setTextColor(told.isEmpty() ? PortalSkin.INK : PortalSkin.PINK);
        typing.setText(keys.direct() ? R.string.portal_omni_direct : R.string.portal_omni_box);
        typing.setContentDescription(getContext().getString(keys.direct() ? R.string.portal_omni_direct_say
                : R.string.portal_omni_box_say));
    }

    // ---------------------------------------------------------------- pressing

    private void press(Cap cap) {
        cap.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        PortalKeys.Do rest = keys.press(cap.key, SystemClock.uptimeMillis());
        if (rest == PortalKeys.Do.ADD_KEY) host.addKey();
        else if (rest == PortalKeys.Do.ADD_FAVORITE) host.addFavorite();
    }

    /** Held: the keys of a program and favorites open what can be done with them; others tell what they send. */
    private void held(Cap cap) {
        PortalKeys.Key k = cap.key;
        String sends = PortalKeys.shortcut(k);
        if (k.what == PortalKeys.Do.ENTRY && k.app || k.what == PortalKeys.Do.FAVORITE) {
            cap.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            host.more(k);
        } else if (!sends.isEmpty()) {
            cap.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            tell(sends.equals(k.entry.desc) ? sends : sends + "  " + k.entry.desc);
        }
    }

    /** The keys, and every finger on them. */
    private final class Strip extends LinearLayout {
        private final PortalRowSwipe swipe = new PortalRowSwipe();
        private final float d = getResources().getDisplayMetrics().density;
        private Cap under;
        private boolean spent, repeating;
        private float lastX;
        private VelocityTracker speed;
        private final Runnable longer = this::longer;
        private final Runnable again = this::again;

        Strip(Context c) {
            super(c);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            return true;
        }

        private Cap at(float x, float y) {
            for (LinearLayout l : new LinearLayout[]{pinned, row}) {
                float in = l == row ? x - scroller.getLeft() + scroller.getScrollX() : x - pinned.getLeft();
                if (l == row && x < scroller.getLeft() || l == pinned && x >= pinned.getRight()) continue;
                for (int i = 0; i < l.getChildCount(); i++) {
                    View v = l.getChildAt(i);
                    if (in >= v.getLeft() && in < v.getRight() + GAP * d) return (Cap) v;
                }
            }
            return null;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    scroller.stop();
                    swipe.down(x / d, y / d, e.getEventTime());
                    under = at(x, y);
                    spent = repeating = false;
                    lastX = x;
                    if (speed != null) speed.recycle();
                    speed = VelocityTracker.obtain();
                    if (under != null) {
                        under.setPressed(true);
                        main.postDelayed(longer, PortalKeys.REPEAT_AFTER_MS);
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (repeating) return true;
                    if (swipe.move(x / d, y / d)) {
                        let();
                        if (!spent) scroller.by((int) (lastX - x));
                    }
                    lastX = x;
                    break;
                case MotionEvent.ACTION_UP: {
                    speed.addMovement(e);
                    Cap cap = under;
                    let();
                    if (repeating) {
                        repeating = false;
                        keys.repeated();
                        return true;
                    }
                    if (spent) return true;
                    if (upDown()) return true;
                    switch (swipe.up(x / d, y / d, e.getEventTime(), scroller.end > 0, !keys.busy())) {
                        case PRESS:
                            if (cap != null && !scroller.reveal(cap)) press(cap);
                            break;
                        case RIGHT:
                            keys.swipe(true, reversed);
                            break;
                        case LEFT:
                            keys.swipe(false, reversed);
                            break;
                        default:
                            speed.computeCurrentVelocity(1000);
                            scroller.fling((int) -speed.getXVelocity());
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    let();
                    if (repeating) keys.repeated();
                    repeating = false;
                    return true;
                default:
                    break;
            }
            speed.addMovement(e);
            return true;
        }

        private void let() {
            main.removeCallbacks(longer);
            main.removeCallbacks(again);
            if (under != null) under.setPressed(false);
            under = null;
        }

        private void longer() {
            if (under == null) return;
            if (under.key.repeat) {
                repeating = true;
                repeated = under.key;
                again();
            } else {
                Cap cap = under;
                spent = !PortalKeys.shortcut(cap.key).isEmpty() || cap.key.what == PortalKeys.Do.FAVORITE;
                if (spent) held(cap);
            }
        }

        /** The key may be drawn anew under the finger: what was pressed goes on. */
        private PortalKeys.Key repeated;

        private void again() {
            keys.repeat(repeated, SystemClock.uptimeMillis());
            main.postDelayed(again, PortalKeys.REPEAT_MS);
        }
    }

    private float swipeX, swipeY;

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            swipeX = e.getRawX();
            swipeY = e.getRawY();
        }
        lastRawX = e.getRawX();
        lastRawY = e.getRawY();
        return super.dispatchTouchEvent(e);
    }

    private float lastRawX, lastRawY;

    /** A swipe straight up brings the keyboard, straight down puts it away. */
    private boolean upDown() {
        float dx = lastRawX - swipeX, dy = lastRawY - swipeY;
        if (Math.abs(dy) < dp(32) || Math.abs(dy) < 1.5 * Math.abs(dx)) return false;
        host.keyboard(dy < 0);
        return true;
    }

    /** The mode's name: a swipe on it always changes the mode, a tap goes where it says. */
    private final class Label extends LinearLayout {
        private float x0, y0;
        private boolean mine;
        private final Runnable longer = () -> {
            mine = true;
            name.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            host.pick();
        };

        Label(Context c) {
            super(c);
            setClickable(true);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                x0 = e.getX();
                y0 = e.getY();
                mine = false;
                if (x0 >= name.getLeft() && x0 < name.getRight()) main.postDelayed(longer, 450);
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (Math.hypot(e.getX() - x0, e.getY() - y0) > dp(10)) {
                    main.removeCallbacks(longer);
                    return true;
                }
            } else {
                main.removeCallbacks(longer);
            }
            return mine;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                main.removeCallbacks(longer);
                float dx = e.getX() - x0;
                if (!mine && !upDown() && Math.abs(dx) >= dp(40)) keys.swipe(dx > 0, reversed);
            }
            return true;
        }
    }

    /** The part of the row that moves. */
    private static final class Scroller extends FrameLayout {
        private final android.widget.OverScroller glide;
        int end;

        Scroller(Context c) {
            super(c);
            glide = new android.widget.OverScroller(c);
            setHorizontalFadingEdgeEnabled(true);
            setFadingEdgeLength(PortalSkin.dp(c, 14));
            setWillNotDraw(false);
        }

        @Override protected void measureChildWithMargins(View v, int w, int usedW, int h, int usedH) {
            super.measureChildWithMargins(v, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), 0, h, usedH);
        }

        @Override protected float getLeftFadingEdgeStrength() {
            return getScrollX() > 0 ? 1 : 0;
        }

        @Override protected float getRightFadingEdgeStrength() {
            return getScrollX() < end ? 1 : 0;
        }

        @Override protected int computeHorizontalScrollRange() {
            return getWidth() + end;
        }

        void by(int px) {
            scrollTo(Math.max(0, Math.min(end, getScrollX() + px)), 0);
        }

        void clamp() {
            by(0);
        }

        /** A key that only peeks in, right beside Enter, comes in at a touch and is not pressed. True when it was so. */
        boolean reveal(View key) {
            if (key.getParent() != getChildAt(0)) return false;
            int from = key.getLeft() - getScrollX(), to = key.getRight() - getScrollX();
            int seen = Math.min(to, getWidth()) - Math.max(from, 0);
            if (seen >= key.getWidth() * 2 / 3) return false;
            int by = from < 0 ? from : to - getWidth();
            glide.forceFinished(true);
            glide.startScroll(getScrollX(), 0, Math.max(-getScrollX(), Math.min(end - getScrollX(), by)), 0, 160);
            postInvalidateOnAnimation();
            return true;
        }

        void home() {
            glide.forceFinished(true);
            scrollTo(0, 0);
        }

        void stop() {
            glide.forceFinished(true);
        }

        void fling(int speed) {
            if (end == 0) return;
            glide.fling(getScrollX(), 0, speed, 0, 0, end, 0, 0);
            postInvalidateOnAnimation();
        }

        @Override public void computeScroll() {
            if (!glide.computeScrollOffset()) return;
            scrollTo(glide.getCurrX(), 0);
            postInvalidateOnAnimation();
        }
    }

    /** One key. */
    static final class Cap extends View {
        private static final Map<String, String> SPOKEN = Map.of("←", "Left", "→", "Right", "↑", "Up", "↓", "Down",
                "⌫", "Backspace", "+", "Add", "Del", "Delete");
        PortalKeys.Key key;
        private Bitmap icon;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF at = new RectF();
        private final float dp, sp;

        Cap(Context c) {
            super(c);
            dp = getResources().getDisplayMetrics().density;
            sp = getResources().getDisplayMetrics().scaledDensity;
            setFocusable(false);
            paint.setTypeface(PortalSkin.plex(c));
            paint.setTextAlign(Paint.Align.CENTER);
        }

        void set(PortalKeys.Key k, @Nullable Bitmap picture) {
            boolean same = key != null && key.label.equals(k.label) && key.sub.equals(k.sub) && key.lit == k.lit
                    && icon == picture && key.icon.equals(k.icon);
            key = k;
            icon = picture;
            if (same) return;
            String said = SPOKEN.getOrDefault(k.label, k.label);
            if (k.entry != null) said = k.entry.desc;
            else if (!k.sub.isEmpty()) said = k.what == PortalKeys.Do.KEY ? said + ", " + k.sub : k.sub;
            if (k.lit != PortalKeys.OFF) {
                said = getContext().getString(k.lit == PortalKeys.LOCKED ? R.string.portal_omni_locked
                        : R.string.portal_omni_armed, said);
            }
            setContentDescription(said);
            invalidate();
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.Button");
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            if (key == null) return;
            boolean on = key.lit != PortalKeys.OFF;
            float r = 10 * dp;
            at.set(dp / 2, dp / 2, getWidth() - dp / 2, getHeight() - dp / 2);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(on ? PortalSkin.PINK : isPressed() ? 0xFF4A3F78 : 0xE61A1530);
            c.drawRoundRect(at, r, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp);
            paint.setColor(on ? 0xFFFFB3D2 : 0x66B9A6FF);
            c.drawRoundRect(at, r, r, paint);
            paint.setStyle(Paint.Style.FILL);
            float x = getWidth() / 2f, y = getHeight() / 2f;
            int ink = on ? 0xFF14060D : PortalSkin.INK;
            if (!key.icon.isEmpty()) {
                float side = 22 * dp;
                at.set(x - side / 2, 5 * dp, x + side / 2, 5 * dp + side);
                if (icon != null) {
                    c.drawBitmap(icon, null, at, paint);
                } else {
                    paint.setColor(0xFF5C43FD);
                    c.drawRoundRect(at, 6 * dp, 6 * dp, paint);
                    text(c, key.sub.isEmpty() ? "?" : key.sub.substring(0, 1), x, at.centerY(), 13, PortalSkin.INK);
                }
                text(c, key.sub, x, getHeight() - 10 * dp, 10.5f, ink);
            } else if (key.sub.isEmpty()) {
                text(c, key.label, x, y, key.label.length() == 1 ? 18 : 14, ink);
            } else {
                text(c, key.label, x, y - 7 * dp, key.label.length() == 1 ? 17 : 14, ink);
                text(c, key.sub, x, y + 11 * dp, 10.5f, on ? ink : PortalSkin.DIM);
            }
            if (key.lit == PortalKeys.LOCKED) {
                paint.setColor(ink);
                c.drawRoundRect(x - 10 * dp, getHeight() - 7 * dp, x + 10 * dp, getHeight() - 4 * dp, 2 * dp, 2 * dp, paint);
            }
        }

        /** Smaller where it must be to fit, and cut with dots only when that would be too small to read. */
        private void text(Canvas c, String words, float x, float middle, float size, int colour) {
            float room = getWidth() - 5 * dp;
            paint.setColor(colour);
            paint.setTextSize(size * sp);
            float wide = paint.measureText(words);
            if (wide > room) paint.setTextSize(Math.max(Math.min(size, 9.5f) * sp, size * sp * room / wide));
            if (paint.measureText(words) > room) {
                int n = words.length();
                while (n > 1 && paint.measureText(words.substring(0, n).trim() + "…") > room) n--;
                words = words.substring(0, n).trim() + "…";
            }
            c.drawText(words, x, middle - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }

    // ---------------------------------------------------------------- the box

    /** Always there and holding the keyboard, seen or not. While keys go straight over, nothing is written in it. */
    final class Box extends AppCompatEditText {
        private boolean quiet, ready;

        Box(Context c) {
            super(c);
            setBackground(null);
            setTypeface(PortalSkin.plex(c));
            setTextColor(PortalSkin.INK);
            setHintTextColor(PortalSkin.FAINT);
            setHint(R.string.portal_omni_type);
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            setPadding(dp(14), dp(4), dp(6), dp(4));
            setGravity(Gravity.CENTER_VERTICAL);
            setSaveEnabled(false);
            kind();
            addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int n) { }
                @Override public void afterTextChanged(Editable s) {
                    if (!quiet) keys.draft(s.toString());
                }
            });
            setOnEditorActionListener((v, action, e) -> {
                if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) keys.enter();
                return true;
            });
            ready = true;
        }

        private void kind() {
            int type = InputType.TYPE_CLASS_TEXT;
            if (secret && !taking) type |= InputType.TYPE_TEXT_VARIATION_PASSWORD;
            else if (taking) type |= InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
            else type |= InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT;
            Typeface face = getTypeface();
            setInputType(type);
            setTypeface(face);
            setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN
                    | (secret || taking ? EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING : 0));
        }

        /** After each change of the bar: the same words, and a keyboard that suggests only where words are written. */
        void follow() {
            if (!ready) return;
            Editable now = getText();
            if (now != null && !now.toString().equals(keys.draft())) {
                quiet = true;
                setText(keys.draft());
                setSelection(length());
                quiet = false;
            }
            boolean take = keys.takesKeys();
            if (take == taking && secret == wasSecret) return;
            taking = take;
            wasSecret = secret;
            feed.finish();
            quiet = true;
            clearComposingText();
            kind();
            quiet = false;
            InputMethodManager m = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (m != null) m.restartInput(this);
        }

        /** A keyboard one plugs in: the same as the glass one. */
        @Override public boolean onKeyDown(int code, KeyEvent e) {
            if (code == KeyEvent.KEYCODE_DEL && (taking || length() == 0)) {
                keys.backspace();
                return true;
            }
            if (taking) {
                if (code == KeyEvent.KEYCODE_ENTER) {
                    keys.enter();
                    return true;
                }
                int c = e.getUnicodeChar();
                if (c > 0 && !Character.isISOControl(c)) {
                    keys.typed(new String(Character.toChars(c)));
                    return true;
                }
            }
            return super.onKeyDown(code, e);
        }

        /** What the way down did is done: left to Android, Enter's way up would move on to the next button. */
        @Override public boolean onKeyUp(int code, KeyEvent e) {
            return taking && !e.isSystem() || code == KeyEvent.KEYCODE_ENTER || super.onKeyUp(code, e);
        }

        @Override public InputConnection onCreateInputConnection(@NonNull EditorInfo info) {
            InputConnection in = super.onCreateInputConnection(info);
            if (in == null) return null;
            feed.finish();
            return new InputConnectionWrapper(in, true) {
                @Override public boolean commitText(CharSequence text, int cursor) {
                    if (!keys.takesKeys()) return super.commitText(text, cursor);
                    feed.commit(text.toString());
                    return true;
                }

                @Override public boolean setComposingText(CharSequence text, int cursor) {
                    if (!keys.takesKeys()) return super.setComposingText(text, cursor);
                    feed.composing(text.toString());
                    return true;
                }

                @Override public boolean setComposingRegion(int start, int end) {
                    return keys.takesKeys() || super.setComposingRegion(start, end);
                }

                @Override public boolean finishComposingText() {
                    feed.finish();
                    return super.finishComposingText();
                }

                @Override public boolean deleteSurroundingText(int before_, int after_) {
                    if (keys.takesKeys()) {
                        feed.delete(before_);
                        return true;
                    }
                    if (before_ > 0 && length() == 0) {
                        keys.backspace();
                        return true;
                    }
                    return super.deleteSurroundingText(before_, after_);
                }

                @Override public boolean sendKeyEvent(KeyEvent e) {
                    boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
                    if (e.getKeyCode() == KeyEvent.KEYCODE_DEL && (keys.takesKeys() || length() == 0)) {
                        if (down) feed.delete(1);
                        return true;
                    }
                    if (e.getKeyCode() == KeyEvent.KEYCODE_ENTER) {
                        if (down) keys.enter();
                        return true;
                    }
                    return super.sendKeyEvent(e);
                }
            };
        }
    }

    /** Nothing ticks after this. */
    void close() {
        main.removeCallbacksAndMessages(null);
    }
}
