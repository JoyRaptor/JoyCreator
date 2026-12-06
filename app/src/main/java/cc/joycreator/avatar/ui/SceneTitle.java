package cc.joycreator.avatar.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;

/**
 * The panel's title (parity checklist item 39): with a scene in hand it is the SCENE's name after the director's chair (the
 * chair means the scene, everywhere: the pilot's path tab), never the character's; Parts | Layers are the character's and step
 * aside. Without a scene: the character's name, as before.
 */
public final class SceneTitle {
    private SceneTitle() {
    }

    /** {@code scene}: the scene's name, or null when no scene is in hand. */
    public static void paint(TextView title, View parts, View layers, String scene, String character) {
        boolean in = scene != null;
        title.setText(in ? (scene.isEmpty() ? title.getContext().getString(R.string.avatar_sc_untitled) : scene) : character);
        if (in) {
            float dp = title.getResources().getDisplayMetrics().density;
            Chair d = new Chair(title.getCurrentTextColor(), dp);
            d.setBounds(0, 0, Math.round(20 * dp), Math.round(20 * dp));
            title.setCompoundDrawablesRelative(d, null, null, null);
            title.setCompoundDrawablePadding(Math.round(6 * dp));
            TooltipCompat.setTooltipText(title, title.getContext().getString(R.string.avatar_sc_title_hover));
        } else {
            title.setCompoundDrawablesRelative(null, null, null, null);
            TooltipCompat.setTooltipText(title, title.getContext().getString(R.string.avatar_hover_path_character));
        }
        if (parts != null) parts.setVisibility(in ? View.GONE : View.VISIBLE);
        if (layers != null) layers.setVisibility(in ? View.GONE : View.VISIBLE);
    }

    /** The director's chair, drawn as the room's chair button draws it (24-unit box, 1.7 stroke, round ends). */
    static final class Chair extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Chair(int color, float dp) {
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.9f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            path.moveTo(6.5f, 3.5f); path.lineTo(6.5f, 12.5f);
            path.moveTo(17.5f, 3.5f); path.lineTo(17.5f, 12.5f);
            path.moveTo(6.5f, 4.5f); path.lineTo(17.5f, 4.5f); path.lineTo(17.5f, 8.1f); path.lineTo(6.5f, 8.1f);
            path.moveTo(4.5f, 12.5f); path.lineTo(19.5f, 12.5f);
            path.moveTo(7, 12.5f); path.lineTo(17, 20.5f);
            path.moveTo(17, 12.5f); path.lineTo(7, 20.5f);
            path.moveTo(5.5f, 20.5f); path.lineTo(8.5f, 20.5f);
            path.moveTo(15.5f, 20.5f); path.lineTo(18.5f, 20.5f);
        }

        @Override
        public void draw(Canvas c) {
            float k = getBounds().width() / 24f;
            c.save();
            c.translate(getBounds().left, getBounds().top);
            c.scale(k, k);
            c.drawPath(path, p);
            c.restore();
        }

        @Override
        public void setAlpha(int a) {
            p.setAlpha(a);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            p.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
