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
 * drawn, each with the Paint the measurer laid it out with.
 */
final class TickerPainter {

    private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tri = new Path();

    /**
     * @param scroll the ticker x at the reading point
     * @param readX  the reading point's x in the view
     */
    void draw(@NonNull Canvas c, @NonNull PrompterWords pw, @NonNull AndroidTextMeasurer m, @NonNull DocLook look,
              float scroll, int w, int h, float readX, boolean mirror, float d) {
        c.save();
        if (mirror) c.scale(-1f, 1f, w / 2f, 0f);
        back.setColor(look.background);
        float r = Math.min(h / 2f, 14f * d);
        c.drawRoundRect(0f, 0f, w, h, r, r, back);
        if (pw.count() > 0) {
            float off = readX - scroll;                          // view x of the ticker's x 0
            int reading = pw.wordAtTicker(scroll);
            for (int i = Math.max(0, pw.firstAtOrAfter(-off) - 1); i < pw.count(); i++) {
                float x = off + pw.x(i);
                if (x > w) break;
                if (x + pw.width(i) < 0f) continue;
                Paint p = m.paint(pw.fonts[i]);
                int was = p.getColor();
                p.setColor(i < reading ? look.muted : look.text);
                float base = h / 2f - (p.ascent() + p.descent()) / 2f;
                c.drawText(pw.words[i], x, base, p);
                p.setColor(was);
            }
        }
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
