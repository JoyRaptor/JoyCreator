package cc.joycreator.portal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The wall he made, painted once for every size of window and shared by all of Portal's screens. To paint it takes a sixth of a
 * second on an older phone: done while a screen opens, that stands between the finger and what it set moving.
 */
final class PortalWall extends Drawable {
    private static final class Made {
        PortalLook look;
        Bitmap bitmap;
        boolean wanted;
    }

    /** Upright and on its side; a third for a window that is split. */
    private static final int MOST = 3;
    private static final Map<String, Made> ALL = new LinkedHashMap<>(4, .75f, true);
    private static final ExecutorService PAINTER = Executors.newSingleThreadExecutor(r -> new Thread(r, "portal-wall"));
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Context app;
    private final float dp;
    private final Paint paint = new Paint();

    PortalWall(Context c) {
        app = c.getApplicationContext();
        dp = c.getResources().getDisplayMetrics().density;
    }

    /** Have it at hand for a window of this size. Main thread, as all here but the painting. */
    static void ready(Context c, int w, int h) {
        if (w <= 0 || h <= 0) return;
        Made m = made(w, h);
        if (m.look != PortalLook.of(c)) paint(c.getApplicationContext(), c.getResources().getDisplayMetrics().density, m, w, h, null);
    }

    private static Made made(int w, int h) {
        String key = w + "x" + h;
        Made m = ALL.get(key);
        if (m == null) {
            ALL.put(key, m = new Made());
            Iterator<String> oldest = ALL.keySet().iterator();
            if (ALL.size() > MOST) {
                oldest.next();
                oldest.remove();
            }
        }
        return m;
    }

    private static Bitmap paint(PortalLook look, float dp, int w, int h, @Nullable Bitmap lines) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        look.backdrop(new Canvas(b), dp, w / dp, h / dp, lines);
        b.prepareToDraw();
        return b;
    }

    private static void paint(Context app, float dp, Made m, int w, int h, @Nullable Runnable then) {
        if (m.wanted) return;
        m.wanted = true;
        PortalLook look = PortalLook.of(app), own = PortalLook.again(app);      // one of its own: a look draws with its own brush
        PAINTER.execute(() -> {
            Bitmap b = paint(own, dp, w, h, PortalSkin.graffiti(app));
            MAIN.post(() -> {
                m.wanted = false;
                m.look = look;
                m.bitmap = b;
                if (then != null) then.run();
            });
        });
    }

    @Override public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        Made m = made(b.width(), b.height());
        if (m.bitmap == null) {                         // nobody asked in time
            m.look = PortalLook.of(app);
            m.bitmap = paint(m.look, dp, b.width(), b.height(), PortalSkin.graffiti(app));
        } else if (m.look != PortalLook.of(app)) {      // he changed it: the one from before stands until the new one is there
            paint(app, dp, m, b.width(), b.height(), this::invalidateSelf);
        }
        canvas.drawBitmap(m.bitmap, b.left, b.top, paint);
    }

    @Override public void setAlpha(int alpha) { }

    @Override public void setColorFilter(@Nullable ColorFilter filter) { }

    @Override public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
