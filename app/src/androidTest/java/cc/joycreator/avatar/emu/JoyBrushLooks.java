package cc.joycreator.avatar.emu;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Words in a TitleScreen look, picked and drawn as a person would. */
abstract class JoyBrushLooks extends JoyBrushExports {
    /** The share of the page the words took, and that it is not one flat colour as plain letters are. */
    double dressed(int[] photo, int[] now, String what) {
        Map<Integer, Integer> of = new HashMap<>();
        int n = 0, most = 0;
        for (int i = 0; i < now.length; i++) {
            if (apart(photo[i], now[i]) <= 24) continue;
            n++;
            int k = (now[i] >> 21 & 7) << 6 | (now[i] >> 13 & 7) << 3 | now[i] >> 5 & 7;
            of.put(k, of.getOrDefault(k, 0) + 1);
            most = Math.max(most, of.get(k));
        }
        double share = n / (double) now.length;
        check(share > .004 && of.size() >= 6 && most < n * .7, String.format(Locale.ROOT, "%s: dressed letters are on the photo (%.1f%% of it, %d kinds of colour, the commonest %.0f%% of them)", what, share * 100, of.size(), most * 100.0 / Math.max(1, n)));
        return share;
    }

    /**
     * The look picked and the pop-up's button pressed, until the words are drawn. A phone with no graphics chip can take longer over a look
     * than JoyBrush waits (30 s, StudioTextLab's TIMED_OUT in the phone's log): it then says so, and the look is tried again as a person would.
     */
    void place(String look, String button, String shot) throws Exception {
        String was = kept();
        for (int i = 1; i <= 5; i++) {
            if (Emu.find("The words to place on the drawing", 2000) == null) press("Text: type words");
            Emu.clickText("TitleScreen look", 15_000);
            Emu.clickText("=" + look, 60_000);
            Emu.sleep(i == 1 ? 60_000 : 5000);                                              // (the looks' own little pictures are drawn first)
            shot(shot + "-" + i);
            Emu.clickText("=" + button, 10_000);
            long t = android.os.SystemClock.uptimeMillis();
            boolean gone = until(120_000, () -> Emu.find("The words to place on the drawing", 0) == null);
            boolean not = !until(8000, () -> !was.equals(kept()));                             // (what it says goes by itself, often before the pop-up is seen gone)
            log.append(look).append(", try ").append(i).append(": ").append(not ? "not drawn" : "drawn").append(" after ").append(android.os.SystemClock.uptimeMillis() - t).append(" ms\n");
            shot(shot + "-" + i + "-gone");
            check(gone, "the pop-up closes by itself");
            if (!not) { still(); return; }
        }
        throw new AssertionError(look + " was not drawn in five tries");
    }

    /** Other words typed over the ones in the layer in hand and Change pressed, the look left alone, until they are drawn. */
    void reword(String words, String shot) throws Exception {
        String was = kept();
        for (int i = 1; i <= 5; i++) {
            press("Text: type words");
            check(Emu.find("Change the words", 15_000) != null, "T offers to change the words");
            Emu.sleep(i == 1 ? 60_000 : 5000);                                              // (the little pictures first: with them the emulator is too busy to take the keys)
            type(words);
            shot(shot + "-" + i);
            Emu.clickText("=Change", 10_000);
            check(until(120_000, () -> Emu.find("The words to place on the drawing", 0) == null), "the pop-up closes by itself");
            boolean drawn = until(8000, () -> !was.equals(kept()));
            log.append(words).append(", try ").append(i).append(drawn ? ": drawn\n" : ": not drawn\n");
            if (drawn) { still(); if (seen("Done: let go of the selection") != null) letGo(); return; }
        }
        throw new AssertionError(words + " was not drawn in five tries");
    }

    /** The same with one press of the button and as soon as the look is picked, the looks' little pictures still being drawn: it must be drawn. */
    void placeOnce(String look, String button, String shot) throws Exception {
        String was = kept();
        if (Emu.find("The words to place on the drawing", 2000) == null) press("Text: type words");
        Emu.clickText("TitleScreen look", 15_000);
        Emu.clickText("=" + look, 60_000);
        Emu.sleep(1500);
        long t = android.os.SystemClock.uptimeMillis();
        Emu.clickText("=" + button, 10_000);
        Emu.sleep(3000);
        shot(shot);
        boolean gone = until(200_000, () -> Emu.find("The words to place on the drawing", 0) == null);
        long took = android.os.SystemClock.uptimeMillis() - t;
        boolean drawn = until(8000, () -> !was.equals(kept()));
        shot(shot + "-gone");
        check(gone && drawn, look + ": one press of " + button + (drawn ? " drew it, in " : " did not draw it; it gave up after ") + took + " ms");
        if (!drawn) throw new AssertionError(look + " was not drawn");
        still();
        if (seen("Done: let go of the selection") != null) letGo();
    }

    private static android.widget.EditText field(android.view.View v) {
        if (v instanceof android.widget.EditText && v.isShown()) return (android.widget.EditText) v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) {
            android.widget.EditText f = field(((android.view.ViewGroup) v).getChildAt(i));
            if (f != null) return f;
        }
        return null;
    }

    /** The pop-up once more with these words put in its field at once: over the looks' little pictures the emulator takes keys so slowly that Android ends the app. */
    void again(String words) {
        press("Text: type words");
        check(Emu.find("The words to place on the drawing", 15_000) != null, "the pop-up is open again");
        boolean[] in = {false};
        Emu.ins().runOnMainSync(() -> {
            for (android.view.View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                android.widget.EditText f = field(w);
                if (f != null) { f.setText(words); in[0] = true; }
            }
        });
        check(in[0], "\"" + words + "\" is in its field");
        Emu.sleep(3000);
    }

    /** Where the letters of the drawing's last words stand on the page, in its pixels, how big they are (px to the em), and their whole picture. */
    static final class Letters {
        double left, top, right, bottom, size, pictureLeft, pictureTop, pictureRight, pictureBottom;
        /** The look's own room round the letters: left, top, right, bottom, in letter sizes. */
        double[] room = {.5, .5, .5, .5};                                                   // (plain letters: PlainLetters leaves half a letter)

        @Override public String toString() {
            return String.format(Locale.ROOT, "letters %.0f,%.0f to %.0f,%.0f, their picture %.0f,%.0f to %.0f,%.0f, %.0f px to the em",
                    left, top, right, bottom, pictureLeft, pictureTop, pictureRight, pictureBottom, size);
        }
    }

    /** By what the drawing keeps of them (upright words only): the picture's place, less the room their look leaves for shadow and sparkles. */
    Letters letters() throws Exception {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("look=([^,]*), font=.*?letterPx=([^,]*), w=(\\d+), h=(\\d+), place=\\[([^\\]]*)]").matcher(kept());
        Letters a = null;
        while (m.find()) {
            a = new Letters();
            if (m.group(1).startsWith("asset:")) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                try (java.io.InputStream in = app.getAssets().open(m.group(1).substring(6))) {
                    byte[] buf = new byte[8192];
                    for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
                }
                org.json.JSONArray j = new org.json.JSONObject(o.toString("UTF-8")).getJSONArray("margin");
                for (int i = 0; i < 4; i++) a.room[i] = j.getDouble(i);
            } else if (!m.group(1).equals("null")) throw new AssertionError("not a built-in look: " + m.group(1));
            String[] s = m.group(5).split(", ");
            double[] k = new double[9];
            for (int i = 0; i < 9; i++) k[i] = Double.parseDouble(s[i]) / Double.parseDouble(s[8]);
            if (Math.abs(k[1]) + Math.abs(k[3]) + Math.abs(k[6]) + Math.abs(k[7]) > 1e-9) throw new AssertionError("the words are not upright: " + m.group());
            a.size = Double.parseDouble(m.group(2)) * k[0];
            a.pictureLeft = k[2];
            a.pictureTop = k[5];
            a.pictureRight = k[0] * Double.parseDouble(m.group(3)) + k[2];
            a.pictureBottom = k[4] * Double.parseDouble(m.group(4)) + k[5];
            a.left = a.pictureLeft + a.room[0] * a.size;
            a.top = a.pictureTop + a.room[1] * a.size;
            a.right = a.pictureRight - a.room[2] * a.size;
            a.bottom = a.pictureBottom - a.room[3] * a.size;
        }
        if (a == null) throw new AssertionError("no words with a place: " + kept());
        log.append(a).append('\n');
        return a;
    }

    /** Where the column of tools, the recent colours beside it when there are some, and the layers when they are open, lie over the page now, in its pixels: {left, top, right, bottom} (a view that is not turned). */
    java.util.List<double[]> tools() throws Exception {
        java.util.List<double[]> all = new java.util.ArrayList<>();
        android.view.View canvas = (android.view.View) get(jb, "canvas");
        Object view = call(canvas, "getView");
        Object strip = get(jb, "strip");
        for (Object bar : new Object[]{get(strip, "column"), get(strip, "recentBar"), get(jb, "column")}) {
            android.view.View v = (android.view.View) bar;
            int[] at = new int[2], page = new int[2];
            boolean[] on = {false};
            Emu.ins().runOnMainSync(() -> { on[0] = v.isShown() && v.getWidth() > 0 && v.getHeight() > 0; v.getLocationOnScreen(at); canvas.getLocationOnScreen(page); });
            if (!on[0]) continue;
            kotlin.Pair<?, ?> a = (kotlin.Pair<?, ?>) call(view, "screenToDoc", (float) (at[0] - page[0]), (float) (at[1] - page[1]));
            kotlin.Pair<?, ?> b = (kotlin.Pair<?, ?>) call(view, "screenToDoc", (float) (at[0] - page[0] + v.getWidth()), (float) (at[1] - page[1] + v.getHeight()));
            all.add(new double[]{(Float) a.getFirst(), (Float) a.getSecond(), (Float) b.getFirst(), (Float) b.getSecond()});
        }
        if (all.isEmpty()) throw new AssertionError("no tools stand over the page");
        return all;
    }

    /** The looks the drawing's words are in, one after the other. */
    String looksKept() {
        StringBuilder s = new StringBuilder();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("look=([^,)]*)").matcher(kept());
        while (m.find()) s.append(m.group(1)).append(' ');
        return s.toString().trim();
    }
}
