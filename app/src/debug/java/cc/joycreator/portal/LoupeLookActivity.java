package cc.joycreator.portal;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.fadcam.R;

import org.json.JSONArray;

/**
 * The loupe over a painted computer screen with one window, no computer: a finger on the window's bar or edge takes it along, as
 * the PC's answer to "feel" makes it. The live screen's own fingers ({@link PortalSight}) and its own loupe.
 */
public final class LoupeLookActivity extends Activity implements SurfaceHolder.Callback {
    private static final int W = 1920, H = 1080;
    private final int[] box = {420, 240, 1380, 800};      // the window: left, top, right, bottom
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private SurfaceView surface;
    private PortalLoupe loupe;
    private PortalSight sight;
    private View over;
    private double u = .5, v = .5;
    private int fromX, fromY;
    private int[] was;
    private String what = "none", kind = "";
    private boolean rested;
    private float fx, fy;

    @Override protected void onCreate(Bundle saved) {
        setTheme(R.style.Theme_FadCam_JoyCreator);
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        PortalSkin.night(getWindow());
        FrameLayout stage = new FrameLayout(this);
        stage.setFitsSystemWindows(true);
        stage.setBackground(PortalSkin.wall(this));
        setContentView(stage);
        surface = new SurfaceView(this);
        surface.getHolder().setFixedSize(W, H);
        surface.getHolder().addCallback(this);
        stage.addView(surface, new FrameLayout.LayoutParams(1, 1));
        float density = getResources().getDisplayMetrics().density;
        sight = new PortalSight(new PortalSight.Out() {
            @Override public void point(double nu, double nv) {
                u = nu;
                v = nv;
                pull();
            }

            @Override public void button(String name, boolean down) {
                Log.i("LoupeLook", name + (down ? " down " : " up ") + what);
                if (down) {
                    fromX = (int) (u * W);
                    fromY = (int) (v * H);
                    was = box.clone();
                } else {
                    was = null;
                }
            }

            @Override public void scroll(int dx, int dy) { }

            @Override public void moved() { }

            @Override public void feel(double nu, double nv) {
                double reach = 14 * density / sight.width() * W;
                over.postDelayed(() -> answer(nu * W, nv * H, reach), 40);      // the way there and back
            }
        }, density);
        over = new View(this) {
            @Override public boolean onTouchEvent(MotionEvent e) {
                touched(e);
                return true;
            }
        };
        stage.addView(over);
        loupe = new PortalLoupe(this, surface, (c, x, y, mu, mv, wide, tall) ->
                pointer(c, (float) (x + (u - mu) * wide), (float) (y + (v - mv) * tall), (float) (wide / W)));
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        corner.topMargin = PortalSkin.dp(this, 6);
        stage.addView(loupe, corner);
        stage.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            int w = r - l - stage.getPaddingLeft() - stage.getPaddingRight(), h = b - t - stage.getPaddingTop() - stage.getPaddingBottom();
            sight.view(w, h);
            sight.picture(W, H);
            ViewGroup.LayoutParams p = surface.getLayoutParams();
            if (p.width != (int) sight.width()) {
                p.width = (int) sight.width();
                p.height = (int) sight.height();
                surface.post(() -> surface.setLayoutParams(p));
            }
            surface.setTranslationX((float) sight.left());
            surface.setTranslationY((float) sight.top());
            // Where to put a finger, for the script: a far place in glass pixels.
            JSONArray at = new JSONArray();
            int[] on = new int[2];
            stage.getLocationOnScreen(on);
            for (int[] far : new int[][]{{900, 262}, {1380, 520}, {1380, 800}, {900, 480}, {900, 1040}}) {
                at.put(Math.round(on[0] + stage.getPaddingLeft() + sight.left() + sight.width() * far[0] / W));
                at.put(Math.round(on[1] + stage.getPaddingTop() + sight.top() + sight.height() * far[1] / H));
            }
            Log.i("LoupeLook", "at " + at);
        });
    }

    /** What the PC would say. */
    private void answer(double x, double y, double reach) {
        what = "none";
        kind = "";
        double gx = x, gy = y;
        boolean side = Math.abs(x - box[2]) < reach && y > box[1] && y < box[3] + reach, foot = Math.abs(y - box[3]) < reach && x > box[0] && x < box[2] + reach;
        if (side && foot) {
            what = "downright";
            kind = "nwse";
            gx = box[2];
            gy = box[3];
        } else if (side) {
            what = "right";
            kind = "ew";
            gx = box[2];
        } else if (x > box[0] && x < box[2] && y > box[1] && y < box[1] + 44) {
            what = "move";
            kind = "move";
        }
        if (!kind.isEmpty()) {
            if (!what.equals("move") && !rested) {
                over.postDelayed(() -> {
                    if (sight.points() && !sight.underWay()) answer(x, y, reach);
                    else kind = what = "";
                }, 60);
                kind = "";
                return;
            }
            sight.grip(gx / W, gy / H, SystemClock.uptimeMillis());
            eye();
        }
    }

    private void pull() {
        if (was != null) {
            int dx = (int) (u * W) - fromX, dy = (int) (v * H) - fromY;
            for (int i = 0; i < 4; i++) {
                boolean goes = what.equals("move") || i == 2 && what.contains("right") || i == 3 && what.startsWith("down");
                box[i] = was[i] + (goes ? i % 2 == 0 ? dx : dy : 0);
            }
        }
        paint();
    }

    private void touched(MotionEvent e) {
        int id = e.getPointerId(e.getActionIndex());
        float x = e.getX(), y = e.getY();
        fx = x;
        fy = y;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                rested = false;
                sight.down(id, x, y, e.getEventTime());
                over.postDelayed(() -> {
                    rested = true;
                    eye();
                }, 150);
                break;
            case MotionEvent.ACTION_MOVE: sight.move(id, x, y); break;
            case MotionEvent.ACTION_UP: sight.up(id, x, y, e.getEventTime()); break;
            default: sight.cancel();
        }
        eye();
    }

    private void eye() {
        if (!sight.points() || !rested && !sight.underWay()) {
            loupe.away();
            return;
        }
        boolean text = kind.isEmpty() && sight.v(fy) * H < 700 && sight.v(fy) * H > 300;
        loupe.sign(text ? "text" : kind, sight.holds());
        loupe.aim(!sight.underWay());
        loupe.picture(W, H);
        double wide = loupe.enlarged(sight.width(), W);
        loupe.look(sight.underWay() ? u : sight.u(fx), sight.underWay() ? v : sight.v(fy), wide, wide * H / W, fx, fy);
    }

    private void pointer(Canvas c, float x, float y, float s) {
        s = Math.max(s, .7f) * 1.2f;
        arrow.rewind();
        arrow.moveTo(x, y);
        arrow.lineTo(x, y + 17 * s);
        arrow.lineTo(x + 5 * s, y + 13 * s);
        arrow.lineTo(x + 12 * s, y + 12 * s);
        arrow.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        c.drawPath(arrow, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(s);
        paint.setColor(Color.BLACK);
        c.drawPath(arrow, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void paint() {
        SurfaceHolder holder = surface.getHolder();
        Canvas c = holder.getSurface().isValid() ? holder.lockCanvas() : null;
        if (c == null) return;
        c.drawColor(0xFF24506E);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFF4F4F6);
        c.drawRect(box[0], box[1], box[2], box[3], paint);
        paint.setColor(0xFFD9DCE4);
        c.drawRect(box[0], box[1], box[2], box[1] + 44, paint);
        paint.setColor(0xFF20222A);
        paint.setTextSize(20);
        c.drawText("Letters, Notepad", box[0] + 18, box[1] + 29, paint);
        c.drawText("X", box[2] - 34, box[1] + 29, paint);
        paint.setTextSize(22);
        for (int i = 0; i < 8; i++) c.drawText("Grace and peace be multiplied unto you, line " + (i + 1), box[0] + 40, box[1] + 110 + i * 46, paint);
        paint.setColor(0xFF14161C);
        c.drawRect(0, H - 48, W, H, paint);
        holder.unlockCanvasAndPost(c);
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        paint();
    }

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
        paint();
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) { }
}
