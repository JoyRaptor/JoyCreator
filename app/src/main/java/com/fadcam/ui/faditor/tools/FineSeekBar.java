package com.fadcam.ui.faditor.tools;

import com.fadcam.ui.faditor.Studio;

import android.annotation.SuppressLint;
import android.content.Context;
import com.fadcam.R;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.widget.SeekBar;

import androidx.annotation.NonNull;

/**
 * A {@link SeekBar} with a FINE-DRAG ZONE: drag along the bar for the normal sweep, or pull the
 * finger down away from it and keep dragging sideways for {@link #FINE_GAIN}-scale control.
 *
 * <p><b>Why not velocity.</b> JoyRaptor asked for exact values while scrubbing and suggested velocity
 * sensitivity (2026-08-12). Velocity couples precision to how fast you happen to be moving, so the
 * same gesture gives a different result twice in a row and slowing down mid-drag shifts the value
 * under the finger — the control stops being predictable, which is the opposite of what "I need an
 * exact number" asks for. Distance from the bar is a deliberate, held choice instead: the user
 * decides the ratio and it stays put for as long as they hold it there. This is how Resolve and
 * Lightroom do it, and typing the number outright covers the case where even fine is too slow.</p>
 *
 * <p><b>Once fine, fine for the rest of the gesture.</b> Sliding back up does not restore the
 * coarse mapping, because that mapping is ABSOLUTE (the thumb goes where the finger is) while this
 * one is RELATIVE (the thumb moves by a fraction of how far the finger went). Handing control back
 * mid-drag would snap the thumb to the finger, which is precisely the kind of jump the fine mode
 * exists to avoid. Lift and touch again to get the coarse sweep back.</p>
 */
public class FineSeekBar extends SeekBar {

    /** Fine mode moves the value at this fraction of the finger's travel. */
    private static final float FINE_GAIN = 0.2f;

    /** How far below the bar the finger must go before fine mode engages (dp). */
    private static final float FINE_ENTER_DP = 34f;

    private final float density;
    private final Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private boolean fine;
    /** Progress and touch x at the moment fine mode engaged — the relative mapping's origin. */
    private float anchorProgress, anchorX;
    private float downY;
    /**
     * True only while this class is driving {@link #setProgress}, so the row's listener can tell a
     * fine drag (a real user edit) from the playhead-tick refresh that also calls setProgress.
     * Both arrive with {@code fromUser == false}, and without this the fine drag would be silently
     * discarded as a programmatic change.
     */
    private boolean driving;

    /** @see FineGesture */
    private final FineGesture gesture = new FineGesture();
    private OnSeekBarChangeListener rowListener;

    @Override
    public void setOnSeekBarChangeListener(OnSeekBarChangeListener listener) {
        rowListener = listener;
        if (listener == null) {
            super.setOnSeekBarChangeListener(null);
            return;
        }
        super.setOnSeekBarChangeListener(new OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (snapping) return;   // our own magnet move; reported below as the user's value
                if (magnetsNow != null && (fromUser || driving) && getMax() > 0) {
                    int hit = magnetsNow.pull(progress / (float) getMax());
                    if (hit >= 0) {
                        if (magnetsNow.entered()) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        int target = Math.round(magnetsNow.pos(hit) * getMax());
                        if (target != progress) {
                            snapping = true;
                            setProgress(target);
                            snapping = false;
                            rowListener.onProgressChanged(s, target, true);
                            return;
                        }
                    }
                }
                rowListener.onProgressChanged(s, progress, fromUser);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {
                gesture.platformStarted();
                rowListener.onStartTrackingTouch(s);
            }
            @Override public void onStopTrackingTouch(SeekBar s) {
                gesture.platformStopped();
                rowListener.onStopTrackingTouch(s);
            }
        });
    }

    public FineSeekBar(@NonNull Context ctx) {
        super(ctx);
        // least on the left in every language, as on the timeline: in Arabic the knob, its colour and the fine drag
        // each ran their own way
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        density = ctx.getResources().getDisplayMetrics().density;
        hintPaint.setTextSize(9f * density);
        hintPaint.setColor(Studio.ROOM_AVATAR_DEEP);
        ghostRing.setStyle(Paint.Style.STROKE);
        ghostRing.setStrokeWidth(1.5f * density);
        ghostRing.setColor(Studio.INK);
        ghostFill.setStyle(Paint.Style.FILL);
        ghostFill.setColor(Studio.INK);
    }

    /** @see #driving */
    public boolean isFineDriving() { return driving; }

    /** For a row's listener: a change the user made (a drag, a fine drag), not a refresh from the model. */
    public static boolean isUserEdit(@NonNull SeekBar s, boolean fromUser) {
        return fromUser || (s instanceof FineSeekBar && ((FineSeekBar) s).isFineDriving());
    }

    // ── W1-P008: the ghost of the start value and the soft magnets (off unless a row asks) ──
    private boolean magnetsOn;
    private float magnetMin, magnetMax, magnetAngleStep;
    /** This drag's magnets (zero, angle marks, where it started), or null between drags / when off. */
    @androidx.annotation.Nullable private SliderMagnets magnetsNow;
    private boolean snapping;
    private boolean ghostOn;
    /** The ghost ring's track position 0..1, or -1 for none; and its strength, 1 while held, easing to 0. */
    private float ghostAt = -1f, ghostStrength;
    @androidx.annotation.Nullable private android.animation.ValueAnimator ghostFade;
    private final Paint ghostRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ghostFill = new Paint(Paint.ANTI_ALIAS_FLAG);

    /**
     * Soft magnets for a slider showing {@code min}..{@code max}: zero, every {@code angleStep} (0 for none) and
     * where the slider stood when the finger came down. Every value in between stays reachable.
     */
    public void setMagnets(float min, float max, float angleStep) {
        magnetsOn = max > min;
        magnetMin = min;
        magnetMax = max;
        magnetAngleStep = angleStep;
    }

    /** Show a faint ring where the slider stood when the finger came down, fading 0.4 s after release. */
    public void setGhost(boolean on) {
        ghostOn = on;
        if (!on) { ghostAt = -1f; invalidate(); }
    }

    /** The one Studio slider row's slider: ghost and magnets on (W1-P008). */
    public void setStudioRow(float min, float max, float angleStep) {
        setGhost(true);
        setMagnets(min, max, angleStep);
    }

    private void dragBegins() {
        float pos = getMax() > 0 ? getProgress() / (float) getMax() : 0f;
        if (magnetsOn) {
            magnetsNow = SliderMagnets.forRange(magnetMin, magnetMax, magnetAngleStep,
                    magnetMin + (magnetMax - magnetMin) * pos);
        }
        if (ghostOn) {
            if (ghostFade != null) ghostFade.cancel();
            ghostAt = pos;
            ghostStrength = 1f;
            invalidate();
        }
    }

    private void dragEnds() {
        magnetsNow = null;
        if (!ghostOn || ghostAt < 0f) return;
        if (ghostFade != null) ghostFade.cancel();
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(ghostStrength, 0f);
        a.setDuration(400);
        a.addUpdateListener(v -> { ghostStrength = (float) v.getAnimatedValue(); invalidate(); });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator x) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator x) {
                if (cancelled) return;
                ghostAt = -1f;
                invalidate();
            }
        });
        ghostFade = a;
        a.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (ghostFade != null) ghostFade.cancel();
        ghostAt = -1f;
        magnetsNow = null;
        super.onDetachedFromWindow();
    }

    private void drawGhost(@NonNull Canvas canvas) {
        if (ghostAt < 0f || ghostStrength <= 0f) return;
        float w = getWidth() - getPaddingLeft() - getPaddingRight();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float x = getPaddingLeft() + (rtl ? 1f - ghostAt : ghostAt) * w;
        float thumbAt = getMax() > 0 ? getProgress() / (float) getMax() : 0f;
        float tx = getPaddingLeft() + (rtl ? 1f - thumbAt : thumbAt) * w;
        float r = 3.25f * density;
        android.graphics.drawable.Drawable thumb = getThumb();
        float half = thumb != null ? thumb.getIntrinsicWidth() / 2f : r * 2f;
        if (Math.abs(x - tx) < half) return;   // under the thumb the ring would only smudge it
        float y = (getHeight() + getPaddingTop() - getPaddingBottom()) / 2f;
        ghostFill.setAlpha(Math.round(70 * ghostStrength));
        ghostRing.setAlpha(Math.round(190 * ghostStrength));
        canvas.drawCircle(x, y, r, ghostFill);
        canvas.drawCircle(x, y, r, ghostRing);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                fine = false;
                gesture.down();
                downY = e.getY();
                dragBegins();   // before super moves the thumb: the ghost and the start magnet mark where it was
                // Claim the gesture up front. Entering fine mode requires a deliberate VERTICAL
                // drag, and these rows live inside a ScrollView — which would otherwise take the
                // gesture as a scroll before the finger ever got far enough down to qualify.
                // AbsSeekBar only disallows interception once its own slop is passed, which is too
                // late for a movement that is vertical on purpose.
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                break;
            case MotionEvent.ACTION_MOVE: {
                if (!fine && e.getY() - downY > FINE_ENTER_DP * density) {
                    fine = true;
                    anchorProgress = getProgress();
                    anchorX = e.getX();
                    // Before the first value change, so the row can remember what to undo to.
                    if (gesture.enterFine() && rowListener != null) rowListener.onStartTrackingTouch(this);
                    invalidate();
                }
                if (fine) {
                    // Relative: the thumb travels a fraction of the finger's horizontal distance
                    // from where fine mode began. The bar's own width is the reference, so the
                    // ratio means the same thing on a narrow row as on a wide one.
                    int usable = Math.max(1, getWidth() - getPaddingLeft() - getPaddingRight());
                    float perPx = getMax() / (float) usable;
                    float p = anchorProgress + (e.getX() - anchorX) * perPx * FINE_GAIN;
                    int clamped = Math.max(0, Math.min(getMax(), Math.round(p)));
                    driving = true;
                    setProgress(clamped);
                    driving = false;
                    // The parent must not steal a gesture that has deliberately left the bar.
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    return true;
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (fine) {
                    dragEnds();
                    fine = false;
                    // super still thinks it is mid-drag: it saw the DOWN. Swallowing the UP would
                    // leave it pressed with onStopTrackingTouch never called. Handing it the real
                    // UP is worse — AbsSeekBar tracks the touch on UP, which would jump the value
                    // to wherever the finger ended, undoing the whole point of the fine drag. A
                    // CANCEL cleans up without touching progress, which is exactly what is wanted.
                    MotionEvent cancel = MotionEvent.obtain(e);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.onTouchEvent(cancel);
                    cancel.recycle();
                    if (gesture.end() && rowListener != null) rowListener.onStopTrackingTouch(this);
                    invalidate();
                    return true;
                }
                break;
            default:
                break;
        }
        boolean handled = super.onTouchEvent(e);
        int act = e.getActionMasked();
        // After super: the UP's own last move still snaps to a magnet before this drag's magnets go.
        if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) dragEnds();
        return handled;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        drawGhost(canvas);
        if (!fine) return;
        // Said, not guessed at. A precision mode nobody can tell is on reads as a broken slider —
        // the same discoverability complaint the drag affordance drew.
        String label = getContext().getString(R.string.studio_fine_seek_hint);
        canvas.drawText(label, getPaddingLeft(), getHeight() - 1f * density, hintPaint);
    }
}
