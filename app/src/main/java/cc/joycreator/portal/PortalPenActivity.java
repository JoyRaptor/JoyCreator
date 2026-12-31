package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;
import android.os.Bundle;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import java.util.Locale;

/**
 * The pen as this phone's glass reports it, before anything of Portal touches it: numbers above, a sheet to scribble
 * on below. Patches where the lean shivers or the pen gets lost turn pink. Plain on purpose; opened with `app_pen`.
 */
public final class PortalPenActivity extends AppCompatActivity {

    @Override protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        PortalSkin.night(getWindow());
        setContentView(new Sheet(this));
    }

    /** What the engine is told of the pen on this device. */
    static String about(@Nullable InputDevice d, boolean hover) {
        if (d == null) return PortalStylus.about(0, 0, "Pen", false, true, hover);
        return PortalStylus.about(d.getVendorId(), d.getProductId(), d.getName(),
                d.getMotionRange(MotionEvent.AXIS_TILT) != null, d.getMotionRange(MotionEvent.AXIS_PRESSURE) != null, hover);
    }

    private static final class Sheet extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final PortalPenCheck check = new PortalPenCheck();
        private Bitmap ink;
        private Canvas onInk;
        private String raw = "Scribble with the pen over all of the screen.", device = "";
        private float lastX, lastY;
        private boolean down;

        Sheet(Context c) {
            super(c);
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            if (w <= 0 || h <= 0) return;
            ink = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            onInk = new Canvas(ink);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            int pen = pen(e);
            int action = e.getActionMasked();
            if (pen < 0) {
                if (action == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 3) {
                    check.clear();
                    if (ink != null) ink.eraseColor(Color.TRANSPARENT);
                    invalidate();
                }
                return true;
            }
            if (action == MotionEvent.ACTION_DOWN) requestUnbufferedDispatch(e);
            boolean mine = e.getActionIndex() == pen;
            if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) && mine) {
                check.lift();
                down = false;
            } else if (action != MotionEvent.ACTION_CANCEL) {
                for (int h = 0; h < e.getHistorySize(); h++) {
                    point(e.getHistoricalX(pen, h), e.getHistoricalY(pen, h),
                            e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, pen, h), e.getHistoricalOrientation(pen, h),
                            e.getHistoricalPressure(pen, h), e.getHistoricalEventTime(h));
                }
                point(e.getX(pen), e.getY(pen), e.getAxisValue(MotionEvent.AXIS_TILT, pen), e.getOrientation(pen),
                        e.getPressure(pen), e.getEventTime());
            } else {
                down = false;
            }
            say(e, pen);
            return true;
        }

        @Override public boolean onHoverEvent(MotionEvent e) {
            if (pen(e) < 0) return super.onHoverEvent(e);
            say(e, 0);
            return true;
        }

        private static int pen(MotionEvent e) {
            for (int i = 0; i < e.getPointerCount(); i++) {
                int tool = e.getToolType(i);
                if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) return i;
            }
            return -1;
        }

        private void point(float x, float y, double lean, double pointing, double pressure, long ms) {
            double off = check.touch(x / getWidth(), y / getHeight(), PortalStylus.tilt(lean, pointing), pressure, ms);
            if (down && onInk != null) {
                paint.setColor(off > 4 ? PortalSkin.PINK : off > 1.5 ? 0xFFFFC36B : PortalSkin.BLUE);
                paint.setStrokeWidth((float) (2 + 10 * Math.min(1, pressure)));
                paint.setStrokeCap(Paint.Cap.ROUND);
                onInk.drawLine(lastX, lastY, x, y, paint);
            }
            lastX = x;
            lastY = y;
            down = true;
        }

        private void say(MotionEvent e, int i) {
            double lean = e.getAxisValue(MotionEvent.AXIS_TILT, i), pointing = e.getOrientation(i);
            double[] t = PortalStylus.tilt(lean, pointing);
            raw = String.format(Locale.ROOT, "%s  buttons %d\npressure %.3f  above the glass %.2f\n"
                            + "lean %.1f°  pointing %.0f°\nto the right %.1f°  towards you %.1f°",
                    e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER ? "Eraser end" : "Tip", e.getButtonState(),
                    e.getPressure(i), e.getAxisValue(MotionEvent.AXIS_DISTANCE, i), Math.toDegrees(lean),
                    Math.toDegrees(pointing), t[0], t[1]);
            InputDevice d = e.getDevice();
            if (d != null) {
                device = d.getName() + "  " + d.getVendorId() + ":" + d.getProductId()
                        + (d.getMotionRange(MotionEvent.AXIS_TILT) == null ? "  no lean" : "")
                        + (d.getMotionRange(MotionEvent.AXIS_PRESSURE) == null ? "  no pressure" : "")
                        + "  Android " + Build.VERSION.SDK_INT;
            }
            invalidate();
        }

        private String verdict() {
            switch (check.verdict()) {
                case MORE: return "Keep scribbling, slowly, over all of the screen.";
                case FINE: return "The pen and the glass both read evenly.";
                case GLASS: return "The pink patches are the glass: elsewhere the pen reads evenly.";
                default: return "It shivers everywhere: that is the pen or its reader, not one place on the glass.";
            }
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(PortalSkin.GROUND);
            float w = getWidth() / (float) PortalPenCheck.ACROSS, h = getHeight() / (float) PortalPenCheck.DOWN;
            for (int i = 0; i < PortalPenCheck.ACROSS * PortalPenCheck.DOWN; i++) {
                if (!check.known(i) && !check.bad(i)) continue;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(check.bad(i) ? 0x55FF4F9A : 0x1838C8FF);
                float x = i % PortalPenCheck.ACROSS * w, y = i / PortalPenCheck.ACROSS * h;
                c.drawRect(x, y, x + w, y + h, paint);
            }
            if (ink != null) c.drawBitmap(ink, 0, 0, null);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(PortalSkin.dp(getContext(), 15));
            float y = PortalSkin.dp(getContext(), 56), line = PortalSkin.dp(getContext(), 21), x = PortalSkin.dp(getContext(), 18);
            for (String s : (verdict() + "\n" + raw + "\n" + device + "\nThree fingers: start again").split("\n")) {
                paint.setColor(y < PortalSkin.dp(getContext(), 60) ? PortalSkin.INK : PortalSkin.DIM);
                c.drawText(s, x, y, paint);
                y += line;
            }
        }
    }
}
