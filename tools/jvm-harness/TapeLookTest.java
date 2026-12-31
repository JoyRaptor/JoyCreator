import cc.joycreator.tape.TapeLook;

import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;

/** STU-tapeproj: a tape's settings as text, there and back, and what is no such text. See run-tapelook.sh. */
public final class TapeLookTest {
    private static int good, bad;

    private static void check(boolean ok, String what) {
        if (ok) good++; else bad++;
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
    }

    private static TapeWaveformStyle his() {
        TapeWaveformStyle s = new TapeWaveformStyle();
        s.lowHz = 240;
        s.presHz = 1500;
        s.highHz = 7000;
        s.presenceOn = false;
        s.bandColor[0] = 0xFF123456;
        s.bandLane[0] = -1;
        s.bandOn[3] = false;
        s.smooth = 0.37f;
        s.contrast = 1.91f;
        s.perBandNormalize = false;
        s.fxGlow = false;
        s.fxRound = false;
        s.fxSparks = false;
        s.fxTint = true;
        s.followVolume = true;
        return s;
    }

    public static void main(String[] args) {
        TapeWaveformStyle to = new TapeWaveformStyle();
        String text = TapeLook.text(his()), shipped = TapeLook.text(to);
        check(!text.equals(shipped), "his settings are not the shipped ones");
        check(TapeLook.read(text, to) && TapeLook.text(to).equals(text), "every setting comes back from the text");
        check(to.lowHz == 240 && to.bandColor[0] == 0xFF123456 && to.bandLane[0] == -1 && !to.bandOn[3] && to.smooth == 0.37f && to.followVolume, "as numbers too");
        check(TapeLook.read(text.replaceAll("\\s+", ""), to), "without its line breaks as well");

        to = new TapeWaveformStyle();
        to.analyzeEager = true;
        check(TapeLook.read(text, to) && to.analyzeEager && !text.contains("nalyze"), "when to read is not part of a look and stays");
        check(TapeLook.read("{\"tapeLook\": 1, \"later\": [1, 2]}", to) && TapeLook.text(to).equals(shipped), "what is left out is as shipped, what is unknown is read past");

        String[] wrong = {null, "", "hello", "[1, 2]", "{}", "{\"a\": 1}", text.substring(0, text.length() / 2), text.replace("240", "\"loud\""),
                text.replace("240", "1600"), text.replace("240", "-5"), text.replace("7000", "90000"), text.replace("#123456", "red"),
                text.replace("\"above\"", "\"left\""), text.replace("0.37", "NaN"), text.replace("1.91", "400"), text.replaceFirst("true", "1"),
                text.replace("\"tapeLook\": 1", "\"tapeLook\": \"x\""), "{\"tapeLook\": 1, \"splitsHz\": 5}", "{\"tapeLook\": 1, \"bands\": []}", "{\"tapeLook\": 1, \"splitsHz\": [1, 2]}"};
        for (String w : wrong) {
            TapeWaveformStyle s = his();
            check(!TapeLook.read(w, s) && TapeLook.text(s).equals(text), "no good, and nothing is touched: " + (w == null ? "nothing" : w.replaceAll("\\s+", " ").substring(0, Math.min(60, w.replaceAll("\\s+", " ").length()))));
        }

        TapeWaveformStyle a = his(), b = his();
        b.contrast = 0.6f;
        check(!TapeLook.splitsDiffer(a, b), "another contrast: the sounds are not read again");
        b.presenceOn = true;
        check(TapeLook.splitsDiffer(a, b), "another band: they are");

        System.out.println("TapeLookTest: " + good + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
