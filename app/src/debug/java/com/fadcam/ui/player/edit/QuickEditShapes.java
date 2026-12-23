package com.fadcam.ui.player.edit;

import android.app.Activity;
import android.app.Application;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;
import android.widget.TextView;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.fadcam.R;
import com.fadcam.ui.library.LibraryEditCopies;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.player.PlayerActivity;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DEBUG ONLY. The player bench's other clips (12-22): every quick edit on a tall clip as phones store them (sideways,
 * with a turn flag), a clip with no sound and a three-minute one; stopping a long edit; and the player's own buttons on
 * them. The test picture goes black exactly while its sound is quiet, so sound sliding off the picture shows as a number.
 * {@code --es only small|screens|long1|long2|long3}: the phone queue gives each run half an hour.
 */
final class QuickEditShapes {

    private final QuickEditBenchActivity b;
    private final LibraryItem stray;
    private final File work;

    QuickEditShapes(QuickEditBenchActivity b, LibraryItem stray, File work) {
        this.b = b;
        this.stray = stray;
        this.work = work;
    }

    /** @param part "screens" (the player's buttons, and stopping), "small" (silent and tall) or "long1" to "long3" (a third of the tools each) */
    void run(String part) throws Exception {
        if ("small".equals(part)) {
            LibraryItem silent = clip("silent", 12, false, false), tall = clip("tall", 12, true, true);
            if (silent != null) walk("silent", silent, 0, 1);
            if (tall != null) walk("tall", tall, 0, 1);
            return;
        }
        LibraryItem longOne = clip("long", LONG_S, false, true);
        if (longOne == null) return;
        if (part.startsWith("long")) { walk("long", longOne, part.charAt(4) - '1', 3); return; }
        LibraryItem silent = clip("silent", 12, false, false);
        if (silent != null) screens(silent, longOne);
        stops(longOne);
    }

    private static final int LONG_S = 180;

    /** Colour bars moving 5 s, black and quiet 2 s, over and over; a tall one is filmed sideways and flagged, as phones do. */
    private LibraryItem clip(String name, int seconds, boolean tall, boolean sound) throws Exception {
        File f = new File(work, name + ".mp4"), flagged = new File(work, name + "-turned.mp4");
        boolean made = false;
        for (String enc : EditRecipe.ENCODERS) {
            String[] vf = enc.contains("/") ? enc.split("/") : new String[]{enc, "yuv420p"};
            List<String> a = new ArrayList<>(java.util.Arrays.asList("-y", "-f", "lavfi", "-i",
                    "testsrc2=s=" + (tall ? "1920x1080" : "1280x720") + ":r=30:d=" + seconds + ",drawbox=t=fill:c=black:enable='gte(mod(t,7),5)'"));
            if (sound) a.addAll(java.util.Arrays.asList("-f", "lavfi", "-i", "sine=f=300:d=" + seconds + ",volume='if(gte(mod(t,7),5),0,1)':eval=frame"));
            a.addAll(java.util.Arrays.asList("-c:v", vf[0], "-b:v", tall ? "16M" : "8M", "-g", "30", "-pix_fmt", vf[1]));
            if (sound) a.addAll(java.util.Arrays.asList("-c:a", "aac", "-b:a", "128k", "-shortest"));
            a.add(f.getPath());
            made = QuickEditBenchActivity.ff(a.toArray(new String[0]));
            if (made) break;
        }
        if (made && tall) {
            made = QuickEditBenchActivity.ff("-y", "-display_rotation", "90", "-i", f.getPath(), "-c", "copy", flagged.getPath());
            f = flagged;
        }
        LibraryItem it = made ? LibraryEditCopies.save(b, stray, f, "TESTPTK " + name + ".mp4") : null;
        if (it == null) { b.check(false, name + ": its test clip could be made"); return null; }
        b.made.add(it);
        b.forget(LibraryEditCopies.keyOf(it));
        b.line("INFO " + name + " clip " + b.facts(Uri.parse(it.uri), it.name));
        return it;
    }

    // ── every tool ──

    private void walk(String name, LibraryItem it, int which, int of) throws Exception {
        final Uri uri = Uri.parse(it.uri);
        final String key = LibraryEditCopies.keyOf(it), before = b.md5(it);
        MediaFacts src = b.facts(uri, it.name);
        if (src == null) { b.check(false, name + " reads"); return; }
        double at = Math.min(5, src.seconds() / 2);
        if (src.seconds() > 60) at = 100;
        double off0 = src.hasAudio ? drift(() -> MediaProbe.input(b, uri), BLACK_LEVEL) : 0;
        if (src.hasAudio) b.check(Math.abs(off0) < 0.06, String.format(Locale.ROOT, "%s: the clip itself has its sound on its picture (%.0f ms)", name, off0 * 1000));
        int n = 0;
        for (QuickEdit e : QuickEdits.forFile(true, src.hasAudio)) {
            if (!e.texts.isEmpty() && !QuickEdits.TITLE.equals(e.id) || QuickEdits.CAPTIONS.equals(e.id)) continue;
            if (n++ % of != which) continue;
            Map<String, Double> v = values(e, at);
            Map<String, String> texts = new HashMap<>();
            if (QuickEdits.TITLE.equals(e.id)) texts.put("words", "A rather long title for a holiday by the sea");
            QuickEditBenchActivity.Result r = b.edit(it, e, v, texts, at);
            String took = String.format(Locale.ROOT, "%s %s in %.1f s", name, e.id, r.ms / 1000.0);
            if (!r.changed && r.copy == null) {
                boolean fair = r.said.contains("couldn't find a face") || r.said.contains("already") || r.said.contains("looks right")
                        || r.said.contains("too long to fit");
                b.check(fair && !r.said.contains("didn't work"), took + " says: \"" + r.said + "\"");
                continue;
            }
            File file = r.version;
            if (r.look != null) {
                QuickEditBenchActivity.Result sh = b.job(QuickEditRunner::shareFile, it);
                file = sh.shareable;
                took += String.format(Locale.ROOT, " live, %.1f s to share", sh.ms / 1000.0);
            }
            MediaFacts f = r.copy != null ? b.facts(Uri.parse(r.copy.uri), r.copy.name)
                    : file == null ? null : b.facts(Uri.fromFile(file), file.getName());
            String wrong = wrong(e, f, src, at);
            if (wrong == null && f != null && f.hasAudio && file != null && inStep(e.id)) {
                final String made = file.getPath();
                double off = drift(() -> made, QuickEdits.LOOK_FADED.equals(e.id) ? 0.35 : BLACK_LEVEL);   // Faded turns black to grey
                took += String.format(Locale.ROOT, ", sound off the picture by %.0f ms at the most", off * 1000);
                if (Double.isNaN(off) || Math.abs(off) > 0.1) wrong = "the sound slid off the picture";
            }
            b.check(wrong == null, took + " (" + f + ")" + (wrong != null ? " WRONG: " + wrong : ""));
            if (file != null && (QuickEdits.TITLE.equals(e.id) || QuickEdits.LOOK_WARM.equals(e.id) || QuickEdits.STRAIGHTEN.equals(e.id)))
                b.frame(file, 1.0, name + "-" + e.id);
            if (r.changed) b.job(QuickEditRunner::undo, it);
        }
        b.check(EditStackStore.read(b).steps(key).isEmpty(), name + ": every Undo went back to the original");
        b.check(before.equals(b.md5(it)), name + ": the original's bytes never changed");
        b.forget(key);
    }

    private static Map<String, Double> values(QuickEdit e, double at) {
        Map<String, Double> v = QuickEditBenchActivity.values(e);
        if (QuickEdits.CUT_BIT.equals(e.id)) { v.put("from", at); v.put("to", at + 3); }
        return v;
    }

    /** The edits whose black still falls where the quiet falls (the cleaner may take a pure tone out, a mute has none). */
    private static boolean inStep(String id) {
        return !QuickEdits.CLEAN_VOICE.equals(id) && !QuickEdits.EVEN_SOUND.equals(id) && !QuickEdits.TITLE.equals(id);
    }

    private static String wrong(QuickEdit e, MediaFacts f, MediaFacts src, double at) {
        if (f == null) return "unreadable";
        if (!f.hasVideo) return "no picture";
        double L = src.seconds(), want = L, tol = 0.35;
        int w = FrameMath.even(src.width), h = FrameMath.even(src.height);
        boolean quiet = !src.hasAudio;
        switch (e.id) {
            case QuickEdits.CUT_BEFORE: want = L - at; break;
            case QuickEdits.CUT_AFTER: want = at; break;
            case QuickEdits.CUT_BIT: want = L - 3; break;
            case QuickEdits.SILENCES: want = L * 5.35 / 7; tol = L * 0.6 / 7; break;
            case QuickEdits.GIF: want = 3; quiet = true; break;
            case QuickEdits.LOOP: want = 6; quiet = true; break;
            case QuickEdits.FAST: want = L / 2; break;
            case QuickEdits.SLOW: want = L * 2; tol = 0.6; break;
            case QuickEdits.TIMELAPSE: want = L / 8; quiet = true; break;
            case QuickEdits.SPEED: want = L / 1.5; break;
            case QuickEdits.MUTE: quiet = true; break;
            default: break;
        }
        if (Math.abs(f.seconds() - want) > tol) return String.format(Locale.ROOT, "%.2f s, wanted %.2f", f.seconds(), want);
        if (quiet == f.hasAudio) return quiet ? "has sound" : "lost its sound";
        if (Math.abs(f.fps - src.fps) > 1 && (QuickEdits.CUT_BIT.equals(e.id) || QuickEdits.CUT_BEFORE.equals(e.id))) return "frame rate " + f.fps;
        int[] c = null;
        switch (e.id) {
            case QuickEdits.TURN_LEFT: case QuickEdits.TURN_RIGHT: c = new int[]{h, w}; break;
            case QuickEdits.CROP_TALL: c = FrameMath.crop(w, h, 9, 16); break;
            case QuickEdits.CROP_SQUARE: c = FrameMath.crop(w, h, 1, 1); break;
            case QuickEdits.CROP_WIDE: c = FrameMath.crop(w, h, 16, 9); break;
            case QuickEdits.GIF: case QuickEdits.LOOP: case QuickEdits.SHRINK: {
                if (QuickEdits.SHRINK.equals(e.id) && f.sizeBytes > 5L * 1024 * 1024) return f.sizeBytes + " bytes, wanted under 5 MB";
                return Math.abs(f.width / (double) f.height - w / (double) h) < 0.02 ? null : "shape " + f.width + "x" + f.height;
            }
            default: c = new int[]{w, h}; break;
        }
        return f.width == c[0] && f.height == c[1] ? null : "size " + f.width + "x" + f.height + ", wanted " + c[0] + "x" + c[1];
    }

    // ── sound on picture ──

    private static final Pattern BLACK = Pattern.compile("black_end:\\s*([0-9.]+)"), QUIET = Pattern.compile("silence_end:\\s*([0-9.]+)");

    private static final double BLACK_LEVEL = 0.12;

    /** Seconds the sound comes back after the picture does, where it is worst; NaN when the two don't pair up. */
    private double drift(java.util.function.Supplier<String> input, double level) {   // a content:// input opens once only
        List<Double> pic = ends(input.get(), BLACK, "-map", "0:v:0", "-vf", "scale=160:-2,blackdetect=d=0.05:pic_th=0.98:pix_th=" + level),
                snd = ends(input.get(), QUIET, "-map", "0:a:0", "-af", "silencedetect=n=-35dB:d=0.05");
        if (pic.isEmpty() && snd.isEmpty()) return 0;   // the cut took the quiet part out: nothing left to line up
        double worst = 0;
        int paired = 0;
        for (double p : pic) {
            double best = Double.MAX_VALUE;
            for (double s : snd) if (Math.abs(s - p) < Math.abs(best)) best = s - p;
            if (Math.abs(best) < 0.8) { paired++; if (Math.abs(best) > Math.abs(worst)) worst = best; }
        }
        if (paired < Math.max(1, pic.size() - 1)) {
            b.line("INFO picture comes back at " + pic + ", sound at " + snd);
            return Double.NaN;
        }
        return worst;
    }

    private static List<Double> ends(String input, Pattern p, String... how) {
        List<String> a = new ArrayList<>(java.util.Arrays.asList("-hide_banner", "-nostats", "-i", input));
        Collections.addAll(a, how);
        Collections.addAll(a, "-f", "null", "-");
        String log = FFmpegKit.executeWithArguments(a.toArray(new String[0])).getAllLogsAsString();
        List<Double> out = new ArrayList<>();
        Matcher m = p.matcher(log == null ? "" : log);
        while (m.find()) out.add(Double.parseDouble(m.group(1)));
        return out;
    }

    // ── stopping ──

    private void stops(LibraryItem it) throws Exception {
        String key = LibraryEditCopies.keyOf(it);
        File scratch = new File(b.getCacheDir(), "player-edit");
        for (String id : new String[]{QuickEdits.SLOW, QuickEdits.STEADY, QuickEdits.BLUR_FACES, QuickEdits.CLEAN_VOICE,
                QuickEdits.EVEN_SOUND, QuickEdits.SILENCES, QuickEdits.SHRINK}) {
            QuickEdit e = QuickEdits.byId(id);
            Map<String, Double> v = QuickEditBenchActivity.values(e);
            if (QuickEdits.SHRINK.equals(id)) v.put("mb", 50.0);   // MB: the smallest is refused for a clip this long
            AtomicReference<QuickEditRunner.Outcome> out = new AtomicReference<>();
            CountDownLatch l = new CountDownLatch(1);
            b.runOnUiThread(() -> QuickEditRunner.run(b, it, Uri.parse(it.uri), e, v, 0, QuickEditBenchActivity.listen(out, l)));
            Thread.sleep(id.equals(QuickEdits.SILENCES) ? 1000 : 4000);
            boolean could = QuickEditRunner.canStop();
            long t0 = System.currentTimeMillis();
            b.runOnUiThread(QuickEditRunner::stop);
            boolean let = l.await(60, TimeUnit.SECONDS);
            long ms = System.currentTimeMillis() - t0;
            Thread.sleep(300);
            String[] left = scratch.list();
            String said = out.get() == null ? "nothing" : out.get().said;
            b.check(could && let && QuickEditRunner.STOPPED.equals(said) && !QuickEditRunner.busy() && ms < 6000
                            && EditStackStore.read(b).steps(key).isEmpty() && (left == null || left.length == 0),
                    String.format(Locale.ROOT, "stopping %s: \"%s\" after %d ms, left behind %s", id, said, ms, java.util.Arrays.toString(left)));
            if (!let) l.await(20, TimeUnit.MINUTES);
        }
        // and the next edit is not the one stopped
        QuickEdit cut = QuickEdits.byId(QuickEdits.MUTE);
        QuickEditBenchActivity.Result r = b.edit(it, cut, new HashMap<>(), new HashMap<>(), 5);
        b.check(r.changed, "after all the stops the next edit works (" + r.said + ")");
        b.job(QuickEditRunner::undo, it);
        b.forget(key);
    }

    // ── the player's own buttons ──

    private volatile Activity front;

    private void screens(LibraryItem silent, LibraryItem longOne) throws Exception {
        Application.ActivityLifecycleCallbacks see = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) { front = a; }
            @Override public void onActivityCreated(Activity a, Bundle s) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle s) { }
            @Override public void onActivityDestroyed(Activity a) { }
        };
        b.getApplication().registerActivityLifecycleCallbacks(see);
        try {
            open(silent);
            press(R.id.player_edit);
            String tools = said(R.id.player_tools);
            b.check(tools.contains("Crop 9:16") && !tools.contains("Clean my voice") && !tools.contains("silences") && !tools.contains("Take out the sound")
                    && !tools.contains("Captions") && !tools.contains("Save the sound"), "a clip with no sound isn't offered the sound tools: " + tools);
            b.shot("silent-tools");
            back();
            if (longOne == null) return;
            open(longOne);
            press(R.id.player_edit);
            b.check(said(R.id.player_tools).contains("Clean my voice"), "a clip with sound is");
            tap("Make a GIF — ");
            Thread.sleep(5000);
            SeekBar[] bar = {null};
            main(() -> { View v = find(root(), "From", true); if (v instanceof SeekBar) bar[0] = (SeekBar) v; });
            b.check(bar[0] != null && bar[0].getMax() >= LONG_S * 10 - 10, "the GIF card shows its From slider over the whole clip");
            if (bar[0] != null) {
                int[] p = {bar[0].getProgress(), 0};
                tap("From: a tenth of a second later");
                Thread.sleep(300);
                main(() -> p[1] = bar[0].getProgress());
                b.check(p[1] == p[0] + 1, "one tap moves it a tenth of a second (" + p[0] + " to " + p[1] + ")");
            }
            b.shot("gif-card");
            tap("Never mind");
            Thread.sleep(500);
            back();
            if (!(front instanceof PlayerActivity)) back();
            open(longOne);
            press(R.id.player_edit);
            tap("Steady it — ");
            Thread.sleep(5000);
            tap("Do it");
            Thread.sleep(1500);
            main(() -> { if (!(front instanceof PlayerActivity)) front.finish(); });
            Thread.sleep(4000);
            String[] words = {""};
            main(() -> words[0] = ((TextView) front.findViewById(R.id.player_readout)).getText().toString());
            b.check(words[0].contains("Stop"), "a long edit offers Stop: \"" + words[0] + "\"");
            b.shot("stop-pill");
            press(R.id.player_readout);
            long until = System.currentTimeMillis() + 15_000;
            while (QuickEditRunner.busy() && System.currentTimeMillis() < until) Thread.sleep(200);
            b.check(!QuickEditRunner.busy() && EditStackStore.read(b).steps(LibraryEditCopies.keyOf(longOne)).isEmpty(), "a tap on it stops the edit, nothing changed");
            back();
            // the colour looks show at once, on the long clip too
            for (String look : new String[]{"Warm", "Faded"}) {
                open(longOne);
                b.shot("before-" + look.toLowerCase(Locale.ROOT));
                press(R.id.player_edit);
                tap(look + " — ");
                Thread.sleep(5000);
                tap("Do it");
                Thread.sleep(2500);
                b.check(!QuickEditRunner.busy() && EditStackStore.read(b).steps(LibraryEditCopies.keyOf(longOne)).size() == 1, look + " is on within 2.5 s of the tap");
                main(() -> { if (!(front instanceof PlayerActivity)) front.finish(); });
                Thread.sleep(3000);
                b.shot("live-" + look.toLowerCase(Locale.ROOT));
                back();
                b.job(QuickEditRunner::undo, longOne);
            }
        } finally {
            b.getApplication().unregisterActivityLifecycleCallbacks(see);
        }
    }

    private void open(LibraryItem it) throws Exception {
        main(() -> PlayerActivity.open(b, it, Uri.parse(it.uri)));
        Thread.sleep(6000);
    }

    private void back() throws Exception {
        main(() -> front.finish());
        Thread.sleep(2000);
    }

    private void press(int id) throws Exception {
        main(() -> { View v = front.findViewById(id); if (v != null) v.performClick(); });
        Thread.sleep(1000);
    }

    /** Presses the button whose hover words start with these. */
    private void tap(String words) throws Exception {
        boolean[] did = {false};
        main(() -> { View v = find(root(), words, false); if (v != null) did[0] = v.performClick(); });
        if (!did[0]) b.check(false, "a button \"" + words + "\" to press on " + front.getClass().getSimpleName());
    }

    private String said(int id) throws Exception {
        StringBuilder s = new StringBuilder();
        main(() -> {
            ViewGroup g = front.findViewById(id);
            for (int i = 0; g != null && i < g.getChildCount(); i++) s.append(String.valueOf(g.getChildAt(i).getContentDescription()).split(" — ")[0]).append(", ");
        });
        return s.toString();
    }

    private View root() { return front.getWindow().getDecorView(); }

    private static View find(View v, String words, boolean whole) {
        CharSequence d = v.getContentDescription();
        if (d != null && (whole ? d.toString().equals(words) : d.toString().startsWith(words))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = find(((ViewGroup) v).getChildAt(i), words, whole);
            if (f != null) return f;
        }
        return null;
    }

    private void main(Runnable r) throws Exception {
        CountDownLatch l = new CountDownLatch(1);
        AtomicReference<Throwable> t = new AtomicReference<>();
        b.runOnUiThread(() -> { try { r.run(); } catch (Throwable x) { t.set(x); } finally { l.countDown(); } });
        l.await(20, TimeUnit.SECONDS);
        if (t.get() != null) throw new IllegalStateException(t.get());
    }
}
