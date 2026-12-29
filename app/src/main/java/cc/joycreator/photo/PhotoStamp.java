package cc.joycreator.photo;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import java.util.TimeZone;

/** The stamp in the top left corner of a photo, with the same choices and the same look as the one on a film. */
final class PhotoStamp {
    private static final String ICON = "<FADCAM_ICON>";       // where the picture stands in the words
    private static final float GAP = 6;

    private PhotoStamp() { }

    /** A stamped copy, or the photo itself when no stamp is wanted or it cannot be drawn. */
    static Bitmap on(@NonNull Context c, @NonNull Bitmap photo, String more) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        String words = StampWords.of(p.getWatermarkOption(), c.getString(R.string.watermark_captured_by), System.currentTimeMillis(),
                p.isTimezoneEnabled() ? TimeZone.getDefault() : null, "gmt_name".equals(p.getTimezoneFormat()), p.getWatermarkCustomText(), more);
        if (words.isEmpty()) return photo;
        try {
            Bitmap copy = photo.copy(Bitmap.Config.ARGB_8888, true);
            draw(c, new Canvas(copy), Math.min(copy.getWidth(), copy.getHeight()), words);
            return copy;
        } catch (RuntimeException | OutOfMemoryError e) {       // a photo without its stamp is better than none
            FLog.w("PhotoStamp", "The stamp could not be drawn", e);
            return photo;
        }
    }

    private static void draw(Context c, Canvas canvas, float side, String words) {
        float size = Math.max(18, Math.min(26, side * 0.02f)), tall = size * 2;
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setColor(Color.WHITE);
        ink.setTextSize(size);
        ink.setFakeBoldText(true);
        ink.setShadowLayer(2.5f, 0, 1.5f, Color.BLACK);
        ink.setTypeface(letters(c));
        Paint.FontMetrics m = ink.getFontMetrics();
        int edge = Math.max(Math.round(tall / 2 + 8), Math.round(side * 0.015f));      // the picture is taller than its line
        float y = edge - m.ascent;
        for (String line : words.split("\n")) {
            float x = edge;
            int at = line.indexOf(ICON);
            Bitmap icon = at < 0 ? null : icon(c.getResources(), tall);
            if (icon == null) {
                canvas.drawText(line, x, y, ink);
            } else {
                String before = line.substring(0, at), after = line.substring(at + ICON.length());
                if (!before.isEmpty()) {
                    canvas.drawText(before, x, y, ink);
                    x += ink.measureText(before) + GAP;
                }
                canvas.drawBitmap(icon, x, y + (m.ascent + m.descent) * 0.5f - tall * 0.5f, null);
                canvas.drawText(after, x + icon.getWidth() + GAP, y, ink);
            }
            y += m.descent - m.ascent + 4;
        }
    }

    private static Typeface letters(Context c) {
        try {
            return Typeface.createFromAsset(c.getAssets(), "ubuntu_regular.ttf");
        } catch (RuntimeException e) {
            return Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD);
        }
    }

    private static Bitmap icon(Resources r, float tall) {
        Bitmap b = BitmapFactory.decodeResource(r, R.drawable.menu_icon_unknown);
        return b == null ? null : Bitmap.createScaledBitmap(b, Math.round(tall * ((float) b.getWidth() / b.getHeight())), Math.round(tall), true);
    }
}
