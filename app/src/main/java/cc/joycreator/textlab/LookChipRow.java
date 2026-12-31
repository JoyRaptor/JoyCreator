package cc.joycreator.textlab;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fadcam.joyfolder.SheetName;
import com.fadcam.ui.library.SheetDrawable;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;

/**
 * Looks as picture chips (owner, 2026-11-12): pick a look by seeing it, not by reading its name. Each chip is
 * the look's own moving preview ({@link LookPreview}); a chip not chosen holds its first frame, the chosen one
 * plays and wears the cyan ring. The name is the chip's hover label and spoken description.
 *
 * <p>Memory: a chip not chosen keeps only its first frame (256 x 144); only the chosen chip holds its whole
 * sheet. Studio's look carousel is meant to reuse this row.</p>
 */
public final class LookChipRow extends RecyclerView {

    private static final int CYAN = com.fadcam.ui.faditor.Studio.ARMED, CONTROL = 0xFF1F1F26;

    /** One chip: the look's name, and its sheet once it is made (null until then). */
    public static final class Chip {
        public final String name;
        @Nullable File sheet;
        /** An icon above the name on a chip with no picture ("Plain"), or 0. */
        int icon;
        /** The look this chip shows and the words it wears; null = a chip with no picture to make. */
        @Nullable JSONObject look;
        @NonNull String words = "TEXT";
        /** This phone could not draw it: its name stays, and it is not asked for again. */
        boolean failed;

        public Chip(@NonNull String name) {
            this.name = name;
        }

        /** The row makes this look's picture itself, while it is on screen. */
        @NonNull
        public Chip showing(@NonNull JSONObject look) {
            this.look = look;
            words = look.optString("sample", "TEXT");
            return this;
        }

        @NonNull
        public Chip withIcon(int drawableRes) {
            icon = drawableRes;
            return this;
        }
    }

    private final List<Chip> chips = new ArrayList<>();
    private final LruCache<String, Bitmap> firsts = new LruCache<>(64);
    /** Reads the little pictures; made when first wanted, gone when the row leaves the screen (it may come back: grid to strip). */
    @Nullable private ExecutorService decoder;
    private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private Bitmap chosenSheet;
    @Nullable private String chosenSheetPath;
    private int chosen = -1;
    @Nullable private IntConsumer onPick;

    public LookChipRow(@NonNull Context c) {
        super(c);
        setLayoutManager(new LinearLayoutManager(c, HORIZONTAL, false));
        setAdapter(new ChipAdapter());
        setClipToPadding(false);
        int p = dp(8);
        setPadding(p, p, p, p);
    }

    /** Pictures side by side in a grid that fills its width (TitleScreen's first view, 12-23), or 0 = the row. */
    private int columns;

    public void setGrid(int columns) {
        if (this.columns == columns) return;
        this.columns = columns;
        setLayoutManager(columns > 0 ? new androidx.recyclerview.widget.GridLayoutManager(getContext(), columns)
                : new LinearLayoutManager(getContext(), HORIZONTAL, false));
        setAdapter(new ChipAdapter());
        if (chosen >= 0) scrollToPosition(chosen);
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    public void setChips(@NonNull List<Chip> list) {
        chips.clear();
        chips.addAll(list);
        getAdapter().notifyDataSetChanged();
    }

    public void setOnPick(@Nullable IntConsumer pick) {
        onPick = pick;
    }

    // ---- making the pictures ------------------------------------------------------------------------

    /** Someone can see this row now. Read on the GL thread between the frames of a picture being made. */
    private volatile boolean onScreen;
    /** One picture is being made; the next is asked for when it is done. */
    private boolean making;
    private final Runnable makeNext = this::makeNext;

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        onScreen = visible;
        if (visible) askSoon();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        // a turned phone or a split screen: the grid's pictures are as tall as their new width asks
        if (columns <= 0 || w == ow || main == null) return;
        LinearLayoutManager lm = (LinearLayoutManager) getLayoutManager();
        int top = lm != null ? lm.findFirstVisibleItemPosition() : NO_POSITION;
        main.post(() -> {
            if (columns <= 0) return;
            setAdapter(new ChipAdapter());
            if (top > 0) scrollToPosition(top);
        });
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        askSoon();
    }

    @Override
    public void onScrolled(int dx, int dy) {
        super.onScrolled(dx, dy);
        askSoon();   // other chips are in view now
    }

    private boolean wanted() {
        return onScreen && !still && !LookQuiet.now();
    }

    /** Nothing in this row moves any more, and it makes no more pictures. */
    private volatile boolean still;
    /** SCRATCH: the measurement's switch. */
    public static volatile boolean scratchOn = true;

    /**
     * For good: the chosen look stops where it is and the pictures not made yet are left. The row is about to go, and what it
     * was opened for is being drawn: its moving picture took from that all along.
     */
    public void holdStill() {
        if (!scratchOn) return;
        still = true;
        main.removeCallbacks(makeNext);
        for (int i = 0; i < getChildCount(); i++) {
            android.graphics.drawable.Drawable d = ((ImageView) ((FrameLayout) getChildAt(i)).getChildAt(0)).getDrawable();
            if (d instanceof SheetDrawable) ((SheetDrawable) d).stop();
        }
    }

    private void askSoon() {
        if (main == null) return;   // RecyclerView's own constructor
        main.removeCallbacks(makeNext);
        main.post(makeNext);
    }

    /**
     * The missing pictures of the chips in view, one at a time, while the row is on screen and nothing the person is
     * doing needs the graphics chip ({@link LookQuiet}); until then a chip shows its name. All of them used to be queued at once and went on being drawn after the drawer had closed: about 40
     * moving pictures, which held up Undo and every other thing on screen until they were done (12-22).
     */
    private void makeNext() {
        while (onScreen && !still && !making) {
            Chip c = nextWithoutPicture();
            if (c == null || c.look == null) return;
            if (LookQuiet.now()) {
                main.removeCallbacks(makeNext);
                main.postDelayed(makeNext, 300);
                return;
            }
            making = true;
            TextLabPreviews.get(getContext()).chip(c.look, c.words, this::wanted, f -> {
                making = false;
                if (f != null) {
                    c.sheet = f;
                    int at = chips.indexOf(c);
                    if (at >= 0) getAdapter().notifyItemChanged(at);
                } else if (wanted()) {
                    c.failed = true;
                }
                askSoon();
            });
        }
    }

    @Nullable
    private Chip nextWithoutPicture() {
        LinearLayoutManager lm = (LinearLayoutManager) getLayoutManager();
        int from = lm != null ? lm.findFirstVisibleItemPosition() : NO_POSITION;
        int to = lm != null ? lm.findLastVisibleItemPosition() : NO_POSITION;
        if (from < 0) return null;
        for (int i = from; i <= to && i < chips.size(); i++) if (missing(chips.get(i))) return chips.get(i);
        return null;
    }

    private static boolean missing(@NonNull Chip c) {
        return c.look != null && c.sheet == null && !c.failed;
    }

    public void choose(int i) {
        int old = chosen;
        chosen = i;
        if (old >= 0) getAdapter().notifyItemChanged(old);
        if (i >= 0) {
            getAdapter().notifyItemChanged(i);
            smoothScrollToPosition(i);
        }
    }

    public int chosen() {
        return chosen;
    }

    // ---- pictures ---------------------------------------------------------------------------------

    /** Any time, on the main thread: a row that is moved in the page, or filled as it goes, asks again after its pictures stopped. */
    @NonNull
    private ExecutorService decode() {
        if (decoder == null) decoder = Executors.newSingleThreadExecutor();
        return decoder;
    }

    /** The first frame of a sheet (a chip at rest), decoded alone. */
    private void first(@NonNull File f, @NonNull ImageView into) {
        Bitmap b = firsts.get(f.getPath());
        if (b != null) {
            into.setImageBitmap(b);
            return;
        }
        into.setTag(f.getPath());
        decode().execute(() -> {
            Bitmap got = null;
            SheetName n = SheetName.parse(f.getName());
            try {
                BitmapRegionDecoder d = BitmapRegionDecoder.newInstance(f.getPath(), false);
                int w = d.getWidth() / (n != null ? n.cols : 1), h = d.getHeight() / (n != null ? n.rows : 1);
                got = d.decodeRegion(new Rect(0, 0, w, h), null);
                d.recycle();
            } catch (Exception e) {
                got = null;
            }
            Bitmap r = got;
            main.post(() -> {
                if (r == null) return;
                firsts.put(f.getPath(), r);
                if (f.getPath().equals(into.getTag())) into.setImageBitmap(r);
            });
        });
    }

    /** The whole sheet of the chosen chip, playing. */
    private void playing(@NonNull File f, @NonNull ImageView into) {
        if (chosenSheet != null && f.getPath().equals(chosenSheetPath)) {
            SheetDrawable d = SheetDrawable.of(chosenSheet, f.getName());
            if (d != null) {
                into.setImageDrawable(d);
                if (still) d.stop();   // (an ImageView starts what it is given)
                else d.start();
            }
            return;
        }
        first(f, into);   // hold the first frame while the whole sheet loads
        decode().execute(() -> {
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            main.post(() -> {
                if (b == null) return;
                chosenSheet = b;
                chosenSheetPath = f.getPath();
                int i = chosen;
                if (i >= 0 && i < chips.size() && f.equals(chips.get(i).sheet)) getAdapter().notifyItemChanged(i);
            });
        });
    }

    // ---- the row ----------------------------------------------------------------------------------

    private final class ChipAdapter extends Adapter<ViewHolder> {
        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            FrameLayout ring = new FrameLayout(parent.getContext());
            if (columns > 0) {
                int gap = dp(4), w = (LookChipRow.this.getWidth() - getPaddingLeft() - getPaddingRight()) / columns - 2 * gap;
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(dp(67), w * 9 / 16));
                lp.setMargins(gap, gap, gap, gap);
                ring.setLayoutParams(lp);
            } else {
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(dp(116), dp(67));
                lp.setMarginEnd(dp(6));
                ring.setLayoutParams(lp);
            }
            int r = dp(2);
            ring.setPadding(r, r, r, r);
            ImageView pic = new ImageView(parent.getContext());
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setBackgroundColor(CONTROL);
            pic.setClipToOutline(true);
            pic.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(6));
                }
            });
            ring.addView(pic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            // a chip with no picture (yet, or ever: "Plain") says what it is in words
            android.widget.TextView word = new android.widget.TextView(parent.getContext());
            word.setTextColor(0xFFD4D4D8);
            word.setTextSize(12);
            word.setGravity(android.view.Gravity.CENTER);
            word.setMaxLines(2);
            ring.addView(word, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return new ViewHolder(ring) {};
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder h, int i) {
            Chip c = chips.get(i);
            FrameLayout ring = (FrameLayout) h.itemView;
            ImageView pic = (ImageView) ring.getChildAt(0);
            boolean on = i == chosen;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(8));
            bg.setColor(on ? CYAN : 0x00000000);
            ring.setBackground(bg);
            ring.setContentDescription(c.name);
            // every button gets a hover label (stylus and mouse)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) ring.setTooltipText(c.name);
            ring.setSelected(on);
            ring.setOnClickListener(v -> {
                int at = h.getBindingAdapterPosition();
                if (at == NO_POSITION) return;
                choose(at);
                if (onPick != null) onPick.accept(at);
            });
            pic.setImageDrawable(null);
            pic.setTag(null);
            android.widget.TextView word = (android.widget.TextView) ring.getChildAt(1);
            word.setText(c.name);
            android.graphics.drawable.Drawable ic = null;
            if (c.icon != 0) {
                ic = word.getContext().getDrawable(c.icon).mutate();
                ic.setTint(0xFFD4D4D8);
                ic.setBounds(0, 0, dp(20), dp(20));
                word.setCompoundDrawablePadding(dp(4));
            }
            word.setCompoundDrawablesRelative(null, ic, null, null);
            word.setVisibility(c.sheet == null ? View.VISIBLE : View.GONE);
            if (c.sheet == null) return;
            if (on) playing(c.sheet, pic);
            else first(c.sheet, pic);
        }

        @Override
        public int getItemCount() {
            return chips.size();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        onScreen = false;
        main.removeCallbacks(makeNext);
        if (decoder != null) decoder.shutdownNow();
        decoder = null;
    }
}
