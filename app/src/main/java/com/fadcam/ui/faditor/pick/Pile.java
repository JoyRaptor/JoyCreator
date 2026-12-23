package com.fadcam.ui.faditor.pick;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.layers.TimedItem;

import java.util.ArrayList;
import java.util.List;

/**
 * The pile (UX-GRP, the owner's pick G2 of 12-23): reach something hidden behind something else on the picture. Hold
 * where two or more things lie on top of each other and the list of them comes up beside the finger, front first, each
 * with its picture. Slide down to the one you want and let go; or let go at once and tap it. Where only one thing lies,
 * a hold does what it always has.
 */
final class Pile {

    interface Host {
        /** The chosen object, when one is. */
        @Nullable String selectedId();
        void select(@Nullable TimedItem item);
        @NonNull String name(@NonNull TimedItem item);
        /** The object's own small picture. */
        void thumb(@NonNull Canvas canvas, @NonNull TimedItem item, float w, float h);
        /** The picture's touches mean something else just now (a pen tool, linking, a finger on a handle). */
        boolean busy();
        /** The touch that is down is the list's now: whatever it had begun on the picture is called off. */
        void takeTouch();
    }

    /** Before the picture's own holds (a title opens its drawer), so only one of them ever happens. */
    private static final long HOLD_MS = ViewConfiguration.getLongPressTimeout() - 60L;
    private static final int WIDTH_DP = 232;

    private final FrameLayout root, preview;
    private final PicturePickLayer.Source picture;
    private final PickedSet picked;
    private final Host host;
    private final int slop;
    private final int[] at = new int[2];
    @Nullable private View list;
    /** The rows in the list, top to bottom, with what each one does. */
    private final List<View> rowViews = new ArrayList<>();
    private final Runnable hold = this::held;
    private float downX, downY;
    /** The finger that opened the list is still down; {@link #slid} once it has gone looking. */
    private boolean holding, slid;
    private int over = -1;

    Pile(@NonNull FrameLayout root, @NonNull FrameLayout preview, @NonNull PicturePickLayer.Source picture,
         @NonNull PickedSet picked, @NonNull Host host) {
        this.root = root;
        this.preview = preview;
        this.picture = picture;
        this.picked = picked;
        this.host = host;
        slop = ViewConfiguration.get(root.getContext()).getScaledTouchSlop();
    }

    /**
     * Every touch in the window passes here first. Only the one whose hold opened the list is kept from the rest.
     *
     * @param covered something of ours lies over the picture there
     */
    boolean watch(@NonNull MotionEvent e, boolean covered) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                holding = false;
                root.removeCallbacks(hold);
                downX = e.getX();
                downY = e.getY();
                if (!covered && list == null && preview.isShown() && preview.getRootView() == root.getRootView()
                        && inside(preview, downX, downY)) root.postDelayed(hold, HOLD_MS);
                return false;
            case MotionEvent.ACTION_MOVE:
                boolean far = Math.hypot(e.getX() - downX, e.getY() - downY) > slop;
                if (!holding) {
                    if (far) root.removeCallbacks(hold);
                    return false;
                }
                slid |= far;
                if (slid) over(rowAt(e.getY()));
                return true;
            default:
                root.removeCallbacks(hold);
                if (!holding) return false;
                if (e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) return true;
                if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    int at = over;
                    over(-1);
                    if (slid && at >= 0) {
                        rowViews.get(at).performClick();
                        close();        // one was chosen: while picking, the list would stay for a tap
                    } else if (slid) {
                        close();
                    }
                    holding = false;
                } else if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    holding = false;
                    close();
                }
                return true;
        }
    }

    private void held() {
        if (list != null || host.busy() || buried(downX, downY)) return;
        List<String> ids = under(downX, downY);
        if (ids.isEmpty()) return;
        root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        host.takeTouch();
        slid = false;
        over = -1;
        root.getLocationInWindow(at);
        open(ids, downX - at[0], downY - at[1]);
        holding = list != null;
    }

    /** Which row the finger is level with; it need not be on it, so the thumb can stay beside the list. */
    private int rowAt(float windowY) {
        for (int i = 0; i < rowViews.size(); i++) {
            View v = rowViews.get(i);
            v.getLocationInWindow(at);
            if (windowY >= at[1] && windowY < at[1] + v.getHeight()) return i;
        }
        return -1;
    }

    private void over(int row) {
        if (row == over) return;
        if (over >= 0 && over < rowViews.size()) rowViews.get(over).setPressed(false);
        over = row;
        if (row < 0) return;
        rowViews.get(row).setPressed(true);
        root.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
    }

    /** Something else of the editor's lies over the picture at that point: a drawer, a panel, a button. */
    private boolean buried(float x, float y) {
        View v = preview;
        while (v != root && v.getParent() instanceof ViewGroup) {
            ViewGroup p = (ViewGroup) v.getParent();
            int mine = p.indexOfChild(v);
            for (int i = 0; i < p.getChildCount(); i++) {
                View c = p.getChildAt(i);
                boolean above = c.getZ() > v.getZ() || (c.getZ() == v.getZ() && i > mine);
                if (c != v && above && takes(c, x, y)) return true;
            }
            v = p;
        }
        return false;
    }

    private boolean takes(@NonNull View v, float x, float y) {
        if (!v.isShown() || v.getAlpha() == 0f || !inside(v, x, y)) return false;
        if (v.isClickable() || v.getBackground() != null) return true;
        if (!(v instanceof ViewGroup)) return false;
        for (int i = ((ViewGroup) v).getChildCount() - 1; i >= 0; i--) {
            if (takes(((ViewGroup) v).getChildAt(i), x, y)) return true;
        }
        return false;
    }

    private boolean inside(@Nullable View v, float x, float y) {
        if (v == null) return false;
        v.getLocationInWindow(at);
        return x >= at[0] && x <= at[0] + v.getWidth() * v.getScaleX()
                && y >= at[1] && y <= at[1] + v.getHeight() * v.getScaleY();
    }

    /** Everything under a window point, front first; the film clip, behind it all, comes last. */
    @NonNull
    private List<String> under(float x, float y) {
        List<String> out = new ArrayList<>();
        preview.getLocationInWindow(at);
        float s = preview.getScaleX();
        if (s <= 0f) return out;
        float px = (x - at[0]) / s, py = (y - at[1]) / s;
        if (px < 0 || py < 0 || px > preview.getWidth() || py > preview.getHeight()) return out;
        List<String> showing = picture.showing();
        for (int i = showing.size() - 1; i >= 0; i--) if (picture.hit(showing.get(i), px, py)) out.add(showing.get(i));
        // The film alone behind one thing is no pile: every hold would bring the list.
        if (out.size() < 2) {
            out.clear();
            return out;
        }
        String film = picture.filmAt(px, py);
        if (film != null) out.add(film);
        return out;
    }

    /** Close the list if it is open (Back). */
    boolean close() {
        if (list == null) return false;
        root.removeView(list);
        list = null;
        rowViews.clear();
        return true;
    }

    /** Beside the finger at (x, y), the first row level with it, on the side with room. */
    private void open(@NonNull List<String> ids, float x, float y) {
        close();
        Context c = root.getContext();
        LinearLayout rows = new LinearLayout(c);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(0, SheetKit.dp(c, 6), 0, SheetKit.dp(c, 6));
        List<Runnable> paint = new ArrayList<>();
        int n = 0;
        for (String id : ids) {
            TimedItem item = picture.item(id);
            if (item == null) continue;
            n++;
            SheetKit.Row row = SheetKit.row(c, null, host.name(item), false, SheetKit.Trail.CHECK, null);
            ((LinearLayout) row.view).addView(new Thumb(c, item), 0, thumbSize(c));
            Runnable p = () -> SheetKit.paintRow(row,
                    picked.isPicking() ? picked.contains(id) : id.equals(host.selectedId()), true);
            p.run();
            paint.add(p);
            row.view.setOnClickListener(v -> {
                if (picked.isPicking()) {
                    picked.toggle(id);          // several may be wanted: the list stays
                    for (Runnable r : paint) r.run();
                } else {
                    close();
                    // Its drawer is heavy to build: let the frame without the list be drawn first, or the list
                    // stays up while the drawer is being made and the tap looks missed.
                    root.postOnAnimation(() -> root.post(() -> host.select(item)));
                }
            });
            rows.addView(row.view);
            rowViews.add(row.view);
        }
        if (n == 0) return;
        ScrollView scroll = new ScrollView(c);
        scroll.addView(rows);
        scroll.setBackground(SheetKit.cardBackground(c));
        scroll.setClipToOutline(true);
        scroll.setElevation(SheetKit.dp(c, 15));
        // The whole screen behind it closes it, and takes that touch so nothing else moves.
        FrameLayout all = new FrameLayout(c);
        all.setElevation(SheetKit.dp(c, 15));
        all.setClickable(true);
        SheetKit.label(all, c.getString(R.string.pile_close));
        all.setOnClickListener(v -> close());
        int w = SheetKit.dp(c, WIDTH_DP);
        // Its own height, so nothing scrolls until there is more than fits.
        rows.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        int h = Math.min(Math.round(root.getHeight() * 0.6f), rows.getMeasuredHeight());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, Gravity.TOP | Gravity.START);
        int side = SheetKit.dp(c, 8);
        int gap = SheetKit.dp(c, 28);       // clear of the thumb
        int left = Math.round(x) - gap - w;
        if (left < side) left = Math.round(x) + gap;
        lp.leftMargin = Math.max(side, Math.min(left, root.getWidth() - w - side));
        lp.topMargin = Math.max(side, Math.min(Math.round(y) - SheetKit.dp(c, 28), root.getHeight() - h - side));
        all.addView(scroll, lp);
        root.addView(all, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        list = all;
    }

    @NonNull
    private static LinearLayout.LayoutParams thumbSize(@NonNull Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(SheetKit.dp(c, 44), SheetKit.dp(c, 32));
        lp.setMarginEnd(SheetKit.dp(c, 12));
        return lp;
    }

    /** One object's own picture, as the timeline shows it. Pictures load in the background: it looks again a few times. */
    private final class Thumb extends View {
        private final TimedItem item;
        private final RectF box = new RectF();
        private final Path round = new Path();
        private int looks;

        Thumb(@NonNull Context c, @NonNull TimedItem item) {
            super(c);
            this.item = item;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            box.set(0, 0, getWidth(), getHeight());
            round.rewind();
            round.addRoundRect(box, SheetKit.dp(getContext(), 4), SheetKit.dp(getContext(), 4), Path.Direction.CW);
            canvas.clipPath(round);
            canvas.drawColor(Studio.GROUND);
            host.thumb(canvas, item, getWidth(), getHeight());
            if (looks++ < 6) postInvalidateDelayed(250L);
        }
    }
}
