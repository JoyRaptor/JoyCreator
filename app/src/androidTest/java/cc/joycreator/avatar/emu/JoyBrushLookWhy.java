package cc.joycreator.avatar.emu;

import android.os.SystemClock;

import org.json.JSONObject;

import java.io.File;

import cc.joycreator.joybrush.core.text.TextStamp;
import cc.joycreator.textlab.LookQuiet;
import cc.joycreator.textlab.StudioTextLab;
import cc.joycreator.textlab.TextLookShelf;
import cc.joycreator.textlab.TitleLook;

/** How long the picture of "Joy" in Gold Crown takes, the size the Text tool asks for, with one thing or another going on beside it. */
abstract class JoyBrushLookWhy extends JoyBrushLooks {
    /** From a renderer that has drawn nothing (it is let go after 20 s without work). */
    void time(String what) throws Exception {
        Object canvas = get(jb, "canvas");
        double em = TextStamp.INSTANCE.letterPx(((Integer) call(canvas, "getHeight")) / ((Float) call(call(canvas, "getView"), "getZoom")).doubleValue());
        String key = "asset:textlab/looks/gold-crown.text.json";
        JSONObject look = TextLookShelf.load(app, key);
        TitleLook t = TitleLook.of(key, "Gold Crown", look.toString());
        t.light = TitleLook.STILL;
        long from = SystemClock.uptimeMillis();
        StudioTextLab.Frame f = StudioTextLab.get(app).renderBlocking("joybrush:text", t, "Joy", t.settledMs("Joy", 3000), em, 170_000);
        log.append("WHY ").append(what).append(": ").append(SystemClock.uptimeMillis() - from).append(" ms, ")
                .append(f == null ? "no picture" : f.bitmap.getWidth() + " x " + f.bitmap.getHeight() + " at " + f.em).append('\n');
        android.util.Log.i("TextLab", "WHY " + what + ": " + (SystemClock.uptimeMillis() - from) + " ms");
        Emu.sleep(45_000);
    }

    File[] little() { File[] f = new File(app.getCacheDir(), "textlab/previews").listFiles(); return f == null ? new File[0] : f; }

    void popUp() throws Exception {
        press("Text: type words");
        Emu.clickText("TitleScreen look", 15_000);
        Emu.sleep(3000);
    }

    void allDrawn() {
        for (int n = -1; n != little().length; ) { n = little().length; Emu.sleep(60_000); }
        log.append("little pictures: ").append(little().length).append('\n');
    }
}
