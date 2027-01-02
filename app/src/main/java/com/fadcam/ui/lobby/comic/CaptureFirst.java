package com.fadcam.ui.lobby.comic;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.OnBackPressedDispatcher;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.TooltipCompat;
import androidx.lifecycle.LifecycleOwner;

import com.fadcam.R;
import com.fadcam.ui.lobby.JoybotActs;
import com.fadcam.ui.lobby.JoybotDirector;
import com.fadcam.ui.lobby.JoybotView;
import com.fadcam.ui.motion.Motion;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * What Capture can do, as a page of the same slanted panels as the lobby (owner, 2027-01-01): most people have a camera app
 * already, so the first press of the red corner shows what this one does that theirs does not, and a tap on a panel opens that
 * very thing. Nothing is asked of the person before that tap. The first time, Joybot flies from panel to panel and each lights
 * up as he comes to it; a touch anywhere ends his round. Once something was picked, the red corner goes straight back to it.
 */
public final class CaptureFirst extends FrameLayout {

    /** The ways to film, in the order they stand. */
    public enum Way {
        SCREEN("screen"), WORDS("words"), BOTH("both"), FOUR("four"), VOICE("voice"), WAITS("waits"), FILM("film");

        @NonNull public final String key;

        Way(String key) { this.key = key; }

        @Nullable public static Way of(@Nullable String key) {
            for (Way w : values()) if (w.key.equals(key)) return w;
            return null;
        }
    }

    public interface Host {
        /** This one, please. True: on the way there, so the page goes; false: something is asked first ({@link #answered}). */
        boolean take(@NonNull Way way);

        /** The page is off the screen. */
        void gone();
    }

    private static final int[] UPRIGHT = {1, 2, 1, 2, 1}, ACROSS = {2, 2, 3};
    /** On a phone that cannot run two cameras at once: that panel is not there. */
    private static final int[] UPRIGHT_ONE = {1, 1, 1, 2, 1}, ACROSS_ONE = {2, 2, 2};
    private static final float[] SHARE = {1.62f, 1.18f, 1.02f, 1f, .44f};
    /** How long he stays with each panel, on top of his way there. */
    private static final long STAY = 650;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "capture-first");
        t.setDaemon(true);
        return t;
    });

    private final Host host;
    private final ComicPage page;
    private final JoybotView bot;
    private final View back;
    private final float d;
    private final List<Way> ways = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private int stop = -1;
    private boolean round, off, waiting;
    private long ended;
    @Nullable private OnBackPressedCallback key;

    /** {@code both}: this phone can film with two cameras at once. */
    public CaptureFirst(@NonNull Context c, int from, int to, boolean both, @NonNull Host host) {
        super(c);
        this.host = host;
        d = getResources().getDisplayMetrics().density;
        setId(R.id.lobby_capture_first);
        setClickable(true);                                // nothing under it is pressed through it
        setClipChildren(false);
        page = new ComicPage(c, new ComicPage.Host() {
            @Override public void open(@NonNull String way, boolean fresh) { take(way); }
            @Override public boolean hold(@NonNull String way, boolean corner) { return false; }
            @Override public void tune() {}
            @Override public boolean asking() { return off || waiting; }
            @Override public void away(float e) { back.setAlpha(1 - e); bot.setAlpha(1 - e); }
        });
        page.setId(View.NO_ID);
        page.setHead(Math.round(58 * d));
        List<ComicRoom> all = new ArrayList<>();
        for (Way w : SHOWN) if (both || w != Way.BOTH) {
            ComicRoom.Slide s = slide(c, w);
            ComicRoom r = way(w, s.says, good(w), s.photo, 0, from, to);
            r.main = s.main;
            if (w == Way.VOICE) {
                r.over = c.getString(R.string.capture_first_voice_over);
                r.aloud = c.getString(R.string.capture_first_voice_all);
            }
            all.add(r);
        }
        all.add(way(Way.FILM, c.getString(R.string.capture_first_film), R.string.capture_first_film_for, R.drawable.lobby_room_capture, R.drawable.capture_first_film, from, to));
        page.setRows(both ? UPRIGHT : UPRIGHT_ONE, SHARE, both ? ACROSS : ACROSS_ONE);
        page.setRooms(all);
        page.setLayerType(LAYER_TYPE_HARDWARE, null);      // kept as one picture: Joybot moves over it, and it is not drawn again for that
        addView(page, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        FrameLayout head = new FrameLayout(c);
        ImageView arrow = new ImageView(c);
        arrow.setImageResource(R.drawable.ic_arrow_back);
        arrow.setColorFilter(0xFFFFFFFF);
        int pad = Math.round(13 * d);
        arrow.setPadding(pad, pad, pad, pad);
        TextView title = new TextView(c);
        title.setText(c.getString(R.string.capture_first_title).toUpperCase(java.util.Locale.getDefault()));
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 22);
        Type.display(title, Type.BLACK);
        title.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(arrow, new LayoutParams(Math.round(50 * d), Math.round(50 * d), Gravity.CENTER_VERTICAL | Gravity.START));
        LayoutParams tp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, Gravity.START);
        tp.setMarginStart(Math.round(50 * d));
        head.addView(title, tp);
        back = head;
        head.setClickable(true);                           // the arrow and the word are one button
        head.setFocusable(true);
        head.setContentDescription(c.getString(R.string.capture_first_back));
        TooltipCompat.setTooltipText(head, c.getString(R.string.capture_first_back));
        Motion.press(head);
        head.setOnClickListener(v -> leave());
        LayoutParams hp = new LayoutParams(LayoutParams.WRAP_CONTENT, Math.round(56 * d), Gravity.TOP | Gravity.START);
        addView(head, hp);

        bot = new JoybotView(c);
        bot.setContentDescription(c.getString(R.string.capture_first_joybot));
        TooltipCompat.setTooltipText(bot, c.getString(R.string.capture_first_joybot));
        bot.setVisibility(INVISIBLE);
        bot.setOnClickListener(v -> { if (android.os.SystemClock.uptimeMillis() - ended > 700) tour(); });      // not by the touch that ended it
        LayoutParams bp = new LayoutParams(Math.round(50 * d), Math.round(50 * d), Gravity.TOP | Gravity.END);
        bp.topMargin = Math.round(7 * d);                  // his sparks and what he holds reach past his own box
        bp.setMarginEnd(Math.round(18 * d));
        addView(bot, bp);
    }

    private static final Way[] SHOWN = {Way.SCREEN, Way.WORDS, Way.BOTH, Way.FOUR, Way.VOICE, Way.WAITS};

    /** The owner's photo of somebody at it. The four numbers are what of it must be seen, four more what to go closer to. */
    private static ComicRoom.Slide slide(Context c, Way w) {
        switch (w) {
            case SCREEN: return new ComicRoom.Slide(R.drawable.capture_photo_screen, c.getString(R.string.capture_first_screen), .392f, .487f, .915f, .9f, .355f, .56f, .68f, .885f);
            case WORDS: return new ComicRoom.Slide(R.drawable.capture_photo_words, c.getString(R.string.capture_first_words), .553f, .365f, .761f, .639f);
            case BOTH: return new ComicRoom.Slide(R.drawable.capture_photo_both, c.getString(R.string.capture_first_both), .339f, .388f, .788f, .805f);
            case FOUR: return new ComicRoom.Slide(R.drawable.capture_photo_four, c.getString(R.string.capture_first_four), .14f, .13f, .915f, .63f);
            case VOICE: return new ComicRoom.Slide(R.drawable.capture_photo_voice, c.getString(R.string.capture_first_voice), .4f, .37f, .84f, .92f);
            default: return new ComicRoom.Slide(R.drawable.capture_photo_waits, c.getString(R.string.capture_first_waits), .547f, .34f, .793f, .711f);
        }
    }

    /** The same pictures, one after the other, for Capture's panel on the lobby while nothing is recorded yet. */
    @NonNull
    public static List<ComicRoom.Slide> slides(@NonNull Context c) {
        Boolean both = two;
        if (both == null) {                                // asking the cameras takes a moment, and the lobby does not wait for it
            Context app = c.getApplicationContext();
            IO.execute(() -> { if (two == null) two = new com.fadcam.dualcam.DualCameraCapability(app).isSupported(); });
        }
        List<ComicRoom.Slide> all = new ArrayList<>();
        for (Way w : SHOWN) if (w != Way.BOTH || both != null && both) all.add(slide(c, w));
        return all;
    }

    /** Whether this phone can film with two cameras at once; null: not asked yet. */
    @Nullable private static volatile Boolean two;

    @StringRes
    private static int good(Way w) {
        switch (w) {
            case SCREEN: return R.string.capture_first_screen_for;
            case WORDS: return R.string.capture_first_words_for;
            case BOTH: return R.string.capture_first_both_for;
            case FOUR: return R.string.capture_first_four_for;
            case VOICE: return R.string.capture_first_voice_for;
            default: return R.string.capture_first_waits_for;
        }
    }

    private ComicRoom way(Way w, String name, @StringRes int good, @DrawableRes int ground, @DrawableRes int what, int from, int to) {
        ways.add(w);
        ComicRoom r = new ComicRoom(w.key, name, from, to);
        r.last = getContext().getString(good);
        r.mark = ComicRoom.Mark.ARROW;                     // it goes there; the red button is there
        r.standIn = ground;
        r.meets(what, .5f, .5f, 1);
        return r;
    }

    /** On to the screen: it comes up out of the picture the lobby flew into. */
    public void come(@NonNull OnBackPressedDispatcher keys, @NonNull LifecycleOwner owner) {
        key = new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { leave(); }
        };
        keys.addCallback(owner, key);
        page.setFront(true);
        boolean first = !ComicPrefs.toured(getContext()) && !Motion.reduced(getContext()) && !listening();
        if (first) page.light(-1, false);
        setAlpha(0);
        setScaleX(1.05f);
        setScaleY(1.05f);
        animate().alpha(1).scaleX(1).scaleY(1).setDuration(Motion.reduced(getContext()) ? 0 : 220).withEndAction(() -> dress(first)).start();
    }

    /** Somebody who listens to the page is told what stands on it; a round of lights would only be in the way. */
    private boolean listening() {
        AccessibilityManager m = (AccessibilityManager) getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        return m != null && m.isTouchExplorationEnabled();
    }

    private void dress(boolean first) {
        Context app = getContext().getApplicationContext();
        IO.execute(() -> {
            JoybotActs acts = JoybotActs.get(app);
            main.post(() -> {
                if (off) return;
                if (acts == null) { page.light(99, false); return; }     // not without him
                bot.setDirector(new JoybotDirector(bot, acts));
                bot.markArrived();
                bot.setVisibility(VISIBLE);
                if (first) tour();
                else bot.setMood(JoybotView.Mood.IDLE);
            });
        });
    }

    /** From panel to panel, each lit as he comes to it. */
    private void tour() {
        if (off) return;
        ComicPrefs.setToured(getContext());
        round = true;
        stop = -1;
        page.light(-1, false);
        bot.setMood(JoybotView.Mood.EXCITED);
        next();
    }

    private final Runnable onward = this::next;

    private void next() {
        if (!round || off) return;
        stop++;
        float[] b = page.where(stop);
        if (b == null || stop >= ways.size()) { finish(); return; }
        // off the words, off the corner and off what the panel shows: mostly at its lower left
        float x = b[0] + 34 * d, y = b[1] + b[3] - 30 * d;
        switch (ways.get(stop)) {
            case SCREEN: if (b[3] > b[2] * .4f) { x = b[0] + b[2] - 46 * d; y = b[1] + 42 * d; } break;   // beside the name
            case WORDS: x = b[0] + b[2] * .87f; y = b[1] + b[3] * .43f; break;      // the lines to read stand at the left
            case VOICE: x = b[0] + b[2] * .5f; y = b[1] - 12 * d; break;            // perched on the edge: it is full of sound
            case FILM: x = b[0] + b[2] * .84f; y = b[1] + b[3] * .5f; break;        // a low strip, all words at the left
            default: break;
        }
        page.light(stop, true);
        bot.flyTo(x, y, () -> {
            if (!round) return;
            bot.setMood(stop % 2 == 0 ? JoybotView.Mood.SHOW : JoybotView.Mood.EXCITED);
            main.postDelayed(onward, stop == ways.size() - 1 ? STAY / 2 : STAY);
        });
    }

    private void finish() {
        round = false;
        main.removeCallbacks(onward);
        page.light(99, false);
        bot.flyTo(bot.getLeft() + bot.getWidth() / 2f, bot.getTop() + bot.getHeight() / 2f, null);
        bot.setMood(JoybotView.Mood.IDLE);
    }

    /** A touch ends his round; the same touch still opens what it is on. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (round && e.getActionMasked() == MotionEvent.ACTION_DOWN) { ended = e.getEventTime(); finish(); }
        return super.dispatchTouchEvent(e);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) { return true; }

    private void take(String way) {
        Way w = Way.of(way);
        if (w == null || off || waiting) return;
        waiting = true;                                    // until it is known whether something is asked
        if (host.take(w)) go();
    }

    /** What was asked is answered with a yes: the page makes room. */
    public void go() {
        if (!off) close(450);
    }

    /** What was asked was put away without an answer: back to the whole page. */
    public void answered() {
        waiting = false;
        if (!off) page.answered();
    }

    /** Back to the lobby, with nothing picked. */
    public void leave() {
        if (!off) close(0);
    }

    private void close(long after) {
        off = true;
        round = false;
        main.removeCallbacks(onward);
        if (key != null) key.remove();
        boolean calm = Motion.reduced(getContext());
        animate().alpha(0).setStartDelay(after).setDuration(calm ? 0 : 200).withEndAction(this::drop).start();
        main.postDelayed(this::drop, after + 900);         // should the page be out of sight and its animation never run
    }

    private void drop() {
        if (getParent() == null) return;
        ((android.view.ViewGroup) getParent()).removeView(this);
        host.gone();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        main.removeCallbacksAndMessages(null);
        off = true;
        page.setFront(false);
    }

    /** What is lit and where he is: for tests. */
    @androidx.annotation.VisibleForTesting
    @NonNull ComicPage page() { return page; }

    /** Which panel this way is. */
    @androidx.annotation.VisibleForTesting
    int at(@NonNull Way w) { return ways.indexOf(w); }

    @androidx.annotation.VisibleForTesting
    boolean touring() { return round; }
}
