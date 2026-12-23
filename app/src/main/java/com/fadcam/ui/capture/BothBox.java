package com.fadcam.ui.capture;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.Size;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.media.CameraSizes;
import com.fadcam.ui.faditor.Studio;

/**
 * Two cameras at once: the small camera's place on Capture's picture. Tap it to swap the cameras, drag it to a corner,
 * pinch it to size it, hold it for its other settings; before a take and during one. Between takes one camera runs, so
 * the box stands there as a glass card naming the other; during a take the recorder draws the real picture in the same
 * place and the box is only there for the fingers.
 */
@SuppressLint("ViewConstructor")
final class BothBox extends FrameLayout {

    interface Host {
        void onSwap();
        /** The corner or the size was changed and saved. */
        void onPlaced();
        void onMore();
    }

    private static final long SETTLE_MS = 160L;

    private final SharedPreferencesManager prefs;
    private final Host host;
    private final LinearLayout card;
    private final ImageView icon;
    private final TextView word;
    private final GestureDetector taps;
    private final int slop;
    private boolean filming, wide;
    /** This touch is a drag, or a pinch: never also a tap. */
    private boolean dragging, pinching;
    /** Two fingers on the picture with the box between them: they mean the box. */
    private boolean astride;
    private boolean lifted;
    private float toX = -1f, toY = -1f;
    private String look = "";
    private float downX, downY, seatX, seatY, spread;
    private DualCameraConfig.PipSize pinchFrom = DualCameraConfig.PipSize.MEDIUM;

    BothBox(@NonNull Context c, @NonNull Host host) {
        super(c);
        this.host = host;
        prefs = SharedPreferencesManager.getInstance(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setId(R.id.capture_both_box);
        setLayoutParams(new LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        setVisibility(GONE);
        setFocusable(true);

        card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        icon = new ImageView(c);
        icon.setColorFilter(Studio.INK);
        card.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));
        word = new TextView(c);
        word.setTextSize(12);
        word.setTextColor(Studio.INK);
        word.setTypeface(ResourcesCompat.getFont(c, R.font.joy_body));
        word.setGravity(Gravity.CENTER);
        word.setMaxLines(1);
        word.setIncludeFontPadding(false);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = dp(6);
        card.addView(word, wp);
        card.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        addView(card, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setOnClickListener(v -> host.onSwap());
        setOnLongClickListener(v -> {
            host.onMore();
            return true;
        });
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(@NonNull MotionEvent e) { return true; }

            @Override public boolean onSingleTapUp(@NonNull MotionEvent e) { return performClick(); }

            @Override public void onLongPress(@NonNull MotionEvent e) {
                if (!isLongClickable()) return;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                performLongClick();
            }
        });
    }

    /** Two fingers on it: the nearest of the three sizes, with a tick at each. */
    private void pinch(@NonNull MotionEvent e) {
        float apart = (float) Math.hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0));
        DualCameraConfig now = prefs.getDualCameraConfig();
        if (e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) {
            pinching = true;
            spread = Math.max(apart, dp(24));
            pinchFrom = now.getPipSize();
            return;
        }
        DualCameraConfig.PipSize want = BothRule.size(pinchFrom, apart / spread);
        if (want == now.getPipSize()) return;
        prefs.saveDualCameraConfig(new DualCameraConfig.Builder(now).pipSize(want).build());
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        seat(true);
        host.onPlaced();
    }

    /**
     * @param filming the recorder is drawing the small camera itself
     * @param wide    the film lies on its side
     */
    void show(boolean filming, boolean wide) {
        this.filming = filming;
        this.wide = wide;
        setVisibility(VISIBLE);
        if (dragging || pinching) return;
        paint();
        seat(false);
    }

    void hide() {
        setVisibility(GONE);
    }

    private void paint() {
        DualCameraConfig k = prefs.getDualCameraConfig();
        boolean front = k.getPrimaryCamera() == DualCameraConfig.PrimaryCamera.BACK;       // the small one is the other
        String name = getContext().getString(front ? R.string.capture_ui_front_short : R.string.capture_ui_back_short);
        String says = getContext().getString(R.string.capture_both_box, name);
        if (!says.contentEquals(String.valueOf(getContentDescription()))) {
            setContentDescription(says);
            icon.setImageResource(front ? R.drawable.capture_lens_front : R.drawable.capture_lens_wide);
            word.setText(name);
        }
        boolean glass = !filming || lifted;
        // As the film draws it: corners of 8% and a white edge of 2% of the short side.
        float side = Math.min(getLayoutParams().width, getLayoutParams().height);
        String now = glass + " " + side + k.isRoundPipCorners() + k.isShowPipBorder();
        if (now.equals(look)) return;
        look = now;
        card.setVisibility(glass ? VISIBLE : INVISIBLE);
        if (!glass) {
            setBackground(null);
            return;
        }
        GradientDrawable g = new GradientDrawable();
        g.setColor(CaptureFull.GLASS);
        if (k.isRoundPipCorners()) g.setCornerRadius(side * 0.08f);
        if (k.isShowPipBorder()) g.setStroke(Math.max(1, Math.round(side * 0.02f)), 0xFFFFFFFF);
        setBackground(g);
    }

    private void seat(boolean gently) {
        View p = (View) getParent();
        if (p == null || p.getWidth() == 0 || p.getHeight() == 0) return;
        DualCameraConfig k = prefs.getDualCameraConfig();
        Size film = CameraSizes.film(getContext(), prefs, CameraSizes.id(getContext(), prefs, CaptureCamera.big(getContext())));
        int a = Math.max(film.getWidth(), film.getHeight()), b = Math.min(film.getWidth(), film.getHeight());
        float[] r = BothRule.seat(p.getWidth(), p.getHeight(), wide ? a : b, wide ? b : a, k.getPipPosition(),
                k.getPipSize(), k.getPipMarginDp() * getResources().getDisplayMetrics().density);
        ViewGroup.LayoutParams lp = getLayoutParams();
        int w = Math.round(r[2] - r[0]), h = Math.round(r[3] - r[1]);
        if (lp.width != w || lp.height != h) {
            lp.width = w;
            lp.height = h;
            setLayoutParams(lp);
            paint();
        }
        if (!gently && r[0] == toX && r[1] == toY) return;       // there, or on its way
        toX = r[0];
        toY = r[1];
        if (gently) {
            animate().translationX(r[0]).translationY(r[1]).setDuration(SETTLE_MS).start();
        } else {
            animate().cancel();
            setTranslationX(r[0]);
            setTranslationY(r[1]);
        }
    }

    @SuppressLint("ClickableViewAccessibility")      // the detector's tap calls performClick
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
            animate().cancel();
            downX = e.getRawX();
            downY = e.getRawY();
            seatX = getTranslationX();
            seatY = getTranslationY();
            dragging = pinching = false;
        }
        if (e.getPointerCount() == 2 && !dragging
                && (what == MotionEvent.ACTION_POINTER_DOWN || what == MotionEvent.ACTION_MOVE && pinching)) {
            if (!pinching) notATap(e);
            pinch(e);
            return true;
        }
        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
        if (what == MotionEvent.ACTION_MOVE && !dragging && !pinching && Math.hypot(dx, dy) > slop) {
            dragging = lifted = true;
            notATap(e);
            paint();
        }
        if (!dragging && !pinching) taps.onTouchEvent(e);
        else if (dragging && what == MotionEvent.ACTION_MOVE) {
            View p = (View) getParent();
            setTranslationX(clamp(seatX + dx, p.getWidth() - getWidth()));
            setTranslationY(clamp(seatY + dy, p.getHeight() - getHeight()));
        }
        if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) {
            if (dragging) drop(what == MotionEvent.ACTION_UP);
            dragging = pinching = false;
        }
        return true;
    }

    /** A touch on the picture round the box: true when it is a pinch with the box between the fingers, and used here. */
    boolean between(@NonNull MotionEvent e) {
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) astride = false;
        if (what == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2 && getVisibility() == VISIBLE) {
            float x = (e.getX(0) + e.getX(1)) / 2f - getTranslationX(), y = (e.getY(0) + e.getY(1)) / 2f - getTranslationY();
            astride = x >= 0 && y >= 0 && x < getWidth() && y < getHeight();
        }
        if (!astride) return false;
        if (e.getPointerCount() == 2 && (what == MotionEvent.ACTION_POINTER_DOWN || what == MotionEvent.ACTION_MOVE)) pinch(e);
        if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) pinching = false;
        return true;
    }

    private void notATap(@NonNull MotionEvent e) {
        MotionEvent no = MotionEvent.obtain(e);
        no.setAction(MotionEvent.ACTION_CANCEL);
        taps.onTouchEvent(no);
        no.recycle();
    }

    private void drop(boolean keep) {
        View p = (View) getParent();
        lifted = false;
        DualCameraConfig now = prefs.getDualCameraConfig();
        DualCameraConfig.PipPosition at = BothRule.corner(getTranslationX() + getWidth() / 2f,
                getTranslationY() + getHeight() / 2f, p.getWidth(), p.getHeight());
        if (keep && at != now.getPipPosition()) {
            prefs.saveDualCameraConfig(new DualCameraConfig.Builder(now).pipPosition(at).build());
            host.onPlaced();
        }
        paint();
        seat(true);
    }

    private static float clamp(float v, float most) {
        return Math.max(0f, Math.min(Math.max(0f, most), v));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
