package com.fadcam.ui.capture.prompter;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import androidx.annotation.NonNull;

import com.fadcam.doc.AndroidTextMeasurer;
import com.fadcam.markdoc.DocLook;

/**
 * DOC-1f: draws the top ticker, one line of the script's words flowing sideways past a reading point under the lens.
 * Words already read are dimmed; a small mark above and below shows where the eyes rest. Only the words in sight are
 * drawn, each with the Paint the measurer laid it out with; {@link PrompterWords} says where each stands (Hebrew too).
 */
final class TickerPainter {

    private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tri = new Path();
    private final Paint ends = new Paint();
    { ends.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)); }

    /**
     * @param scroll how far along the ticker the reading point is
     * @param readX  the reading point's x in the view, before it is mirrored
     * @param backing the colour behind the words, as see-through as he set it
     */
    void draw(@NonNull Canvas c, @NonNull PrompterWords pw, @NonNull AndroidTextMeasurer m, @NonNull DocLook look,
              float scroll, int w, int h, float readX, boolean mirror, float d, int backing) {
        c.save();
        if (mirror) c.scale(-1f, 1f, w / 2f, 0f);
        int whole = c.saveLayer(0f, 0f, w, h, null);
        back.setColor(backing);
        c.drawRect(0f, 0f, w, h, back);
        if (pw.count() > 0) {
            boolean right = pw.flowsRight();
            float behind = scroll - (right ? w - readX : readX), ahead = scroll + (right ? readX : w - readX);
            int reading = pw.wordAtTicker(scroll);
            for (int i = pw.firstInSight(behind); i < pw.count() && !pw.pastSight(i, ahead); i++) {
                float x = pw.viewX(i, scroll, readX);
                if (x > w || x + pw.width(i) < 0f) continue;
                Paint p = m.paint(pw.fonts[i]);
                int was = p.getColor();
                p.setColor(i < reading ? look.muted : look.text);
                float base = h / 2f - (p.ascent() + p.descent()) / 2f;
                String word = pw.words[i];
                com.fadcam.doc.DocDrawer.words(c, word, x, base, pw.rtl(i), p, look);
                p.setColor(was);
            }
        }
        // the words come and go softly at both ends; never so far in that the reading point fades
        float soft = Math.min(36f * d, Math.min(readX, w - readX) / 2f) / Math.max(1, w);
        if (soft > 0f) {
            ends.setShader(new android.graphics.LinearGradient(0f, 0f, w, 0f, new int[]{0, 0xFF000000, 0xFF000000, 0},
                    new float[]{0f, soft, 1f - soft, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0f, 0f, w, h, ends);
        }
        c.restoreToCount(whole);
        float s = 6f * d;
        mark.setColor((look.link & 0x00FFFFFF) | 0xCC000000);
        tri.reset();
        tri.moveTo(readX - s, 0f);
        tri.lineTo(readX + s, 0f);
        tri.lineTo(readX, s);
        tri.close();
        tri.moveTo(readX - s, h);
        tri.lineTo(readX + s, h);
        tri.lineTo(readX, h - s);
        tri.close();
        c.drawPath(tri, mark);
        c.restore();
    }
}
