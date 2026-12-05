package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.util.Log;
import android.view.Choreographer;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.StudioDialog;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.Locale;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * The room as a person meets it (regression hunt, 12-05):
 * <ul>
 *   <li>{@link #roomFrameTime}: how long the room takes per frame while it stands idle (logged, never judged: the emulator's
 *   speed is not the phone's). One line, {@code room frames: ...}, from the main thread's frame clock and from
 *   {@code dumpsys gfxinfo}, so runs of different commits compare.</li>
 *   <li>{@link #aListRowTapPicksIt}: a real tap on a row of a pop-up list over the room picks that row. The dialog kit's
 *   rows (12-04) carried a hover label that swallowed the tap, so "Send to which project?" never opened Studio.</li>
 * </ul>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarRoomFramesTest {

    @Test
    public void roomFrameTime() throws Exception {
        ActivityScenario<AvatarRoomActivity> s = ActivityScenario.launch(AvatarRoomActivity.class);
        try {
            AvatarRoomActivity a = room();
            Emu.sleep(5000);   // the character loaded and settled
            String pkg = a.getPackageName();
            Emu.shell("dumpsys gfxinfo " + pkg + " reset");
            long[] gaps = mainThreadGaps(6000);
            String g = Emu.shell("dumpsys gfxinfo " + pkg);
            Log.i(Emu.TAG, String.format(Locale.ROOT, "room frames: main-thread gaps n=%d median=%d ms p90=%d ms max=%d ms | gfxinfo %s",
                    gaps.length, pct(gaps, 50), pct(gaps, 90), gaps.length == 0 ? 0 : gaps[gaps.length - 1], gfx(g)));
        } finally {
            Emu.closeSoon(s, 15000);
        }
    }

    @Test
    public void aListRowTapPicksIt() throws Exception {
        ActivityScenario<AvatarRoomActivity> s = ActivityScenario.launch(AvatarRoomActivity.class);
        try {
            AvatarRoomActivity a = room();
            Emu.sleep(3000);
            final int[] picked = {-1};
            Emu.ins().runOnMainSync(() -> StudioDialog.builder(a)
                    .setTitle("Kit list check")
                    .setItems(new CharSequence[] {"Row alpha", "Row beta"}, (d, w) -> picked[0] = w)
                    .show());
            Emu.tapText("Row beta", 15000);
            long end = System.currentTimeMillis() + 15000;
            while (System.currentTimeMillis() < end && picked[0] < 0) Emu.sleep(250);
            Log.i(Emu.TAG, "list row tap: picked " + picked[0]);
            assertEquals("a tap on the second row of a pop-up list picks it", 1, picked[0]);
        } finally {
            Emu.closeSoon(s, 15000);
        }
    }

    /** The room once it is on screen (found without waiting for an idle screen, which a room drawing every frame never gives). */
    private static AvatarRoomActivity room() {
        long end = System.currentTimeMillis() + 120000;
        while (System.currentTimeMillis() < end) {
            android.app.Activity a = Emu.resumed();
            if (a instanceof AvatarRoomActivity) return (AvatarRoomActivity) a;
            Emu.sleep(200);
        }
        throw new AssertionError("the room did not come up");
    }

    /** The gaps between the main thread's frames for {@code ms}, sorted, in ms. */
    private static long[] mainThreadGaps(long ms) {
        final long[] times = new long[4000];
        final int[] n = {0};
        final boolean[] stop = {false};
        Emu.ins().runOnMainSync(() -> Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
            @Override public void doFrame(long t) {
                if (stop[0] || n[0] >= times.length) return;
                times[n[0]++] = t;
                Choreographer.getInstance().postFrameCallback(this);
            }
        }));
        Emu.sleep(ms);
        final long[][] out = new long[1][];
        Emu.ins().runOnMainSync(() -> {
            stop[0] = true;
            long[] g = new long[Math.max(0, n[0] - 1)];
            for (int i = 1; i < n[0]; i++) g[i - 1] = (times[i] - times[i - 1]) / 1_000_000L;
            Arrays.sort(g);
            out[0] = g;
        });
        return out[0];
    }

    private static long pct(long[] sorted, int p) {
        if (sorted.length == 0) return 0;
        return sorted[Math.min(sorted.length - 1, sorted.length * p / 100)];
    }

    /** The lines of {@code dumpsys gfxinfo} that say how the frames went, joined. */
    private static String gfx(String dump) {
        StringBuilder b = new StringBuilder();
        for (String line : dump.split("\n")) {
            String t = line.trim();
            if (t.startsWith("Total frames rendered") || t.startsWith("Janky frames:") || t.startsWith("50th percentile")
                    || t.startsWith("90th percentile") || t.startsWith("99th percentile")) {
                if (b.length() > 0) b.append("; ");
                b.append(t);
            }
            if (t.startsWith("99th percentile")) break;   // the first window's numbers only
        }
        return b.toString();
    }
}
