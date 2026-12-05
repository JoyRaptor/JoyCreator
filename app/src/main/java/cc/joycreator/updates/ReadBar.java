package cc.joycreator.updates;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;

/** The thin bar showing how far the notes have been read. */
final class ReadBar extends View {

    private final Paint paint = new Paint();
    private float fraction;

    ReadBar(@NonNull Context c) {
        super(c);
    }

    void setFraction(float value) {
        if (value == fraction) return;
        fraction = value;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        paint.setColor(Studio.LINE);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        paint.setColor(Studio.GO);
        float filled = getWidth() * fraction;
        float left = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? getWidth() - filled : 0;
        canvas.drawRect(left, 0, left + filled, getHeight(), paint);
    }
}
