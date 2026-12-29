package cc.joycreator.library;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

import java.util.function.Supplier;

/**
 * "Style, picture, font": the words at the top left of a full-screen card in the preview that open My online library.
 * They show for a moment when the card comes, and again when it is tapped ({@link WayInRule}). They take no touch: it goes
 * through them to whatever is there, so a double tap, a drag and anything lying over the card work as if they weren't.
 */
public final class CardWayIn {

    private static final int SHOWN_MS = 3000;
    /** Above the card and the captions, below a note of the preview's own (7) and the handles (8). */
    private static final float UP_DP = 6.5f;

    private final WayInRule rule = new WayInRule();
    private final View card;
    private final ViewGroup stage;
    private final Supplier<? extends View> handles, note;
    private final Runnable open;
    private final Words words;
    private final Runnable look = this::look;
    private boolean up;

    /**
     * Once for each preview.
     *
     * @param stage   what the whole preview is in
     * @param handles those of an object on top, which has the corner to itself while it is selected
     * @param note    a line at the same corner; the words go below it
     */
    public static void on(@NonNull View card, @NonNull ViewGroup stage, @NonNull Supplier<? extends View> handles,
                          @NonNull Supplier<? extends View> note, @NonNull Runnable open) {
        new CardWayIn(card, stage, handles, note, open);
    }

    @SuppressLint("ClickableViewAccessibility")   // the listener only looks on, and a screen reader presses the words themselves
    private CardWayIn(View card, ViewGroup stage, Supplier<? extends View> handles, Supplier<? extends View> note, Runnable open) {
        this.card = card;
        this.stage = stage;
        this.handles = handles;
        this.note = note;
        this.open = open;
        Context c = card.getContext();
        words = new Words(c);
        words.setOnClickListener(v -> { if (rule.showing(now())) open.run(); });
        stage.addView(words, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START));

        GestureDetector taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                boolean opens = rule.tap(now(), stay());
                look();
                if (opens) CardWayIn.this.open.run();
                return false;
            }
        });
        card.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) rule.down(onWords(e), now());
            taps.onTouchEvent(e);
            return false;
        });
        card.getViewTreeObserver().addOnGlobalLayoutListener(this::look);
        look();
    }

    private static long now() { return SystemClock.uptimeMillis(); }

    /** Someone who listens to the screen, or needs longer, isn't hurried. */
    private long stay() {
        AccessibilityManager a = (AccessibilityManager) card.getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (a == null || !a.isEnabled()) return SHOWN_MS;
        if (a.isTouchExplorationEnabled()) return Long.MAX_VALUE / 2;
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ? SHOWN_MS
                : a.getRecommendedTimeoutMillis(SHOWN_MS, AccessibilityManager.FLAG_CONTENT_TEXT | AccessibilityManager.FLAG_CONTENT_CONTROLS);
    }

    private boolean onWords(@NonNull MotionEvent e) {
        int[] at = new int[2];
        words.getLocationOnScreen(at);
        float x = e.getRawX() - at[0], y = e.getRawY() - at[1];
        return x >= 0 && y >= 0 && x < words.getWidth() && y < words.getHeight();
    }

    /** Whatever changed in the preview: whether the words show now, and where. */
    private void look() {
        rule.free(card.isShown() && !seen(handles.get()) && words.fit(card.getWidth(), card.getHeight()), now(), stay());
        boolean show = rule.showing(now());
        words.removeCallbacks(look);
        if (show) {
            place();
            words.postDelayed(look, Math.min(rule.left(now()), Integer.MAX_VALUE));
        }
        if (show == up) return;
        up = show;
        words.animate().cancel();
        if (show) {
            words.setAlpha(0f);
            words.setVisibility(View.VISIBLE);
            words.animate().alpha(1f).setDuration(150).withEndAction(null);
        } else if (rule.isFree()) {
            words.animate().alpha(0f).setDuration(300).withEndAction(() -> words.setVisibility(View.INVISIBLE));
        } else {
            words.setVisibility(View.INVISIBLE);
        }
    }

    private void place() {
        int[] at = new int[2], from = new int[2];
        card.getLocationInWindow(at);
        stage.getLocationInWindow(from);
        int x = Math.max(0, at[0] - from[0]), y = Math.max(0, at[1] - from[1]);
        View line = note.get();
        if (seen(line)) y = Math.max(y, line.getBottom());
        int room = Math.min(card.getWidth(), stage.getWidth() - x);
        if (room > 0 && words.getMaxWidth() != room) words.setMaxWidth(room);
        words.setTranslationX(x);
        words.setTranslationY(y);
    }

    private static boolean seen(@Nullable View v) { return v != null && v.isShown(); }

    /** The words; what is around them, up to a finger's size, counts as them. */
    private static final class Words extends androidx.appcompat.widget.AppCompatTextView {
        Words(Context c) {
            super(c);
            setText(R.string.card_way_in);
            setContentDescription(c.getString(R.string.card_way_in_tip));
            setTextColor(Studio.INK);
            Type.body(this, Type.MEDIUM);
            setGravity(Gravity.CENTER);
            int finger = SheetKit.dp(c, 48), out = SheetKit.dp(c, 6);
            setMinimumWidth(finger);
            setMinimumHeight(finger);
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(Studio.SURFACE);
            pill.setCornerRadius(SheetKit.dp(c, 18));
            pill.setStroke(Math.max(1, SheetKit.dp(c, 1)), Studio.LINE);
            setBackground(new InsetDrawable(pill, out));
            setPadding(out + SheetKit.dp(c, 12), out + SheetKit.dp(c, 6), out + SheetKit.dp(c, 12), out + SheetKit.dp(c, 6));
            setElevation(UP_DP * getResources().getDisplayMetrics().density);
            setOutlineProvider(null);
            setVisibility(INVISIBLE);
        }

        /** Sideways the preview can be a small window: the letters shrink to it. False when the words can't be whole there. */
        boolean fit(int width, int height) {
            float dp = getResources().getDisplayMetrics().density;
            int room = width - getPaddingLeft() - getPaddingRight();
            TextPaint p = new TextPaint(getPaint());
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13, getResources().getDisplayMetrics()));
            float longest = 0;
            for (String one : getText().toString().split(" ")) longest = Math.max(longest, p.measureText(one));
            float size = WayInRule.letters(p.getTextSize(), longest, room - 1, 11 * dp);
            if (size == 0) return false;
            p.setTextSize(size);
            int tall = StaticLayout.Builder.obtain(getText(), 0, getText().length(), p, room).build().getHeight();
            if (Math.max(getMinimumHeight(), tall + getPaddingTop() + getPaddingBottom()) > height) return false;
            if (getTextSize() != size) setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
            return true;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) { return false; }
    }
}
