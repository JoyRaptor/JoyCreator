package com.fadcam.ui.faditor.tools.sound;

import android.annotation.SuppressLint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

/**
 * GEN-1: a sound card carried by its handle to another place in the stack. The card lifts and follows the finger, the
 * others step aside, and letting go makes one change of order. TalkBack gets the same as two actions, Move up and down.
 */
final class CardDrag implements View.OnTouchListener {
    interface Drop { void to(int index); }

    private final View card;
    private final int index, count;
    private final Drop drop;
    private float fromY;
    private int target;
    private boolean lifted;

    private CardDrag(View card, int index, int count, Drop drop) {
        this.card = card;
        this.index = index;
        this.count = count;
        this.drop = drop;
    }

    /** {@code card} is one of {@code count} cards standing one after another in the same column. */
    @SuppressLint("ClickableViewAccessibility")
    static void on(@NonNull View handle, @NonNull View card, int index, int count, @NonNull String up, @NonNull String down,
                   @NonNull Drop drop) {
        handle.setOnTouchListener(new CardDrag(card, index, count, drop));
        if (index > 0) androidx.core.view.ViewCompat.addAccessibilityAction(handle, up, (v, a) -> { drop.to(index - 1); return true; });
        if (index < count - 1) androidx.core.view.ViewCompat.addAccessibilityAction(handle, down, (v, a) -> { drop.to(index + 1); return true; });
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouch(View handle, MotionEvent e) {
        ViewGroup column = (ViewGroup) card.getParent();
        if (column == null) return false;
        int first = column.indexOfChild(card) - index;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                column.requestDisallowInterceptTouchEvent(true);
                fromY = e.getRawY();
                target = index;
                lifted = true;
                handle.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                card.animate().scaleX(1.02f).scaleY(1.02f).alpha(0.94f).setDuration(120).start();
                card.setTranslationZ(12 * card.getResources().getDisplayMetrics().density);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!lifted) return true;
                int[] tall = new int[count];
                for (int i = 0; i < count; i++) {
                    View c = column.getChildAt(first + i);
                    tall[i] = c.getHeight() + ((ViewGroup.MarginLayoutParams) c.getLayoutParams()).topMargin;
                }
                float dy = e.getRawY() - fromY;
                card.setTranslationY(dy);
                int to = DragRule.landing(index, dy, tall);
                if (to == target) return true;
                target = to;
                handle.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                for (int i = 0; i < count; i++) {
                    if (i == index) continue;
                    float aside = i > index && i <= to ? -tall[index] : i < index && i >= to ? tall[index] : 0;
                    column.getChildAt(first + i).animate().translationY(aside).setDuration(160).start();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (!lifted) return true;
                lifted = false;
                boolean go = e.getActionMasked() == MotionEvent.ACTION_UP && target != index;
                if (go) {
                    drop.to(target);   // the stack is drawn again in its new order
                    return true;
                }
                for (int i = 0; i < count; i++) column.getChildAt(first + i).animate().translationY(0).setDuration(140).start();
                card.animate().scaleX(1f).scaleY(1f).alpha(1f).translationY(0).setDuration(140).start();
                card.setTranslationZ(0);
                return true;
            }
            default:
                return true;
        }
    }
}
