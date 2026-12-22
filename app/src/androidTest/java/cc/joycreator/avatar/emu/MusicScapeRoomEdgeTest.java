package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.vislab.room.VisLabActivity;
import com.fadcam.vislab.room.VisLabSession;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

/**
 * MusicScape's room at its edges (the 12-22 bug hunt; the folder's half is MusicScapeEdgeTest): a sound that will not
 * start hands over to the demo song; the brand colours shown are the ones in use, whoever chose them; Back closes what
 * is open; two quick taps on Send to Studio ask once. Pictures: files/avatar-emu/musicscape-room/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class MusicScapeRoomEdgeTest extends EdgeChecks {
    private static final String[] NEON = {"#00F0FF", "#3D5AFE", "#B517FF", "#FF2BD6", "#FF7A1A"};

    interface Ask<T> { T of(VisLabSession s) throws Exception; }

    /** Asked on the main thread, however long it is busy: from another thread the room gives up after 3 s, and this emulator is slower than that. */
    private <T> T on(Ask<T> q) {
        try {
            return ui(() -> q.of(VisLabSession.get(app)));
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    public void musicScapeRoomEdges() throws Exception {
        out = Emu.dir("musicscape-room");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        VisLabActivity a = open(VisLabActivity.class, new Intent());
        step("11: a song that will not start", () -> {
            File bad = new File(out, "TEST broken.mid");
            try (FileOutputStream o = new FileOutputStream(bad)) {
                o.write(new byte[]{'M', 'T', 'h', 'd', 0, 0, 0, 6, 0, 0, 0, 1, 0, 96, 'M', 'T', 'r', 'k', 0, 0, 0, 0});
            }
            ui(() -> call(a, "useSource", 2, Uri.fromFile(bad)));
            check(until(30_000, () -> demo(a)), "11: the demo song plays on; the room is not left silent");
            check(ui(() -> get(a, "playingSong")) == null, "11: and the broken song is not taken for the one playing");
            shot("11-demo");
        });

        step("12: the brand colours", () -> {
            String[] was = on(s -> s.brand());
            on(s -> { s.setBrand(null); return null; });
            ui(() -> {
                call(a, "setDrawer", true);
                Object panel = get(a, "panel");
                field(panel.getClass(), "tab").set(panel, 3);
                return call(panel, "rebuild");
            });
            check(until(20_000, () -> lit(a, off()) && !lit(a, neon())), "12: none chosen: Off is lit");
            on(s -> { s.setBrand(NEON, "TEST edge", null); return null; });   // as Joybot does
            check(until(20_000, () -> lit(a, neon()) && !lit(a, off())), "12: chosen by Joybot: its chip is lit in the open drawer");
            shot("12-neon");
            on(s -> s.undo());
            check(until(20_000, () -> lit(a, off()) && !lit(a, neon())), "12: undone: Off is lit again");
            on(s -> { s.setBrand(was); return null; });
        });

        step("1: Back closes the drawer", () -> {
            ui(() -> call(a, "setDrawer", true));
            Emu.sleep(1000);
            back();
            until(15_000, () -> shut(a));
            check(!a.isFinishing() && !a.isDestroyed() && shut(a), "1: Back with the drawer open closes the drawer, not the room");
            shot("1-back");
        });

        step("send: two quick taps ask once", () -> {
            String title = a.getString(com.fadcam.R.string.room_send_ask_joybot), plain = a.getString(com.fadcam.R.string.room_send_ask_plain);
            View send = ui(() -> byDesc(a.getWindow().getDecorView(), a.getString(com.fadcam.R.string.room_send_button)::equals));
            check(send != null, "send: the button is on screen");
            if (send == null) return;
            ui(() -> { send.performClick(); send.performClick(); return null; });
            check(until(30_000, () -> asking(title, plain) > 0), "send: Joybot asks which project");
            Emu.sleep(4000);
            check(asking(title, plain) == 1, "send: he asks once (" + asking(title, plain) + " cards)");
            shot("send-twice");
            for (int i = 0; i < 3 && asking(title, plain) > 0; i++) { back(); Emu.sleep(2500); }
            ui(() -> { send.performClick(); return null; });
            check(until(30_000, () -> asking(title, plain) == 1), "send: put away, the next tap asks again");
            back();
            Emu.sleep(1500);
        });
        ui(() -> { a.finish(); return null; });
        assertTrue(log.toString(), fails == 0);
    }

    /** How many cards on screen ask which project (each is a window of its own). */
    private static int asking(String title, String plain) {
        try {
            return ui(() -> {
                int n = 0;
                for (View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) if (says(w, title) || says(w, plain)) n++;
                return n;
            });
        } catch (Exception e) {
            return -1;
        }
    }

    private static boolean says(View v, String words) {
        if (v instanceof TextView && v.isShown() && words.contentEquals(((TextView) v).getText())) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (says(((ViewGroup) v).getChildAt(i), words)) return true;
        return false;
    }

    private String off() { return app.getString(com.fadcam.R.string.vl_knob_brand_off_tip); }

    private String neon() { return app.getString(com.fadcam.R.string.vl_knob_brand_pick_tip, "Neon"); }

    /** Whether the chip with this hover label is the chosen one (its words cut out of the cyan). */
    private static boolean lit(VisLabActivity a, String tip) {
        return now(() -> {
            View v = byDesc((View) get(a, "panel"), tip::equals);
            if (v == null) throw new AssertionError("no chip \"" + tip + "\"");
            TextView t = (TextView) (v instanceof TextView ? v : ((ViewGroup) v).getChildAt(1));
            return t.getCurrentTextColor() == Studio.GROUND;
        });
    }

    private static boolean demo(VisLabActivity a) { return now(() -> get(a, "source") != null && num(a, "sourceKind") == 0); }

    private static boolean shut(VisLabActivity a) { return now(() -> !(Boolean) get(a, "drawerOpen")); }

    private static boolean now(java.util.concurrent.Callable<Boolean> q) {
        try {
            return ui(q);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
