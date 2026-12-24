package com.fadcam.ui.lobby.hero;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

/**
 * The lobby's box in Sprite Lab, MusicScape and TitleScreen before there is anything of the person's own there (owner's
 * picks 2B and 1B 2B, 12-23): the room's own work, already moving, a headline, and under it the two buttons the lobby
 * keeps in its row. Sprite Lab plays a real sheet on a card beside its words; the other two play a recording of a real look,
 * filling the box ({@link HeroDemoFiles}: the clips in {@code assets/lobby_demos}).
 *
 * <p>It covers the box and reaches down behind the buttons ({@link #setReach}); the box keeps its size, so nothing jumps
 * from room to room. It moves and rests by the same rules as every example in the lobby ({@link HeroDemo#moves}).</p>
 */
public final class HeroExample extends FrameLayout {

    /** What a room says and offers. */
    public enum Kind {
        SPRITES(HeroDemo.Room.SPRITELAB, R.string.lobby_ex_sprites, R.string.lobby_ex_sprites_sub,
                R.string.lobby_ex_sprites_quiet, R.string.lobby_ex_sprites_quiet_tip, R.string.lobby_ex_sprites_go, R.string.lobby_ex_sprites_go_tip),
        MUSIC(HeroDemo.Room.MUSICSCAPE, R.string.lobby_ex_music, 0,
                R.string.lobby_ex_music_quiet, R.string.lobby_ex_music_quiet_tip, R.string.lobby_ex_music_go, R.string.lobby_ex_music_go_tip),
        TITLES(HeroDemo.Room.TITLESCREEN, R.string.lobby_ex_titles, 0,
                R.string.lobby_ex_titles_quiet, R.string.lobby_ex_titles_quiet_tip, R.string.lobby_ex_titles_go, R.string.lobby_ex_titles_go_tip);

        final HeroDemo.Room room;
        /** The headline, the line under it (0 = none), the quiet button on the left, the coloured one on the right, and their hover words. */
        public final int title, sub, quiet, quietTip, go, goTip;

        Kind(HeroDemo.Room room, int title, int sub, int quiet, int quietTip, int go, int goTip) {
            this.room = room;
            this.title = title;
            this.sub = sub;
            this.quiet = quiet;
            this.quietTip = quietTip;
            this.go = go;
            this.goTip = goTip;
        }
    }

    /** The sheet Sprite Lab's box plays, and "Try this one" opens: eight drawings of a hop. */
    public static final String SPRITE = "sprite_example/hopping.gif";

    private final ImageView still;
    private final HeroClipPlayer clip;
    private final ImageView card;
    private final LinearLayout words;
    private final TextView title, sub;
    private final float d;
    private final Paint shade = new Paint();
    private int reach, shadeTop = -1, shadeBottom = -1;
    @Nullable private Kind kind;
    @Nullable private HeroSheetDrawable sheet;
    private boolean moves, front;

    public HeroExample(@NonNull Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        still = new ImageView(c);
        still.setScaleType(ImageView.ScaleType.CENTER_CROP);
        still.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(still, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        clip = new HeroClipPlayer(this, still);

        card = new ImageView(c);
        card.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(card);

        words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        title = new TextView(c);
        title.setTextColor(Studio.INK);
        title.setTextSize(19);
        title.setMaxLines(3);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        com.fadcam.ui.type.Type.display(title, com.fadcam.ui.type.Type.BOLD);
        words.addView(title);
        sub = new TextView(c);
        sub.setTextColor(Studio.INK_DIM);
        sub.setTextSize(13.5f);
        sub.setMaxLines(4);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setPadding(0, Math.round(5 * d), 0, 0);
        words.addView(sub);
        addView(words);
        com.fadcam.ui.a11y.QuietMotion.hush(this, card);   // a moving picture is no news for a screen reader
    }

    @Nullable public Kind kind() { return kind; }

    /** Show this room's example (the same one again: it carries on). {@code a}, {@code b} are the room's colours. */
    public void show(@NonNull Kind k, int a, int b, boolean moves) {
        if (k != kind) {
            kind = k;
            clip.stop();
            sheet = null;
            still.setImageDrawable(null);
            card.setImageDrawable(null);
            title.setText(k.title);
            sub.setText(k.sub == 0 ? "" : getContext().getString(k.sub));
            sub.setVisibility(k.sub == 0 ? GONE : VISIBLE);
            card.setVisibility(k == Kind.SPRITES ? VISIBLE : GONE);
            // solid underneath: the lobby's own box ends where the buttons begin, and its edge showed through
            setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{new android.graphics.drawable.ColorDrawable(Studio.GROUND),
                    new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{Studio.alpha(a, 0x47), Studio.alpha(b, 0x2B), Studio.alpha(Studio.GROUND, 0)})}));
            read(k);
            requestLayout();
        }
        this.moves = moves;
        play();
        setVisibility(VISIBLE);
    }

    /** This room has none, or has the person's own: nothing plays. */
    public void hide() {
        if (kind == null) return;
        kind = null;
        clip.stop();
        sheet = null;
        card.setImageDrawable(null);
        still.setImageDrawable(null);
        setVisibility(GONE);
    }

    /** How far below the box it reaches, behind the row of buttons, in pixels. */
    public void setReach(int px) {
        if (reach == px) return;
        reach = px;
        requestLayout();
    }

    /** The lobby is in front ({@code true}), or behind something: nothing moves there. */
    public void setFront(boolean front) {
        this.front = front;
        play();
    }

    private void play() {
        if (sheet != null) sheet.setPlaying(moves && front);
        if (!clip.has()) return;
        if (moves && front) clip.resume();
        else clip.pause();
    }

    // ── the pictures, read off the main thread ───────────────────────────────

    private static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor();
    /** The two clips' first pictures, kept: turning back to a room shows it at once. */
    private static final java.util.Map<Kind, Bitmap> STILLS = new java.util.EnumMap<>(Kind.class);
    @Nullable private static com.fadcam.ui.faditor.gif.GifSheet hop;

    private void read(@NonNull Kind k) {
        final Context app = getContext().getApplicationContext();
        IO.execute(() -> {
            if (k == Kind.SPRITES) {
                com.fadcam.ui.faditor.gif.GifSheet g = hop(app);
                Bitmap b = g == null ? null : Bitmap.createBitmap(g.argb, g.width, g.height, Bitmap.Config.ARGB_8888);
                post(() -> {
                    if (kind != k || b == null) return;
                    long[] ms = new long[g.weights.size()];
                    for (int i = 0; i < ms.length; i++) ms[i] = Math.round(1000.0 * g.weights.get(i) / Math.max(1f, g.fps));
                    sheet = new HeroSheetDrawable(b, g.cols, g.rows, ms.length, ms, false);
                    sheet.setCorner(14 * d);
                    sheet.setPlaying(moves && front);
                    card.setImageDrawable(sheet);
                });
                return;
            }
            Uri file = HeroDemoFiles.clipOf(app, k.room);
            Bitmap known = STILLS.get(k);
            Bitmap first = known != null || file == null ? known : HeroDemoFiles.firstPicture(app, file);
            if (first != null) STILLS.put(k, first);
            post(() -> {
                if (kind != k || first == null) return;    // (no clip: the room's colour, its words and its buttons)
                still.setImageBitmap(first);
                clip.play(file, null);
                play();
            });
        });
    }

    @Nullable
    private static com.fadcam.ui.faditor.gif.GifSheet hop(@NonNull Context c) {
        if (hop != null) return hop;
        try (java.io.InputStream in = c.getAssets().open(SPRITE)) {
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) all.write(buf, 0, n);
            hop = com.fadcam.ui.faditor.gif.GifSheet.of(com.fadcam.ui.faditor.gif.GifDecoder.decode(all.toByteArray()));
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) {
            android.util.Log.w("HeroExample", "no hopping sheet", e);
        }
        return hop;
    }

    // ── where things stand ───────────────────────────────────────────────────

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        // The box gives its height; the example goes on below it.
        int w = MeasureSpec.getSize(wSpec), h = MeasureSpec.getSize(hSpec) + reach;
        int side = Math.round(18 * d), free = Math.max(0, h - reach);
        boolean sprites = kind == Kind.SPRITES;
        int pic = 0;
        if (sprites) {
            pic = Math.round(Math.max(56 * d, Math.min(Math.min(168 * d, free - 24 * d), w * 0.42f)));
            LayoutParams cp = (LayoutParams) card.getLayoutParams();
            cp.width = cp.height = pic;
            cp.leftMargin = side;
            cp.topMargin = Math.max(0, (free - pic) / 2);
            cp.gravity = Gravity.TOP | Gravity.LEFT;
        }
        LayoutParams lp = (LayoutParams) words.getLayoutParams();
        lp.leftMargin = sprites ? side + pic + Math.round(16 * d) : side;
        lp.rightMargin = side;
        lp.width = Math.max(0, w - lp.leftMargin - lp.rightMargin);
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        lp.gravity = (sprites ? Gravity.TOP : Gravity.BOTTOM) | Gravity.LEFT;
        if (sprites) {
            // beside the picture, level with its middle; large text that is taller than the box starts at its top
            words.measure(MeasureSpec.makeMeasureSpec(lp.width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            lp.topMargin = Math.max(0, (free - words.getMeasuredHeight()) / 2);
            lp.bottomMargin = 0;
        } else {
            lp.topMargin = 0;
            lp.bottomMargin = reach;
        }
        super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }

    /** How far the film stands above its place, so that what is in its middle clears the headline (a short box, large text). */
    private float up, shadeUp;

    /** The middle quarter of the film (a title's letters) stays above the headline, as far as half the covered part allows. */
    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        float film = Math.max(getHeight(), getWidth() * 9f / 16f);
        up = kind == Kind.SPRITES ? 0 : Math.max(0, Math.min((reach + words.getHeight()) / 2f, getHeight() / 2f + film * 0.13f - words.getTop()));
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v != card && v != words) v.setTranslationY(-up);
        }
    }

    /** Nothing of it outside itself: the film moved up went over the room's name. */
    @Override
    protected void dispatchDraw(@NonNull Canvas c) {
        int keep = c.save();
        c.clipRect(0, 0, getWidth(), getHeight());
        super.dispatchDraw(c);
        c.restoreToCount(keep);
    }

    /** Over the picture and under the words: a short darkening at the top, and dark behind the headline and the buttons. */
    @Override
    protected boolean drawChild(@NonNull Canvas c, @NonNull View child, long time) {
        if (child == words && kind != Kind.SPRITES) {
            int top = words.getTop() - Math.round(46 * d), bottom = getHeight();
            if (top != shadeTop || bottom != shadeBottom || up != shadeUp) {
                shadeTop = top;
                shadeBottom = bottom;
                shadeUp = up;
                int dark = Studio.alpha(Studio.GROUND, HeroDemo.BAND_ALPHA), none = Studio.alpha(Studio.GROUND, 0);
                shade.setShader(new LinearGradient(0, top, 0, bottom, new int[]{none, dark, dark, up > 0 ? Studio.GROUND : Studio.alpha(Studio.GROUND, 0xD9)},
                        // (moved up, the film ends before the box does: it is all dark by there)
                        new float[]{0f, Math.min(0.6f, 46 * d / Math.max(1, bottom - top)), 0.6f, up > 0 ? Math.max(0.61f, Math.min(1f, (bottom - up - top) / Math.max(1, bottom - top))) : 1f}, Shader.TileMode.CLAMP));
            }
            c.drawRect(0, top, getWidth(), bottom, shade);
        }
        return super.drawChild(c, child, time);
    }
}
