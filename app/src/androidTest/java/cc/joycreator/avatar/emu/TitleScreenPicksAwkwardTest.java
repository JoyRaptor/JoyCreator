package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.vislab.room.VisLabActivity;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import cc.joycreator.textlab.TextLabActivity;

/**
 * The owner's picks of 12-23 on awkward screens: a small phone, a small phone on its side, very large text, animations off;
 * and awkward words in TitleScreen's first view. Every button must be whole and on the screen.
 * Its name says TitleScreen because the cloud run has Android wait for the slow software drawing only where a name says
 * TitleScreen or MusicScape. How long a room took to close stands in the log ({@link Emu#closing}).
 */
@RunWith(AndroidJUnit4.class)
public class TitleScreenPicksAwkwardTest extends RoomPicks {

    @Test
    public void awkward() throws Exception {
        out = Emu.dir("picks-awkward");
        app.getSharedPreferences("textlab", Context.MODE_PRIVATE).edit().remove("simple").commit();
        com.fadcam.SharedPreferencesManager.getInstance(app).sharedPreferences.edit()
                .putBoolean(com.fadcam.Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(com.fadcam.Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        String[][] screens = {{"small", "540x960", "270", "1.0"}, {"large-text", "540x1110", "210", "1.8"}, {"sideways", "960x540", "240", "1.0"}};
        try {
            Emu.shell("settings put global animator_duration_scale 0");
            for (String[] s : screens) {                  // (first the lobby: a room that was used shows that instead)
                Emu.shell("wm size " + s[1]);
                Emu.shell("wm density " + s[2]);
                Emu.shell("settings put system font_scale " + s[3]);
                Emu.sleep(8000);
                step("lobby " + s[0], () -> {
                    int[] rooms = {2, 4, 6};
                    String[][] says = {{"Try this one", "Pick a picture"}, {"Just watch", "Use my song"}, {"Look around", "Type my words"}};
                    for (int i = 0; i < 3; i++) {
                        View root = ui(lobby(rooms[i])::requireView);
                        String[] w = says[i];
                        until(30_000, () -> shown(root, w[0]) != null);
                        Emu.sleep(1500);
                        shot(s[0] + "-lobby-" + rooms[i]);
                        for (String b : w) whole(s[0] + " lobby", root, b);
                    }
                });
            }
            for (String[] s : screens) {
                Emu.shell("wm size " + s[1]);
                Emu.shell("wm density " + s[2]);
                Emu.shell("settings put system font_scale " + s[3]);
                Emu.sleep(4000);
                step("title " + s[0], () -> {
                    TextLabActivity a = titles();
                    shot(s[0] + "-title");
                    View root = ui(() -> a.getWindow().getDecorView());
                    for (String b : new String[]{"Use in Studio", "Share", "Adjust this look"}) whole(s[0] + " title", root, b);
                    View joy = (View) ui(() -> get(a, "joy"));
                    check(ui(() -> visible(joy).width() == joy.getWidth()), s[0] + " title: Joybot's button is all there");
                    View chips = (View) ui(() -> get(a, "chips"));
                    int[] h = ui(() -> new int[]{visible(chips).height(), Math.round(80 * a.getResources().getDisplayMetrics().density)});
                    check(h[0] >= h[1], s[0] + " title: a row of looks can be seen (" + h[0] + " of at least " + h[1] + " px)");
                    done(a);
                });
                step("music " + s[0], () -> {
                    VisLabActivity v = open(VisLabActivity.class, new Intent());
                    Emu.sleep(5000);
                    shot(s[0] + "-music");
                    still(v);
                    View root = ui(() -> v.getWindow().getDecorView());
                    View joy = (View) ui(() -> get(v, "joy"));
                    check(ui(() -> visible(joy).width() == joy.getWidth()), s[0] + " music: Joybot's button is all there");
                    whole(s[0] + " music", root, "Use in Studio");
                    whole(s[0] + " music", root, "Share a video");
                    TextView share = shown(root, "Share a video");
                    if (share != null) {
                        ui(share::performClick);
                        Emu.sleep(2500);
                        shot(s[0] + "-share");
                        for (View w : ui(() -> android.view.inspector.WindowInspector.getGlobalWindowViews()))
                            if (shown(w, "Make the video") != null) whole(s[0] + " share", w, "Make the video");
                        check(inAnyWindow("Make the video"), s[0] + " share: the card has its button");
                        back();
                        Emu.sleep(1000);
                    }
                    done(v);
                });
            }
        } finally {
            Emu.shell("settings put system font_scale 1.0");
            Emu.shell("settings put global animator_duration_scale 1");
            full();
            Emu.sleep(4000);
        }

        if (emulator()) half();
        step("words", () -> {
            TextLabActivity a = titles();
            EditText box = (EditText) ui(() -> get(a, "wordsBox"));
            StringBuilder many = new StringBuilder();
            while (many.length() < 300) many.append("many words ");
            for (String w : new String[]{"", "   ", ".", "👨‍👩‍👧‍👦🎬", "שלום 👋 مرحبا", many.toString()}) {
                ui(() -> { box.requestFocus(); box.setText(w); return null; });
                Emu.sleep(1200);
                ui(() -> { box.clearFocus(); return null; });
                Emu.sleep(500);
                log.append("INFO  words now ").append(String.valueOf(ui(() -> get(a, "words"))).length()).append(" long\n");
                check(ui(() -> !a.isFinishing() && box.getHeight() < a.getWindow().getDecorView().getHeight() / 4), "words: " + w.length() + " letters, the room stands and the box stays small");
            }
            shot("words-many");
            ui(() -> { box.requestFocus(); box.setText("KEEP"); return null; });
            Emu.sleep(1000);
            ui(() -> { a.recreate(); return null; });
            until(60_000, () -> Emu.resumed() instanceof TextLabActivity && Emu.resumed() != a);
            Emu.sleep(4000);
            TextLabActivity b = (TextLabActivity) Emu.resumed();
            check("KEEP".equals(String.valueOf(ui(() -> get(b, "words")))), "words: made again by the system, your word is there");
            check(ui(() -> !((View) get(b, "panel")).isShown()), "words: and still on the looks");
            for (int i = 0; i < 6; i++) {
                TextView t = shown(ui(() -> b.getWindow().getDecorView()), "Adjust this look");
                if (t != null) ui(t::performClick);
                ui(() -> ((View) get(b, "looksBtn")).performClick());
                Emu.sleep(150);
            }
            Emu.sleep(1500);
            check(ui(() -> !((View) get(b, "panel")).isShown() && ((View) get(b, "chips")).isShown()), "words: sliders and looks in turn, six times fast, end on the looks");
            shot("words-end");
            done(b);
        });
        Assert.assertEquals(log.toString(), 0, fails);
    }

    private void done(Activity a) throws Exception {
        ui(() -> {
            try { field(a.getClass(), "dirty").set(a, false); } catch (NoSuchFieldException ignored) { }
            return null;
        });
        Emu.closing(a);
        Emu.sleep(2500);
    }

    private static Rect visible(View v) {
        Rect r = new Rect();
        if (!v.getGlobalVisibleRect(r)) r.setEmpty();
        return r;
    }

    /** The button is on the screen, all of it, its words uncut. */
    private void whole(String where, View root, String says) throws Exception {
        TextView t = shown(root, says);
        check(t != null, where + ": " + says + " is there");
        if (t == null) return;
        Rect r = ui(() -> visible(t));
        int[] wh = ui(() -> new int[]{t.getWidth(), t.getHeight(), t.getLayout() == null ? 0 : t.getLayout().getEllipsisCount(t.getLineCount() - 1)});
        check(r.width() >= wh[0] - 1 && r.height() >= wh[1] - 1 && wh[2] == 0, where + ": " + says + " is whole (" + r.width() + "x" + r.height() + " of " + wh[0] + "x" + wh[1] + ")");
    }
}
