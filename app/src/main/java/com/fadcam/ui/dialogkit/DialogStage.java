package com.fadcam.ui.dialogkit;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * The whole-window layer a kit pop-up lives in: places the card for the screen's shape and Joybot in his seat
 * (UI-DIALOGS §K "Screen shapes"), keeps both above the system bars and the keyboard, and turns a tap beside the
 * card into "cancel" when the pop-up allows it.
 */
@SuppressLint("ViewConstructor")
public final class DialogStage extends ViewGroup {

    private final float d;
    private final JoyDialogCard card;
    @Nullable private final DialogJoybot joybot;
    private final DialogKind.Seat seat;
    private final float botDp;
    @Nullable private Runnable outside;
    private final int[] at = new int[2];
    private final DisplayMetrics screen = new DisplayMetrics();
    private Insets insets = Insets.NONE;
    private int covered;    // what the keyboard hides from the bottom, which Android 10 leaves out of the insets

    public DialogStage(@NonNull Context c, @NonNull JoyDialogCard card, @Nullable DialogJoybot joybot,
                       @NonNull DialogKind.Seat seat, float botDp) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        this.card = card;
        this.joybot = joybot;
        this.seat = joybot == null ? DialogKind.Seat.NONE : seat;
        this.botDp = botDp;
        setClipChildren(false);
        setClipToPadding(false);
        addView(card);
        if (joybot != null) addView(joybot);
        ViewCompat.setOnApplyWindowInsetsListener(this, (v, w) -> {
            insets = w.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime()
                    | WindowInsetsCompat.Type.displayCutout());
            requestLayout();
            return WindowInsetsCompat.CONSUMED;
        });
        KeyboardCover.watch(this, px -> {
            covered = px;
            requestLayout();
        });
    }

    /** What a tap beside the card does (cancel), or null to ignore it. */
    public void setOutside(@Nullable Runnable r) { outside = r; }

    /**
     * How much of the window's bottom the card must stay clear of: the bars, or the keyboard when it is up. A window
     * that already ends above the keyboard (Android 11, a box floating over other apps) is told about it all the same;
     * counting it twice squeezed the box until the line being typed was cut off (emulator, 12-22).
     */
    private int bottomInset(int height) {
        getLocationOnScreen(at);
        if (getDisplay() == null) return Math.max(insets.bottom, covered);
        getDisplay().getRealMetrics(screen);
        int given = Math.max(0, screen.heightPixels - at[1] - height);
        return Math.max(insets.bottom - given, covered);
    }

    private float[] placement() {
        float w = (getWidth() > 0 ? getWidth() : getMeasuredWidth()) / d;
        float h = (getHeight() > 0 ? getHeight() : getMeasuredHeight()) / d;
        float usableW = w - (insets.left + insets.right) / d;
        float usableH = h - (insets.top + bottomInset(Math.round(h * d))) / d;
        return DialogGeometry.cardPlacement(usableW, usableH);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec), h = MeasureSpec.getSize(hSpec);
        setMeasuredDimension(w, h);
        int bottom = bottomInset(h);
        float[] p = DialogGeometry.cardPlacement((w - insets.left - insets.right) / d, (h - insets.top - bottom) / d);
        int edgeX = card.getPaddingLeft() + card.getPaddingRight();
        int cw = Math.round(p[1] * d) + edgeX;
        int roomH = h - insets.top - bottom - Math.round(bottomGap(p[2]) * d) - Math.round(24 * d);
        card.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.max(0, roomH), MeasureSpec.AT_MOST));
        if (joybot != null) {
            int s = Math.round(botDp * d);
            joybot.measure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY));
        }
    }

    /** Distance from the bottom: a yes/no rises to make room for Joybot under the card. */
    private float bottomGap(float base) {
        if (seat == DialogKind.Seat.UNDER) return Math.max(base, DialogGeometry.underRise(botDp));
        if (seat == DialogKind.Seat.CORNER) return Math.max(base, DialogGeometry.cornerHang(botDp));
        return base;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float[] p = placement();
        int cardL = insets.left + Math.round(p[0] * d) - card.getPaddingLeft();
        int wallBottom = (b - t) - bottomInset(b - t) - Math.round(bottomGap(p[2]) * d);
        int cardB = wallBottom + card.getPaddingBottom();
        int cardT = cardB - card.getMeasuredHeight();
        card.layout(cardL, cardT, cardL + card.getMeasuredWidth(), cardB);
        if (joybot == null) return;
        int wallL = cardL + card.getPaddingLeft();
        float wallW = (card.getMeasuredWidth() - card.getPaddingLeft() - card.getPaddingRight()) / d;
        float[] cell = seat == DialogKind.Seat.UNDER ? DialogGeometry.underCell(botDp, wallW) : DialogGeometry.cornerCell(botDp);
        int jl = wallL + Math.round(cell[0] * d), jt = wallBottom + Math.round(cell[1] * d);
        joybot.layout(jl, jt, jl + joybot.getMeasuredWidth(), jt + joybot.getMeasuredHeight());
    }

    /** His seat in window coordinates, for {@link DialogJoybot#arrive}. */
    @NonNull
    public Rect seatOnScreen() {
        Rect out = new Rect();
        if (joybot != null) joybot.getGlobalVisibleRect(out);
        return out;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP && outside != null) {
            float x = e.getX(), y = e.getY();
            boolean inCard = x >= card.getLeft() && x < card.getRight() && y >= card.getTop() && y < card.getBottom();
            if (!inCard) outside.run();
        }
        return true;    // a modal layer: nothing behind it takes the touch
    }

    @NonNull public JoyDialogCard card() { return card; }

    @Nullable public DialogJoybot joybot() { return joybot; }

    /** True when {@code v} is inside the card (for tests and the bench). */
    public boolean holds(@NonNull View v) {
        for (View p = v; p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) if (p == card) return true;
        return false;
    }
}
