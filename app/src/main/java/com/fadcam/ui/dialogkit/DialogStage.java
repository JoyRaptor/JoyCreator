package com.fadcam.ui.dialogkit;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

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
@SuppressLint({"ViewConstructor", "RtlHardcoded"})
public final class DialogStage extends ViewGroup {

    private final float d;
    private final JoyDialogCard card;
    @Nullable private final DialogJoybot joybot;
    /**
     * Joybot's box, two deep because a view is cut to its box by its parent: {@code box} cuts {@code room}, and in there he may
     * reach out of his own. He asks for a new picture at every screen refresh, and for a view that is not cut Android has the
     * whole window drawn again; so it is only this box.
     */
    @Nullable private final FrameLayout box, room;
    /** Room round him in it, dp: his sparks fly up to 96 dp from his middle, a roll goes 72 dp aside. */
    private static final float ROOM = 96f;
    private int way;
    /** SCRATCH: the measurement's switch. */
    public static boolean scratchOn = true;
    private final DialogKind.Seat seat;
    private final float botDp;
    @Nullable private Runnable outside;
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
        box = joybot == null ? null : new FrameLayout(c);
        room = joybot == null ? null : new FrameLayout(c);
        if (joybot != null) {
            box.setClipChildren(false);     // until he has landed
            room.setClipChildren(false);
            room.addView(joybot, new FrameLayout.LayoutParams(0, 0));
            box.addView(room);
            addView(box);
        }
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

    /** How much of the window's bottom the card must stay clear of: the bars, or the keyboard when it is up. */
    private int bottomInset() { return Math.max(insets.bottom, covered); }

    private float[] placement() {
        float w = (getWidth() > 0 ? getWidth() : getMeasuredWidth()) / d;
        float h = (getHeight() > 0 ? getHeight() : getMeasuredHeight()) / d;
        float usableW = w - (insets.left + insets.right) / d;
        float usableH = h - (insets.top + bottomInset()) / d;
        return DialogGeometry.cardPlacement(usableW, usableH);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec), h = MeasureSpec.getSize(hSpec);
        setMeasuredDimension(w, h);
        float[] p = DialogGeometry.cardPlacement((w - insets.left - insets.right) / d, (h - insets.top - bottomInset()) / d);
        int edgeX = card.getPaddingLeft() + card.getPaddingRight();
        int cw = Math.round(p[1] * d) + edgeX;
        int roomH = h - insets.top - bottomInset() - Math.round(bottomGap(p[2]) * d) - Math.round(24 * d);
        card.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.max(0, roomH), MeasureSpec.AT_MOST));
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
        int wallBottom = (b - t) - bottomInset() - Math.round(bottomGap(p[2]) * d);
        int cardB = wallBottom + card.getPaddingBottom();
        int cardT = cardB - card.getMeasuredHeight();
        card.layout(cardL, cardT, cardL + card.getMeasuredWidth(), cardB);
        if (joybot == null) return;
        int wallL = cardL + card.getPaddingLeft();
        float wallW = (card.getMeasuredWidth() - card.getPaddingLeft() - card.getPaddingRight()) / d;
        float[] cell = seat == DialogKind.Seat.UNDER ? DialogGeometry.underCell(botDp, wallW) : DialogGeometry.cornerCell(botDp);
        int jl = wallL + Math.round(cell[0] * d), jt = wallBottom + Math.round(cell[1] * d);
        int s = Math.round(botDp * d), out = Math.round(ROOM * d);
        int bl = Math.max(0, jl - out), bt = Math.max(0, jt - out);
        int br = Math.max(bl, Math.min(r - l, jl + s + out)), bb = Math.max(bt, Math.min(b - t, jt + s + out));
        FrameLayout.LayoutParams at = (FrameLayout.LayoutParams) joybot.getLayoutParams();
        at.width = at.height = s;
        at.gravity = Gravity.TOP | Gravity.LEFT;
        at.leftMargin = jl - bl;
        at.topMargin = jt - bt;
        box.forceLayout();
        room.forceLayout();
        box.measure(MeasureSpec.makeMeasureSpec(br - bl, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(bb - bt, MeasureSpec.EXACTLY));
        box.layout(bl, bt, br, bb);
    }

    /** He is on his way in, from anywhere on the screen: nothing of him is cut until what this gives is run, in his seat. */
    @NonNull
    Runnable coming() {
        final int now = ++way;
        if (box != null) box.setClipChildren(false);
        return () -> { if (box != null && now == way && scratchOn) box.setClipChildren(true); };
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
