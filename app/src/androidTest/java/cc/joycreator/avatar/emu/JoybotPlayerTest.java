package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.net.Uri;

import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.actions.AppActions;
import com.fadcam.ui.player.PlayerActivity;
import com.fadcam.ui.player.PlayerHands;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Joybot's hands on the real video player, by the door the chat uses: play, pause, jump, skip, from the start, the sound; what
 * each says; and "undo that", which takes his own changes at once and asks about an edit the person made on the player's strip.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotPlayerTest extends EdgeChecks {
    private int asked;

    private String say(String words, String before, String tool, JSONObject args) {
        AIChatState.liveWriteRequest = "test-" + (++asked);
        AIChatState.liveAsk = words;
        AIChatState.liveReplyBefore = before;
        String r = AppActions.execute(app, null, tool, args);
        android.util.Log.i(Emu.TAG, tool + " " + args + " -> " + r);
        Emu.sleep(600);
        return r;
    }

    private String play(String what) throws Exception { return say(what, "", "player_play", new JSONObject().put("do", what)); }

    private String play(String what, double at) throws Exception {
        return say(what, "", "player_play", new JSONObject().put("do", what).put("at", at));
    }

    private static ExoPlayer player(PlayerActivity p) throws Exception { return (ExoPlayer) get(p, "player"); }

    private static long at(PlayerActivity p) throws Exception { return ui(() -> player(p).getCurrentPosition()); }

    private static boolean near(long ms, long want) { return Math.abs(ms - want) <= 1500; }

    @After
    public void nobodyIsTalking() {
        AIChatState.liveWriteRequest = "";
        AIChatState.liveAsk = "";
        AIChatState.liveReplyBefore = "";
        SharedPreferencesManager.getInstance(app).setPlaybackMuted(false);
    }

    @Test
    public void joybotPressesThePlayersButtons() throws Exception {
        out = Emu.dir("joybot-player");
        half();
        File film = new File(out, "TEST-film.mp4");
        try (InputStream in = Emu.ins().getContext().getAssets().open("oldfilm/still_screen_before_1224.mp4"); FileOutputStream o = new FileOutputStream(film)) {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        String r = play("pause");
        check(r.startsWith("Error") && r.contains("No video is playing"), "with no video open he says so (" + r + ")");

        SharedPreferencesManager.getInstance(app).setPlaybackMuted(true);
        PlayerActivity p = open(PlayerActivity.class, new Intent().setData(Uri.fromFile(film)));
        check(until(30_000, () -> { try { return ui(() -> player(p).isPlaying()); } catch (Exception e) { return false; } }), "the film plays");

        step("play and pause", () -> {
            String s = play("pause");
            check(!ui(() -> player(p).getPlayWhenReady()), "pause pauses it (" + s + ")");
            s = play("pause");
            check(!ui(() -> player(p).getPlayWhenReady()) && s.contains("lready"), "asked again he says it already is (" + s + ")");
            s = play("play");
            check(ui(() -> player(p).getPlayWhenReady()), "play plays it (" + s + ")");
            s = play("play");
            check(ui(() -> player(p).getPlayWhenReady()) && s.contains("lready"), "asked again it goes on playing, and he says so (" + s + ")");
            play("pause");
        });
        step("jump, skip, from the start", () -> {
            String s = play("jump", 12);
            check(near(at(p), 12_000), "jump 12 goes to 0:12 (" + at(p) + ", " + s + ")");
            s = play("skip", 5);
            check(near(at(p), 17_000), "skip 5 goes on to 0:17 (" + at(p) + ", " + s + ")");
            s = play("skip", -7);
            check(near(at(p), 10_000), "skip -7 goes back to 0:10 (" + at(p) + ", " + s + ")");
            s = say("undo that", "", "player_undo", new JSONObject());
            check(near(at(p), 17_000) && s.contains("Joybot"), "\"undo that\" goes back to 0:17, and says it was his (" + at(p) + ", " + s + ")");
            s = play("jump", 500);
            check(at(p) > 28_000 && !s.contains("8:20"), "a jump past the end stops at the end, and he says that place (" + at(p) + ", " + s + ")");
            s = play("skip", -900);
            check(near(at(p), 0), "a skip before the start stops at the start (" + at(p) + ", " + s + ")");
            play("jump", 9);
            s = play("restart");
            check(near(at(p), 0), "restart goes to the start (" + at(p) + ", " + s + ")");
            s = play("jump");
            check(s.startsWith("Error") && near(at(p), 0), "a jump with no time asks for one (" + s + ")");
        });
        step("the end", () -> {
            play("jump", 29);
            play("play");
            check(until(20_000, () -> { try { return ui(() -> player(p).getPlaybackState() == androidx.media3.common.Player.STATE_ENDED || at(p) < 5000); } catch (Exception e) { return false; } }), "it runs out");
            String s = play("play");
            Emu.sleep(1200);
            check(ui(() -> player(p).isPlaying()) && at(p) < 20_000, "play at the end plays it again (" + at(p) + ", " + s + ")");
            play("pause");
        });
        step("the sound", () -> {
            check(ui(() -> player(p).getVolume()) == 0f, "it opened silent");
            String s = play("sound_on");
            check(ui(() -> player(p).getVolume()) == 1f, "sound_on brings the sound back (" + s + ")");
            s = play("sound_on");
            check(s.contains("lready"), "asked again he says it is on (" + s + ")");
        });
        step("whose change", () -> {
            while (PlayerHands.newest() != null) say("undo that", "", "player_undo", new JSONObject());   // (his jumps from before)
            final float[] speed = {1f};
            say("faster", "", "player_speed", new JSONObject().put("speed", 2));
            check(ui(() -> player(p).getPlaybackParameters().speed) == 2f, "his speed change is on");
            final int[] theirs = {0};
            ui(() -> { PlayerHands.remember(() -> theirs[0]++); return null; });   // what an edit on the player's strip leaves
            String q = say("undo that", "", "player_undo", new JSONObject());
            check(theirs[0] == 0 && q.contains("yours") && q.contains("Take it back?"), "the person's own edit is asked about (" + q + ")");
            String s = say("no", q, "player_undo", new JSONObject());
            check(theirs[0] == 0, "a no leaves it (" + s + ")");
            s = say("yes", q, "player_undo", new JSONObject());
            check(theirs[0] == 1, "a yes takes it back (" + s + ")");
            s = say("undo that", "", "player_undo", new JSONObject());
            check(ui(() -> player(p).getPlaybackParameters().speed) == speed[0] && s.contains("speed change"), "then his own goes at once, by name (" + s + ")");
            s = say("undo that", "", "player_undo", new JSONObject());
            check(s.contains("nothing to undo"), "and then there is nothing left (" + s + ")");
        });
        shot("after");
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals("checks that failed (see the FAIL lines)", 0, fails);
    }
}
