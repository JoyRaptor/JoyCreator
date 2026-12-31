package cc.joycreator.avatar.emu;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.view.View;
import android.widget.SeekBar;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.util.DurableCache;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * STATE: every project keeps its own tape settings (Settings, Waveform visualizer), by finger.
 *
 * <p>{@link #ownSplit}: two projects split bass from voice at different places; both opened again have their own. {@link #paste}: one's
 * settings copied and pasted into the other, a bad paste, undo and redo. {@link #oneReading}: one drag of a crossover is one Undo and one
 * reading of the sounds. {@link #newProjects}: "Use for this and new projects" is what the next new project starts with, and no other
 * project changes.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkTapeLookTest {
    private static final String SPLIT = "Bass / Voice", HERE = "=Use for this project", NEW = "=Use for this and new projects",
            COPY = "=Copy tape settings", PASTE = "=Paste tape settings";

    @Test public void ownSplit() throws Exception {
        SoundWalkRig w = fresh("tape-own");
        FaditorProject one = w.project(), two = w.project();
        int[] low = new int[3];
        w.step("the first project splits at a place of its own", () -> {
            w.open(one);
            look(w, "as saved");
            low[0] = style(w).lowHz;
            sheet(w);
            w.slide(SPLIT, 0.05);
            w.shot("first-sheet");
            button(w, HERE);
            low[1] = style(w).lowHz;
            w.check(Math.abs(low[1] - low[0]) > 100, "the finger moved it: " + low[0] + " to " + low[1] + " Hz");
            look(w, "first");
        });
        w.step("a project made before shows what was saved, not the other's", () -> {
            leave(w);
            w.open(two);
            w.check(style(w).lowHz == low[0], "the second project still splits at " + low[0] + " Hz: " + style(w).lowHz);
            look(w, "second-before");
            sheet(w);
            w.slide(SPLIT, 0.1);
            button(w, HERE);
            low[2] = style(w).lowHz;
            w.check(low[2] != low[1] && low[2] != low[0], "and takes its own: " + low[2] + " Hz");
            look(w, "second");
        });
        w.step("both opened again have their own", () -> {
            leave(w);
            w.id = one.getId();
            w.again();
            w.check(style(w).lowHz == low[1], "the first: " + style(w).lowHz + " Hz, it was " + low[1]);
            look(w, "first-again");
            leave(w);
            w.id = two.getId();
            w.again();
            w.check(style(w).lowHz == low[2], "the second: " + style(w).lowHz + " Hz, it was " + low[2]);
            look(w, "second-again");
        });
        clean(w);
        w.end();
    }

    @Test public void paste() throws Exception {
        SoundWalkRig w = fresh("tape-paste");
        FaditorProject one = w.project(), two = w.project();
        String[] look = new String[3];
        w.step("copied from the first", () -> {
            w.open(one);
            sheet(w);
            w.slide(SPLIT, 0.06);
            w.tap("Rounded");
            button(w, COPY);
            w.shot("copied");
            look[0] = told(w);
            look[2] = board(w);
            w.say("INFO  the text: " + look[2]);
            w.check(look[2].trim().startsWith("{") && look[2].contains(String.valueOf(style(w).lowHz)), "text with its numbers is on the clipboard");
            back();
        });
        w.step("a bad paste changes nothing and says so", () -> {
            leave(w);
            String good = look[2];
            w.open(two);
            look[1] = told(w);
            w.check(!look[1].equals(look[0]), "the second is not like the first yet: " + look[1]);
            sheet(w);
            for (String bad : new String[]{"hello", "{\"a\": 1}", good.substring(0, good.length() / 2), good.replace(String.valueOf(numberOf(look[0])), "\"loud\"")}) {
                board(w, bad);
                button(w, PASTE);
                w.check(w.look(v -> SoundWalkRig.says(v, "not tape settings"), 4000) != null, "it says so for: " + bad.replace('\n', ' '));
                w.check(look[1].equals(told(w)), "and nothing changed: " + told(w));
                Emu.sleep(3500);
            }
            w.shot("bad-paste");
            board(w, good);
        });
        w.step("pasted into the second", () -> {
            button(w, PASTE);
            w.check(look[0].equals(told(w)), "the second is like the first: " + told(w));
            View bar = w.see("the slider", v -> v instanceof SeekBar && SoundWalkRig.says(v, SPLIT), 5000);
            w.check(SoundWalkRig.ui(() -> ((SeekBar) bar).getProgress()) == style(w).lowHz - 60, "the sheet shows it too");
            w.shot("pasted");
            back();
            look(w, "pasted-tape");
        });
        w.step("one Undo, one Redo", () -> {
            w.undo();
            w.check(look[1].equals(told(w)), "Undo takes the paste back: " + told(w));
            w.redo();
            w.check(look[0].equals(told(w)), "Redo brings it back: " + told(w));
        });
        w.step("opened again", () -> {
            w.leaveAndReopen();
            w.check(look[0].equals(told(w)), "the second kept it: " + told(w));
        });
        clean(w);
        w.end();
    }

    @Test public void oneReading() throws Exception {
        SoundWalkRig w = fresh("tape-drag");
        w.step("one drag of a crossover", () -> {
            w.open(w.project());
            for (AudioClip c : new AudioClip[]{w.sound("hum"), w.sound("song")}) w.pick(c);
            Emu.sleep(5000);
            int low = style(w).lowHz;
            Set<String> before = read(w);
            sheet(w);
            View bar = w.see("the slider", v -> v instanceof SeekBar && SoundWalkRig.says(v, SPLIT), 5000);
            Rect r = w.place(bar);
            Emu.drag(r.left + r.width() * 0.08f, r.exactCenterY(), r.left + r.width() * 0.5f, r.exactCenterY(), 1500, 200);
            Emu.sleep(1000);
            w.shot("dragged");
            back();
            int now = style(w).lowHz;
            w.check(now != low, "the drag moved it: " + low + " to " + now + " Hz");
            Emu.sleep(20_000);
            Set<String> after = read(w);
            after.removeAll(before);
            w.say("INFO  read anew: " + after);
            w.check(!after.isEmpty() && after.size() <= 3, "each sound was read once for the whole drag, not once a step: " + after.size() + " readings");
            w.undo();
            w.check(style(w).lowHz == low, "one Undo takes the whole drag back: " + style(w).lowHz + " Hz");
            w.redo();
            w.check(style(w).lowHz == now, "and one Redo brings it: " + style(w).lowHz + " Hz");
        });
        clean(w);
        w.end();
    }

    @Test public void newProjects() throws Exception {
        SoundWalkRig w = fresh("tape-new");
        FaditorProject one = w.project(), old = w.project();
        String[] look = new String[2];
        w.step("his own default is set", () -> {
            w.open(old);
            look[0] = told(w);
            leave(w);
            w.open(one);
            sheet(w);
            w.slide(SPLIT, 0.07);
            w.tap("Peak sparks");
            button(w, NEW);
            w.shot("default-set");
            look[1] = told(w);
            w.check(!look[1].equals(look[0]), "it is another look: " + look[1]);
            leave(w);
        });
        w.step("a new project starts with it", () -> {
            FaditorProject next = StudioLayerOrder.newProject(w.app, "TEST sound walk tape-new made after"), from = w.project();
            for (Clip c : from.getTimeline().getClips()) next.getTimeline().addClip(c);
            for (AudioClip c : from.getTimeline().getAudioClips()) next.getTimeline().addAudioClip(c, false);
            w.open(next);
            w.check(look[1].equals(told(w)), "the new project: " + told(w));
            leave(w);
        });
        w.step("a project that was there keeps its look", () -> {
            w.id = old.getId();
            w.again();
            w.check(look[0].equals(told(w)), "the old project: " + told(w));
        });
        clean(w);
        w.end();
    }

    // ── by finger ──────────────────────────────────────────────────────────────────────────────────────────────────────

    /** The settings of someone who never opened the sheet. */
    private static SoundWalkRig fresh(String walk) throws Exception {
        SoundWalkRig w = new SoundWalkRig(walk);
        clean(w);
        return w;
    }

    private static void clean(SoundWalkRig w) {
        SharedPreferences p = w.app.getSharedPreferences(w.app.getPackageName() + "_preferences", Context.MODE_PRIVATE);
        SharedPreferences.Editor e = p.edit();
        for (String k : p.getAll().keySet()) if (k.startsWith("wave_viz_")) e.remove(k);
        e.commit();
    }

    private static void sheet(SoundWalkRig w) throws Exception {
        w.tap(com.fadcam.R.id.tool_settings);
        w.tap("=Waveform visualizer");
        w.see("the sheet", v -> SoundWalkRig.says(v, "=CROSSOVERS"), 5000);
    }

    /** A button of the sheet. Without it the sheet is left by Back, so that the walk goes on to what is saved. */
    private static void button(SoundWalkRig w, String name) throws Exception {
        View b = w.look(v -> SoundWalkRig.says(v, name), 4000);
        w.check(b != null, "the sheet has the button " + name.substring(1));
        if (b != null) w.tap(b);
        boolean leaves = name.equals(HERE) || name.equals(NEW);
        if (!leaves) return;
        if (b == null) back();
        w.check(SoundWalkRig.until(4000, () -> SoundWalkRig.first(v -> SoundWalkRig.says(v, "=CROSSOVERS")) == null), "the sheet is gone");
        Emu.sleep(500);
    }

    private static void back() {
        Emu.shell("input keyevent 4");
        Emu.sleep(1500);
    }

    private static void leave(SoundWalkRig w) throws Exception {
        final android.app.Activity was = w.a;
        w.tap(com.fadcam.R.id.btn_close);
        w.check(SoundWalkRig.until(20_000, () -> was.isFinishing() || was.isDestroyed()), "Close leaves the editor");
        Emu.sleep(2000);
    }

    /** The tape on the screen, for the eye. */
    private static void look(SoundWalkRig w, String name) throws Exception {
        w.pick(w.sound("song"));
        Emu.sleep(4000);
        w.shot(name);
    }

    // ── what is there ──────────────────────────────────────────────────────────────────────────────────────────────────

    private static TapeWaveformStyle style(SoundWalkRig w) throws Exception { return SoundWalkRig.ui(() -> w.strip().getTapeStyle()); }

    private static String told(SoundWalkRig w) throws Exception {
        TapeWaveformStyle s = style(w);
        return String.format(Locale.US, "%d %d %d %b %s %s %s %.3f %.3f %b glow %b round %b sparks %b tint %b", s.lowHz, s.presHz, s.highHz, s.presenceOn,
                Arrays.toString(s.bandColor), Arrays.toString(s.bandLane), Arrays.toString(s.bandOn), s.smooth, s.contrast, s.perBandNormalize,
                s.fxGlow, s.fxRound, s.fxSparks, s.fxTint);
    }

    private static int numberOf(String told) { return Integer.parseInt(told.substring(0, told.indexOf(' '))); }

    /** Every reading of a sound that was kept: one file for each sound and split. */
    private static Set<String> read(SoundWalkRig w) {
        String[] l = DurableCache.dir(w.app, "waveform_bands").list();
        return new HashSet<>(l == null ? Arrays.asList() : Arrays.asList(l));
    }

    private static String board(SoundWalkRig w) throws Exception {
        return SoundWalkRig.ui(() -> {
            ClipData d = ((ClipboardManager) w.app.getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip();
            return d == null || d.getItemCount() == 0 ? "" : String.valueOf(d.getItemAt(0).coerceToText(w.app));
        });
    }

    private static void board(SoundWalkRig w, String text) throws Exception {
        SoundWalkRig.ui(() -> {
            ((ClipboardManager) w.app.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("", text));
            return true;
        });
    }
}
