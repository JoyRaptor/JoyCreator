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

        /** Whether the keyboard is out. */
        boolean writing();
    }

    /** Windows' own program for folders. */
    private static final String FILES = "explorer";
    private static final int TALL = 46, LABEL = 44, GAP = 4;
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
    private final PortalInk ink = new PortalInk();
    private final PortalOmniNames where;
    private final PortalKeySign typing;
    private final PortalGlow glow = new PortalGlow(this);
    private final Map<String, PortalProgramPic> icons = new HashMap<>();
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
        setPadding(dp(8), 0, dp(8), dp(8));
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

        right = new Cap(c, "enter");
        right.share(dp(16), dp(12), dp(14));               // no larger than the keys beside it
        right.setOnClickListener(v -> {
            right.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            glow.flash(right);
            keys.right();
        });
        int end = dp(PortalLook.of(c).part("enter").narrows() ? 62 : 56);
        LayoutParams r = new LayoutParams(end, dp(TALL));
        r.setMarginStart(dp(12));                  // on its own, not the next key of the row
        line.addView(right, r);
        names = new Label(c);
        names.setGravity(Gravity.CENTER_VERTICAL);
        where = new PortalOmniNames(c, ink, new PortalOmniNames.Out() {
            @Override public void go(int steps) {
                List<PortalKeys.Page> ring = ring();
                keys.go(steps == 0 ? PortalKeys.Page.KEYS
                        : ring.get(Math.floorMod(ring.indexOf(keys.page()) + steps, ring.size())));
            }

            @Override public void held() {
                host.pick();
            }
        });
        typing = new PortalKeySign(c, ink);
        // First it brings the keyboard; where typing goes only matters once that is out.
        typing.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            glow.flash(v);
            if (host.writing()) {
                keys.direct(!keys.direct());
                host.keep();
            } else {
                host.keyboard(true);
            }
            postDelayed(this::label, 600);           // it says what a touch does next
            toast(c.getString(keys.direct() ? R.string.portal_omni_direct_told : R.string.portal_omni_box_told));
        });
        names.addView(where, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        names.addView(typing, new LayoutParams(end, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(names, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(LABEL)));
        addView(line, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(TALL)));
        away = new Away(c, ink);
        away.setOnClickListener(v -> host.keyboard(false));
        show();
    }

    @Override public void setLayoutParams(ViewGroup.LayoutParams p) {
        super.setLayoutParams(p);
        arrow();
    }

    /**
     * An arrow at the outer end puts away what is out, as a swipe down does: the keyboard, or the bar itself where it is short and
     * lies over the picture. With neither there is none.
     */
    private void arrow() {
        ViewGroup.LayoutParams p = getLayoutParams();
        if (p == null) return;
        boolean corner = p.width != ViewGroup.LayoutParams.MATCH_PARENT;
        boolean end = p instanceof FrameLayout.LayoutParams
                && (((FrameLayout.LayoutParams) p).gravity & Gravity.END) == Gravity.END;
        int at = names.indexOfChild(away), goal = !corner && !host.writing() ? -1 : end ? names.getChildCount() - (at < 0 ? 0 : 1) : 0;
        away.setContentDescription(getContext().getString(host.writing() ? R.string.portal_omni_unwrite : R.string.portal_omni_away));
        if (at == goal) return;
        if (at >= 0) names.removeView(away);
        if (goal >= 0) names.addView(away, goal, new LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private int dp(int n) {
        return PortalSkin.dp(getContext(), n);
    }

    // ---------------------------------------------------------------- what lies behind, and light over it

    /** The computer's picture, very small, and where it lies in the window. Null when none of it is under the bar. */
    void behind(@Nullable Bitmap small, @Nullable RectF at) {
        if (small == null || at == null) {
            ink.behind(null, 0, 0, 0, 0, 0, 0);
        } else {
            int w = small.getWidth(), h = small.getHeight();
            int[] all = new int[w * h];
            small.getPixels(all, 0, w, 0, 0, w, h);
            ink.behind(all, w, h, at.left, at.top, at.width(), at.height());
        }
        over(small != null && at != null);
        again();
    }

    /** The bar or the picture moved: the names and signs go with it at once and do not wait for the next look. */
    void slid(RectF at) {
        ink.slid(at.left, at.top, at.width(), at.height());
        again();
    }

    private boolean over;

    /** Over the computer's picture the keys have a dark body, whatever he set: names on a white page could not be read. */
    private void over(boolean on) {
        over = on;
        for (LinearLayout l : new LinearLayout[]{pinned, row}) {
            for (int i = 0; i < l.getChildCount(); i++) ((Cap) l.getChildAt(i)).over(on);
        }
        right.over(on);
        back.over(on);
    }

    private void again() {
        where.invalidate();
        typing.invalidate();
        away.invalidate();
    }

    /** The other rows' names in pink. */
    void pinkNames(boolean on) {
        where.pink(on);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        glow.attached();
    }

    @Override protected void onDetachedFromWindow() {
        glow.detached();
        super.onDetachedFromWindow();
    }

    /** The Studio's own message, with a small Joybot at his keyboard (another one for each way of typing), just over the bar and the keyboard. */
    private void toast(String words) {
        com.fadcam.ui.dialogkit.JoyToast.makeText(getContext(), words, com.fadcam.ui.dialogkit.JoyToast.LENGTH_SHORT)
                .kind(keys.direct() ? com.fadcam.ui.dialogkit.JoyBanner.Kind.WORDS : com.fadcam.ui.dialogkit.JoyBanner.Kind.TYPING)
                .lift(getHeight() / getResources().getDisplayMetrics().density - 16).show();
    }

    /** An arrow down, with the words' dark edge. */
    static final class Away extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final PortalInk ink;
        private final PortalInk.Tone tone = new PortalInk.Tone();
        private final int[] at = new int[2];

        Away(Context c, PortalInk ink) {
            super(c);
            this.ink = ink;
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
            getLocationInWindow(at);
            ink.judge(tone, at[0] + x, at[1] + y, 16 * dp, 12 * dp);
            if (tone.ease(PortalOmniNames.still(getContext()) ? 1 : .22f)) postInvalidateOnAnimation();
            float edge = Math.max(tone.rim, .55f * (1 - tone.dark));
            if (edge > .02f) {
                paint.setColor(0xFF0B0816);
                paint.setAlpha(Math.round(255 * edge));
                paint.setStrokeWidth(6 * dp);
                c.drawPath(path, paint);
            }
            paint.setColor(isPressed() ? PortalLook.tones()[0] : PortalInk.mix(0xFFFFFFFF, 0xFF121214, tone.dark));
            paint.setStrokeWidth(2.8f * dp);
            c.drawPath(path, paint);
        }
    }

    // ---------------------------------------------------------------- showing

    void icon(String app, Bitmap picture) {
        PortalProgramPic made = FILES.equals(app) ? null : PortalProgramPic.of(picture);
        if (made == null) return;
        icons.put(app, made);
        show();
    }

    /** The computer's own colours, for its folders. */
    void colours(int[] stops) {
        icons.put(FILES, PortalProgramPic.folder(stops));
        show();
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
        main.postDelayed(forget, 2000);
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

        end(right);

        PortalKeys.Row r = keys.row(now);
        String place = keys.page() + "|" + keys.busy() + "|" + r.pinned.size() + "|" + keys.profile();
        fill(pinned, r.pinned);
        fill(row, r.keys);
        size();
        if (!place.equals(shown)) scroller.home();
        shown = place;
        label();
        box.follow();
        if (also != null) also.run();
        if (keys.busy() || keys.page() == PortalKeys.Page.APP || keys.page() == PortalKeys.Page.PC) {
            main.removeCallbacks(settle);
            main.postDelayed(settle, PortalKeys.SURE_MS + 50);
        }
    }

    /** Enter, or what stands in its place while keys are held. */
    void end(Cap cap) {
        boolean esc = keys.escape(), lets = esc && (keys.armed() || keys.busy());
        cap.set(new PortalKeys.Key(PortalKeys.Do.KEY, getContext().getString(esc ? R.string.portal_omni_esc
                : R.string.portal_omni_enter), lets ? getContext().getString(R.string.portal_omni_let_go) : "", ""), null);
        cap.wears(lets ? Cap.LETS : esc ? Cap.PLAIN : keys.showsDraft() ? Cap.SENDS : Cap.ENTER);
    }

    /** Beside the picture the same keys stand in columns ({@link PortalKeyPanel}): told whenever they are drawn anew. */
    @Nullable Runnable also;

    void dress(Cap cap, PortalKeys.Key key) {
        cap.set(called(key), icons.get(key.icon));
    }

    String page() {
        return title(keys.page());
    }

    /** Which row this is, and of how many. */
    int[] where() {
        List<PortalKeys.Page> ring = ring();
        return new int[]{Math.max(0, ring.indexOf(keys.page())), ring.size()};
    }

    /** Another row, as a swipe does. */
    void step(int by) {
        List<PortalKeys.Page> ring = ring();
        keys.go(ring.get(Math.floorMod(ring.indexOf(keys.page()) + by, ring.size())));
    }

    void whose() {
        host.pick();
    }

    void pressed(PortalKeys.Key key) {
        PortalKeys.Do rest = keys.press(key, SystemClock.uptimeMillis());
        if (rest == PortalKeys.Do.ADD_KEY) host.addKey();
        else if (rest == PortalKeys.Do.ADD_FAVORITE) host.addFavorite();
    }

    void more(PortalKeys.Key key) {
        host.more(key);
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
                cap.over(over);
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
        // Names as long as there is room for all. Then only the pictures, as Windows does, but for two of a kind.
        int names = (n - 1) * dp(GAP) + add;
        for (int i = 0; i < n; i++) {
            Cap cap = (Cap) row.getChildAt(i);
            if (!cap.key.icon.isEmpty()) names += cap.named();
        }
        for (int i = 0; i < n; i++) {
            Cap cap = (Cap) row.getChildAt(i);
            boolean twice = false;
            for (int j = 0; j < n; j++) twice |= j != i && ((Cap) row.getChildAt(j)).key.icon.equals(cap.key.icon);
            cap.bare(!cap.key.icon.isEmpty() && names > left && !twice && icons.get(cap.key.icon) != null);
        }
        int all = 0;
        int[] w = new int[n];
        for (int i = 0; i < n; i++) {
            Cap cap = (Cap) row.getChildAt(i);
            w[i] = cap.bare ? six : add > 0 && i == n - 1 ? add
                    : !cap.key.icon.isEmpty() ? names > left ? cap.named() : Math.max(cap.named(), Math.min(each, dp(132)))
                    : fixed > 0 ? Math.max(each, Math.min(dp(84), cap.meant())) : each;
        }
        if (fixed > 0) peek(w, left, 0);
        else if (n > 0 && !((Cap) row.getChildAt(0)).key.icon.isEmpty()) peek(w, left, dp(7));
        for (int i = 0; i < n; i++) {
            wide(row.getChildAt(i), w[i]);
            all += w[i] + dp(GAP);
        }
        even(pinned, row);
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
            if (k.icon.isEmpty() && !k.sub.isEmpty() && Cap.act(k).isEmpty()) return true;
        }
        return false;
    }

    /** All in a row have words of one size: as large as the longest lets them, but none gets tiny for one long word. */
    private static void even(LinearLayout... all) {
        float[] most = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        for (LinearLayout l : all) {
            for (int i = 0; i < l.getChildCount(); i++) {
                Cap cap = (Cap) l.getChildAt(i);
                for (int part = 0; part < 3; part++) most[part] = Math.min(most[part], cap.fits(part, cap.getLayoutParams().width));
            }
        }
        // One word beside keys of two: not much larger than theirs.
        if (most[Cap.PAIR] < Float.MAX_VALUE) most[Cap.NAME] = Math.min(most[Cap.NAME], most[Cap.PAIR] * 1.12f);
        for (LinearLayout l : all) {
            for (int i = 0; i < l.getChildCount(); i++) ((Cap) l.getChildAt(i)).share(most[Cap.NAME], most[Cap.SMALL], most[Cap.PAIR]);
        }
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
            setSystemGestureExclusionRects(List.of(new Rect(0, dp(LABEL), r - l, b - t)));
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

    /** The rows a swipe goes through: with one window open there is no Taskbar. */
    private List<PortalKeys.Page> ring() {
        List<PortalKeys.Page> all = new java.util.ArrayList<>(List.of(PortalKeys.Page.values()));
        if (keys.windows().size() <= 1 && keys.page() != PortalKeys.Page.TASKBAR) all.remove(PortalKeys.Page.TASKBAR);
        return all;
    }

    private void label() {
        boolean busy = keys.busy();
        List<PortalKeys.Page> ring = ring();
        String[] all = new String[ring.size()];
        for (int i = 0; i < all.length; i++) all[i] = title(ring.get(i));
        String hint = keys.hint();
        where.set(all, ring.indexOf(keys.page()), !told.isEmpty() ? told : !busy ? ""
                : hint.isEmpty() ? getContext().getString(R.string.portal_omni_more) : hint);
        arrow();
        typing.live(keys.direct());
        typing.setContentDescription(getContext().getString(!host.writing() ? R.string.portal_omni_write
                : keys.direct() ? R.string.portal_omni_direct_say : R.string.portal_omni_box_say));
    }

    // ---------------------------------------------------------------- pressing

    private void press(Cap cap) {
        cap.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        glow.flash(cap);
        pressed(cap.key);
    }

    /** Held: a window tells its name, any other key opens what can be done with it. */
    private void held(Cap cap) {
        PortalKeys.Key k = cap.key;
        cap.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (k.what == PortalKeys.Do.WINDOW) tell(k.sub);
        else host.more(k);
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
                        glow.behind(under);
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
                spent = cap.key.what != PortalKeys.Do.ADD_KEY && cap.key.what != PortalKeys.Do.ADD_FAVORITE;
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
        glow.touch(e, right);
        boolean taken = super.dispatchTouchEvent(e);
        where.wake();                       // after the touch: one on the dots only brings the names
        return taken;
    }

    private float lastRawX, lastRawY;

    /** A swipe straight up brings the keyboard, straight down puts it away. */
    private boolean upDown() {
        float dx = lastRawX - swipeX, dy = lastRawY - swipeY;
        if (Math.abs(dy) < dp(32) || Math.abs(dy) < 1.5 * Math.abs(dx)) return false;
        host.keyboard(dy < 0);
        return true;
    }

    /** The line of names: a swipe on it always changes the row, straight up or down is the keyboard's. A tap is for what it lands on. */
    private final class Label extends LinearLayout {
        private float x0, y0;

        Label(Context c) {
            super(c);
            setClickable(true);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                x0 = e.getX();
                y0 = e.getY();
            }
            return e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.hypot(e.getX() - x0, e.getY() - y0) > dp(10);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = e.getX() - x0;
                if (!upDown() && Math.abs(dx) >= dp(40)) keys.swipe(dx > 0, reversed);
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
        /** Names that are drawn: a phone's own three signs. */
        static final String BACK = "◁", HOME = "○", RECENT = "▢";
        private static final int AMBER = 0xFFFFC94D, ON_PINK = 0xFF14060D;
        private static final Map<String, String> SPOKEN = Map.of("←", "Left", "→", "Right", "↑", "Up", "↓", "Down",
                "⌫", "Backspace", "+", "Add", "Del", "Delete");
        PortalKeys.Key key;
        /** Beside the cross of an empty place: what belongs there. */
        String invites = "";
        private PortalProgramPic icon;
        /** Its picture alone, without the name. */
        boolean bare;
        private boolean roomy;
        /** No body and no outline: the word stands on the wall, and light comes up behind it (the owner's pick, 2027-01-02). */
        private boolean quiet;
        private int wears = PLAIN;
        private float mostName = Float.MAX_VALUE, mostSub = Float.MAX_VALUE, mostPair = Float.MAX_VALUE;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF at = new RectF(), face = new RectF();
        private final Path sign = new Path();
        private final float dp, sp;
        private final PortalLook look;
        private final boolean still;
        private boolean over;
        private float hot;
        private long seen;

        Cap(Context c) {
            this(c, "row");
        }

        /** @param part whose look it wears, see {@link PortalLook#part}. */
        Cap(Context c, String part) {
            super(c);
            dp = getResources().getDisplayMetrics().density;
            sp = getResources().getDisplayMetrics().scaledDensity;
            setFocusable(false);
            look = PortalLook.of(c).part(part);
            look.letters(c, paint);
            still = PortalOmniNames.still(c);
            paint.setTextAlign(Paint.Align.CENTER);
        }

        void over(boolean on) {
            if (over == on) return;
            over = on;
            invalidate();
        }

        /** It counted: it glows a moment longer, unless he chose that light just fades. */
        void flash() {
            if (still || look.letgo.equals("fade")) return;
            hot = 1;
            seen = SystemClock.uptimeMillis();
            invalidate();
        }

        /** How lit it is by the finger: quickly there and softly gone, as on the pages. */
        private float hot() {
            long now = SystemClock.uptimeMillis();
            float to = isPressed() ? 1 : 0;
            hot += (to - hot) * (still ? 1 : 1 - (float) Math.exp(-Math.min(50, seen == 0 ? 16 : now - seen) / (to > hot ? 45f : 150f)));
            seen = now;
            if (Math.abs(to - hot) < .01f) {
                hot = to;
                seen = 0;
            } else {
                postInvalidateOnAnimation();
            }
            return hot;
        }

        void set(PortalKeys.Key k, @Nullable PortalProgramPic picture) {
            boolean same = key != null && key.label.equals(k.label) && key.sub.equals(k.sub) && key.lit == k.lit
                    && icon == picture && key.icon.equals(k.icon) && act(key).equals(act(k)) && jump(key).equals(jump(k));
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

        /** What it does in a player, when a sign says it; "" for all others and while it asks "Sure?". */
        static String act(PortalKeys.Key k) {
            return k.entry == null || SURE.equals(k.label) || !PortalPlayerSign.has(k.entry.act) ? "" : k.entry.act;
        }

        private static String jump(PortalKeys.Key k) {
            return k.entry == null || k.entry.jump == 0 ? "" : String.valueOf(k.entry.jump);
        }

        /** Its name is written on it: the bubble that HoverLabels hangs on every button would only say it again, in grey. */
        @Override public void setTooltipText(@Nullable CharSequence words) {
        }

        void bare(boolean on) {
            if (bare == on) return;
            bare = on;
            invalidate();
        }

        /** It has a whole row to itself: its name is a little larger, and smaller letters come before three dots. */
        void roomy(boolean on) {
            if (roomy == on) return;
            roomy = on;
            invalidate();
        }

        void quiet() {
            quiet = true;
            look.letters(getContext(), paint, "'wdth' 108, 'wght' 600");
        }

        /** The light behind a word, about as wide as the key. */
        private void light(Canvas c, float a) {
            if (a < .01f) return;
            int tone = PortalLook.tones()[0] & 0xFFFFFF;
            float half = Math.min(getWidth(), 76 * dp) / 2f + 9 * dp, tall = getHeight() / 2f + 7 * dp;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            paint.setShader(new android.graphics.RadialGradient(0, 0, half, new int[]{Math.round(128 * a) << 24 | tone, Math.round(108 * a) << 24 | tone,
                    Math.round(40 * a) << 24 | tone, tone}, new float[]{0, .35f, .7f, 1}, android.graphics.Shader.TileMode.CLAMP));
            c.save();
            c.translate(getWidth() / 2f, getHeight() / 2f);
            c.scale(1, tall / half);
            c.drawCircle(0, 0, half, paint);
            c.restore();
            paint.setShader(null);
        }

        /** Enter: its sign before the word, and a line of his colours under it. */
        private void quietEnter(Canvas c, float y, int ink) {
            float size = like(15.5f, 17), sign = 19 * dp, gap = 8 * dp, w = getWidth(), line = 50 * dp, foot = y + 17 * dp;
            paint.setTextSize(size);
            float all = sign + gap + Math.min(paint.measureText(key.label), w - sign - gap), x = (w - all) / 2;
            c.save();
            c.translate(x, y - sign / 2);
            c.scale(sign / 24, sign / 24);
            this.sign.reset();
            this.sign.moveTo(19, 5);
            this.sign.lineTo(19, 11);
            this.sign.quadTo(19, 13, 17, 13);
            this.sign.lineTo(5, 13);
            this.sign.moveTo(10, 8);
            this.sign.lineTo(5, 13);
            this.sign.lineTo(10, 18);
            stroke(c, ink, 2.1f);
            c.restore();
            paint.setColor(ink);
            paint.setTextAlign(Paint.Align.LEFT);
            c.drawText(key.label, x + sign + gap, y - (paint.ascent() + paint.descent()) / 2, paint);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(0xFF000000);
            paint.setShader(new android.graphics.LinearGradient(w / 2 - line, 0, w / 2 + line, 0, PortalLook.tones(), null, android.graphics.Shader.TileMode.CLAMP));
            for (int i = 3; i >= 0; i--) {              // softer and softer around it
                paint.setAlpha(i == 0 ? 255 : 26);
                float more = i * 2 * dp;
                c.drawRoundRect(w / 2 - line - more, foot - 1.3f * dp - more, w / 2 + line + more, foot + 1.3f * dp + more, 1.3f * dp + more, 1.3f * dp + more, paint);
            }
            paint.setShader(null);
            paint.setAlpha(255);
        }

        /** An arrow as thin as the other signs here, not the one of the letters. */
        private boolean arrow(Canvas c, float x, float y, int ink) {
            int turn = "→↓←↑".indexOf(key.label);
            if (turn < 0 || key.label.length() != 1) return false;
            c.save();
            c.translate(x, y);
            c.rotate(90 * turn);
            c.scale(20 * dp / 24, 20 * dp / 24);
            sign.reset();
            sign.moveTo(-8, 0);
            sign.lineTo(8, 0);
            sign.moveTo(2, -6);
            sign.lineTo(8, 0);
            sign.lineTo(2, 6);
            stroke(c, ink, 2.1f);
            c.restore();
            return true;
        }

        private void stroke(Canvas c, int ink, float wide) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(wide);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(ink);
            c.drawPath(sign, paint);
            paint.setStyle(Paint.Style.FILL);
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
            return key.what == PortalKeys.Do.ENTRY && !SURE.equals(key.label) && act(key).isEmpty() && pair(key.label, key.sub);
        }

        /** How wide an empty place is with its words. */
        int wants() {
            paint.setTextSize(like(14, 19));
            return Math.round(paint.measureText(invites) + 52 * dp);
        }

        /** The size of the letters at which this part of it just fits. No say in it: as large as can be. */
        float fits(int part, int wide) {
            if (!key.icon.isEmpty() || adds() || !act(key).isEmpty() || pair() != (part == PAIR)) return Float.MAX_VALUE;
            String words = part == SMALL ? under() : key.label;
            if (words.isEmpty() || part == NAME && words.length() == 1) return Float.MAX_VALUE;
            float size = part == SMALL ? sub() : part == PAIR ? both() : name();
            paint.setTextSize(size);
            float longest = part == PAIR ? Math.max(paint.measureText(key.label), paint.measureText(key.sub)) : paint.measureText(words);
            float off = part == PAIR ? Math.max(7.2f * dp, size * .58f) : part == SMALL ? low() : under().isEmpty() ? 0 : high();
            return Math.min(size, size * room(wide, off, size) / longest);
        }

        /** How wide it must be for the small word under its name to be read whole. */
        int meant() {
            String words = act(key).isEmpty() ? key.sub : PortalPlayerSign.word(act(key));
            if (words.isEmpty()) return 0;
            paint.setTextSize(least(9.5f));
            return Math.round(paint.measureText(words) + (look.narrows() ? 21 : 13) * dp);
        }

        /** Where the upper and the lower of two lines stand, from the middle: nearer to it where the key is narrow above and below. */
        private float high() {
            return (look.narrows() ? 8 : 7) * dp;
        }

        private float low() {
            return (look.narrows() ? 6.5f : 10) * dp;
        }

        /** The room for words of this size, so far from the middle. */
        private float room(float wide, float off, float size) {
            if (quiet) return wide - 2 * dp;
            float tall = getHeight() > 0 ? getHeight() : TALL * dp;
            return look.room(wide / dp - 2, tall / dp - 2, tall / dp / 2 - 1 + Math.abs(off) / dp, size * .72f / dp) * dp;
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
            return Math.min(size * sp, most * dp) * look.letters();
        }

        private float name() {
            boolean one = key.label.length() == 1;
            if (quiet && under().isEmpty() && !one) return like(16, 18);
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
            if (!act(key).isEmpty()) {
                player(c, act(key));
                return;
            }
            boolean program = !key.icon.isEmpty(), on = !program && key.lit != PortalKeys.OFF, front = program && key.lit != PortalKeys.OFF;
            float hot = hot();
            at.set(dp, dp, getWidth() - dp, getHeight() - dp);
            if (quiet) {
                darkInk = false;
                light(c, Math.max(hot, on ? 1 : front ? .5f : 0));
                letters(c);
                return;
            }
            // What is on, and Enter where it sends, is full of his colors; Enter by itself and what lets go of keys have a ring of them.
            if (on || wears == SENDS) {
                look.full(c, dp, at, on ? 1 : .8f);
                darkInk = on;
                look.button(c, dp, at, 1, 0, null);
            } else {
                darkInk = look.button(c, dp, at, Math.max(hot, front ? 1 : 0), over ? .84f : 0,
                        program && icon != null ? new int[]{front ? icon.topFront : icon.top, front ? icon.bottomFront : icon.bottom} : null);
                if (program) darkInk = false;
                if (wears == ENTER || wears == LETS) look.rim(c, dp, at, wears == ENTER ? 1 : .8f);
            }
            letters(c);
        }

        /** Its outline, in pixels from its own corner. */
        Path edge() {
            Path p = look.outline(1, 1, getWidth() / dp - 2, getHeight() / dp - 2);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(dp, dp);
            p.transform(m);
            return p;
        }

        /** Its letters are dark where its body is bright. */
        private boolean darkInk;

        /** What is written on it. The light under a finger draws this once more, over itself. */
        void letters(Canvas c) {
            if (key == null || adds() || !act(key).isEmpty()) return;
            boolean sure = SURE.equals(key.label), program = !key.icon.isEmpty(), on = !program && key.lit != PortalKeys.OFF;
            boolean locked = on && key.lit == PortalKeys.LOCKED;
            face.set(2 * dp, 2 * dp, getWidth() - 2 * dp, getHeight() - 2 * dp);
            paint.setStyle(Paint.Style.FILL);
            float x = getWidth() / 2f, y = face.centerY();
            int ink = sure ? AMBER : darkInk ? ON_PINK : PortalSkin.INK;
            if (program) {
                program(c);
            } else if (quiet && wears != PLAIN) {
                quietEnter(c, y - 2 * dp, ink);
            } else if (quiet && arrow(c, x, y, ink)) {
                if (!locked) return;
            } else if (wears == ENTER || wears == SENDS) {
                returns(c, x, y - (look.narrows() ? 9 : 8) * dp, ink);
                text(c, key.label, x, y + (look.narrows() ? 6.5f : 8.5f) * dp, like(13, 15), ink);
            } else if (key.label.equals("⌨")) {
                keys(c, x, y, ink);
            } else if (key.label.equals(BACK) || key.label.equals(HOME) || key.label.equals(RECENT)) {
                phone(c, x, y - 8 * dp, ink);
                text(c, key.sub, x, y + 9 * dp, like(12.5f, 14), ink);
            } else if (pair()) {
                float size = Math.min(both(), Math.max(mostPair, 10.5f * dp)), off = Math.max(7.2f * dp, size * .58f);
                text(c, key.label, x, y - off, size, ink);
                text(c, key.sub, x, y + off, size, ink);
            } else if (under().isEmpty()) {
                text(c, key.label, x, locked ? y - 2 * dp : y, even(), ink);
            } else {
                text(c, key.label, x, y - high(), even(), ink);
                text(c, under(), x, y + low(), Math.min(sub(), Math.max(mostSub, 9 * dp)),
                        darkInk || sure ? ink : PortalSkin.DIM);
            }
            if (locked) {
                paint.setColor(ink);
                if (quiet) face.bottom = y + 18 * dp;
                c.drawRoundRect(x - 10 * dp, face.bottom - 6 * dp, x + 10 * dp, face.bottom - 3.4f * dp, 2 * dp, 2 * dp, paint);
            }
        }

        /** Back to the keys: three of them. Not the computer with its keyboard, that one says where typing goes. */
        private void keys(Canvas c, float x, float y, int ink) {
            paint.setColor(ink);
            for (int i = -1; i <= 1; i++)
                c.drawRoundRect(x + (i * 10 - 4) * dp, y - 4.5f * dp, x + (i * 10 + 4) * dp, y + 4.5f * dp, 2.4f * dp, 2.4f * dp, paint);
        }

        /** A key of a player: as every other key, with its sign; Play is the one that glows. */
        private void player(Canvas c, String act) {
            boolean play = act.equals("play");
            float hot = hot();
            at.set(dp, dp, getWidth() - dp, getHeight() - dp);
            if (quiet) light(c, hot);
            else if (play) look.full(c, dp, at, .8f + .2f * hot);
            boolean dark = !quiet && look.button(c, dp, at, play ? 1 : hot, over ? .84f : 0, null) && !play;
            paint.setStyle(Paint.Style.FILL);
            String word = PortalPlayerSign.word(act);
            float x = at.centerX(), y = at.centerY(), side = Math.min(getWidth() * .62f, (word.isEmpty() ? play ? 28 : 27 : 22) * dp);
            PortalPlayerSign.draw(c, paint, act, jump(key), x, word.isEmpty() ? y : y - 7 * dp, side, dark ? ON_PINK : play ? 0xFFFFFFFF : PortalSkin.INK);
            if (!word.isEmpty()) text(c, word, x, y + 12.5f * dp, Math.min(sub(), 10.5f * dp), dark ? ON_PINK : PortalSkin.DIM);
        }

        /** A phone's own sign for Back, Home or Recent. */
        private void phone(Canvas c, float x, float y, int ink) {
            sign.reset();
            if (key.label.equals(BACK)) {
                sign.moveTo(x + 4 * dp, y - 5.500f * dp);
                sign.lineTo(x - 5.500f * dp, y);
                sign.lineTo(x + 4 * dp, y + 5.500f * dp);
                sign.close();
            } else if (key.label.equals(HOME)) {
                sign.addCircle(x, y, 5.800f * dp, Path.Direction.CW);
            } else {
                sign.addRoundRect(x - 5.200f * dp, y - 5.200f * dp, x + 5.200f * dp, y + 5.200f * dp, 2 * dp, 2 * dp, Path.Direction.CW);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.900f * dp);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(ink);
            c.drawPath(sign, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** The return key's sign. */
        private void returns(Canvas c, float x, float y, int ink) {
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
            paint.setColor(ink);
            c.drawPath(sign, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        /** The letters of a program's or window's name. */
        private float called() {
            return like(12.5f, 13.5f);
        }

        /** Beside the icon: from here on there are words. */
        private float words() {
            return 43 * dp;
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

        /** A program or a window: its icon, and beside it, unless it stands alone, its name, on two lines where one is too short. */
        private void program(Canvas c) {
            float side = 30 * dp, y = face.centerY(), left = bare ? (getWidth() - side) / 2 : 7 * dp;
            at.set(left, y - side / 2, left + side, y + side / 2);
            if (icon != null) {
                paint.setColor(0xFF000000);              // whole: a picture takes the paint's see-through too
                c.drawBitmap(icon.bitmap, null, at, paint);
            } else {
                at.inset(2 * dp, 2 * dp);
                paint.setColor(0xFF574A8C);
                c.drawRoundRect(at, 7 * dp, 7 * dp, paint);
                text(c, key.sub.isEmpty() ? "?" : key.sub.substring(0, 1), at.centerX(), y, like(14, 16), PortalSkin.INK);
            }
            if (bare) return;
            String name = key.sub.trim();
            float room = getWidth() - words() - (roomy ? 11 : 5) * dp, size = roomy ? like(13.5f, 14.5f) : called(), small = roomy ? .76f : .86f;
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
            float hot = hot();
            if (quiet) light(c, hot);
            else if (hot > 0) look.full(c, dp, at, .5f * hot);
            c.save();
            c.scale(dp, dp);
            Path edge = look.outline(at.left / dp, at.top / dp, at.width() / dp, at.height() / dp);
            if (over && !quiet) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xD6080512);
                c.drawPath(edge, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.2f);
            paint.setColor(0xCCD6D1FF);
            paint.setPathEffect(new DashPathEffect(new float[]{2, 3}, 0));
            if (!quiet) c.drawPath(edge, paint);
            paint.setPathEffect(null);
            c.restore();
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

        /** Smaller where it must be to fit, then narrower, and cut with dots only when that would be too small to read. */
        private void text(Canvas c, String words, float x, float middle, float size, int colour) {
            float room = room(getWidth(), middle - getHeight() / 2f, size);
            paint.setColor(colour);
            paint.setTextSize(size);
            float wide = paint.measureText(words);
            if (wide > room) paint.setTextSize(Math.max(Math.min(size, 9 * dp), size * room / wide));
            wide = paint.measureText(words);
            if (wide > room) paint.setTextScaleX(Math.max(.78f, room / wide * .99f));      // narrower letters before a word is cut
            c.drawText(short_(words, room), x, middle - (paint.ascent() + paint.descent()) / 2, paint);
            paint.setTextScaleX(1);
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

        /** Back puts the keyboard away, also one that floats: that one is never told of when it goes. */
        @Override public boolean onKeyPreIme(int code, KeyEvent e) {
            if (code != KeyEvent.KEYCODE_BACK || !host.writing()) return super.onKeyPreIme(code, e);
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) host.keyboard(false);
            return true;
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
