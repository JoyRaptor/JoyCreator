package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.TextPaint;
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
 * its own: the wall shows between the keys, and words that may lie on a bright picture have a dark edge.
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
    /** The rows beside this one: quieter than its name; their dark edge keeps them readable on any picture. */
    private static final int NEAR = 0xFFB4AED0;
    private static final String SURE = "Sure?";

    final PortalKeys keys;
    final Box box;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final FrameLayout slot;
    private final LinearLayout strip, write;
    private final LinearLayout pinned, row;
    private final Scroller scroller;
    private final Cap right, back;
    private final LinearLayout names;
    private final Away away;
    private final Words before, name, after;
    private final Choice typing;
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
        right.share(dp(16), dp(12), dp(14));               // no larger than the keys beside it
        right.setOnClickListener(v -> {
            right.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            keys.right();
        });
        LayoutParams r = new LayoutParams(dp(56), dp(TALL));
        r.setMarginStart(dp(12));                  // on its own, not the next key of the row
        line.addView(right, r);
        addView(line, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(TALL)));

        LinearLayout under = names = new Label(c);
        under.setGravity(Gravity.CENTER_VERTICAL);
        before = words(13, 13.5f, NEAR, 560);
        before.arrow = -1;
        name = words(15, 17, PortalSkin.INK, 760);          // the row he is on
        name.setGravity(Gravity.CENTER);
        after = words(13, 13.5f, NEAR, 560);
        after.arrow = 1;
        after.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        typing = new Choice(c, c.getString(R.string.portal_omni_box), c.getString(R.string.portal_omni_direct));
        before.setOnClickListener(v -> keys.go(keys.near(-1)));
        name.setOnClickListener(v -> keys.go(PortalKeys.Page.KEYS));
        after.setOnClickListener(v -> keys.go(keys.near(1)));
        typing.setOnClickListener(v -> {
            keys.direct(!keys.direct());
            host.keep();
            tell(c.getString(keys.direct() ? R.string.portal_omni_direct_told : R.string.portal_omni_box_told));
        });
        under.addView(before, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        under.addView(name, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        under.addView(after, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        LayoutParams t = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        t.setMarginStart(dp(4));
        under.addView(typing, t);
        addView(under, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(LABEL)));
        away = new Away(c);
        away.setContentDescription(c.getString(R.string.portal_omni_away));
        away.setOnClickListener(v -> host.keyboard(false));
        show();
    }

    /** Short, in a corner, it lies over the picture and can be put away: an arrow at its outer end says so, as a swipe down does. */
    @Override public void setLayoutParams(ViewGroup.LayoutParams p) {
        super.setLayoutParams(p);
        boolean corner = p.width != ViewGroup.LayoutParams.MATCH_PARENT;
        boolean end = p instanceof FrameLayout.LayoutParams
                && (((FrameLayout.LayoutParams) p).gravity & Gravity.END) == Gravity.END;
        int at = names.indexOfChild(away), goal = !corner ? -1 : end ? names.getChildCount() - (at < 0 ? 0 : 1) : 0;
        if (at == goal) return;
        if (at >= 0) names.removeView(away);
        if (goal >= 0) names.addView(away, goal, new LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private int dp(int n) {
        return PortalSkin.dp(getContext(), n);
    }

    /** `most`: in dp. Three names and a choice share one line, so the phone's large letters end where names would be cut. */
    private Words words(int sp, float most, int colour, int weight) {
        Words v = new Words(getContext());
        v.setTypeface(PortalSkin.archivo(getContext()));
        if (Build.VERSION.SDK_INT >= 26) v.setFontVariationSettings("'wdth' 100, 'wght' " + weight);
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(sp * m.scaledDensity, most * m.density));
        v.setTextColor(colour);
        v.setMaxLines(1);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(4), 0, dp(4), 0);
        // Not a shadow: the room one would need, or a TextView shaves the last letter off at its own width (the v of Nav).
        v.setShadowLayer(dp(3), 0, 0, 0);
        return v;
    }

    /**
     * Words with a dark edge, as a sticker has: they lie on the wall or on the computer's picture, whatever that shows.
     * The rows beside this one have an arrow at their outer end, which stays where it is however long the names are; this
     * one has the pink to blue line under it.
     */
    private static final class Words extends TextView {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        /** -1 to the left, 1 to the right, 0 none. */
        int arrow;
        boolean lined;

        Words(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override protected void onMeasure(int w, int h) {
            int room = PortalSkin.dp(getContext(), 19), side = PortalSkin.dp(getContext(), 3);
            int l = arrow < 0 ? room : side, r = arrow > 0 ? room : side;
            if (getPaddingLeft() != l || getPaddingRight() != r) setPadding(l, 0, r, 0);
            super.onMeasure(w, h);
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            Layout l = getLayout();
            if (l == null || length() == 0) return;
            float dp = getResources().getDisplayMetrics().density;
            TextPaint p = getPaint();
            int room = getHeight() - getCompoundPaddingTop() - getCompoundPaddingBottom() - l.getHeight();
            float top = getCompoundPaddingTop() + Math.max(0, room / 2);
            c.save();
            c.translate(getCompoundPaddingLeft(), top);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(5.5f * dp);
            p.setColor(0xF505030F);
            l.draw(c);
            p.setStyle(Paint.Style.FILL);
            c.restore();
            if (arrow != 0) {
                float x = arrow < 0 ? 5 * dp : getWidth() - 5 * dp, y = getHeight() / 2f + .5f * dp, in = -arrow * 6 * dp;
                path.reset();
                path.moveTo(x + in, y - 6 * dp);
                path.lineTo(x, y);
                path.lineTo(x + in, y + 6 * dp);
                paint.setShader(null);
                paint.setColor(0xF505030F);
                paint.setStrokeWidth(6 * dp);
                c.drawPath(path, paint);
                paint.setColor(isPressed() ? 0xFFB9A6FF : 0xFFDAD5EE);
                paint.setStrokeWidth(2.2f * dp);
                c.drawPath(path, paint);
            }
            if (lined) {
                float from = getCompoundPaddingLeft() + l.getLineLeft(0) + dp, to = getCompoundPaddingLeft() + l.getLineRight(0) - dp;
                float y = top + l.getLineBaseline(0) + p.descent() + 3.5f * dp;
                paint.setShader(null);
                paint.setColor(0xF505030F);
                paint.setStrokeWidth(5.5f * dp);
                c.drawLine(from, y, to, y, paint);
                paint.setColor(0xFF000000);
                paint.setShader(new LinearGradient(from, 0, to, 0, new int[]{PortalSkin.PINK, PortalSkin.VIOLET, PortalSkin.BLUE},
                        null, Shader.TileMode.CLAMP));
                paint.setStrokeWidth(2.4f * dp);
                c.drawLine(from, y, to, y, paint);
                paint.setShader(null);
            }
            super.onDraw(c);
        }
    }

    /** Two ways to write, both in sight and the one that is on filled. A touch anywhere on it takes the other. */
    private static final class Choice extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF at = new RectF();
        private final String[] words;
        private final float dp;
        private int on;

        Choice(Context c, String... words) {
            super(c);
            this.words = words;
            android.util.DisplayMetrics m = getResources().getDisplayMetrics();
            dp = m.density;
            paint.setTypeface(PortalSkin.plex(c));
            paint.setTextSize(Math.min(12.5f * m.scaledDensity, 13 * m.density));
            paint.setTextAlign(Paint.Align.CENTER);
        }

        void on(int which) {
            if (on == which) return;
            on = which;
            invalidate();
        }

        private float wide(int i) {
            return paint.measureText(words[i]) + 16 * dp;
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(Math.round(wide(0) + wide(1) + 6 * dp), MeasureSpec.getSize(h));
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
            float y = getHeight() / 2f, half = 15 * dp, x = 3 * dp;
            at.set(dp / 2, y - half, getWidth() - dp / 2, y + half);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xF50D0A19);
            c.drawRoundRect(at, half, half, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp);
            paint.setColor(isPressed() ? 0xFFB9A6FF : 0x80B9A6FF);
            c.drawRoundRect(at, half, half, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < words.length; i++) {
                float wide = wide(i);
                if (i == on) {
                    at.set(x, y - half + 2.5f * dp, x + wide, y + half - 2.5f * dp);
                    paint.setColor(0xFF51419F);
                    c.drawRoundRect(at, half, half, paint);
                }
                paint.setColor(i == on ? 0xFFFFFFFF : 0xFFB4AED0);
                c.drawText(words[i], x + wide / 2, y - (paint.ascent() + paint.descent()) / 2, paint);
                x += wide;
            }
        }
    }

    /** An arrow down, with the words' dark edge. */
    private static final class Away extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Away(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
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
            float dp = getResources().getDisplayMetrics().density, x = getWidth() / 2f, y = getHeight() / 2f;
            path.reset();
            path.moveTo(x - 7 * dp, y - 3 * dp);
            path.lineTo(x, y + 4 * dp);
            path.lineTo(x + 7 * dp, y - 3 * dp);
            paint.setColor(0xE605030F);
            paint.setStrokeWidth(6 * dp);
            c.drawPath(path, paint);
            paint.setColor(isPressed() ? 0xFFB9A6FF : PortalSkin.INK);
            paint.setStrokeWidth(2.2f * dp);
            c.drawPath(path, paint);
        }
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

        boolean esc = keys.escape(), lets = esc && (keys.armed() || keys.busy());
        right.set(new PortalKeys.Key(PortalKeys.Do.KEY, getContext().getString(esc ? R.string.portal_omni_esc
                : R.string.portal_omni_enter), lets ? getContext().getString(R.string.portal_omni_let_go) : "", ""), null);
        right.wears(lets ? Cap.LETS : esc ? Cap.PLAIN : draft ? Cap.SENDS : Cap.ENTER);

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
            if (SURE.equals(cap.key.label)) {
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
            cap.set(called(list.get(i)), icons.get(list.get(i).icon));
        }
    }

    /** A window's key says what is its own: the folder, the page, the picture. Whose it is, its icon says. */
    private PortalKeys.Key called(PortalKeys.Key k) {
        if (k.what != PortalKeys.Do.WINDOW) return k;
        for (PortalKeys.Window w : keys.windows()) {
            if (!w.id.equals(k.arg)) continue;
            PortalKeys.Key out = new PortalKeys.Key(k.what, k.label, PortalWindowName.of(w.title, w.name), k.arg);
            out.icon = k.icon;
            out.lit = k.lit;
            return out;
        }
        return k;
    }

    /**
     * Six keys and the edge of the next; a shorter row fills the whole width. "Add" is never wider than a key, and programs
     * no wider than their names need. With no favorite yet, the place for the first one says what it is for.
     */
    private void size() {
        int wide = slot.getWidth();
        if (wide == 0) return;
        int fixed = 0;
        // As wide as they were before one was held, and with its gap never under a finger's 44.
        int six = Math.max(dp(44 - GAP), (int) ((wide - 6 * dp(GAP)) / 6.4));
        for (int i = 0; i < pinned.getChildCount(); i++) {
            wide(pinned.getChildAt(i), six);
            fixed += six + dp(GAP);
        }
        int left = wide - fixed, n = row.getChildCount();
        int each = (left - (n - 1) * dp(GAP)) / Math.max(1, n);
        if (fixed == 0 && n > 6) {
            each = six;
            // Large letters, and a second line under them: one key less, so that they can be large.
            android.util.DisplayMetrics m = getResources().getDisplayMetrics();
            if (m.scaledDensity >= 1.25f * m.density && twoLines()) each = (int) ((wide - 5 * dp(GAP)) / 5.4);
        } else if (fixed > 0 && each < dp(44 - GAP)) {
            // As many as a finger can hit, and the edge of the next.
            int seen = Math.max(1, (int) (left / (float) dp(44) - 0.2f));
            each = Math.max(dp(44 - GAP), (int) ((left - seen * dp(GAP)) / (seen + 0.35f)));
        }
        Cap last = n == 0 ? null : (Cap) row.getChildAt(n - 1);
        int add = 0;
        if (last != null) last.invites = "";
        if (last != null && last.adds() && n <= 6) {
            if (n == 1 && last.key.what == PortalKeys.Do.ADD_FAVORITE) {
                last.invites = getContext().getString(R.string.portal_omni_pin);
                add = Math.min(left, last.wants());
            } else {
                add = (left - 5 * dp(GAP)) / 6;
                if (n > 1) each = (left - (n - 1) * dp(GAP) - add) / (n - 1);
            }
        }
        int all = 0;
        int[] w = new int[n];
        for (int i = 0; i < n; i++) {
            Cap cap = (Cap) row.getChildAt(i);
            w[i] = add > 0 && i == n - 1 ? add : !cap.key.icon.isEmpty() ? Math.max(cap.named(), Math.min(each, dp(132)))
                    : fixed > 0 ? Math.max(each, Math.min(dp(84), cap.meant())) : each;
        }
        if (fixed > 0) peek(w, left, 0);
        else if (n > 0 && !((Cap) row.getChildAt(0)).key.icon.isEmpty()) peek(w, left, dp(7));
        for (int i = 0; i < n; i++) {
            wide(row.getChildAt(i), w[i]);
            all += w[i] + dp(GAP);
        }
        even(pinned);
        even(row);
        scroller.end = Math.max(0, all - dp(GAP) - left);
        scroller.clamp();
    }

    /** Keys of different widths: made a little wider, or narrower by no more than `less`, so that a good third of the one at the end is in sight. */
    private void peek(int[] w, int left, int less) {
        int gap = dp(GAP), x = 0;
        for (int k = 0; k < w.length; k++) {
            if (x + w[k] <= left) {
                x += w[k] + gap;
                continue;
            }
            if (k == 0) return;
            float seen = (left - x) / (float) w[k];
            int by = Math.round((left - .42f * w[k] - x) / k);
            if (seen >= .28f && seen <= .5f) return;
            if (by < -less) {                                   // too much to take away: the one before it is cut instead
                if (k == 1) return;
                k--;
                x -= w[k] + gap;
                by = Math.round((left - .42f * w[k] - x) / k);
            }
            for (int i = 0; i < k; i++) w[i] += by;
            return;
        }
    }

    private boolean twoLines() {
        for (int i = 0; i < row.getChildCount(); i++) {
            PortalKeys.Key k = ((Cap) row.getChildAt(i)).key;
            if (k.icon.isEmpty() && !k.sub.isEmpty()) return true;
        }
        return false;
    }

    /** All in a row have words of one size: as large as the longest lets them, but none gets tiny for one long word. */
    private static void even(LinearLayout l) {
        float[] most = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        for (int i = 0; i < l.getChildCount(); i++) {
            Cap cap = (Cap) l.getChildAt(i);
            for (int part = 0; part < 3; part++) most[part] = Math.min(most[part], cap.fits(part, cap.getLayoutParams().width));
        }
        // One word beside keys of two: not much larger than theirs.
        if (most[Cap.PAIR] < Float.MAX_VALUE) most[Cap.NAME] = Math.min(most[Cap.NAME], most[Cap.PAIR] * 1.12f);
        for (int i = 0; i < l.getChildCount(); i++) ((Cap) l.getChildAt(i)).share(most[Cap.NAME], most[Cap.SMALL], most[Cap.PAIR]);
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
        before.setText(plain ? title(keys.near(-1)) : "");
        after.setText(plain ? title(keys.near(1)) : "");
        name.lined = plain;
        String hint = keys.hint();
        name.setText(!told.isEmpty() ? told : !busy ? title(keys.page())
                : hint.isEmpty() ? getContext().getString(R.string.portal_omni_more) : hint);
        name.setTextColor(told.isEmpty() ? PortalSkin.INK : PortalSkin.PINK);
        typing.on(keys.direct() ? 1 : 0);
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
        /** Takes the keys away softly where the row goes on, and nothing of the wall behind them. */
        private final Paint soft = new Paint();
        private final android.graphics.Matrix put = new android.graphics.Matrix();
        private final int fade;
        int end;

        Scroller(Context c) {
            super(c);
            glide = new android.widget.OverScroller(c);
            fade = PortalSkin.dp(c, 26);
            soft.setShader(new LinearGradient(0, 0, 1, 0, 0xFF000000, 0, Shader.TileMode.CLAMP));
            soft.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT));
        }

        /** The fade grows with what is still hidden on that side, so it comes and goes with the finger. */
        @Override protected void dispatchDraw(@NonNull Canvas c) {
            int x = getScrollX(), w = getWidth(), left = Math.min(fade, x), right = Math.min(fade, end - x);
            if (left <= 0 && right <= 0) {
                super.dispatchDraw(c);
                return;
            }
            int kept = c.saveLayer(x, 0, x + w, getHeight(), null);
            super.dispatchDraw(c);
            if (left > 0) soften(c, x, left);
            if (right > 0) soften(c, x + w, -right);
            c.restoreToCount(kept);
        }

        private void soften(Canvas c, int edge, int by) {
            put.setScale(by, 1);
            put.postTranslate(edge, 0);
            soft.getShader().setLocalMatrix(put);
            c.drawRect(Math.min(edge, edge + by), 0, Math.max(edge, edge + by), getHeight(), soft);
        }

        @Override protected void measureChildWithMargins(View v, int w, int usedW, int h, int usedH) {
            super.measureChildWithMargins(v, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), 0, h, usedH);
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

    /**
     * One key: a dark cap with a lighter face on it, a little lip showing below, so it looks like what it is. Under a finger
     * the face sinks and lights. Pink is lit, violet to blue is Enter, amber asks once more, dotted is a place to fill.
     */
    static final class Cap extends View {
        /** LETS: lets go of all that is held, so it is of their colour, but dark. */
        static final int PLAIN = 0, ENTER = 1, SENDS = 2, LETS = 3;
        /** A name; the small word under a sign; a name on two lines, read from top to bottom. */
        static final int NAME = 0, SMALL = 1, PAIR = 2;
        private static final int LINE = 0x73B9A6FF, AMBER = 0xFFFFC94D, ON_PINK = 0xFF14060D;
        private static final Map<String, String> SPOKEN = Map.of("←", "Left", "→", "Right", "↑", "Up", "↓", "Down",
                "⌫", "Backspace", "+", "Add", "Del", "Delete");
        PortalKeys.Key key;
        /** Beside the cross of an empty place: what belongs there. */
        String invites = "";
        private Bitmap icon;
        private int wears = PLAIN;
        private float mostName = Float.MAX_VALUE, mostSub = Float.MAX_VALUE, mostPair = Float.MAX_VALUE;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF at = new RectF(), face = new RectF();
        private final Path sign = new Path();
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
            if (k.entry != null && SURE.equals(k.label)) said = SURE + " " + said;
            if (k.lit != PortalKeys.OFF) {
                said = getContext().getString(k.lit == PortalKeys.LOCKED ? R.string.portal_omni_locked
                        : R.string.portal_omni_armed, said);
            }
            setContentDescription(said);
            invalidate();
        }

        /** What the button at the right is just now. */
        void wears(int what) {
            if (wears == what) return;
            wears = what;
            invalidate();
        }

        boolean adds() {
            return key.what == PortalKeys.Do.ADD_KEY || key.what == PortalKeys.Do.ADD_FAVORITE;
        }

        /** The small word under the name; under "Sure?" the name itself, so that it says what it asks about. */
        private String under() {
            return SURE.equals(key.label) && key.entry != null ? key.entry.label : key.sub;
        }

        /** "Select" over "All" is one name. "B" over "Brush" is a key and what it does, as "URL" and "/clear" are. */
        private static boolean pair(String over, String under) {
            return !under.isEmpty() && over.length() > 1 && over.charAt(0) != '/'
                    && !(over.length() < 4 && over.equals(over.toUpperCase(java.util.Locale.ROOT)));
        }

        private boolean pair() {
            return key.what == PortalKeys.Do.ENTRY && !SURE.equals(key.label) && pair(key.label, key.sub);
        }

        /** How wide an empty place is with its words. */
        int wants() {
            paint.setTextSize(like(14, 19));
            return Math.round(paint.measureText(invites) + 52 * dp);
        }

        /** The size of the letters at which this part of it just fits. No say in it: as large as can be. */
        float fits(int part, int wide) {
            if (!key.icon.isEmpty() || adds() || pair() != (part == PAIR)) return Float.MAX_VALUE;
            String words = part == SMALL ? under() : key.label;
            if (words.isEmpty() || part == NAME && words.length() == 1) return Float.MAX_VALUE;
            float size = part == SMALL ? sub() : part == PAIR ? both() : name();
            paint.setTextSize(size);
            float longest = part == PAIR ? Math.max(paint.measureText(key.label), paint.measureText(key.sub)) : paint.measureText(words);
            return Math.min(size, size * (wide - 6 * dp) / longest);
        }

        /** How wide it must be for the small word under its name to be read whole. */
        int meant() {
            if (key.sub.isEmpty()) return 0;
            paint.setTextSize(least(9.5f));
            return Math.round(paint.measureText(key.sub) + 7 * dp);
        }

        /** The smallest a row's common size gets, a little larger where the phone's letters are. */
        private float least(float size) {
            return size * dp * Math.max(1, Math.min(1.15f, sp / dp));
        }

        /** The size all in its row have. */
        void share(float name, float sub, float pair) {
            if (name == mostName && sub == mostSub && pair == mostPair) return;
            mostName = name;
            mostSub = sub;
            mostPair = pair;
            invalidate();
        }

        /** What the phone's own letter size asks for, up to what the key has room for in height. */
        private float like(float size, float most) {
            return Math.min(size * sp, most * dp);
        }

        private float name() {
            boolean one = key.label.length() == 1;
            return under().isEmpty() ? one ? like(18, 23) : like(14, 19) : one ? like(17, 18) : like(14, 16);
        }

        private float both() {
            return like(13.5f, 15);
        }

        private float sub() {
            return like(10.5f, 13);
        }

        /** The name's size here: the row's, but never too small to read; a word too long for that shrinks alone. */
        private float even() {
            return key.label.length() == 1 ? name() : Math.min(name(), Math.max(mostName, 11 * dp));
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
            if (adds()) {
                place(c);
                return;
            }
            boolean down = isPressed(), sure = SURE.equals(key.label), program = !key.icon.isEmpty();
            boolean front = program && key.lit != PortalKeys.OFF, on = !program && key.lit != PortalKeys.OFF;
            boolean locked = on && key.lit == PortalKeys.LOCKED;

            at.set(dp / 2, dp / 2, getWidth() - dp / 2, getHeight() - dp / 2);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(on ? 0xFF7A1746 : 0xF5080512);
            c.drawRoundRect(at, 10 * dp, 10 * dp, paint);
            face.set(2 * dp, (down ? 3 : 1.5f) * dp, getWidth() - 2 * dp, getHeight() - (down ? 2 : 4) * dp);
            if (on) face(c, 0xFFFF70AE, 0xFFFF4391);
            else if (down) face(c, 0xFF7352E6, 0xFF5238C4);
            else if (wears == SENDS) face(c, 0xFF9A45FF, 0xFF3A6BF5);
            else if (wears == ENTER) face(c, 0xFF6B34CE, 0xFF2857C4);
            else if (wears == LETS) face(c, 0xFF63203F, 0xFF3D1229);
            else if (front) face(c, 0xFF463B75, 0xFF2D2552);
            else face(c, 0xFF2C254A, 0xFF1B1634);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((front || locked || sure ? 1.8f : 1) * dp);
            paint.setColor(sure ? AMBER : locked ? 0xFFFFFFFF : on ? 0xFFFFB3D2 : front ? PortalSkin.PINK
                    : wears == LETS ? 0xB3FF70AE : wears == SENDS ? 0xFFC9D2FF : wears == ENTER ? 0xCC9FB0FF : LINE);
            float in = paint.getStrokeWidth() / 2;
            at.set(in, in, getWidth() - in, getHeight() - in);
            c.drawRoundRect(at, 10 * dp, 10 * dp, paint);
            paint.setStyle(Paint.Style.FILL);

            float x = getWidth() / 2f, y = face.centerY();
            int ink = on ? ON_PINK : sure ? AMBER : PortalSkin.INK;
            if (program) {
                program(c);
            } else if (wears == ENTER || wears == SENDS) {
                returns(c, x, y - 8 * dp);
                text(c, key.label, x, y + 8.5f * dp, like(13, 15), 0xFFFFFFFF);
            } else if (key.label.equals("⌨")) {
                keyboard(c, x, y);
            } else if (pair()) {
                float size = Math.min(both(), Math.max(mostPair, 10.5f * dp)), off = Math.max(7.2f * dp, size * .58f);
                text(c, key.label, x, y - off, size, ink);
                text(c, key.sub, x, y + off, size, ink);
            } else if (under().isEmpty()) {
                text(c, key.label, x, locked ? y - 2 * dp : y, even(), ink);
            } else {
                text(c, key.label, x, y - 7 * dp, even(), ink);
                text(c, under(), x, y + 10 * dp, Math.min(sub(), Math.max(mostSub, 9 * dp)),
                        on || sure ? ink : wears == LETS ? 0xFFFFB3D2 : PortalSkin.DIM);
            }
            if (locked) {
                paint.setColor(ink);
                c.drawRoundRect(x - 10 * dp, face.bottom - 6 * dp, x + 10 * dp, face.bottom - 3.4f * dp, 2 * dp, 2 * dp, paint);
            }
        }

        private void face(Canvas c, int top, int bottom) {
            paint.setShader(new LinearGradient(0, face.top, wears == SENDS || wears == ENTER ? face.right : 0, face.bottom, top, bottom,
                    Shader.TileMode.CLAMP));
            c.drawRoundRect(face, 8 * dp, 8 * dp, paint);
            paint.setShader(null);
        }

        /** The return key's sign. */
        private void returns(Canvas c, float x, float y) {
            sign.reset();
            sign.moveTo(x + 7 * dp, y - 5 * dp);
            sign.lineTo(x + 7 * dp, y + dp);
            sign.lineTo(x - 7 * dp, y + dp);
            sign.moveTo(x - 3 * dp, y - 3 * dp);
            sign.lineTo(x - 7 * dp, y + dp);
            sign.lineTo(x - 3 * dp, y + 5 * dp);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.9f * dp);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(0xFFFFFFFF);
            c.drawPath(sign, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** The letters of a program's or window's name. */
        private float called() {
            return like(12.5f, 13.5f);
        }

        /** Beside the icon: from here on there are words. */
        private float words() {
            return 31 * dp;
        }

        /** How wide it must be for its name to be whole, on two lines where one is long; not wider than two words need. */
        int named() {
            String name = key.sub.trim();
            paint.setTextSize(called());
            float one = paint.measureText(name), best = one;
            if (one > 72 * dp) {
                for (int i : PortalWindowName.breaks(name)) {
                    best = Math.min(best, Math.max(paint.measureText(name, 0, i - (name.charAt(i - 1) == ' ' ? 1 : 0)),
                            paint.measureText(name, i, name.length())));
                }
            }
            return Math.round(words() + Math.max(34 * dp, Math.min(84 * dp, best)) + 8 * dp);
        }

        /** A program or a window: its icon, and beside it its name, on two lines where one is too short. */
        private void program(Canvas c) {
            float side = 20 * dp, y = face.centerY(), left = 7 * dp;
            at.set(left, y - side / 2, left + side, y + side / 2);
            if (icon != null) {
                paint.setColor(0xFF000000);              // whole: a picture takes the paint's see-through too
                c.drawBitmap(icon, null, at, paint);
            } else {
                paint.setColor(0xFF574A8C);
                c.drawRoundRect(at, 5 * dp, 5 * dp, paint);
                text(c, key.sub.isEmpty() ? "?" : key.sub.substring(0, 1), at.centerX(), y, like(12, 14), PortalSkin.INK);
            }
            String name = key.sub.trim();
            float room = getWidth() - words() - 5 * dp, size = called(), small = .86f;
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTextSize(size);
            float one = paint.measureText(name), best = Float.MAX_VALUE;
            int cut = -1;
            for (int i : PortalWindowName.breaks(name)) {
                float first = paint.measureText(name, 0, i), then = paint.measureText(name, i, name.length());
                // The two as even as can be; and where the rest is too long in any case, as much as fits on the first.
                float worth = Math.max(first, then) * small <= room ? Math.max(first, then) : first <= room ? 1e6f + then : Float.MAX_VALUE;
                if (worth < best) {
                    best = worth;
                    cut = i;
                }
            }
            // Rather a little smaller than broken within a word.
            boolean whole = one <= room || cut < 0 && one * small <= room;
            float longest = whole ? one : best < 1e6f ? best : 0;
            if (longest > room) paint.setTextSize(size = size * room / longest * .995f);
            paint.setColor(PortalSkin.INK);
            float mid = -(paint.ascent() + paint.descent()) / 2;
            if (whole) {
                c.drawText(name, words(), y + mid, paint);
            } else {
                if (cut < 0) cut = paint.breakText(name, true, room, null);
                String then = name.substring(cut).trim();
                if (then.startsWith("- ") || then.startsWith("– ") || then.startsWith("| ")) then = then.substring(2);
                float off = Math.max(7.4f * dp, size * .58f);
                c.drawText(name.substring(0, cut).trim(), words(), y - off + mid, paint);
                c.drawText(short_(then, room), words(), y + off + mid, paint);
            }
            paint.setTextAlign(Paint.Align.CENTER);
        }

        /** Cut with dots where it is too long. */
        private String short_(String words, float room) {
            if (paint.measureText(words) <= room) return words;
            int n = words.length();
            while (n > 1 && paint.measureText(words.substring(0, n).trim() + "…") > room) n--;
            return words.substring(0, n).trim() + "…";
        }

        /** Where something can be added: dotted, a thin cross, and what belongs there. */
        private void place(Canvas c) {
            at.set(dp, dp, getWidth() - dp, getHeight() - dp);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(isPressed() ? 0xFF5238C4 : 0xB3080512);
            c.drawRoundRect(at, 10 * dp, 10 * dp, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.2f * dp);
            paint.setColor(0xCCB9A6FF);
            paint.setPathEffect(new DashPathEffect(new float[]{2 * dp, 3 * dp}, 0));
            c.drawRoundRect(at, 10 * dp, 10 * dp, paint);
            paint.setPathEffect(null);
            boolean says = !invites.isEmpty();
            float x = says ? 23 * dp : getWidth() / 2f, y = getHeight() / 2f - (says ? 0 : 7 * dp), arm = 7 * dp;
            paint.setStrokeWidth(1.3f * dp);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(PortalSkin.INK);
            c.drawLine(x - arm, y, x + arm, y, paint);
            c.drawLine(x, y - arm, x, y + arm, paint);
            paint.setStyle(Paint.Style.FILL);
            if (says) {
                paint.setTextAlign(Paint.Align.LEFT);
                paint.setTextSize(like(14, 19));
                c.drawText(invites, 39 * dp, y - (paint.ascent() + paint.descent()) / 2, paint);
                paint.setTextAlign(Paint.Align.CENTER);
            } else {
                text(c, key.sub, x, getHeight() / 2f + 11 * dp, sub(), PortalSkin.DIM);
            }
        }

        /** A keyboard, drawn: the letter for it looks different on each phone. */
        private void keyboard(Canvas c, float x, float y) {
            paint.setColor(PortalSkin.INK);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f * dp);
            c.drawRoundRect(x - 12 * dp, y - 8 * dp, x + 12 * dp, y + 8 * dp, 3 * dp, 3 * dp, paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i = -2; i <= 2; i++) {
                c.drawCircle(x + i * 4 * dp, y - 3.5f * dp, 1.1f * dp, paint);
                c.drawCircle(x + i * 4 * dp, y, 1.1f * dp, paint);
            }
            c.drawRoundRect(x - 5 * dp, y + 3 * dp, x + 5 * dp, y + 4.8f * dp, dp, dp, paint);
        }

        /** Smaller where it must be to fit, and cut with dots only when that would be too small to read. */
        private void text(Canvas c, String words, float x, float middle, float size, int colour) {
            float room = getWidth() - 5 * dp;
            paint.setColor(colour);
            paint.setTextSize(size);
            float wide = paint.measureText(words);
            if (wide > room) paint.setTextSize(Math.max(Math.min(size, 9 * dp), size * room / wide));
            c.drawText(short_(words, room), x, middle - (paint.ascent() + paint.descent()) / 2, paint);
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
