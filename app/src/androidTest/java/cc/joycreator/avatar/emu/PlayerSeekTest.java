package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;

import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.player.PlayerActivity;

import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Arrays;

/**
 * The owner's gripes of 12-27 on the real player: after an edit made in the middle, going back jumped forward to the middle
 * again (PLAY-g1); and a single frame could not be found (PLAY-g2). The film has a key frame every 10 s and its frame
 * number as black and white bars in the picture, so what is checked is the frame on the screen.
 */
@RunWith(AndroidJUnit4.class)
public class PlayerSeekTest extends EdgeChecks {

    private PlayerActivity p;

    private ExoPlayer player() throws Exception { return (ExoPlayer) get(p, "player"); }

    private long at() throws Exception { return ui(() -> player().getCurrentPosition()); }

    /** The number of the frame on the screen. */
    private int frame() throws Exception {
        return ui(() -> {
            Bitmap b = ((TextureView) ((PlayerView) p.findViewById(R.id.player_picture)).getVideoSurfaceView()).getBitmap(160, 120);
            int n = 0;
            for (int i = 0; i < 10; i++) if (Color.green(b.getPixel(i * 16 + 8, 60)) > 128) n |= 1 << i;
            b.recycle();
            return n;
        });
    }

    private int settled() throws Exception {
        int was = -1;
        Emu.sleep(500);                                 // a resting finger's own frame is asked for after a moment
        until(20_000, () -> { try { return ui(() -> player().getPlaybackState() != androidx.media3.common.Player.STATE_BUFFERING); } catch (Exception e) { return false; } });
        for (int i = 0; i < 40; i++) {
            Emu.sleep(400);
            int now = frame();
            if (now == was) return now;
            was = now;
        }
        return was;
    }

    private long down;

    private void finger(int action, float share, float offDp) throws Exception {
        ui(() -> {
            View bar = p.findViewById(R.id.player_wave);
            if (action == MotionEvent.ACTION_DOWN) down = SystemClock.uptimeMillis();
            MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, bar.getWidth() * share,
                    bar.getHeight() / 2f - offDp * bar.getResources().getDisplayMetrics().density, 0);
            bar.dispatchTouchEvent(e);
            e.recycle();
            return null;
        });
    }

    /** Where the last jump really landed: a cloud phone's sound clock stalls and leaps, so "a moment later" cannot be read off it. */
    private volatile long landed = -1;

    private void watchJumps() throws Exception {
        ui(() -> {
            player().addListener(new androidx.media3.common.Player.Listener() {
                @Override public void onPositionDiscontinuity(androidx.media3.common.Player.PositionInfo was, androidx.media3.common.Player.PositionInfo now, int why) {
                    if (why == androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK || why == androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) landed = now.positionMs;
                }
            });
            return null;
        });
    }

    private void tapBar(float share) throws Exception {
        finger(MotionEvent.ACTION_DOWN, share, 0);
        Emu.sleep(60);
        finger(MotionEvent.ACTION_UP, share, 0);
    }

    private static boolean near(long got, long want, long by) { return Math.abs(got - want) <= by; }

    @After
    public void soundAsBefore() { SharedPreferencesManager.getInstance(app).setPlaybackMuted(false); }

    @Test
    public void everyJumpLandsWhereItWasAsked() throws Exception {
        out = Emu.dir("player-seek");
        half();
        File film = new File(out, "TEST-numbered.mp4"), cleaned = new File(out, "TEST-numbered-cleaned.mp4");
        for (File f : new File[]{film, cleaned}) {
            try (InputStream in = Emu.ins().getContext().getAssets().open("player/numbered_frames_key_every_10s.mp4"); FileOutputStream o = new FileOutputStream(f)) {
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            }
        }
        SharedPreferencesManager.getInstance(app).setPlaybackMuted(true);
        p = open(PlayerActivity.class, new Intent().setData(Uri.fromFile(film)));
        check(until(30_000, () -> { try { return ui(() -> player().isPlaying()); } catch (Exception e) { return false; } }), "the film plays");
        watchJumps();

        step("paused in the middle, the sound cleaned, play, back", () -> {
            ui(() -> { player().pause(); return null; });
            tapBar(0.5f);
            check(near(settled(), 300, 4), "a tap on the middle of the bar shows the middle (frame " + frame() + ", asked 300)");
            tapBar(0.45f);
            check(near(settled(), 270, 4), "a little before the middle too (frame " + frame() + ", asked 270)");
            // what a finished edit does: the player goes on with the new version of the film, from the same place
            ui(() -> {
                Method m = Arrays.stream(PlayerActivity.class.getDeclaredMethods()).filter(x -> x.getName().equals("playVersion")).findFirst().get();
                m.setAccessible(true);
                m.invoke(p, cleaned, null);
                return null;
            });
            check(near(settled(), 270, 4) && near(at(), 9_000, 150), "the cleaned film stands where it was paused (frame " + frame() + ", " + at() + " ms)");
            ui(() -> { player().play(); return null; });
            until(20_000, () -> { try { return at() > 9_200; } catch (Exception e) { return false; } });
            check(at() > 9_000 && at() < 12_000, "it plays on from there (" + at() + " ms)");
            tapBar(0.35f);
            Emu.sleep(500);
            check(near(landed, 7_000, 50) && at() >= 6_950, "back to 7 s while it plays: it goes on from 7 s, not from the middle (landed at " + landed + ", now " + at() + " ms)");
            check(ui(() -> player().getPlayWhenReady()), "and it still plays");
            ui(() -> { player().pause(); return null; });
            tapBar(0.3f);
            check(near(settled(), 180, 4), "back to 6 s paused (frame " + frame() + ", asked 180)");
            ui(() -> p.findViewById(R.id.player_skip_back).performClick());
            check(near(settled(), 0, 1), "10 s back from there is the start (frame " + frame() + ")");
        });

        step("a finger high above the bar goes frame by frame", () -> {
            float px = ui(() -> p.findViewById(R.id.player_wave).getResources().getDisplayMetrics().density / p.findViewById(R.id.player_wave).getWidth());
            float x = 0.4f;
            finger(MotionEvent.ACTION_DOWN, x, 0);
            for (float up = 10; up <= 160; up += 10) { finger(MotionEvent.ACTION_MOVE, x, up); Emu.sleep(20); }
            int from = settled();
            check(near(from, 240, 4), "the finger went up and the picture stayed (frame " + from + ", asked 240)");
            StringBuilder seen = new StringBuilder();
            boolean each = true;
            for (int i = 1; i <= 6; i++) {
                for (int k = 0; k < 4; k++) { finger(MotionEvent.ACTION_MOVE, x += 2 * px, 160); Emu.sleep(30); }   // 8 dp: one frame
                int now = settled();
                seen.append(now).append(' ');
                each &= now == from + i;
            }
            check(each, "six small moves show the next six frames, one each (from " + from + ": " + seen + ")");
            shot("frame-by-frame");
            // (back on the bar) a quick finger never flashes a place far from it: this film's key frames are 0 and 10 s
            finger(MotionEvent.ACTION_MOVE, x, 0);
            settled();
            int[] far = {0};
            for (int i = 0; i < 25; i++) { finger(MotionEvent.ACTION_MOVE, x -= 0.006f, 0); Emu.sleep(40); if (frame() == 300) far[0]++; }
            check(far[0] == 0, "a quick finger near 7 s does not flash the middle of the film (" + far[0] + " looks showed it)");
            for (float up = 10; up <= 160; up += 10) { finger(MotionEvent.ACTION_MOVE, x, up); Emu.sleep(20); }
            settled();
            int last = frame();
            finger(MotionEvent.ACTION_UP, x, 160);
            check(settled() == last, "letting go keeps the frame (frame " + frame() + ", was " + last + ")");
        });

        step("the end by finger", () -> {
            ui(() -> { player().play(); return null; });
            finger(MotionEvent.ACTION_DOWN, 0.8f, 0);
            for (float x = 0.8f; x <= 1.02f; x += 0.02f) { finger(MotionEvent.ACTION_MOVE, x, 0); Emu.sleep(20); }
            Emu.sleep(600);
            finger(MotionEvent.ACTION_UP, 1f, 0);
            Emu.sleep(800);
            check(at() > 19_800, "the end is in reach (" + at() + " ms)");
            check(ui(() -> ((android.widget.TextView) p.findViewById(R.id.player_play)).getText().toString()).equals("play_arrow"), "at the end the button says play");
            tapBar(0.25f);
            until(20_000, () -> { try { return ui(() -> player().isPlaying()); } catch (Exception e) { return false; } });
            check(near(landed, 5_000, 50) && at() >= 4_950 && ui(() -> player().getPlayWhenReady()), "a tap on the bar after the end plays from there (landed at " + landed + ", now " + at() + " ms)");
        });
        Assert.assertEquals(log.toString(), 0, fails);
    }
}
