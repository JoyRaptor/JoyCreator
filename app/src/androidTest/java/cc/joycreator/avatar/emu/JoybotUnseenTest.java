package cc.joycreator.avatar.emu;

import static org.junit.Assume.assumeTrue;

import android.animation.Animator;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.ai.joybot.JoybotPulse;
import com.fadcam.ui.lobby.JoybotFilm;
import com.fadcam.ui.lobby.JoybotView;
import com.fadcam.ui.lobby.LobbyFragment;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.function.Supplier;

/**
 * BOT-bgcpu: nothing of Joybot's runs while he cannot be seen, and he moves again, in the right mood, within a second of being
 * seen (on a Note 9 the app in the background used 3 s of processor a minute for him).
 *
 * <p>What is looked at: whether his own animators run (every Animator field he has), and whether his parts really move, by
 * reading them every few milliseconds. Not the Choreographer's callbacks: those belong to the whole app, so another screen's
 * animation would count as his, and asking for them makes frames of its own. The main thread's time is written to the log.</p>
 */
@RunWith(AndroidJUnit4.class)
public class JoybotUnseenTest extends EdgeChecks {
    private String scale;
    private MainActivity lobby;

    @Before public void ready() throws Exception {
        assumeTrue("SKIPPED: emulators only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        out = Emu.dir("joybot-unseen");
        SharedPreferencesManager.getInstance(app).sharedPreferences.edit()
                .putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
        picker(false);                                                         // the "where your work lives" page stays away
        scale = Emu.shell("settings get global animator_duration_scale").trim();
        animations(true);                                                      // the emulator has them off; a phone does not
        com.fadcam.ui.lobby.comic.OldLobby.open();
        front();
        lobby = Emu.resumed(MainActivity.class, 40_000);
        check(until(20_000, () -> lobby.findViewById(R.id.lobby_bot) != null), "the lobby is there");
        Emu.sleep(4000);
    }

    @After public void usual() {
        com.fadcam.ui.lobby.comic.OldLobby.back();
        if (scale == null) return;
        if (lobby != null) Emu.ins().runOnMainSync(lobby::finish);
        Emu.shell("settings put global animator_duration_scale " + (scale.isEmpty() || scale.equals("null") ? "1" : scale));
        picker(true);
    }

    // ── the tests ──

    @Test public void talkingWhenTheAppGoesAway() throws Exception {
        JoybotView bot = bot();
        ui(() -> { bot.setMood(JoybotView.Mood.TALK); bot.setHasIdea(true); return null; });
        Emu.sleep(800);
        // (Not by his mouth: from two pictures it opens only on the frame that ends a beat, now and then.)
        check(running(bot).contains("moodAnim") && moves(1000, () -> all(bot)) > 1, "seen, he talks (running:" + running(bot) + ")");
        away();
        rests(bot, "talking");
        JoybotView his = lobby.findViewById(R.id.lobby_bot);
        rests(his, "the lobby's own");
        back(bot);
        movesWithinASecond("he moves again", () -> all(bot));
        check(until(500, () -> runs(bot, "moodAnim")), "and he talks (running:" + running(bot) + ")");
        check(bot.getMood() == JoybotView.Mood.TALK, "still in the mood he was in: " + bot.getMood());
        check(running(bot).contains("ideaBreath"), "his idea glows again (running:" + running(bot) + ")");
        check(running(his).contains("hover"), "the lobby's own floats again (running:" + running(his) + ")");
        done();
    }

    @Test public void aMoodSetWhileAwayWaitsForHim() throws Exception {
        JoybotView bot = bot();
        ui(() -> { bot.setMood(JoybotView.Mood.TALK); return null; });
        Emu.sleep(500);
        away();
        ui(() -> { bot.setMood(JoybotView.Mood.THINK); bot.setHasIdea(true); return null; });
        rests(bot, "told to think while away");
        back(bot);
        movesWithinASecond("he thinks: his head tilts", () -> "" + part(bot, "neutral").getRotation());
        check(moves(700, () -> mouth(bot)) == 0 && part(bot, "neutral").getAlpha() == 1f, "and his mouth is shut");
        done();
    }

    @Test public void putWhereNobodySeesHim() throws Exception {
        FrameLayout box = ui(() -> {
            FrameLayout f = new FrameLayout(lobby);
            f.setVisibility(View.GONE);
            ((ViewGroup) lobby.findViewById(android.R.id.content)).addView(f, new FrameLayout.LayoutParams(300, 300));
            return f;
        });
        JoybotView bot = ui(() -> {
            JoybotView b = new JoybotView(lobby);
            box.addView(b, new FrameLayout.LayoutParams(240, 300));
            return b;
        });
        rests(bot, "in a box that is not shown");
        ui(() -> { box.setVisibility(View.VISIBLE); return null; });
        movesWithinASecond("shown, he floats", () -> "" + part(bot, "neutral").getTranslationY());
        done();
    }

    @Test public void aNudgeWaitsForHim() throws Exception {
        JoybotView bot = bot();
        float dp = app.getResources().getDisplayMetrics().density;
        ui(() -> {
            Method m = Class.forName("com.fadcam.ui.lobby.JoybotRoam").getDeclaredMethod("glide", JoybotView.class, float.class, float.class);
            m.setAccessible(true);
            return m.invoke(null, bot, 600f * dp, 0f);
        });
        check(until(3000, () -> bot.getTranslationX() > 5f), "a nudge moves him: " + bot.getTranslationX());
        away();
        Emu.sleep(1000);
        float at = bot.getTranslationX();
        check(at > 5f, "he is out on the floor when the app goes away: " + at);
        Emu.sleep(16_000);                                                     // longer than his longest way home
        check(bot.getTranslationX() == at, "he waits there: " + at + ", then " + bot.getTranslationX());
        java.util.List<?> held = (java.util.List<?>) get(bot, "held");
        Object walk = ui(() -> held.size() == 1 ? held.get(0) : null);
        check(walk != null, "his walk is what waits (" + held.size() + " waiting)");
        if (walk == null) { done(); return; }
        Object way = get(walk, "away");
        int turn = ((Number) get(walk, "turn")).intValue();
        back(bot);
        movesWithinASecond("his walk goes on", () -> now(walk, "last"));
        // His way home is up to 12 s of steps of at most 50 ms each: an emulator that draws slowly needs longer. So the frames
        // are counted, and who has him is told: a walk that stopped, or another mover that took him, is not a slow one.
        int[] frames = new int[1];
        String[] was = {now(walk, "last")};
        long t = SystemClock.uptimeMillis();
        boolean home = until(60_000, () -> {
            String l = now(walk, "last");
            if (!l.equals(was[0])) { frames[0]++; was[0] = l; }
            return bot.getTranslationX() == 0f && bot.getRotation() == 0f;
        });
        String how = bot.getTranslationX() + ", " + now(way, "phase") + ", " + frames[0] + " frames seen in " + (SystemClock.uptimeMillis() - t) + " ms, "
                + (now(bot, "flight").equals("" + turn) ? "still his own walk" : "taken over by another mover");
        check(home && now(way, "phase").equals("DONE"), "and goes home once he is seen: " + how);
        done();
    }

    @Test public void theLobbysLineRests() throws Exception {
        LobbyFragment f = ui(() -> find(lobby.getSupportFragmentManager()));
        Assert.assertNotNull("the lobby's own part of the screen", f);
        Handler h = (Handler) get(f, "ui");
        Runnable tick = (Runnable) get(f, "statTick");
        check(until(5000, () -> h.hasCallbacks(tick)), "in front, the storage line goes on to the next");
        away();
        Emu.sleep(1000);
        int asked = 0;
        for (int i = 0; i < 40; i++) { if (h.hasCallbacks(tick)) asked++; Emu.sleep(100); }
        check(asked == 0, "away, it is not asked for (" + asked + " of 40 looks)");
        front();
        Emu.resumed(MainActivity.class, 20_000);
        check(until(5000, () -> h.hasCallbacks(tick)), "in front again, it goes on");
        done();
    }

    /** The glow on a room's own Joybot button (Studio, Avatar, TextLab, VisLab): a plain picture, lit by JoybotPulse. */
    @Test public void aRoomsBadgeRests() throws Exception {
        ImageView badge = ui(() -> {
            ImageView v = new ImageView(lobby);
            v.setImageResource(R.drawable.joybot_neutral);
            ((ViewGroup) lobby.findViewById(android.R.id.content)).addView(v, new FrameLayout.LayoutParams(150, 150));
            JoybotPulse.breathe(v, true);
            return v;
        });
        check(until(2000, () -> glows(badge)), "seen, the badge glows");
        away();
        Emu.sleep(1000);
        check(!glows(badge), "away, its glow rests");
        ui(() -> { JoybotPulse.breathe(badge, false); JoybotPulse.warn(badge, true); return null; });
        check(!glows(badge), "a warning that comes while away waits");
        back(badge);
        check(until(1000, () -> glows(badge)), "seen again, it glows within a second");
        ui(() -> { badge.setVisibility(View.GONE); return null; });
        check(until(1000, () -> !glows(badge)), "put out of sight in the room, it rests");
        ui(() -> { badge.setVisibility(View.VISIBLE); return null; });
        check(until(1000, () -> glows(badge)), "and glows again");
        done();
    }

    /** The owner's rule: seen, he is never still, also with the phone's animations off. */
    @Test public void seenHeAlwaysMoves() throws Exception {
        animations(false);
        JoybotView bot = bot();
        JoybotFilm film = ui(() -> {
            Bitmap sheet = Bitmap.createBitmap(4 * 60, 80, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(sheet);
            for (int i = 0; i < 4; i++) { c.save(); c.clipRect(i * 60, 0, i * 60 + 60, 80); c.drawColor(0xFF000000 | 0x40 * i << 8 | 0xFF); c.restore(); }
            JoybotFilm f = new JoybotFilm(sheet, 4, 1, 4, 8f, true).asActor(new RectF(0f, 0f, 1f, 1f));
            bot.setFilm(f);
            return f;
        });
        Emu.sleep(800);
        check(moves(1000, () -> "" + film.shownFrame()) > 1, "seen, he moves with animations off");
        away();
        Emu.sleep(1000);
        check(moves(1000, () -> "" + film.shownFrame()) == 0, "away, no picture of him is drawn");
        back(bot);
        movesWithinASecond("he moves again with animations off", () -> "" + film.shownFrame());
        done();
    }

    // ── what they share ──

    private void done() { Assert.assertEquals(log.toString(), 0, fails); }

    /** One more Joybot, on top of the lobby: nothing in the lobby changes his mood. */
    private JoybotView bot() throws Exception {
        return ui(() -> {
            JoybotView b = new JoybotView(lobby);
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(240, 300);
            at.topMargin = 600;
            at.leftMargin = 60;
            ((ViewGroup) lobby.findViewById(android.R.id.content)).addView(b, at);
            return b;
        });
    }

    /** One second after he went out of sight: no animator of his runs, and in the next second no part of him moves. */
    private void rests(JoybotView bot, String who) throws Exception {
        Emu.sleep(1000);
        String still = running(bot);
        long cpu = ui(SystemClock::currentThreadTimeMillis);
        int moved = moves(3000, () -> all(bot));
        Log.i(Emu.TAG, who + ": the main thread worked " + (ui(SystemClock::currentThreadTimeMillis) - cpu) + " ms in 3 s");
        check(still.isEmpty(), who + ", nothing of his runs after a second (running:" + still + ")");
        check(moved == 0, who + ", no part of him moves (" + moved + " moves in 3 s)");
    }

    private void movesWithinASecond(String what, Supplier<String> look) {
        long t = SystemClock.uptimeMillis();
        String first = look.get();
        boolean yes = false;
        while (!yes && SystemClock.uptimeMillis() - t < 1000) { SystemClock.sleep(8); yes = !look.get().equals(first); }
        check(yes, what + " within a second (" + (SystemClock.uptimeMillis() - t) + " ms)");
    }

    /** How often what is looked at changed in {@code ms}. */
    private static int moves(long ms, Supplier<String> look) {
        int n = 0;
        String was = look.get();
        for (long end = SystemClock.uptimeMillis() + ms; SystemClock.uptimeMillis() < end; SystemClock.sleep(8)) {
            String now = look.get();
            if (!now.equals(was)) n++;
            was = now;
        }
        return n;
    }

    private static String all(JoybotView bot) {
        StringBuilder b = new StringBuilder();
        for (String s : new String[]{"neutral", "smile"}) {
            View v = part(bot, s);
            b.append(v.getAlpha()).append(' ').append(v.getRotation()).append(' ').append(v.getTranslationX()).append(' ').append(v.getTranslationY()).append(' ');
        }
        try { return b.append(num(bot, "glowLevel")).toString(); } catch (Exception e) { throw new AssertionError(e); }
    }

    private static String mouth(JoybotView bot) { return part(bot, "neutral").getAlpha() + " " + part(bot, "smile").getAlpha(); }

    private static View part(JoybotView bot, String name) {
        try { return (View) get(bot, name); } catch (Exception e) { throw new AssertionError(e); }
    }

    /** The names of his animators that run now, each after a space. */
    private static String running(JoybotView bot) throws Exception {
        return ui(() -> {
            StringBuilder b = new StringBuilder();
            for (Field f : JoybotView.class.getDeclaredFields()) {
                if (!Animator.class.isAssignableFrom(f.getType())) continue;
                f.setAccessible(true);
                Animator a = (Animator) f.get(bot);
                if (a != null && a.isRunning()) b.append(' ').append(f.getName());
            }
            return b.toString();
        });
    }

    private static String now(Object of, String name) {
        try { return "" + get(of, name); } catch (Exception e) { throw new AssertionError(e); }
    }

    private static boolean runs(JoybotView bot, String animator) {
        try { return running(bot).contains(animator); } catch (Exception e) { throw new AssertionError(e); }
    }

    private static boolean glows(View badge) {
        try {
            return ui(() -> {
                Object breath = ((Map<?, ?>) field(JoybotPulse.class, "BREATHS").get(null)).get(badge);
                Animator a = breath == null ? null : (Animator) get(breath, "anim");
                return a != null && a.isRunning();
            });
        } catch (Exception e) { throw new AssertionError(e); }
    }

    private static LobbyFragment find(FragmentManager m) {
        for (Fragment f : m.getFragments()) {
            if (f instanceof LobbyFragment) return (LobbyFragment) f;
            LobbyFragment in = f.isAdded() ? find(f.getChildFragmentManager()) : null;
            if (in != null) return in;
        }
        return null;
    }

    /** The phone's Home button; back only once Android has stopped the screen. */
    private void away() {
        Emu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        Stage[] s = new Stage[1];
        boolean stopped = until(20_000, () -> {
            Emu.ins().runOnMainSync(() -> s[0] = ActivityLifecycleMonitorRegistry.getInstance().getLifecycleStageOf(lobby));
            return s[0] == Stage.STOPPED;
        });
        check(stopped, "the app is in the background (" + s[0] + ")");
    }

    /** In front again, up to the moment {@code v} can be seen. */
    private void back(View v) {
        front();
        long end = SystemClock.uptimeMillis() + 20_000;
        while (!(v.isShown() && v.getWindowVisibility() == View.VISIBLE) && SystemClock.uptimeMillis() < end) SystemClock.sleep(5);
        check(v.isAttachedToWindow() && v.getWindowVisibility() == View.VISIBLE, "the same screen is back in front");
    }

    private void front() {
        app.startActivity(new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    private static void animations(boolean on) {
        Emu.shell("settings put global animator_duration_scale " + (on ? 1 : 0));
        Emu.sleep(1000);                                                       // (Android tells the app a moment later)
    }

    private static void picker(boolean on) {
        for (String p : new String[]{"com.google.android.documentsui", "com.android.documentsui"}) {
            Emu.shell("pm " + (on ? "enable" : "disable-user") + " --user 0 " + p);
        }
        Emu.sleep(1000);
    }
}
