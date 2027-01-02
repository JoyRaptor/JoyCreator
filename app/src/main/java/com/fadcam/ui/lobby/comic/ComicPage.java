package com.fadcam.ui.lobby.comic;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.motion.Motion;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.List;

/**
 * The lobby as one page of slanted panels: every room is there at once. A panel carries on with the last thing made in its
 * room, its cut corner begins something new. Panels give way to the finger, and the page flies into the one that is let go.
 *
 * <p>Four layers lie at four depths ({@link ComicDepth}): the pictures furthest back, the graffiti wall, the windows with
 * their corners, and the names. They shift with how the phone is turned, or with the mouse.</p>
 *
 * <p>The page draws itself. Over each panel and corner lies an unseen view for the screen reader, the keyboard and the hover
 * label; touches go to the page.</p>
 */
@SuppressLint("ViewConstructor")
public final class ComicPage extends FrameLayout {

    public interface Host {
        void open(@NonNull String key, boolean fresh);

        /** A finger rests on a room. False: nothing to offer. */
        boolean hold(@NonNull String key, boolean corner);

        /** Two fingers rest on the page. */
        void tune();

        /** A question stands over the page (what shall the new film begin with?): it stays in the room it flew into. */
        boolean asking();

        /** How far the page has flown into a room, 0..1. */
        void away(float e);
    }

    private static final int INK = 0xFFFFFFFF, INK_SUB = 0xEBFFFFFF, INK_WHEN = 0x9EFFFFFF, DARK = 0xFF07070B;
    private static final float GO_S = .30f, BACK_S = .36f;

    private final Host host;
    /** Pixels in one unit of the page: a dp, or more where the screen has room for more of them. */
    private float d;
    private final List<ComicRoom> rooms = new ArrayList<>();
    private ComicLayout.Panel[] at = new ComicLayout.Panel[0];
    private float[] names = new float[0], lit = new float[0], speed = new float[0];
    private final ComicDepth depth;
    private final ComicTilt tilt;

    private int top;
    private boolean front, leftHand;
    /** Under the finger, the mouse or the keyboard: a panel's number, 100 more for its corner; -1 for none. */
    private int touched = -1;
    private float eyeX, eyeY, wantX, wantY;
    private boolean mouse;
    private long before;

    // flying in and out
    private int into = -1;
    private float gone, pace = 1, near = 1;
    private boolean leaving, left;

    /** The big panel's moving picture, which the lobby plays ({@code LobbyHeroMotion}). */
    @Nullable private View reel;
    @Nullable private ImageView reelArt;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), shade = new Paint(Paint.ANTI_ALIAS_FLAG),
            flat = new Paint(Paint.ANTI_ALIAS_FLAG), wall = new Paint(Paint.FILTER_BITMAP_FLAG), haze = new Paint();
    private final TextPaint name = new TextPaint(Paint.ANTI_ALIAS_FLAG), small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Matrix matrix = new Matrix(), behind = new Matrix();
    /** A step back from the corner, which stays the brightest thing in its panel. */
    private static final android.graphics.ColorFilter BEHIND = new android.graphics.LightingColorFilter(0xFFB4B4B4, 0);
    private Shader hazeTop, hazeFoot;
    private final Typeface plain, strong;
    private final List<View> spots = new ArrayList<>();

    /** A picture, ready to draw. */
    private static final class Art {
        Bitmap of;
        BitmapShader shader;
        /** Dark lines on clear paper: the room's own colours stand behind them. */
        boolean lit;
        LinearGradient corner, dusk;
        android.graphics.ColorFilter tone;
        boolean still;
        /** Its paint has run, and lies as it will stay; until then since when it runs, and how much of the way. */
        boolean dry;
        long began;
        float run;
        int from, to;
        Bitmap who;
        BitmapShader whoShader;
        int whoOf, signOf;
        /** Which picture of several it shows (null: the first), and the one that comes over it: 0..1 of the way. */
        ComicRoom.Slide slide, nextSlide;
        Bitmap next;
        BitmapShader nextShader;
        float turn;
        android.graphics.drawable.Drawable sign;
    }

    private Art[] arts = new Art[0];

    public ComicPage(@NonNull Context c, @NonNull Host host) {
        super(c);
        this.host = host;
        d = getResources().getDisplayMetrics().density;
        depth = ComicDepth.read(c);
        // drawn in the page's own unit and then scaled: widths rounded to a whole unit would space the letters unevenly
        name.setFlags(name.getFlags() | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
        small.setFlags(small.getFlags() | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
        name.setTypeface(Type.display(c, Type.BLACK));
        plain = Type.display(c, Type.MEDIUM);
        strong = Type.display(c, Type.BOLD);
        small.setTypeface(plain);
        setWillNotDraw(false);
        setClipChildren(false);
        setId(R.id.lobby_comic);
        Bitmap print = BitmapFactory.decodeResource(getResources(), R.drawable.studio_backdrop_graffiti, still());
        if (print != null) {
            BitmapShader s = new BitmapShader(print, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
            matrix.setScale(520f / print.getWidth(), 520f / print.getWidth());
            s.setLocalMatrix(matrix);
            wall.setShader(s);
            wall.setColorFilter(new LightingColorFilter(0xFFC4C4D0, 0));
            wall.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        }
        tilt = new ComicTilt(this, (x, y) -> {
            if (mouse) return;
            wantX = x;
            wantY = y;
            // a hand is never still: less than a pixel's worth of it draws nothing
            if (Math.abs(x - eyeX) > .014f || Math.abs(y - eyeY) > .014f) postInvalidateOnAnimation();
        });
        tuned();
    }

    /** With see-through parts. */
    private static BitmapFactory.Options cut() {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        return o;
    }

    private static BitmapFactory.Options still() {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        return o;
    }

    @NonNull ComicDepth depth() { return depth; }

    /** The depths were changed. */
    void tuned() {
        tilt.eye.reach = depth.reach;
        tilt.eye.rest = depth.rest;
        invalidate();
    }

    /** What stands above the page (the logo and its buttons), in px. */
    public void setHead(int px) {
        if (top == px) return;
        top = px;
        place();
        post(this::requestLayout);                         // asked for in the middle of a layout, it would be lost
    }

    /** The view that plays the big panel's picture, and the picture in it. It is moved in here. */
    public void setReel(@NonNull View v, @NonNull ImageView art) {
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
        reel = v;
        reelArt = art;
        v.setMinimumHeight(0);
        v.setClickable(false);
        v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        addView(v, 0, new LayoutParams(1, 1));
    }

    /** The rooms in the order they stand, the big one first. */
    public void setRooms(@NonNull List<ComicRoom> next) {
        boolean same = next.size() == rooms.size();
        for (int i = 0; same && i < next.size(); i++) same = next.get(i).key.equals(rooms.get(i).key);
        String in = into >= 0 && into % 100 < rooms.size() ? rooms.get(into % 100).key : null;
        rooms.clear();
        rooms.addAll(next);
        int n = rooms.size();
        if (!same) {
            names = new float[n];
            lit = new float[n];
            speed = new float[n];
            arts = new Art[n];
            name.setTextSize(100);
            for (int i = 0; i < n; i++) names[i] = name.measureText(caps(rooms.get(i))) / 100f;
            touched = -1;
            int now = -1;                                  // the room they are in may stand elsewhere by now: fly back to there
            for (int i = 0; i < n; i++) if (rooms.get(i).key.equals(in)) now = i;
            into = now < 0 ? -1 : now + (into >= 100 ? 100 : 0);
            if (now < 0) gone = 0;
            place();
        }
        spotWords(!same);
        invalidate();
    }

    private static String caps(ComicRoom r) { return r.title.toUpperCase(java.util.Locale.getDefault()); }

    private float w() { return getWidth() / d; }

    private float h() { return getHeight() / d; }

    private void size() {
        float one = getResources().getDisplayMetrics().density;
        d = getWidth() == 0 ? one : one * ComicLayout.unit(getWidth() / one, (getHeight() - top) / one);
    }

    private void place() {
        size();
        if (getWidth() == 0 || rooms.isEmpty()) { at = new ComicLayout.Panel[0]; return; }
        float y = top / d + 2;
        boolean wide = ComicLayout.wide(w(), h() - y - 12);
        at = ComicLayout.place(w(), h() - y - 12, names, lit, leftHand, wide ? across : upright, wide ? null : share);
        for (ComicLayout.Panel p : at) down(p, y);
        for (int i = 0; i < at.length; i++) if (rooms.get(i).over != null) at[i].nameY += at[i].lower = line(at[i]) + 2;
    }

    @Nullable private int[] upright, across;
    @Nullable private float[] share;

    /** How many panels stand in each row, upright and sideways, and how tall the upright rows are against each other. */
    public void setRows(@NonNull int[] upright, @NonNull float[] share, @NonNull int[] across) {
        this.upright = upright;
        this.share = share;
        this.across = across;
        place();
    }

    /** How much light is on each panel, 0..1 and where that is going; none: all of them are lit. */
    @Nullable private float[] lamp, lampTo;

    /** The panels stand in the dark and are lit one after the other (-1: all dark, 99: all lit). The one named swells a little. */
    public void light(int upTo, boolean swell) {
        if (lamp == null || lamp.length != rooms.size()) { lamp = new float[rooms.size()]; lampTo = new float[rooms.size()]; }
        for (int i = 0; i < lampTo.length; i++) lampTo[i] = i <= upTo ? 1 : 0;
        touch(swell && upTo >= 0 && upTo < rooms.size() ? upTo : -1);
        before = 0;
        postInvalidateOnAnimation();
    }

    /** Where a panel stands, in px: left, top, width, height. Null before the page has been laid out. */
    @Nullable
    public float[] where(int i) {
        if (i < 0 || i >= at.length) return null;
        float[] b = ComicLayout.box(at[i].whole);
        for (int k = 0; k < 4; k++) b[k] *= d;
        return b;
    }

    private static void down(ComicLayout.Panel p, float y) {
        for (float[] q : new float[][]{p.poly, p.whole, p.corner}) for (int i = 1; i < q.length; i += 2) q[i] += y;
        p.markY += y;
        p.nameY += y;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        size();
        float gw = w / d, gh = h / d;
        hazeTop = new RadialGradient(gw * .78f, 0, Math.max(1, gw * 1.1f), 0xFF1B0F33, 0x001B0F33, Shader.TileMode.CLAMP);
        hazeFoot = new RadialGradient(0, gh, Math.max(1, gw), 0xFF0A1C33, 0x000A1C33, Shader.TileMode.CLAMP);
        place();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (at.length == 0) return;
        if (reel != null) {
            float[] q = at[0].box();
            float mx = spare(ComicDepth.PICTURE, much(q)), w = q[2] + 2 * mx, h = q[3] + 2 * mx;
            int pw = Math.round(w * d), ph = Math.round(h * d);
            reel.measure(MeasureSpec.makeMeasureSpec(pw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ph, MeasureSpec.EXACTLY));
            reel.layout(0, 0, pw, ph);
        }
        for (int i = 0; i < at.length && i * 2 + 1 < spots.size(); i++) {
            lay(spots.get(i * 2), ComicLayout.box(at[i].whole));
            lay(spots.get(i * 2 + 1), ComicLayout.box(at[i].corner));
        }
    }

    private void lay(View v, float[] q) {
        v.layout(Math.round(q[0] * d), Math.round(q[1] * d), Math.round((q[0] + q[2]) * d), Math.round((q[1] + q[3]) * d));
    }

    /** How much more of a picture there must be round its window, so that its edge never shows. */
    private float spare(int layer, float much) { return Math.abs(depth.depth[layer]) * much + Math.abs(depth.depth[ComicDepth.WINDOW]) + 1; }

    /** A small window shows less of what is behind it, so less of that passes by: as much of itself as in the big one. */
    private static float much(float[] box) { return Math.max(.42f, Math.min(1, (float) Math.sqrt(box[2] * box[3]) / 300)); }

    // ---- what the screen reader, the keyboard and the hover label meet -----------------------------------

    @SuppressLint("ViewConstructor")
    private final class Spot extends View {
        final int what;

        Spot(int what) {
            super(ComicPage.this.getContext());
            this.what = what;
            setClickable(true);
            setFocusable(true);
            if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false);
            setOnClickListener(v -> go(what));
            setOnLongClickListener(v -> host.hold(rooms.get(what % 100).key, what >= 100));      // held by key or by a screen reader
            setOnFocusChangeListener((v, has) -> {
                if (has && !isInTouchMode()) touch(what);
                else if (touched == what) touch(-1);
            });
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) { return false; }
    }

    /** A panel's words changed and nothing else. */
    public void said() {
        spotWords(false);
        invalidate();
    }

    /** How wide its line is, or the longer one of two. */
    private float wide(ComicRoom r) {
        float w = 0;
        for (String s : r.last.split("\n")) w = Math.max(w, small.measureText(s));
        return w;
    }

    private void spotWords(boolean anew) {
        if (anew) {
            for (View v : spots) removeView(v);
            spots.clear();
            for (int i = 0; i < rooms.size(); i++) for (int k = 0; k < 2; k++) {
                Spot s = new Spot(i + k * 100);
                spots.add(s);
                addView(s, new LayoutParams(1, 1));
            }
            requestLayout();
        }
        for (int i = 0; i < rooms.size(); i++) {
            ComicRoom r = rooms.get(i);
            String last = r.last.replace('\n', ' ');
            String open = r.over != null && r.aloud != null ? r.aloud : r.aloud != null ? getContext().getString(R.string.lobby_comic_enter, r.title, r.aloud) : r.own && r.when.isEmpty() ? getContext().getString(R.string.lobby_comic_carry_on, r.title, last)
                    : r.own ? getContext().getString(R.string.lobby_comic_carry, r.title, last, r.when)
                    : getContext().getString(R.string.lobby_comic_enter, r.title, last);
            String fresh = getContext().getString(R.string.lobby_comic_fresh, r.title, r.fresh);
            say(spots.get(i * 2), open);
            spots.get(i * 2 + 1).setVisibility(r.fresh.isEmpty() ? GONE : VISIBLE);
            say(spots.get(i * 2 + 1), fresh);
        }
    }

    private static void say(View v, String words) {
        if (words.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return;
        v.setContentDescription(words);
        TooltipCompat.setTooltipText(v, words);
    }

    // ---- fingers ---------------------------------------------------------------------------------------

    private float downX, downY;
    private long downAt;
    private boolean slid, held;
    private final Runnable rest = this::rested, two = this::bench;

    private void rested() {
        if (touched < 0 || slid || into >= 0 || rooms.size() <= touched % 100) return;
        if (host.hold(rooms.get(touched % 100).key, touched >= 100)) {
            held = true;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            touch(-1);
        }
    }

    private void bench() {
        held = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        touch(-1);
        host.tune();
    }

    private int hit(MotionEvent e) {
        int what = ComicLayout.hit(at, e.getX() / d, e.getY() / d);
        return what >= 100 && rooms.get(what - 100).fresh.isEmpty() ? what - 100 : what;      // a corner that is only a sign
    }

    private void touch(int what) {
        if (touched == what) return;
        touched = what;
        invalidate();
    }

    @SuppressLint("ClickableViewAccessibility")          // each panel and corner has a view of its own for that
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (into >= 0) return true;
                // A mouse: its wheel pressed is the depth bench, its right button a panel's own menu.
                if (e.isButtonPressed(MotionEvent.BUTTON_TERTIARY)) { held = true; bench(); return true; }
                int first = hit(e);
                if (first < 0) return false;
                downX = e.getX();
                downY = e.getY();
                downAt = e.getEventTime();
                slid = held = false;
                touch(first);
                if (e.isButtonPressed(MotionEvent.BUTTON_SECONDARY)) { rested(); held = true; return true; }
                postDelayed(rest, 620);
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(rest);
                removeCallbacks(two);
                if (e.getPointerCount() == 2 && !held) {
                    slid = true;
                    touch(-1);
                    held = true;                          // two fingers open nothing when they lift
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    postDelayed(two, 450);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (held || into >= 0) return true;
                float mx = Math.abs(e.getX() - downX), my = Math.abs(e.getY() - downY);
                if (!slid && Math.hypot(mx, my) > slop) {
                    slid = true;
                    removeCallbacks(rest);
                }
                if (!slid) return true;
                // A quick pull straight down is the search; a finger that goes sideways or rested first is choosing a panel.
                if (mx > slop || e.getEventTime() - downAt > 260) {
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    touch(hit(e));
                }
                return true;
            case MotionEvent.ACTION_UP:
                stopWaiting();
                int what = touched;
                if (held || into >= 0) return true;
                if (what < 0) return true;
                if (slid && hit(e) != what) { touch(-1); return true; }
                playSoundEffect(android.view.SoundEffectConstants.CLICK);
                go(what);
                return true;
            case MotionEvent.ACTION_CANCEL:
                stopWaiting();
                if (into < 0) touch(-1);
                return true;
            default:
                return true;
        }
    }

    private void stopWaiting() {
        removeCallbacks(rest);
        removeCallbacks(two);
    }

    @Override
    public boolean dispatchHoverEvent(MotionEvent e) {
        boolean byMouse = e.isFromSource(InputDevice.SOURCE_MOUSE) || e.isFromSource(InputDevice.SOURCE_STYLUS);
        if (byMouse && into < 0) {
            boolean out = e.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT;
            mouse = !out;
            wantX = out ? 0 : 2 * e.getX() / Math.max(1, getWidth()) - 1;
            wantY = out ? 0 : 2 * e.getY() / Math.max(1, getHeight()) - 1;
            touch(out ? -1 : hit(e));
            postInvalidateOnAnimation();
        }
        return super.dispatchHoverEvent(e) || byMouse;
    }

    // ---- in and out ------------------------------------------------------------------------------------

    private void go(int what) {
        if (into >= 0 || what % 100 >= rooms.size()) return;
        ComicRoom r = rooms.get(what % 100);
        if (Motion.reduced(getContext()) || what >= 100 && r.mark == ComicRoom.Mark.STOP) {     // stopped from here, and here they stay
            touch(-1);
            host.open(r.key, what >= 100);
            return;
        }
        pace = pace();
        into = what;
        touched = what;
        leaving = true;
        left = false;
        before = 0;
        postInvalidateOnAnimation();
    }

    /** The page is in front of the person, or not. In front again, it flies back out of the room they were in. */
    public void setFront(boolean now) {
        if (front == now) return;
        front = now;
        boolean calm = Motion.reduced(getContext());
        tilt.listen(now && !calm);
        setImportantForAccessibility(now ? IMPORTANT_FOR_ACCESSIBILITY_AUTO : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (now) {
            removeCallbacks(stayed);
            if (into >= 0) comeBack();
        } else if (into < 0) {
            touch(-1);
        }
        before = 0;
        flow(now);
        invalidate();
        removeCallbacks(turning);
        if (now) postDelayed(turning, STANDS);
    }

    private void comeBack() {
        leaving = false;
        left = false;
        touched = -1;
        before = 0;
        postInvalidateOnAnimation();
    }

    /** The room did not open (a question came instead, or nothing could be opened). */
    private final Runnable stayed = this::backIfNothing;

    private void backIfNothing() {
        if (front && left && !host.asking()) comeBack();
    }

    /** The question over the page is gone, with nothing opened. */
    public void answered() {
        removeCallbacks(stayed);
        postDelayed(stayed, 250);
    }

    @Override
    protected void onDetachedFromWindow() {
        tilt.listen(false);
        front = false;
        stopWaiting();
        removeCallbacks(stayed);
        removeCallbacks(turning);
        flow(false);
        super.onDetachedFromWindow();
    }

    // ---- moving ----------------------------------------------------------------------------------------

    /** How long movement lasts on this phone against what is usual (the system's own setting). */
    private float pace() {
        return Math.max(.1f, android.provider.Settings.Global.getFloat(getContext().getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1));
    }

    /** One step of everything that moves. True while something still does. */
    private boolean step() {
        long now = android.os.SystemClock.uptimeMillis();
        float real = before == 0 ? .016f : (now - before) / 1000f, dt = Math.min(.034f, real);
        before = now;
        boolean more = false, moved = false;
        boolean calm = Motion.reduced(getContext());
        for (int i = 0; i < lit.length; i++) {
            float to = touched >= 0 && touched % 100 == i ? 1 : 0;
            if (calm) { moved |= lit[i] != to; lit[i] = to; continue; }
            if (Math.abs(to - lit[i]) < .002f && Math.abs(speed[i]) < .01f) { moved |= lit[i] != to; lit[i] = to; speed[i] = 0; continue; }
            speed[i] += ((to - lit[i]) * 260 - speed[i] * 25) * dt;
            lit[i] = Math.max(-.08f, lit[i] + speed[i] * dt);
            moved = more = true;
        }
        if (moved) place();
        if (into >= 0 && !left) {
            gone = Math.max(0, Math.min(1, gone + Math.min(.1f, real) / pace * (leaving ? 1 / GO_S : -1 / BACK_S)));
            more = true;
            if (leaving && gone >= 1) {
                left = true;
                more = false;
                final int what = into;
                post(() -> {
                    if (what % 100 < rooms.size()) host.open(rooms.get(what % 100).key, what >= 100);
                    postDelayed(stayed, 900);
                });
            } else if (!leaving && gone <= 0) {
                into = -1;
            }
            host.away(ease(gone));
        }
        if (lamp != null) for (int i = 0; i < lamp.length; i++) if (lamp[i] != lampTo[i]) {
            float way = calm ? 1 : dt * 4.5f;
            lamp[i] = lampTo[i] > lamp[i] ? Math.min(lampTo[i], lamp[i] + way) : Math.max(lampTo[i], lamp[i] - way);
            more = true;
        }
        for (Art a : arts) if (a != null && a.began > 0 && !a.dry && !left) {      // the view goes down with the paint
            a.run = Math.min(1, (now - a.began) / (ComicFlow.MS * pace()));
            more = true;
        }
        for (Art a : arts) if (a != null && a.next != null && !left) {
            a.turn += Math.min(.05f, real) / TURN_S;
            if (a.turn >= 1) {
                a.of = a.next;
                a.shader = a.nextShader;
                a.slide = a.nextSlide;
                a.next = null;
            }
            more = true;
        }
        float k = 1 - (float) Math.exp(-dt * 11);
        if (Math.abs(wantX - eyeX) > .005f || Math.abs(wantY - eyeY) > .005f) {
            eyeX += (wantX - eyeX) * k;
            eyeY += (wantY - eyeY) * k;
            more = true;
        }
        return more;
    }

    private static float ease(float p) { return p * p * p * (p * (p * 6 - 15) + 10); }

    /** Stands still at one moment of the flying, seen from one side: for tests that look at it. */
    @androidx.annotation.VisibleForTesting
    void pose(int what, float flown, float x, float y) {
        into = touched = what;
        left = what >= 0;
        mouse = true;                                      // and the phone's own tilt is not asked
        leaving = false;
        gone = flown;
        wantX = eyeX = x;
        wantY = eyeY = y;
        for (int i = 0; i < lit.length; i++) { lit[i] = what >= 0 && what % 100 == i ? 1 : 0; speed[i] = 0; }
        place();
        invalidate();
    }

    /** Nobody is on the way into a room or out of one. */
    @androidx.annotation.VisibleForTesting
    boolean home() { return into < 0; }

    /** Where a corner's mark stands, in px: for tests that press it. */
    @androidx.annotation.VisibleForTesting
    float[] markOf(int i) { return new float[]{at[i].markX * d, at[i].markY * d}; }

    // ---- drawing ---------------------------------------------------------------------------------------

    @Override
    protected void dispatchDraw(@NonNull Canvas c) {
        boolean more = step();
        float w = w(), h = h(), e = ease(gone);
        int all = c.save();
        c.scale(d, d);
        c.drawColor(0xFF05050A);
        float zoom = 1 + (float) Math.log(1 + e * 6) * .2f;
        haze.setShader(hazeTop);
        c.drawRect(0, 0, w, h, haze);
        haze.setShader(hazeFoot);
        c.drawRect(0, 0, w, h, haze);
        if (wall.getShader() != null) {
            c.save();
            c.scale(zoom, zoom, w / 2, h / 2);
            c.translate(depth.x(ComicDepth.WALL, eyeX), depth.y(ComicDepth.WALL, eyeY));
            c.drawRect(-60, -60, w + 60, h + 60, wall);
            c.restore();
        }
        int at0 = into < 0 ? -1 : into % 100;
        near = 1;
        if (at0 >= 0 && at0 < at.length && e > 0) {
            float[] q = into >= 100 ? at[at0].corner : at[at0].whole, b = ComicLayout.box(q);
            float mx = b[0] + b[2] / 2, my = b[1] + b[3] / 2, k = Math.max(w / b[2], h / b[3]) * 4.2f;
            if (into >= 100) { mx = at[at0].markX; my = at[at0].markY; }
            else {                                         // to the one who is there, and the window wide enough to be out of sight
                float[] f = who(at[at0], rooms.get(at0), art(at0), b);
                if (f != null) {
                    mx += (Math.max(b[0] + b[2] * .3f, Math.min(b[0] + b[2] * .7f, f[3])) - mx) * .8f;
                    my += (Math.max(b[1] + b[3] * .3f, Math.min(b[1] + b[3] * .7f, f[4])) - my) * .8f;
                }
                k = 1.3f * Math.max(w / 2 / Math.min(mx - b[0], b[0] + b[2] - mx), h / 2 / Math.min(my - b[1], b[1] + b[3] - my));
            }
            float s = near = (float) Math.exp(Math.log(Math.max(1, k)) * e);
            c.translate(mx + (w / 2 - mx) * e, my + (h / 2 - my) * e);
            c.scale(s, s);
            c.translate(-mx, -my);
        }
        for (int i = 0; i < at.length; i++) {
            if (i == at0) continue;
            float[] b = ComicLayout.box(at[i].whole);      // flown past: not drawn, or a big page costs more the nearer it gets
            if (e > 0 && c.quickReject(b[0] - 30, b[1] - 30, b[0] + b[2] + 30, b[1] + b[3] + 30, Canvas.EdgeType.AA)) continue;
            panel(c, i, 0);
        }
        if (at0 >= 0 && at0 < at.length) {
            flat.setColor(Math.round(150 * e) << 24 | 0x040409);
            c.drawRect(-w, -h, 2 * w, 2 * h, flat);
            panel(c, at0, e);
        }
        c.restoreToCount(all);
        if (more) postInvalidateOnAnimation();
        else before = 0;
    }

    /** Where a photo lies in its window: {@code main} clear of the words and the corner. */
    private float[] scene(ComicLayout.Panel p, ComicRoom r, float[] b, float mx, Bitmap of, float[] main, @Nullable String says) {
        small.setTypeface(plain);
        small.setTextSize(line(p));
        float wide = says == null ? wide(r) : small.measureText(says);
        return ComicLayout.scene(p, b, mx, p.nameX + Math.max(p.nameWide, Math.min(p.words, wide)), says == null && twoLines(p, r.last) ? small.getTextSize() * 1.15f : 0, leftHand, of.getWidth(), of.getHeight(), main);
    }

    // ---- paint that runs, once each time somebody comes here -----------------------------------------------

    /** Another number: whoever still pours stops. */
    private volatile int pours;

    private void flow(boolean on) {
        int mine = ++pours;
        for (int i = 0; i < arts.length && i < rooms.size(); i++) {
            ComicRoom r = rooms.get(i);
            Art a = arts[i];
            if (a == null || r.wet == 0 || r.picture != null || r.standIn == 0) continue;
            a.dry = !on;
            a.began = 0;
            a.run = 0;
            a.still = false;                               // read again: wet when somebody comes, dry when they are away
        }
        if (on && !Motion.reduced(getContext())) postDelayed(() -> pour(mine), 400);
    }

    private void pour(int mine) {
        if (mine != pours) return;
        if (!shows() || arts.length < rooms.size()) { postDelayed(() -> pour(mine), 300); return; }
        for (int i = 0; i < rooms.size(); i++) {
            ComicRoom r = rooms.get(i);
            Art a = arts[i];
            if (a == null || !a.still || a.dry || r.wet == 0 || r.standIn == 0) continue;
            new Thread(() -> pour(mine, a, r.wet, r.standIn, r.ran), "comic-flow").start();
        }
    }

    private void pour(int mine, Art a, int wet, int dry, int ran) {
        ComicFlow f;
        try {
            f = ComicFlow.read(getResources(), wet, dry, ran);
            Bitmap[] sheet = f == null ? null : new Bitmap[]{f.sheet(), f.sheet(), f.sheet()};
            long began = android.os.SystemClock.uptimeMillis();
            post(() -> { if (mine == pours) { a.began = began; invalidate(); } });
            for (int n = 0; f != null && mine == pours; n++) {
                long from = android.os.SystemClock.uptimeMillis();
                float t = Math.min(1, (from - began) / (ComicFlow.MS * pace()));
                Bitmap to = sheet[n % 3];                  // three: one is shown, one may still be on its way there
                f.at(t, to);
                java.util.concurrent.CountDownLatch hung = new java.util.concurrent.CountDownLatch(1);
                post(() -> {
                    if (mine == pours && a.still && !a.dry) {
                        a.of = to;
                        a.shader = new BitmapShader(to, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        a.dry = t >= 1;
                        invalidate();
                    }
                    hung.countDown();
                });
                if (t >= 1 || !hung.await(2, java.util.concurrent.TimeUnit.SECONDS)) return;
                Thread.sleep(Math.max(8, 40 - (android.os.SystemClock.uptimeMillis() - from)));
            }
        } catch (InterruptedException | OutOfMemoryError e) {
            post(() -> { if (mine == pours) { a.dry = true; a.still = false; invalidate(); } });      // it just lies there
        }
    }

    // ---- a panel that shows what its room can do: one picture after the other ------------------------------

    private static final long STANDS = 3400;
    private static final float TURN_S = .75f;
    private static final java.util.concurrent.ThreadPoolExecutor READ = new java.util.concurrent.ThreadPoolExecutor(1, 1, 5, java.util.concurrent.TimeUnit.SECONDS,
            new java.util.concurrent.LinkedBlockingQueue<>(), run -> new Thread(run, "comic-slides"));
    static { READ.allowCoreThreadTimeOut(true); }
    private final Path edge = new Path();
    private final Runnable turning = this::turnOver;

    /** Somebody is there to see it, and nothing else moves the page. */
    private boolean shows() { return front && isAttachedToWindow() && into < 0 && !Motion.reduced(getContext()); }

    /** Waits, then reads each such panel's next picture and lets it in. */
    private void turnOver() {
        removeCallbacks(turning);
        if (!front || !isAttachedToWindow()) return;
        postDelayed(turning, STANDS);
        if (!shows()) return;
        for (int i = 0; i < arts.length; i++) {
            ComicRoom r = rooms.get(i);
            Art a = arts[i];
            if (a == null || !a.still || a.next != null || r.slides == null || r.slides.size() < 2 || r.take != null) continue;
            int was = 0;
            for (int k = 0; a.slide != null && k < r.slides.size(); k++) if (r.slides.get(k).photo == a.slide.photo) was = k;
            ComicRoom.Slide n = r.slides.get((was + 1) % r.slides.size());
            READ.execute(() -> {
                Bitmap b = BitmapFactory.decodeResource(getResources(), n.photo, still());
                post(() -> { if (b != null && a.still && a.next == null && r.slides != null && r.take == null && shows()) { let(a, b, n, 0); before = 0; } });
            });
        }
    }

    private void let(Art a, Bitmap b, ComicRoom.Slide n, float turn) {
        a.next = b;
        a.nextShader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        a.nextSlide = n;
        a.turn = turn;
        invalidate();
    }

    /** The next picture comes in from the right, behind an edge as slanted as the panels are. */
    private void over(Canvas c, ComicLayout.Panel p, ComicRoom r, Art a, float[] b, float mx, float px, float py) {
        ComicRoom.Slide s = a.nextSlide;
        float[] t = scene(p, r, b, mx, a.next, s.main, s.says);
        float e = ease(a.turn), lean = b[3] * .16f, far = b[0] + b[2] + 2 * lean + 60, top = b[1] - 2, foot = b[1] + b[3] + 2;
        float x = b[0] + b[2] + lean + 8 - (b[2] + 2 * lean + 10) * e;
        half(x - 5, lean, far, top, foot);                 // the dark between two pictures of a comic
        flat.setColor(0xFF05050A);
        c.drawPath(edge, flat);
        half(x, lean, far, top, foot);
        matrix.setScale(t[0], t[0]);
        matrix.postTranslate(t[1] + px + (1 - e) * 22, t[2] + py);
        a.nextShader.setLocalMatrix(matrix);
        fill.setShader(a.nextShader);
        c.drawPath(edge, fill);
    }

    /** What of the window lies right of that edge. */
    private void half(float x, float lean, float far, float top, float foot) {
        edge.rewind();
        edge.moveTo(x + lean, top);
        edge.lineTo(far, top);
        edge.lineTo(far, foot);
        edge.lineTo(x - lean, foot);
        edge.close();
        edge.op(path, Path.Op.INTERSECT);
    }

    /** Panel {@code i} at its picture {@code n}, {@code turn} of the way to the next: for tests that look at it. */
    @androidx.annotation.VisibleForTesting
    void slide(int i, int n, float turn) {
        ComicRoom r = rooms.get(i);
        Art a = art(i);
        a.of = BitmapFactory.decodeResource(getResources(), r.slides.get(n).photo, still());
        a.shader = new BitmapShader(a.of, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        a.slide = r.slides.get(n);
        a.next = null;
        ComicRoom.Slide m = r.slides.get((n + 1) % r.slides.size());
        if (turn > 0) let(a, BitmapFactory.decodeResource(getResources(), m.photo, still()), m, turn);
        invalidate();
    }

    private Art art(int i) {
        ComicRoom r = rooms.get(i);
        Art a = arts[i];
        if (a == null) a = arts[i] = new Art();
        Bitmap want = r.picture;
        if (want != null || r.slides == null) { a.slide = null; a.next = null; }
        if (want != null) a.still = false;
        else if (r.standIn != 0 && !a.still) {             // none, or not any more: the room's own picture
            a.still = true;
            want = BitmapFactory.decodeResource(getResources(), r.wet != 0 && !a.dry && front && !Motion.reduced(getContext()) ? r.wet : r.standIn, still());
        } else if (r.standIn == 0) {                       // their work, and no picture of it: the room's own colours
            a.still = false;
            a.of = null;
            a.shader = null;
        }
        int now = a.still ? r.figure : 0;
        if (a.whoOf != now) {
            a.whoOf = now;
            a.who = now == 0 ? null : BitmapFactory.decodeResource(getResources(), now, cut());
            a.whoShader = a.who == null ? null : new BitmapShader(a.who, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }
        if (a.signOf != r.sign) {
            a.signOf = r.sign;
            a.sign = r.sign == 0 ? null : androidx.appcompat.content.res.AppCompatResources.getDrawable(getContext(), r.sign);
            if (a.sign != null) { a.sign = a.sign.mutate(); a.sign.setTint(blend(r.from, INK, .12f)); }
        }
        if (want != null && want != a.of) {
            a.of = want;
            a.lit = !a.still && ComicCollage.wantsLight(want);
            a.tone = a.still || a.lit ? null : ComicCollage.tone(want, blend(r.from, r.to, .5f));
            // its edge goes on where it ends: words fitted to the panel's width keep their own ground, and never stand on their heads
            a.shader = new BitmapShader(want, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }
        if (a.corner == null || a.from != r.from || a.to != r.to) {
            a.from = r.from;
            a.to = r.to;
            a.corner = new LinearGradient(0, 0, 1, 1, r.from, r.to, Shader.TileMode.CLAMP);
            int night = blend(blend(r.from, r.to, .5f), 0xFF03030A, .86f) & 0xFFFFFF;
            a.dusk = new LinearGradient(0, 0, 0, 1, new int[]{0xD8000000 | night, 0xB8000000 | night, 0x50000000 | night, night},
                    new float[]{0, .46f, .74f, 1}, Shader.TileMode.CLAMP);
        }
        return a;
    }

    private void panel(Canvas c, int i, float e) {
        ComicLayout.Panel p = at[i];
        ComicRoom r = rooms.get(i);
        Art a = art(i);
        boolean fresh = into >= 100 && into % 100 == i;
        float eq = fresh ? 0 : e;
        float wx = depth.x(ComicDepth.WINDOW, eyeX), wy = depth.y(ComicDepth.WINDOW, eyeY);
        float px = depth.x(ComicDepth.PICTURE, eyeX) - wx, py = depth.y(ComicDepth.PICTURE, eyeY) - wy;
        c.save();
        c.translate(wx, wy);

        float[] poly = p.poly;
        if (eq > 0) {                                      // the cut corner closes as the page flies in
            float[] o = p.whole;
            float[] full = leftHand ? new float[]{o[0], o[1], o[2], o[3], o[4], o[5], o[6], o[7], o[6], o[7]}
                    : new float[]{o[0], o[1], o[2], o[3], o[4], o[5], o[4], o[5], o[6], o[7]};
            poly = poly.clone();
            for (int k = 0; k < poly.length; k++) poly[k] += (full[k] - poly[k]) * eq;
        }
        float[] b = ComicLayout.box(poly);
        rounded(path, poly, 6.5f * (1 - eq));
        float much = much(ComicLayout.box(p.poly)), mx = spare(ComicDepth.PICTURE, much);
        px = px * much - wx * (1 - much);                  // the window's own way stays whole
        py = py * much - wy * (1 - much);
        if (a.shader != null) {
            float s = Math.max((b[2] + 2 * mx) / a.of.getWidth(), (b[3] + 2 * mx) / a.of.getHeight());
            float y = b[1] - mx - (a.of.getHeight() * s - b[3] - 2 * mx) * (a.still ? .36f : .5f);
            float x = b[0] + b[2] / 2 - a.of.getWidth() * s / 2;
            ComicRoom.Slide s0 = r.slides == null ? null : a.slide != null ? a.slide : r.slides.get(0);
            float[] main = s0 != null ? s0.main : r.main;
            if (a.still && main != null) {
                float[] t = scene(p, r, b, mx, a.of, main, s0 != null ? s0.says : null);
                s = t[0];
                x = t[1];
                y = t[2];
            } else if (a.still && r.figure == 0 && !r.wide) {     // our own painting: its face under the words, as far as the picture reaches
                float tall = a.of.getHeight() * s, foot = b[1] + b[3];
                y = Math.max(foot + mx - tall, Math.min(b[1] - mx, (p.nameY + 24 + foot) / 2 - tall * r.faceY));
            }
            if (r.wet != 0 && a.still && !a.dry) {         // nearer at first, and down with the paint to where it rests
                float far = 1 - ease(a.run), k = 1 + .2f * far, mid = b[0] + b[2] * .46f, low = b[1] + b[3] * .6f;
                x = mid + (x - mid) * k;
                y = low + (y - low) * k + b[3] * .11f * far;
                s *= k;
                x = Math.max(b[0] + b[2] + mx - a.of.getWidth() * s, Math.min(b[0] - mx, x));
                y = Math.max(b[1] + b[3] + mx - a.of.getHeight() * s, Math.min(b[1] - mx, y));
            }
            if (r.wide) {                                  // whole, in the middle of what the name and the corner leave free
                s = Math.min(b[2] * .82f / a.of.getWidth(), b[3] * 1.5f / a.of.getHeight());
                x = b[0] + b[2] * (leftHand ? .54f : .46f) - a.of.getWidth() * s / 2;
                y = (b[2] > b[3] * 1.6f ? (p.nameY + 24 + b[1] + b[3]) / 2 : b[1] + b[3] * .57f) - a.of.getHeight() * s / 2;
            }
            matrix.setScale(s, s);
            matrix.postTranslate(x + px, y + py);
            a.shader.setLocalMatrix(matrix);
            if (a.lit) {                                   // dark lines on clear paper: the room's own colours behind them
                behind.setScale(b[2], b[3]);
                behind.postTranslate(b[0], b[1]);
                a.corner.setLocalMatrix(behind);
                fill.setShader(a.corner);
                fill.setColorFilter(BEHIND);
                c.drawPath(path, fill);
            }
            fill.setShader(a.shader);
            fill.setColorFilter(a.tone);
            c.drawPath(path, fill);
            fill.setColorFilter(null);
            if (a.next != null) over(c, p, r, a, b, mx, px, py);
        } else {                                           // no picture of it: the room's own sign, lit in its night
            flat.setColor(blend(blend(r.from, r.to, .5f), 0xFF06060F, .76f));
            c.drawPath(path, flat);
        }
        if (i == 0) reel(c, b, mx, px, py);
        // The shade behind the words, in the room's own night: whole as far as the words reach, gone soon after. Plain black
        // over a warm picture turned to mud.
        float foot = p.nameY + 24 - b[1];
        boolean aside = !leftHand && (b[2] > p.nameWide * 1.6f || p.lower > 0);     // beside a short name the picture is left alone
        boolean photo = a.still && (r.main != null || r.slides != null);      // and a photo has somebody's face close under it
        matrix.setScale(1, foot * (photo ? 1.42f : 1.7f) + (aside ? b[2] * (photo ? .14f : .28f) : 0));
        if (aside) matrix.postRotate(-35);
        matrix.postTranslate(b[0], b[1]);
        a.dusk.setLocalMatrix(matrix);
        shade.setShader(a.dusk);
        shade.setAlpha(Math.round(255 * (1 - eq)));
        c.drawPath(path, shade);
        if (r.take != null) {                              // the display: its picture steps back into the room's night
            flat.setColor(Math.round(150 * (1 - eq)) << 24 | blend(blend(r.from, r.to, .5f), 0xFF03030A, .88f) & 0xFFFFFF);
            c.drawPath(path, flat);
        }
        float[] f = r.take != null ? null : who(p, r, a, b);      // a display is its figures and nothing under them
        if (f != null) {                                   // in front of the shade, and nearer than what is behind
            matrix.setScale(f[2], f[2]);
            matrix.postTranslate(f[0] + px * .55f, f[1] + py * .55f);
            a.whoShader.setLocalMatrix(matrix);
            fill.setShader(a.whoShader);
            c.drawPath(path, fill);
        } else if (a.shader == null && a.sign != null && r.take == null) {
            float[] o = ComicLayout.box(p.poly);
            float free = o[1] + o[3] - p.nameY - 30, side = Math.min(free * .9f, o[2] * .56f);
            if (side > 24) {
                int x = Math.round(o[0] + o[2] * (leftHand ? .56f : .44f) - side / 2 + px * .55f), y = Math.round(p.nameY + 28 + (free - side) * .4f + py * .55f);
                a.sign.setBounds(x, y, x + Math.round(side), y + Math.round(side));
                a.sign.setAlpha(Math.round(225 * (1 - eq * .5f)));
                a.sign.draw(c);
            }
        }

        if (eq < 1) {
            rounded(path, p.corner, 5.5f);
            float[] q = ComicLayout.box(p.corner);
            gradient(a, q);
            fill.setAlpha(Math.round(255 * (1 - eq)));
            c.drawPath(path, fill);
            fill.setAlpha(255);
            int mid = blend(r.from, r.to, .5f), ink = light(mid) ? DARK : INK;
            if (fresh && e > 0) {                          // something new begins in the dark, not in a flood of colour
                flat.setColor(Math.round(206 * e) << 24 | 0x07070D);
                c.drawPath(path, flat);
                ink = blend(ink, blend(mid, INK, .3f), e);  // and its mark stays lit, or a slow phone would seem to have gone out
            }
            float size = i == 0 ? 20 : 16;
            mark(c, r.mark, p.markX, p.markY, fresh ? (size + (64 - size) * e) / near : size, ink, Math.round(255 * (1 - eq)));
        }

        if (r.take != null && eq < 1) lit(c, poly, p, r.take, eq);
        if (lamp != null && i < lamp.length && lamp[i] < 1) {
            flat.setColor(Math.round(122 * (1 - lamp[i])) << 24 | 0x06060C);
            rounded(path, p.corner, 5.5f);
            c.drawPath(path, flat);
            rounded(path, poly, 6.5f);
            c.drawPath(path, flat);
        }
        if (eq < .7f) {
            c.translate(depth.x(ComicDepth.NAME, eyeX) - wx, depth.y(ComicDepth.NAME, eyeY) - wy);
            boolean anew = touched == 100 + i;
            String line = r.last;
            float seen = 1;
            if (a.still && r.slides != null) {  // the words go as the picture goes, and come with the next
                line = (a.next != null && a.turn > .5f ? a.nextSlide : a.slide != null ? a.slide : r.slides.get(0)).says;
                if (a.next != null) seen = Math.abs(a.turn * 2 - 1);
            }
            if (r.take != null) display(c, p, r, anew, Math.round(255 * (1 - eq / .7f)));
            else words(c, p, r, anew, line, seen, Math.round(255 * (1 - eq / .7f)));
        }
        c.restore();
    }

    /**
     * Where the one in this panel stands: upper left, size, and its face. Always under the words and clear of the corner,
     * whatever the shape of the panel, so that no face is ever written over. Null: nobody is there.
     */
    @Nullable
    private float[] who(ComicLayout.Panel p, ComicRoom r, Art a, float[] b) {
        if (a.whoShader == null || !a.still) return null;
        float[] o = ComicLayout.box(p.poly);
        float top = p.nameY + 27, free = o[1] + o[3] - top, w = a.who.getWidth(), h = a.who.getHeight();
        boolean thing = r.tall <= 1;                       // a thing is seen whole, somebody from the knees up
        float s = Math.min(free * r.tall / h, o[2] * (thing ? .9f : .98f) / w);
        float x = o[0] + o[2] * (leftHand ? .56f : thing ? .47f : .43f) - w * s * (thing ? .5f : r.faceX);
        float y = thing ? top + (free - h * s) * .42f : Math.max(top, o[1] + o[3] - h * s * .94f);
        // a low strip whose words stand on one line: what is left at its end shows nobody of any size
        if (p.nameY + line(p) + 14 > Math.min(p.whole[5], p.whole[7])) return null;
        // a low and long panel: beside the name there is more room than under it
        small.setTypeface(plain);
        small.setTextSize(line(p));
        float from = p.nameX + Math.max(p.nameWide, Math.min(p.words, wide(r))) + 14, side = o[0] + o[2] - ComicLayout.box(p.corner)[2] * .8f - from, high = o[3] - 12, roof = o[1] + 6;
        if (thing) {                                       // whole between the slanted edges
            roof = Math.max(p.whole[1], p.whole[3]) + 6;
            high = Math.min(p.whole[5], p.whole[7]) - 6 - roof;
        }
        float beside = Math.min(high * r.tall / h, side / w);
        if (!leftHand && beside > s * 1.2f) {
            s = beside;
            x = from + (side - w * s) / 2;
            y = thing ? roof + (high - h * s) / 2 : Math.max(o[1] + 8, o[1] + o[3] - h * s * .94f);
        }
        // a small one: under the name, but beside the short line, it is taller by that line
        float end = p.nameX + Math.min(p.words, wide(r)) + 10, tail = o[0] + o[2] - ComicLayout.box(p.corner)[2] * .8f - 6 - end;
        float deep = o[1] + o[3] - p.nameY - 12, along = Math.min(deep / h, tail / w);
        if (thing && !leftHand && along > s * 1.2f) {
            s = along;
            x = end + (tail - w * s) / 2;
            y = p.nameY + 9 + (deep - h * s) / 2;
        }
        return new float[]{x, y, s, x + w * s * r.faceX, y + h * s * r.faceY};
    }

    private void gradient(Art a, float[] b) {
        matrix.setScale(b[2], b[3]);
        matrix.postTranslate(b[0], b[1]);
        a.corner.setLocalMatrix(matrix);
        fill.setShader(a.corner);
    }

    private void reel(Canvas c, float[] b, float mx, float px, float py) {
        if (reel == null || reelArt == null || reel.getVisibility() != VISIBLE || reel.getWidth() == 0) return;
        android.graphics.drawable.Drawable now = reelArt.getDrawable();
        if (now == null || now instanceof com.fadcam.ui.lobby.LobbyHeroPlaceholder) return;
        c.save();
        c.clipPath(path);
        float s = Math.max((b[2] + 2 * mx) * d / reel.getWidth(), (b[3] + 2 * mx) * d / reel.getHeight()) / d;
        c.translate(b[0] + b[2] / 2 + px, b[1] + b[3] / 2 + py);
        c.scale(s, s);
        c.translate(-reel.getWidth() / 2f, -reel.getHeight() / 2f);
        drawChild(c, reel, getDrawingTime());
        c.restore();
    }

    /** The size of the small words under a name. */
    private float line(ComicLayout.Panel p) {
        return (p.nameSize > 34 ? 15.5f : 13) * Math.min(1.3f, Math.max(1, getResources().getConfiguration().fontScale));
    }

    private void words(Canvas c, ComicLayout.Panel p, ComicRoom r, boolean fresh, String last, float seen, int alpha) {
        name.setTextSize(p.nameSize);
        name.setColor(INK);
        name.setAlpha(alpha);
        c.drawText(caps(r), p.nameX, p.nameY, name);
        float size = line(p), y = p.nameY + size + 5;
        small.setTextSize(size);
        small.setTypeface(fresh ? strong : plain);
        small.setColor(fresh ? INK : INK_SUB);
        small.setAlpha(Math.round(small.getAlpha() * alpha / 255f * (fresh ? 1 : seen)));
        if (r.over != null) c.drawText(r.over, p.nameX + 1, p.nameY - p.nameSize * .74f - 5, small);
        float x = p.nameX, room = p.words;
        if (y + 9 > Math.min(p.whole[5], p.whole[7])) {    // a low panel: beside its name
            y = p.nameY - p.nameSize * .06f;
            x += p.nameWide + 12;
            room -= p.nameWide + 12 + ComicLayout.box(p.corner)[2];
        }
        String line = fresh ? r.fresh : last;
        int two = line.indexOf('\n');
        if (two >= 0 && twoLines(p, line)) {
            c.drawText(line, two + 1, line.length(), x, y + size * 1.15f, small);
            line = line.substring(0, two);
        } else line = line.replace('\n', ' ');
        CharSequence cut = fitted(line, size, room);
        int go = !fresh && r.own && two < 0 && cut.length() < line.length() && deep(p) ? broken(line, size, room) : 0;
        if (go > 0) {                                      // a long name goes on in a second line before it is cut
            CharSequence rest = fitted(line.substring(go), size, room);
            c.drawText(rest, 0, rest.length(), x, y + size * 1.15f, small);
            small.setTextSize(size);
            c.drawText(line, 0, go, x, y, small);
            return;
        }
        if (!fresh && !r.own && cut.length() < line.length()) {       // what the room is for is said whole, or its name is enough
            small.setTextSize(size);
            float least = size * room / small.measureText(line) * .995f;
            if (least < 9.5f) return;
            small.setTextSize(least);
            cut = line;
        }
        c.drawText(cut, 0, cut.length(), x, y, small);
        if (fresh || r.when.isEmpty() || !r.own) return;
        float used = small.measureText(cut, 0, cut.length()) + 10;
        if (p.words > 240 && used + small.measureText(r.when) < room) {
            small.setColor(INK_WHEN);
            small.setAlpha(small.getAlpha() * alpha / 255);
            c.drawText(r.when, x + used, y, small);
        }
    }

    /** As big as {@code size} where it fits; smaller, down to what can still be read, before a word is cut. */
    private CharSequence fitted(String line, float size, float room) {
        small.setTextSize(size);
        float wide = small.measureText(line);
        if (wide > room) small.setTextSize(size * Math.max(Math.min(.78f, 10.5f / size), room / wide * .995f));
        return TextUtils.ellipsize(line, small, room, TextUtils.TruncateAt.END);
    }

    /** Where a name may go on in the next line: after the last space, dash, line or point that still fits; 0: nowhere. */
    private int broken(String name, float size, float room) {
        small.setTextSize(size);
        int at = 0;
        for (int i = 1; i < name.length() && small.measureText(name, 0, i) <= room; i++) if (" -_.".indexOf(name.charAt(i - 1)) >= 0) at = i;
        return at;
    }

    private boolean deep(ComicLayout.Panel p) {
        return p.nameY + line(p) * 2.15f + 14 < Math.min(p.whole[5], p.whole[7]);
    }

    /** There is room under the name for a second line. */
    private boolean twoLines(ComicLayout.Panel p, String line) {
        return line.indexOf('\n') >= 0 && deep(p);
    }

    // ---- while something is recorded, the panel is its display ------------------------------------------------

    private static final int RUNS = 0xFFFA3D5D, RESTS = 0xFFFBBF24;        // s_danger and s_careful, as Joybot and the floating button
    /** For tests: how bright it is, held there. */
    @androidx.annotation.VisibleForTesting
    float breath = -1;

    /** A take that runs breathes; one that stands still does not, and neither does a phone that wants no movement. */
    private float breath(ComicRoom.Take t) {
        if (breath >= 0) return breath;
        if (!t.runs || !front || Motion.reduced(getContext())) return 1;
        postInvalidateDelayed(50);
        return .5f + .5f * (float) Math.cos(android.os.SystemClock.uptimeMillis() % 2200 / 2200d * 2 * Math.PI);
    }

    /** The light round the window. */
    private void lit(Canvas c, float[] poly, ComicLayout.Panel p, ComicRoom.Take t, float eq) {
        float much = (.38f + .62f * breath(t)) * (1 - eq);
        rounded(path, poly, 6.5f * (1 - eq));
        flat.setStyle(Paint.Style.STROKE);
        flat.setStrokeJoin(Paint.Join.ROUND);
        for (int k = 0; k < 3; k++) {
            flat.setColor(t.runs ? RUNS : RESTS);
            flat.setAlpha(Math.round((k == 0 ? 34 : k == 1 ? 74 : 255) * much));
            flat.setStrokeWidth(k == 0 ? 11 : k == 1 ? 6 : 2.2f);
            c.drawPath(path, flat);
        }
        flat.setStyle(Paint.Style.FILL);
    }

    /** How it stands, large how long it is, and under that what is recorded. */
    private void display(Canvas c, ComicLayout.Panel p, ComicRoom r, boolean anew, int alpha) {
        ComicRoom.Take t = r.take;
        float size = line(p), top = p.nameY - p.nameSize * .74f, foot = Math.min(p.whole[5], p.whole[7]) - 12, y = top + size * .74f;
        String says = (anew ? r.fresh : t.says).toUpperCase(java.util.Locale.getDefault());
        small.setTypeface(strong);
        small.setTextSize(size);
        small.setLetterSpacing(.07f);
        small.setColor(INK);
        small.setAlpha(alpha);
        float x = p.nameX, next = top;
        if (t.clock != null || anew) {
            flat.setColor(t.runs ? RUNS : RESTS);
            flat.setAlpha(Math.round(alpha * (.3f + .7f * breath(t))));
            float u = size * .37f;
            if (t.runs) c.drawCircle(x + u, y - u, u, flat);
            else for (int k = 0; k < 2; k++) c.drawRoundRect(x + k * u * 1.15f, y - 2 * u, x + k * u * 1.15f + u * .72f, y, 1, 1, flat);
            float from = x + u * 2 + 7;
            CharSequence cut = fitted(says, size, p.words - (from - x));
            c.drawText(cut, 0, cut.length(), from, y, small);
            next = y + 9;
            if (foot - next < 20) {                        // a low strip: all of it on one line
                x = from + small.measureText(cut, 0, cut.length()) + 12;
                next = top;
            }
        }
        small.setLetterSpacing(0);
        String big = t.clock == null ? t.says.toUpperCase(java.util.Locale.getDefault()) : t.clock;
        String fits = big.length() < 5 && t.clock != null ? "00:00" : big;      // it does not shrink when the tenth minute comes
        float under = x == p.nameX && foot - next > size * 3.4f ? size + 8 : 0;
        float s = Math.min((foot - next - under) / .74f, 92);
        while (s > 12 && wideClock(fits, s) > ends(p, next + s * .74f) - starts(p, x, next + s * .74f)) s *= .96f;
        y = next + s * .74f;
        x = starts(p, x, y);
        name.setColor(t.clock == null ? RESTS : INK);
        name.setAlpha(alpha);
        clock(c, big, x, y, s);
        if (under == 0) return;
        y += size + 8;
        x = starts(p, p.nameX, y);
        small.setTypeface(plain);
        small.setColor(INK_SUB);
        small.setAlpha(Math.round(small.getAlpha() * alpha / 255f));
        CharSequence cut = fitted(t.about, size, Math.max(0, ends(p, y) - x));
        c.drawText(cut, 0, cut.length(), x, y, small);
    }

    /** How far to the right the words may go whose lower edge is at {@code y}: the corner leaves less the lower they stand. */
    private float ends(ComicLayout.Panel p, float y) {
        float[] q = ComicLayout.box(p.corner);
        float side = Math.min(p.whole[2], p.whole[4]) - 10;
        return leftHand || y < q[1] ? side : Math.min(side, q[0] + q[2] * (1 - (y - q[1]) / q[3]) - 8);
    }

    private float starts(ComicLayout.Panel p, float x, float y) {
        float[] q = ComicLayout.box(p.corner);
        return !leftHand || y < q[1] ? x : Math.max(x, q[0] + q[2] * (y - q[1]) / q[3] + 10);
    }

    private float wideClock(String s, float size) {
        name.setTextSize(size);
        float w = 0, one = name.measureText("0");
        for (int k = 0; k < s.length(); k++) w += Character.isDigit(s.charAt(k)) ? one : name.measureText(s, k, k + 1);
        return w;
    }

    /** Every figure has the same width, or the others would shake each second. */
    private void clock(Canvas c, String s, float x, float y, float size) {
        name.setTextSize(size);
        float one = name.measureText("0");
        for (int k = 0; k < s.length(); k++) {
            float w = name.measureText(s, k, k + 1), cell = Character.isDigit(s.charAt(k)) ? one : w;
            c.drawText(s, k, k + 1, x + (cell - w) / 2, y, name);
            x += cell;
        }
    }

    /** Paint that runs in panel {@code i}, at {@code t} of its way: for tests that look at it. */
    @androidx.annotation.VisibleForTesting
    void pours(int i, float t) {
        ComicRoom r = rooms.get(i);
        Art a = art(i);
        ComicFlow f = ComicFlow.read(getResources(), r.wet, r.standIn, r.ran);
        a.of = f.sheet();
        f.at(t, a.of);
        a.shader = new BitmapShader(a.of, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        a.run = t;
        a.dry = t >= 1;
        invalidate();
    }

    private void mark(Canvas c, ComicRoom.Mark m, float x, float y, float s, int ink, int alpha) {
        flat.setColor(ink);
        flat.setAlpha(alpha);
        float w = s * .1f;
        if (m == ComicRoom.Mark.RECORD) { c.drawCircle(x, y, s * .42f, flat); return; }
        if (m == ComicRoom.Mark.STOP) { c.drawRoundRect(x - s * .4f, y - s * .4f, x + s * .4f, y + s * .4f, s * .09f, s * .09f, flat); return; }
        if (m == ComicRoom.Mark.PLUS) {
            path.rewind();
            path.moveTo(x - s / 2, y - w); path.lineTo(x - w, y - w); path.lineTo(x - w, y - s / 2); path.lineTo(x + w, y - s / 2);
            path.lineTo(x + w, y - w); path.lineTo(x + s / 2, y - w); path.lineTo(x + s / 2, y + w); path.lineTo(x + w, y + w);
            path.lineTo(x + w, y + s / 2); path.lineTo(x - w, y + s / 2); path.lineTo(x - w, y + w); path.lineTo(x - s / 2, y + w);
            path.close();
            c.drawPath(path, flat);
            return;
        }
        flat.setStyle(Paint.Style.STROKE);
        flat.setStrokeWidth(s * .2f);
        path.rewind();
        path.moveTo(x - s * .52f, y); path.lineTo(x + s * .34f, y);
        path.moveTo(x + s * .02f, y - s * .42f); path.lineTo(x + s * .42f, y); path.lineTo(x + s * .02f, y + s * .42f);
        c.drawPath(path, flat);
        flat.setStyle(Paint.Style.FILL);
    }

    /** These points with their corners taken off a little. */
    private static void rounded(Path o, float[] p, float r) {
        o.rewind();
        int n = p.length / 2;
        for (int i = 0; i < n; i++) {
            int a = (i + n - 1) % n * 2, b = i * 2, c = (i + 1) % n * 2;
            float ax = p[a] - p[b], ay = p[a + 1] - p[b + 1], cx = p[c] - p[b], cy = p[c + 1] - p[b + 1];
            float la = (float) Math.hypot(ax, ay), lc = (float) Math.hypot(cx, cy), q = Math.min(r, Math.min(la, lc) / 2);
            if (q < .05f) { if (i == 0) o.moveTo(p[b], p[b + 1]); else o.lineTo(p[b], p[b + 1]); continue; }
            float x = p[b] + ax / la * q, y = p[b + 1] + ay / la * q;
            if (i == 0) o.moveTo(x, y); else o.lineTo(x, y);
            o.quadTo(p[b], p[b + 1], p[b] + cx / lc * q, p[b + 1] + cy / lc * q);
        }
        o.close();
    }

    private static int blend(int a, int b, float f) { return androidx.core.graphics.ColorUtils.blendARGB(a | 0xFF000000, b | 0xFF000000, f); }

    private static boolean light(int c) {
        return .299f * (c >> 16 & 255) + .587f * (c >> 8 & 255) + .114f * (c & 255) > 138;
    }
}
