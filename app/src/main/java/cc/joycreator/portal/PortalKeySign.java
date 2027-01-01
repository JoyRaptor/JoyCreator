package cc.joycreator.portal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;
import androidx.core.graphics.PathParser;

/**
 * The one sign over Enter: where typing goes. A computer with its keyboard: each key goes there at once. A phone's keyboard
 * under a box with its send button: it waits for Enter. Solid, black or white by what lies behind, with a little pink.
 */
final class PortalKeySign extends View {
    /** Drawn on 44 by 38. */
    private static final Path[] LIVE = {path("M13 0h18a3 3 0 0 1 3 3v11a3 3 0 0 1-3 3h-6.5v2.2h-5V17H13a3 3 0 0 1-3-3V3a3 3 0 0 1 3-3z"
            + "M13.4 3v11h17.2V3z"
            + "M10.6 21h22.8a2 2 0 0 1 1.9 1.3l5 12.500a2 2 0 0 1-1.900 2.700H5.600a2 2 0 0 1-1.900-2.700l5-12.500a2 2 0 0 1 1.900-1.300z"
            + "M12 23.500l-.9 2.700h3.700l.6-2.700zM18 23.500l-.4 2.700h3.600v-2.700zM22.900 23.500v2.700h3.600l-.4-2.700zM28.700 23.500l.6 2.700h3.700l-1-2.700z"
            + "M10.300 28.300l-1 2.900h4.500l.6-2.900zM17 28.300l-.4 2.900h4.600v-2.900zM22.900 28.300v2.900h4.600l-.5-2.900zM29.700 28.300l.6 2.900h4.500l-1-2.900z"
            + "M15.500 33l-.4 2.200h13.900l-.5-2.200z"), path("M15 4.600h14v7.800H15z"), null};
    private static final Path[] BOX = {path("M6.500 1.500h19a4.500 4.500 0 0 1 0 10h-19a4.500 4.500 0 0 1 0-10zM8 5.200v2.600h10V5.200z"
            + "M6.500 15.500h31a4 4 0 0 1 4 4v13.500a4 4 0 0 1-4 4h-31a4 4 0 0 1-4-4V19.500a4 4 0 0 1 4-4z" + keys(19) + keys(24.4f)
            + "M13 29.800h18v3.200h-18z"), path("M31.500 6.500a5.500 5.500 0 1 0 11 0a5.500 5.500 0 1 0-11 0z"),
            path("M34.900 3.900L40.300 6.500L34.900 9.100L35.900 6.500z")};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PortalInk ink;
    private final PortalInk.Tone tone = new PortalInk.Tone();
    private final int[] at = new int[2];
    private final float dp;
    private boolean live;
    /** 1: the live one stands there, 0: the box. */
    private float turn;
    private boolean begun;

    PortalKeySign(Context c, PortalInk ink) {
        super(c);
        this.ink = ink;
        dp = getResources().getDisplayMetrics().density;
    }

    void live(boolean on) {
        live = on;
        if (!begun) turn = on ? 1 : 0;
        begun = true;
        invalidate();
    }

    @Override protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Button");
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        getLocationInWindow(at);
        float x = getWidth() / 2f, y = getHeight() / 2f, step = PortalOmniNames.still(getContext()) ? 1 : .22f;
        ink.judge(tone, at[0] + x, at[1] + y, 34 * dp, 30 * dp);
        boolean more = tone.ease(step);
        float to = live ? 1 : 0;
        turn += (to - turn) * step;
        if (Math.abs(to - turn) < .01f) turn = to;
        else more = true;
        float size = dp * (isPressed() ? .88f : 1);
        if (turn > 0) draw(c, paint, true, x, y + (1 - turn) * 7 * dp, size, turn, tone.dark, tone.rim);
        if (turn < 1) draw(c, paint, false, x, y + turn * 7 * dp, size, 1 - turn, tone.dark, tone.rim);
        if (more) postInvalidateOnAnimation();
    }

    /** The sign with its middle at x and y, `size` px to a unit of the drawing. */
    static void draw(Canvas c, Paint p, boolean live, float x, float y, float size, float alpha, float dark, float rim) {
        Path[] parts = live ? LIVE : BOX;
        c.save();
        c.translate(x - 22 * size, y - 19 * size);
        c.scale(size, size);
        float edge = Math.max(rim, .45f * (1 - dark));     // on the edge of a page firm, on something dark only a breath
        if (edge > .02f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth(1.4f + 1.8f * rim);
            p.setColor(0xFF0B0816);
            p.setAlpha(Math.round(255 * edge * alpha));
            c.drawPath(parts[0], p);
            c.drawPath(parts[1], p);
        }
        p.setStyle(Paint.Style.FILL);
        int[] colors = {PortalInk.mix(0xFFFFFFFF, 0xFF121214, dark), PortalLook.tones()[0], 0xFFFFFFFF};
        for (int i = 0; i < 3; i++) {
            if (parts[i] == null) continue;
            p.setColor(colors[i]);
            p.setAlpha(Math.round(255 * alpha));
            c.drawPath(parts[i], p);
        }
        c.restore();
    }

    private static String keys(float y) {
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < 6; i++) all.append("M").append(7 + 5.4f * i).append(" ").append(y).append("h3.200v3.200h-3.200z");
        return all.toString();
    }

    private static Path path(String d) {
        Path p = PathParser.createPathFromPathData(d);
        p.setFillType(Path.FillType.EVEN_ODD);
        return p;
    }
}
