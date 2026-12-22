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
 * The pile (UX-GRP): reach something hidden behind something else on the picture. A tap where two or more things lie
 * on top of each other works as it always has, and a small chip ("3 here") comes up beside the finger. The chip opens
 * the list, front first, each with its picture. A hold on the picture stays free for what it does today.
 */
final class Pile {

    interface Host {
        /** The chosen object, when one is. */
        @Nullable String selectedId();
        void select(@NonNull TimedItem item);
        @NonNull String name(@NonNull TimedItem item);
        /** The object's own small picture. */
        void thumb(@NonNull Canvas canvas, @NonNull TimedItem item, float w, float h);
        /** The picture's touches mean something else just now (a pen tool, linking). */
        boolean busy();
    }

    private static final long CHIP_MS = 4000L;
    private static final int WIDTH_DP = 232;

    private final FrameLayout root, preview;
    private final PicturePickLayer.Source picture;
    private final PickedSet picked;
    private final Host host;
    private final int slop;
    private final int[] at = new int[2];
    @Nullable private TextView chip;
    @Nullable private View list;
    private final Runnable hideChip = this::dropChip;
    private float downX, downY;
    private boolean tap;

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
     * Watches the window's touches without taking any.
     *
     * @param covered something of ours lies over the picture there
     */
    void watch(@NonNull MotionEvent e, boolean covered) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                tap = !covered && list == null && !inside(chip, downX, downY);
                if (tap) dropChip();
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(e.getX() - downX, e.getY() - downY) > slop) tap = false;
                break;
            case MotionEvent.ACTION_UP:
                if (tap && e.getEventTime() - e.getDownTime() < ViewConfiguration.getLongPressTimeout()) {
                    // After the tap itself has chosen something.
                    root.post(() -> offer(downX, downY));
                }
                tap = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                tap = false;
                break;
            default:
                break;
        }
    }

    private boolean inside(@Nullable View v, float x, float y) {
        if (v == null) return false;
        v.getLocationInWindow(at);
        return x >= at[0] && x <= at[0] + v.getWidth() && y >= at[1] && y <= at[1] + v.getHeight();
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
        // The film alone behind one thing is no pile: every tap would bring the chip.
        if (out.size() < 2) {
            out.clear();
            return out;
        }
        String film = picture.filmAt(px, py);
        if (film != null) out.add(film);
        return out;
    }

    private void offer(float x, float y) {
        if (!preview.isShown() || preview.getRootView() != root.getRootView() || host.busy()) return;
        final List<String> ids = under(x, y);
        if (ids.isEmpty() || !(picked.isPicking() || ids.contains(host.selectedId()))) return;
        dropChip();
        Context c = root.getContext();
        TextView t = new TextView(c);
        t.setText(c.getString(R.string.pile_chip, ids.size()));
        t.setTextColor(Studio.INK);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setPadding(SheetKit.dp(c, 14), 0, SheetKit.dp(c, 14), 0);
        t.setBackground(SheetKit.pillBackground(c, Studio.RAISED));
        t.setElevation(SheetKit.dp(c, 14));
        SheetKit.label(t, c.getString(R.string.pile_desc));
        t.setOnClickListener(v -> {
            float cx = v.getTranslationX(), cy = v.getTranslationY();
            dropChip();
            open(ids, cx, cy);
        });
        int h = SheetKit.dp(c, 44);
        t.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, h, Gravity.TOP | Gravity.START));
        root.getLocationInWindow(at);
        // Beside the finger, not under it; on the other side when there is no room.
        float gap = SheetKit.dp(c, 28), left = x - at[0] + gap, w = t.getMeasuredWidth();
        if (left + w > root.getWidth() - SheetKit.dp(c, 8)) left = x - at[0] - gap - w;
        t.setTranslationX(Math.max(SheetKit.dp(c, 8), left));
        t.setTranslationY(Math.max(SheetKit.dp(c, 8), y - at[1] - h / 2f));
        chip = t;
        root.postDelayed(hideChip, chipMs(c));
    }

    /** Four seconds, or as long as the phone's own "time to take action" setting asks for. */
    private static long chipMs(@NonNull Context c) {
        if (android.os.Build.VERSION.SDK_INT < 29) return CHIP_MS;
        android.view.accessibility.AccessibilityManager am =
                (android.view.accessibility.AccessibilityManager) c.getSystemService(Context.ACCESSIBILITY_SERVICE);
        return am == null ? CHIP_MS : am.getRecommendedTimeoutMillis((int) CHIP_MS,
                android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS
                        | android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT);
    }

    private void dropChip() {
        root.removeCallbacks(hideChip);
        if (chip != null) root.removeView(chip);
        chip = null;
    }

    /** Close the list if it is open (Back). */
    boolean close() {
        dropChip();
        if (list == null) return false;
        root.removeView(list);
        list = null;
        return true;
    }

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
        lp.leftMargin = Math.max(side, Math.min(Math.round(x), root.getWidth() - w - side));
        lp.topMargin = Math.max(side, Math.min(Math.round(y), root.getHeight() - h - side));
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
