package cc.joycreator.avatar.ui;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;

import java.util.ArrayList;
import java.util.List;

/**
 * Frost where the window cannot blur what is behind it (below Android 12, or blur off: the Note 9), checklist 19. The owner's
 * rule: drawers are never opaque, Frost = blur. So the room behind a sheet is copied once as it opens (1/8 size, the window and
 * each GPU stage it shows), blurred as the pilot's {@code #sheet} ({@code backdrop-filter: blur(18px)}) and drawn under the
 * pilot's 72% ground: the room's colours and shapes show, its words do not. When the copy cannot be made the sheet keeps the
 * plain ground it opened with ({@link RoomLook#SHEET_ALPHA_NO_BLUR}).
 * <p>
 * The blur itself is {@link FrostBlur} (plain Java, checked on the PC by SheetFrostTest).
 */
public final class SheetFrost {
    private SheetFrost() {}

    // ── on the phone ──

    /**
     * Puts the frost under {@code sheet}'s ground once the room behind is copied. Does nothing where the window blurs by itself
     * (Android 12 and later with blur on) or before Android 8 (no PixelCopy).
     */
    public static void apply(Context c, View sheet, float dp) {
        if (RoomMenu.blurs(c)) return;
        frost(c, sheet, () -> RoomMenu.ground(sheet.getContext(), dp, RoomLook.SHEET_ALPHA), false, dp, 0, () -> {});
    }

    /**
     * The same frost for a card that lies in the room's own window, on every Android: the window's blur only reaches what is behind
     * a window. {@code ground} is the card's fill over the blurred copy, rounded at all four corners. The card must not show yet
     * (alpha 0), or it would be in its own copy; {@code ready} runs once, copied or not, and shows it. A room that has only just
     * opened has nothing to copy yet (the very first visit), so the card waits up to a second and a half for its first picture.
     */
    static void card(Context c, View card, float dp, java.util.function.Supplier<Drawable> ground, Runnable ready) {
        frost(c, card, ground, true, dp, 15, ready);
    }

    private static void frost(Context c, View sheet, java.util.function.Supplier<Drawable> ground, boolean allRound, float dp, int tries, Runnable ready) {
        if (android.os.Build.VERSION.SDK_INT < 26) {
            ready.run();
            return;
        }
        final java.util.function.Consumer<Boolean> end = copied -> {
            if (copied || tries <= 0) ready.run();                          // (never copied: the plain ground stays)
            else sheet.postDelayed(() -> frost(c, sheet, ground, allRound, dp, tries - 1, ready), 100);
        };
        Activity a = activity(c);
        Window rw = a == null ? null : a.getWindow();
        View decor = rw == null ? null : rw.getDecorView();
        if (decor == null || decor.getWidth() < FrostBlur.SCALE || decor.getHeight() < FrostBlur.SCALE) {
            end.accept(false);
            return;
        }
        try {
            copy(rw, decor, sheet, ground, allRound, dp, end);
        } catch (RuntimeException e) {
            end.accept(false);                                              // (a copy refused, as before the window's first picture)
        }
    }

    @android.annotation.TargetApi(26)
    private static void copy(Window rw, View decor, View sheet, java.util.function.Supplier<Drawable> ground, boolean allRound, float dp, java.util.function.Consumer<Boolean> end) {
        final int W = decor.getWidth(), H = decor.getHeight(), bw = Math.max(1, W / FrostBlur.SCALE), bh = Math.max(1, H / FrostBlur.SCALE);
        final int[] origin = new int[2];
        decor.getLocationOnScreen(origin);
        final List<SurfaceView> stages = new ArrayList<>();
        surfaces(decor, stages);
        final Bitmap win = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        final Bitmap[] gl = new Bitmap[stages.size()];
        final Rect[] at = new Rect[stages.size()];
        final int[] waiting = {1 + stages.size()};
        final boolean[] ok = {true};
        final Handler main = new Handler(Looper.getMainLooper());
        final Runnable done = () -> {
            if (--waiting[0] > 0) return;
            if (!ok[0]) {
                end.accept(false);
                return;
            }
            Bitmap out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas k = new Canvas(out);
            k.drawColor(com.fadcam.ui.faditor.Studio.GROUND);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            for (int i = 0; i < gl.length; i++) if (gl[i] != null) k.drawBitmap(gl[i], null, at[i], p);   // the stages under the window's holes
            k.drawBitmap(win, 0, 0, p);
            int[] px = new int[bw * bh];
            out.getPixels(px, 0, bw, 0, 0, bw, bh);
            FrostBlur.blur(px, bw, bh, FrostBlur.radius(sheet.getResources().getDisplayMetrics().density), FrostBlur.PASSES);
            out.setPixels(px, 0, bw, 0, 0, bw, bh);
            sheet.setBackground(new Frost(out, ground.get(), sheet, new int[]{origin[0], origin[1], W, H}, com.fadcam.ui.faditor.SheetKit.SHEET_RADIUS_DP * dp, allRound));
            end.accept(true);
        };
        PixelCopy.request(rw, win, r -> { if (r != PixelCopy.SUCCESS) ok[0] = false; done.run(); }, main);
        for (int i = 0; i < stages.size(); i++) {
            SurfaceView s = stages.get(i);
            int[] l = new int[2];
            s.getLocationOnScreen(l);
            at[i] = new Rect((l[0] - origin[0]) / FrostBlur.SCALE, (l[1] - origin[1]) / FrostBlur.SCALE, (l[0] - origin[0] + s.getWidth()) / FrostBlur.SCALE, (l[1] - origin[1] + s.getHeight()) / FrostBlur.SCALE);
            final int idx = i;
            gl[i] = Bitmap.createBitmap(Math.max(1, s.getWidth() / FrostBlur.SCALE), Math.max(1, s.getHeight() / FrostBlur.SCALE), Bitmap.Config.ARGB_8888);
            try {
                PixelCopy.request(s, gl[i], r -> { if (r != PixelCopy.SUCCESS) gl[idx] = null; done.run(); }, main);   // (a stage that will not copy: ground there)
            } catch (RuntimeException e) {
                gl[idx] = null;
                done.run();
            }
        }
    }

    private static void surfaces(View v, List<SurfaceView> out) {
        if (!v.isShown() || v.getWidth() < FrostBlur.SCALE || v.getHeight() < FrostBlur.SCALE) return;
        if (v instanceof SurfaceView) out.add((SurfaceView) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) surfaces(((ViewGroup) v).getChildAt(i), out);
    }

    private static Activity activity(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /** The copy, placed where the room is behind the sheet (its rise and scroll not counted: it settles there), then the ground. */
    private static final class Frost extends Drawable {
        private final Bitmap pic;
        private final Drawable ground;
        private final View host;
        private final int[] room;        // the room window on screen: x, y, w, h
        private final float corner, foot;   // the top corners and the bottom ones (0 on a sheet, which ends at the screen's edge)
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Path clip = new Path();

        Frost(Bitmap pic, Drawable ground, View host, int[] room, float corner, boolean allRound) {
            this.pic = pic;
            this.ground = ground;
            this.host = host;
            this.room = room;
            this.corner = corner;
            this.foot = allRound ? corner : 0;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            int x = 0, y = 0;
            View v = host, root = host.getRootView();
            while (v != root) {
                x += v.getLeft();
                y += v.getTop();
                ViewParent pp = v.getParent();
                if (!(pp instanceof View)) break;
                View p = (View) pp;
                x -= p.getScrollX();
                y -= p.getScrollY();
                v = p;
            }
            int[] r = new int[2];
            root.getLocationOnScreen(r);
            x += r[0];
            y += r[1];
            clip.reset();
            clip.addRoundRect(new RectF(b), new float[]{corner, corner, corner, corner, foot, foot, foot, foot}, Path.Direction.CW);
            int save = c.save();
            c.clipPath(clip);
            c.drawBitmap(pic, null, new RectF(room[0] - x, room[1] - y, room[0] - x + room[2], room[1] - y + room[3]), paint);
            c.restoreToCount(save);
            ground.setBounds(b);
            ground.draw(c);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
