package com.fadcam.ui.faditor.audio;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.lang.reflect.Method;
import java.util.Random;

/** The two sides of a recording as one voice (VoiceSides), and the guard before the de-esser. Pure Java. */
public final class VoiceSidesTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    static int turn;

    static float[] mix(float[] l, float[] r) throws Exception {
        File a = File.createTempFile("sides", ".f32"), b = File.createTempFile("sides", ".f32");
        ByteBuffer x = ByteBuffer.allocate(l.length * 8).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < l.length; i++) x.putFloat(l[i]).putFloat(r[i]);
        Files.write(a.toPath(), x.array());
        turn = VoiceSides.toOne(a, b, () -> false);
        float[] y = new float[(int) (b.length() / 4)];
        ByteBuffer.wrap(Files.readAllBytes(b.toPath())).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(y);
        a.delete();
        b.delete();
        return y;
    }

    static double power(float[] x) { double e = 0; for (float v : x) e += (double) v * v; return e; }
    /** How much louder the voice on both sides is than the two sides were, in dB. */
    static double louder(float[] y, float[] l, float[] r) { return 10 * Math.log10(2 * power(y) / (power(l) + power(r))); }
    static double like(float[] a, float[] b) { double e = 0; for (int i = 0; i < a.length; i++) e += (double) a[i] * b[i]; return e / Math.sqrt(power(a) * power(b)); }

    static float[] voice(int seed) {
        Random r = new Random(seed);
        float[] x = new float[48_000 * 4 + 7];
        double ph = 0;
        for (int i = 0; i < x.length; i++) { ph += (120 + 30 * Math.sin(i / 7000.0 + seed)) * 2 * Math.PI / 48000; x[i] = (float) (0.3 * Math.sin(ph) * (0.5 + 0.5 * Math.sin(i / 11000.0 * (1 + seed))) + 0.01 * r.nextGaussian()); }
        return x;
    }

    static float[] times(float[] x, double g) { float[] y = new float[x.length]; for (int i = 0; i < x.length; i++) y[i] = (float) (x[i] * g); return y; }

    /** The transcript's second try (transcript/LostVoice). */
    static void lost() throws Exception {
        Class<?> c = Class.forName("com.fadcam.ui.faditor.transcript.LostVoice");
        Method loud = c.getDeclaredMethod("loudness", File.class), found = c.getDeclaredMethod("found", double.class, double.class);
        loud.setAccessible(true);
        found.setAccessible(true);
        double[] db = new double[4];
        float[][] kinds = {voice(1), times(voice(1), 0.003), new float[9999], new float[0]};
        for (int k = 0; k < 4; k++) {
            ByteBuffer b = ByteBuffer.allocate(kinds[k].length * 2 + (k == 0 ? 1 : 0)).order(ByteOrder.LITTLE_ENDIAN);
            for (float v : kinds[k]) b.putShort((short) Math.round(v * 32767));
            File f = File.createTempFile("lost", ".pcm");
            Files.write(f.toPath(), b.array());
            db[k] = (double) loud.invoke(null, f);
            f.delete();
        }
        check(Math.abs(db[0] - 10 * Math.log10(power(kinds[0]) / kinds[0].length)) < 0.1 && db[1] < -60 && db[2] == -120 && db[3] == -120, "how loud a transcript's sound is (" + Math.round(db[0]) + ", " + Math.round(db[1]) + " dB)");
        check((boolean) found.invoke(null, db[1], db[0]) && !(boolean) found.invoke(null, db[0], db[0]) && !(boolean) found.invoke(null, -120.0, -120.0) && !(boolean) found.invoke(null, -55.0, -50.0),
                "a voice the sum took away is found again; a recording that is only quiet stays as it is");
    }

    public static void main(String[] args) throws Exception {
        float[] a = voice(1), b = voice(2), none = new float[a.length];
        float[] y = mix(a, a);
        check(turn == 1 && Math.abs(louder(y, a, a)) < 0.01 && like(y, a) > 0.9999, "both sides the same: the same voice, as loud");
        for (float[][] s : new float[][][]{{a, none}, {none, a}}) {
            y = mix(s[0], s[1]);
            check(Math.abs(louder(y, s[0], s[1])) < 0.01 && like(y, a) > 0.9999, "on one side only: as loud as it was");
        }
        y = mix(a, times(a, -1));
        check(turn == -1 && Math.abs(louder(y, a, a)) < 0.01 && like(y, a) > 0.9999, "one side upside down: the voice is there, as loud");
        y = mix(times(a, 0.9), times(a, -1));
        check(turn == -1 && Math.abs(louder(y, times(a, 0.9), a)) < 0.1, "nearly so: the same");
        y = mix(a, b);
        check(turn == 1 && Math.abs(louder(y, a, b)) < 0.05 && like(y, a) > 0.5 && like(y, b) > 0.3, "two people, one on each side: both are there, as loud as before");
        float[] wide = new float[a.length], other = new float[a.length];
        for (int i = 0; i < a.length; i++) { wide[i] = a[i] + 0.6f * b[i]; other[i] = a[i] - 0.6f * b[i]; }
        mix(wide, other);
        check(turn == 1, "music that is wide is not turned over");
        y = mix(none, none);
        check(y.length == a.length && power(y) == 0, "silence stays silence, and nothing is lost of an odd length");
        float[] bad = a.clone();
        bad[100] = Float.NaN;
        bad[200] = Float.POSITIVE_INFINITY;
        y = mix(bad, a);
        boolean fine = true;
        for (float v : y) fine &= !Float.isNaN(v) && !Float.isInfinite(v);
        check(fine, "a sample that is no number spoils nothing");
        check(VoiceSides.channels(48_000L * 4 * 10, 10_000) == 1 && VoiceSides.channels(48_000L * 8 * 10 + 4096, 10_000) == 2 && VoiceSides.channels(48_000L * 24 * 10, 10_000) == 6
                && VoiceSides.channels(48_000L * 4 / 5 * 2, 200) == 2 && VoiceSides.channels(70, 10_000) == 0, "how many sides there are is read from the length");
        String mic = VoiceCleanChains.filters(VoiceCleanChains.MIC, null);
        int guard = mic.indexOf("asoftclip=type=hard"), s = mic.indexOf("deesser");
        check(guard > 0 && s > guard && mic.indexOf("highshelf") < guard, "nothing over full scale reaches the de-esser: it turns one dB too much into a blast");
        lost();
        System.out.println("VoiceSidesTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
