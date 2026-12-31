package com.fadcam.ui.dialogkit;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The kit's card (UI-DIALOGS §K): frosted glass with the graffiti, a soft drop shadow at the edge (no keyline), the title tab.
 *
 * <p>The view is bigger than the card by its edge (3 dp each side) and the tab's rise (7 dp on top), so nothing it
 * draws is clipped. {@link #content()} is where the words and buttons go.</p>
 *
 * <p>Glass needs a picture of what is behind: {@link #setBehind} takes a still of the app (PixelCopy, made when
 * the pop-up opens) and blurs it here at 22 dp with saturation 1.2, which is what the page's
 * {@code backdrop-filter: blur(22px) saturate(1.2)} does. With no picture, or on Android before 12, the card is
 * solid (the older-Android look), never see-through without blur.</p>
 */
public final class JoyDialogCard extends FrameLayout {

    private final float d;
    private final CardWall wall;
    private final RectF wallRect = new RectF();
    private final FrameLayout glassClip;
    private final ImageView glass;
    private final LinearLayout content;
    @Nullable private Bitmap behind;
    private float behindScale = 1f;
    private final int[] behindOrigin = new int[2];
    private final int[] here = new int[2];

    public JoyDialogCard(@NonNull Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        wall = new CardWall(c);
        wall.setSolid(true);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        int edge = Math.round(DialogGeometry.EDGE * d);
        int rise = Math.round(DialogGeometry.TAB_RISE * d);
        setPadding(edge, Math.max(edge, rise), edge, edge);

        glassClip = new FrameLayout(c);
        glassClip.setClipToOutline(true);
        glassClip.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), DialogGeometry.CARD_RADIUS * d);
            }
        });
        glass = new ImageView(c);
        glass.setScaleType(ImageView.ScaleType.MATRIX);
        glassClip.addView(glass, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        glassClip.setVisibility(GONE);
        addView(glassClip, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        View tint = new View(c) {
            @Override protected void onDraw(Canvas cv) {
                wallRect.set(0, 0, getWidth(), getHeight());
                wall.drawWall(cv, wallRect);
            }
        };
        tint.setWillNotDraw(false);
        addView(tint, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(DialogGeometry.CARD_PAD * d);
        content.setPadding(pad, pad, pad, pad);
        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        setId(com.fadcam.R.id.dialogkit_card);
    }

    /** The column the words and buttons go in. */
    @NonNull public LinearLayout content() { return content; }

    /** True when the card is drawn solid (older Android, or no picture of what is behind). */
    public boolean isSolid() { return wall.solid(); }

    /**
     * Keeps the whole card as one ready picture. Joybot beside it asks for a new frame at every screen refresh and may draw outside
     * his box, so Android draws the window whole each time: the graffiti, the glass, the words and the buttons were painted anew
     * under him every time he moved. Android paints the picture again by itself, and only where it changed, when something in the
     * card changes. For a card that stands still: while it pops in it is drawn as ever.
     */
    public void keepAsOnePicture() { setLayerType(LAYER_TYPE_HARDWARE, null); }

    /**
     * Room round the wall in whole pixels, rounded up: one ready picture ends where the view ends, and the tab, 18.4 pixels high on
     * many phones, lost its topmost row to a room of 18. The wall itself, the tab and Joybot stay where they are on the screen.
     */
    void roomForOnePicture() {
        int edge = (int) Math.ceil(DialogGeometry.EDGE * d), rise = (int) Math.ceil(DialogGeometry.TAB_RISE * d);
        setPadding(edge, Math.max(edge, rise), edge, edge);
    }

    /** A pill-ish banner wants a rounder card (page: toast radius 24). */
    public void setRadius(float dp) { wall.setRadius(dp * d); invalidate(); }

    /**
     * Use a still of the app behind for the glass.
     *
     * @param still   the picture (may be smaller than the screen)
     * @param scale   how many screen pixels one picture pixel covers
     * @param originX the picture's left edge on screen
     * @param originY its top edge on screen
     */
    public void setBehind(@Nullable Bitmap still, float scale, int originX, int originY) {
        behind = still;
        behindScale = scale;
        behindOrigin[0] = originX;
        behindOrigin[1] = originY;
        boolean glassy = still != null && Build.VERSION.SDK_INT >= 31;
        wall.setSolid(!glassy);
        if (glassy) {
            glass.setImageBitmap(still);
            ColorMatrix sat = new ColorMatrix();
            sat.setSaturation(1.2f);
            float blur = 22f * d;
            glass.setRenderEffect(RenderEffect.createChainEffect(
                    RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(sat)),
                    RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)));
            glassClip.setVisibility(VISIBLE);
            glassClip.setAlpha(0f);
            glassClip.animate().alpha(1f).setDuration(150L).start();
            alignGlass();
        } else {
            glassClip.setVisibility(GONE);
            glass.setImageBitmap(null);
        }
        invalidate();
    }

    private void alignGlass() {
        if (behind == null || glassClip.getVisibility() != VISIBLE) return;
        glassClip.getLocationOnScreen(here);
        Matrix m = new Matrix();
        m.setScale(behindScale, behindScale);
        m.postTranslate(behindOrigin[0] - here[0], behindOrigin[1] - here[1]);
        glass.setImageMatrix(m);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        // Every child fills the wall (inside the padding); the content column is as tall as it needs.
        int pl = getPaddingLeft(), pt = getPaddingTop(), pr = getPaddingRight();
        int w = r - l - pl - pr;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            int h = c == content ? c.getMeasuredHeight() : content.getMeasuredHeight();
            c.layout(pl, pt, pl + w, pt + h);
        }
        post(this::alignGlass);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int inner = w - getPaddingLeft() - getPaddingRight();
        int hMode = MeasureSpec.getMode(hSpec);
        int maxH = hMode == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE / 2
                : MeasureSpec.getSize(hSpec) - getPaddingTop() - getPaddingBottom();
        content.measure(MeasureSpec.makeMeasureSpec(inner, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST));
        int ch = content.getMeasuredHeight();
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c == content || c.getVisibility() == GONE) continue;
            c.measure(MeasureSpec.makeMeasureSpec(inner, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(w, ch + getPaddingTop() + getPaddingBottom());
    }

    /** The wall's rectangle inside this view, in this view's pixels. */
    @NonNull
    public RectF wallRect() {
        return new RectF(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(),
                getPaddingTop() + content.getHeight());
    }

    @Override
    protected void onDraw(Canvas c) {
        wall.drawEdge(c, wallRect());
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        wall.drawTab(c, wallRect());
    }
}
