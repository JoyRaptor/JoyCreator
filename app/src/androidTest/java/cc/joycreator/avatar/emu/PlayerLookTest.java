package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.ai.actions.AppActions;
import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.waveform.SparseTape;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;
import com.fadcam.ui.player.PlayerActivity;
import com.fadcam.ui.player.PlayerHands;
import com.fadcam.ui.player.edit.CaptionCues;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The player's look as the owner picked it (PLAY-g4, 12-29) on the real player: nothing on the film as it opens, the controls
 * at the edges after a tap, every button doing its job, and each of Joybot's switches. A picture of each moment is kept.
 */
@RunWith(AndroidJUnit4.class)
public class PlayerLookTest extends EdgeChecks {

    private PlayerActivity p;

    private ExoPlayer player() throws Exception { return (ExoPlayer) get(p, "player"); }

    private long at() throws Exception { return ui(() -> player().getCurrentPosition()); }

    private boolean plays() { try { return ui(() -> player().isPlaying()); } catch (Exception e) { return false; } }

    private boolean controls() throws Exception {
        return ui(() -> { View c = p.findViewById(R.id.player_controls); return c.getVisibility() == View.VISIBLE && c.getAlpha() > 0.9f; });
    }

    private void press(int id) throws Exception { ui(() -> p.findViewById(id).performClick()); Emu.sleep(500); }

    private boolean shows(int id) throws Exception { return ui(() -> p.findViewById(id).isShown()); }

    private boolean on(int id) throws Exception { return ui(() -> p.findViewById(id).isSelected()); }

    private void tapFilm() {
        View t = p.findViewById(R.id.player_touch);
        long now = SystemClock.uptimeMillis();
        Emu.touch(now, now, MotionEvent.ACTION_DOWN, t.getWidth() / 2f, t.getHeight() * 0.4f);
        Emu.touch(now, now + 40, MotionEvent.ACTION_UP, t.getWidth() / 2f, t.getHeight() * 0.4f);
        Emu.sleep(1200);
    }

    private static void tapOn(Rect r) {
        long now = SystemClock.uptimeMillis();
        Emu.touch(now, now, MotionEvent.ACTION_DOWN, r.exactCenterX(), r.exactCenterY());
        Emu.touch(now, now + 40, MotionEvent.ACTION_UP, r.exactCenterX(), r.exactCenterY());
        Emu.sleep(700);
    }

    private void look(String part, String on) throws Exception {
        String r = AppActions.execute(app, null, "player_look", new JSONObject().put("part", part).put("on", on));
        Emu.sleep(700);
        check(!r.startsWith("Error"), "Joybot: " + part + " " + on + " (" + r.replace('\n', ' ') + ")");
    }

    private File copy(String asset, String as) throws Exception {
        File f = new File(out, as);
        try (InputStream in = Emu.ins().getContext().getAssets().open("player/" + asset); FileOutputStream o = new FileOutputStream(f)) {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        return f;
    }

    /** Every button in sight, with its name and place. */
    private List<View> buttons() throws Exception {
        return ui(() -> {
            List<View> all = new ArrayList<>();
            collect(p.findViewById(R.id.player_controls), all);
            return all;
        });
    }

    private static void collect(View v, List<View> all) {
        if (v.isShown() && v.hasOnClickListeners()) all.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collect(((ViewGroup) v).getChildAt(i), all);
    }

    private void laidOut(String when) throws Exception {
        List<View> all = buttons();
        int w = ui(() -> p.findViewById(R.id.player_root).getWidth()), h = ui(() -> p.findViewById(R.id.player_root).getHeight());
        float d = app.getResources().getDisplayMetrics().density;
        StringBuilder bad = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            Rect a = place(all.get(i));
            CharSequence name = all.get(i).getContentDescription();
            if (name == null || name.length() == 0) bad.append("no name at ").append(a).append("; ");
            if (a.left < 0 || a.top < 0 || a.right > w || a.bottom > h) bad.append(name).append(" is off the screen; ");
            if (a.bottom > h * 0.3f && a.top < h * (h > w ? 0.68f : 0.5f)) bad.append(name).append(" is over the middle of the film; ");
            if (Math.min(a.width(), a.height()) < 40 * d) bad.append(name).append(" is small; ");
            for (int k = i + 1; k < all.size(); k++) {
                Rect b = place(all.get(k));
                b.inset(Math.round(9.5f * d), Math.round(4 * d));           // the slanted set shares its leaning edges
                if (Rect.intersects(a, b)) bad.append(name).append(" lies over ").append(all.get(k).getContentDescription()).append("; ");
            }
        }
        check(bad.length() == 0 && all.size() >= 12, when + ": " + all.size() + " buttons, all named, on the screen, off the middle, none over another " + bad);
    }

    private Rect place(View v) throws Exception {
        return ui(() -> {
            int[] at = new int[2];
            v.getLocationInWindow(at);
            return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
        });
    }

    @After
    public void asBefore() {
        SharedPreferencesManager m = SharedPreferencesManager.getInstance(app);
        android.content.SharedPreferences.Editor e = m.sharedPreferences.edit();
        for (String k : new ArrayList<>(m.sharedPreferences.getAll().keySet())) if (k.startsWith("player_look_")) e.remove(k);
        e.apply();
        if (p != null) p.finish();
    }

    @Test
    public void theLookTheOwnerPicked() throws Exception {
        out = Emu.dir("player-look");
        asBefore();
        File film = copy("colours_and_sound.mp4", "Untitled video 4.mp4");
        p = open(PlayerActivity.class, new Intent().setData(Uri.fromFile(film)));
        check(until(30_000, this::plays), "the film starts by itself");

        step("the first second", () -> {
            Emu.sleep(500);
            check(!controls(), "only the film is there");
            shot("1-opens");
        });
        ui(() -> { player().setRepeatMode(androidx.media3.common.Player.REPEAT_MODE_ONE); return null; });

        step("a tap", () -> {
            tapFilm();
            check(controls(), "a tap brings the controls");
            check(until(30_000, () -> { try { return ui(() -> (Boolean) call(p.findViewById(R.id.player_tape), "isRead")); } catch (Exception e) { return false; } }), "the bar is the film's own sound, in the Studio's four");
            ui(() -> { player().pause(); player().seekTo(4800); return null; });
            Emu.sleep(1500);
            check(controls(), "paused: they stay");
            laidOut("upright");
            check(!shows(R.id.player_wave_view) && !shows(R.id.player_edit), "no old wave and no scissors unless asked for");
            check(ui(() -> ((TextView) p.findViewById(R.id.player_time)).getText() + " " + ((TextView) p.findViewById(R.id.player_length)).getText()).equals("0:04 / 0:08"), "the time over the bar");
            shot("2-controls");
        });

        step("loop", () -> {
            ui(() -> { player().setRepeatMode(androidx.media3.common.Player.REPEAT_MODE_OFF); return null; });
            press(R.id.player_loop);
            check(on(R.id.player_loop), "it shows as on");
            ui(() -> { player().seekTo(7200); player().play(); return null; });
            check(until(8000, () -> { try { return at() < 4000 && plays(); } catch (Exception e) { return false; } }), "at the end it starts again by itself (" + at() + " ms)");
            press(R.id.player_loop);
            check(ui(() -> player().getRepeatMode()) == androidx.media3.common.Player.REPEAT_MODE_OFF && !on(R.id.player_loop), "and off again");
            ui(() -> { player().pause(); return null; });
        });

        step("speed", () -> {
            press(R.id.player_speed);
            check(shows(R.id.player_speeds), "the speeds show");
            shot("3-speeds");
            ui(() -> ((ViewGroup) p.findViewById(R.id.player_speeds)).getChildAt(4).performClick());
            Emu.sleep(500);
            check(ui(() -> player().getPlaybackParameters().speed) == 2f && !shows(R.id.player_speeds) && on(R.id.player_speed), "2x plays at 2x, and the button says so");
            press(R.id.player_speed);
            ui(() -> ((ViewGroup) p.findViewById(R.id.player_speeds)).getChildAt(2).performClick());
            Emu.sleep(300);
            check(ui(() -> player().getPlaybackParameters().speed) == 1f && !on(R.id.player_speed), "1x again");
        });

        step("fill", () -> {
            press(R.id.player_fill);
            check(ui(() -> ((PlayerView) p.findViewById(R.id.player_picture)).getResizeMode()) == AspectRatioFrameLayout.RESIZE_MODE_ZOOM && on(R.id.player_fill), "the film fills the screen");
            Emu.sleep(600);
            shot("4-filled");
            press(R.id.player_fill);
            check(ui(() -> ((PlayerView) p.findViewById(R.id.player_picture)).getResizeMode()) == AspectRatioFrameLayout.RESIZE_MODE_FIT, "and shows whole again");
        });

        step("frame by frame", () -> {
            View bar = p.findViewById(R.id.player_wave);
            float d = bar.getResources().getDisplayMetrics().density;
            long down = SystemClock.uptimeMillis();
            for (float up = 0; up <= 150; up += 10) {
                final float y = up;
                ui(() -> {
                    MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), y == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_MOVE, bar.getWidth() * 0.5f + y, bar.getHeight() / 2f - y * d, 0);
                    bar.dispatchTouchEvent(e);
                    e.recycle();
                    return null;
                });
                Emu.sleep(40);
            }
            check(shows(R.id.player_frames), "the frames beside it show");
            check(until(25_000, () -> { try { return ui(() -> (Integer) call(p.findViewById(R.id.player_frames), "ready")) >= 7; } catch (Exception e) { return false; } }), "with their pictures");
            Emu.sleep(500);
            shot("5-frames");
            ui(() -> {
                MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, bar.getWidth() * 0.5f, -150 * d, 0);
                bar.dispatchTouchEvent(e);
                e.recycle();
                return null;
            });
            Emu.sleep(500);
            check(!shows(R.id.player_frames) && shows(R.id.player_fill), "letting go puts the controls back");
        });

        step("captions", () -> {
            // what is heard is the speech engine's; here: that words given to it show at their time, over the controls
            Object words = get(p, "words");
            ui(() -> {
                field(words.getClass(), "on").set(words, true);
                call(words, "show", Uri.fromFile(film), Arrays.asList(new CaptionCues.Word("Hello", 1, 1.4), new CaptionCues.Word("from", 1.4, 1.7), new CaptionCues.Word("the", 1.7, 2), new CaptionCues.Word("player.", 2, 3)));
                player().seekTo(1500);
                return null;
            });
            Emu.sleep(900);
            check(shows(R.id.player_words) && ui(() -> ((TextView) p.findViewById(R.id.player_words)).getText().toString()).equals("Hello from the player."), "the words show at their time");
            Rect line = place(p.findViewById(R.id.player_words)), foot = place(p.findViewById(R.id.player_bottom));
            check(line.bottom <= foot.top, "above the controls (" + line + ", " + foot + ")");
            shot("6-captions");
            ui(() -> { player().seekTo(5000); return null; });
            Emu.sleep(900);
            check(!shows(R.id.player_words), "and are gone after it");
            press(R.id.player_captions);
        });

        step("Joybot's switches", () -> {
            look("ambient", "on");
            check(until(5000, () -> { try { return ui(() -> (Boolean) call(p.findViewById(R.id.player_ground), "isLit")); } catch (Exception e) { return false; } }), "the film's light is on the wall");
            Emu.sleep(1500);
            shot("7-ambient-graffiti");
            look("graffiti", "off");
            Emu.sleep(1500);
            shot("8-ambient-black");
            look("ambient", "off");
            shot("9-black");
            look("slanted", "off");
            laidOut("with the round button");
            look("old_wave", "on");
            check(shows(R.id.player_wave_view) && !shows(R.id.player_tape), "the old wave is the bar");
            java.lang.reflect.Field f = cc.joycreator.sound.SoundBar.class.getDeclaredField("bars");
            f.setAccessible(true);
            check(until(30_000, () -> {
                try {
                    float[] b = (float[]) f.get(p.findViewById(R.id.player_wave_view));
                    if (b != null) for (float v : b) if (v > 0.3f) return true;
                    return false;
                } catch (IllegalAccessException e) { throw new RuntimeException(e); }
            }), "with the film's sound in it");
            look("scissors", "on");
            check(shows(R.id.player_edit), "the scissors are on the player");
            Emu.sleep(2500);
            shot("10-round-old-wave-scissors");
            int left = 0;
            while (PlayerHands.newest() != null && left++ < 12) { Runnable u = PlayerHands.newest(); ui(() -> { PlayerHands.undo((step, his, what) -> true); return null; }); if (PlayerHands.newest() == u) break; }
            Emu.sleep(500);
            check(shows(R.id.player_tape) && !shows(R.id.player_edit) && ui(() -> (Boolean) call(p.findViewById(R.id.player_ground), "isGraffiti")), "Undo, one by one, brings the first look back");
        });

        step("the earlier look", () -> {
            look("middle", "on");
            Rect play = place(p.findViewById(R.id.player_play)), all = place(p.findViewById(R.id.player_root));
            check(Math.abs(play.centerX() - all.centerX()) < 4 && Math.abs(play.centerY() - all.centerY()) < 4 && play.width() > 80 * app.getResources().getDisplayMetrics().density,
                    "play is large in the middle (" + play + " in " + all + ")");
            check(shows(R.id.player_wave_view) && !ui(() -> (Boolean) call(p.findViewById(R.id.player_ground), "isGraffiti")), "with the old wave and black around it");
            check(place(p.findViewById(R.id.player_joybot)).top < all.height() * 0.2f && place(p.findViewById(R.id.player_joybot)).left > all.width() * 0.7f, "Joybot is upper right");
            boolean was = ui(() -> player().getPlayWhenReady());
            tapOn(play);
            check(until(4000, () -> { try { return ui(() -> player().getPlayWhenReady()) != was; } catch (Exception e) { return false; } }), "a finger on it plays or stops");
            ui(() -> { player().pause(); return null; });
            Emu.sleep(1500);
            shot("13-earlier-look");
            look("middle", "off");
            check(shows(R.id.player_tape) && ui(() -> (Boolean) call(p.findViewById(R.id.player_ground), "isGraffiti")), "off: the new look as it was");
            laidOut("the new look again");
        });

        step("on its side", () -> {
            press(R.id.player_turn);
            check(until(8000, () -> p.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE), "Turn lays it on its side");
            Emu.sleep(2000);
            if (!controls()) tapFilm();
            laidOut("on its side");
            shot("11-side");
            press(R.id.player_turn);
            check(until(8000, () -> p.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT), "and again upright");
            ui(() -> { p.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED); return null; });
            Emu.sleep(1500);
        });

        step("the small window", () -> {
            ui(() -> { player().setRepeatMode(androidx.media3.common.Player.REPEAT_MODE_ONE); player().play(); return null; });
            Emu.sleep(800);
            press(R.id.player_small);
            check(until(8000, () -> p.isInPictureInPictureMode()), "the film goes to a small window");
            Emu.sleep(2500);
            check(plays() && !controls(), "it plays on there, with nothing on it");
            shot("12-small-window");
            ui(() -> { p.finish(); return null; });
            Emu.sleep(1500);
        });
        Assert.assertEquals(log.toString(), 0, fails);
    }

    /** A long film's wave is read by short listens: quickly, and right. */
    @Test
    public void aLongSoundIsReadInMoments() throws Exception {
        out = Emu.dir("player-look-long");
        File f = copy("half_silent_4min.m4a", "TEST-long.m4a");
        long t = SystemClock.uptimeMillis();
        BandedWaveformData d = SparseTape.read(app, Uri.fromFile(f), 0, 240_000, new TapeWaveformStyle());
        long took = SystemClock.uptimeMillis() - t;
        float[] voice = d.rms[BandedWaveformData.BAND_VOICE];
        int wrong = 0;
        for (int i = 0; i < voice.length; i++) if (voice[i] > 0.1f != i > voice.length / 2) wrong++;
        check(wrong <= 3, "silent for the first half, a voice in the second (" + wrong + " of " + voice.length + " wrong)");
        check(took < 60_000, "4 minutes read in " + took + " ms");
        d = SparseTape.read(app, Uri.fromFile(f), 120_500, 60_000, new TapeWaveformStyle());
        wrong = 0;
        for (float v : d.rms[BandedWaveformData.BAND_VOICE]) if (v < 0.1f) wrong++;
        check(wrong <= 1, "a cut of it is read from its own start (" + wrong + " wrong)");
        // as our recorder writes: in pieces, which Android itself reads from the start only
        File raw = copy("half_silent_4min_in_pieces.mp4", "TEST-pieces.mp4");
        check(cc.joycreator.film.RawFilm.inPieces(raw), "a recording in pieces");
        t = SystemClock.uptimeMillis();
        d = SparseTape.read(app, Uri.fromFile(raw), 0, 240_000, new TapeWaveformStyle());
        took = SystemClock.uptimeMillis() - t;
        voice = d.rms[BandedWaveformData.BAND_VOICE];
        wrong = 0;
        for (int i = 0; i < voice.length; i++) if (voice[i] > 0.1f != i > voice.length / 2) wrong++;
        check(wrong <= 3 && took < 60_000, "in pieces: the same wave (" + wrong + " wrong), in " + took + " ms");
        Assert.assertEquals(log.toString(), 0, fails);
    }
}
