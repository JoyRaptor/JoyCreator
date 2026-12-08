package com.fadcam.ui.lobby;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Joybot asleep where the camera preview rests (FREE-1, owner 12-08).
 *
 * <p>FadCam put its own mascot there: asleep with "zzz" letters under a moon, and a tap woke it and opened the camera.
 * Owner: "We have the Joybot ... he has a sleeping animation, and tapping him can wake him up too ... completely replace
 * all of the FadCam mascots with our own." So the old mascot's pictures, moon, sun and letters are hidden, and the real,
 * animated Joybot sits there instead: asleep (his own sleeping act and his "zzz…"), and when the camera opens he wakes
 * with a start ("oopsies!") just before the picture irises open. The screens keep their own timing; a hold on him is
 * passed to the preview card (which turns the camera on, as before), and a tap on him is his own, as in the lobby.</p>
 *
 * <p>Used by the Capture screen ({@code HomeFragment}) and the fullscreen preview ({@code FullscreenPreviewActivity}):
 * each one's {@code apply…AvatarState(enabled, animate)} hands its call here instead of to the old pictures.</p>
 */
public final class CameraJoybot {

    /** His size where the old 120 dp mascot sat: a little bigger, he is a full character, not a badge. */
    public static final int SIZE_DP = 150;

    /** How long the screen lets him wake ("oopsies!") before the camera opens over him; the old mascot had 480 ms. */
    public static final long WAKE_MS = 850L;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final JoybotView bot;
    /** The last state asked for, played once his director is ready: true = awake. */
    private boolean wantAwake = false;
    private boolean ready = false;

    private CameraJoybot(@NonNull JoybotView bot) {
        this.bot = bot;
    }

    /**
     * Put Joybot where {@code oldMascot} is, and hide every view of the old mascot (its picture, its eye overlay, its
     * letters, its moon and sun). Returns null if the old mascot has no parent to sit in (nothing changes then).
     */
    @Nullable
    public static CameraJoybot replace(@Nullable View oldMascot, @Nullable View... oldParts) {
        if (oldMascot == null || !(oldMascot.getParent() instanceof ViewGroup)) return null;
        ViewGroup seat = (ViewGroup) oldMascot.getParent();
        Context c = seat.getContext();
        hide(oldMascot);
        if (oldParts != null) for (View v : oldParts) hide(v);

        JoybotView bot = new JoybotView(c);
        // A tap on him is his own (asleep: he wakes with a start; awake: one of his tricks), as in the lobby. A hold
        // still belongs to the preview area around him: it wakes the camera, as it always did.
        bot.setOnClickListener(v -> JoybotDirector.tapped(bot));
        bot.setOnLongClickListener(v -> holdAround(v));
        bot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int px = Math.round(SIZE_DP * c.getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(px, px, Gravity.CENTER);
        seat.addView(bot, lp);
        // His acts reach past his box (a startled jump, his rings, a word over his head): neither his seat nor the
        // preview area around it may cut him off. The preview card's own rounded edge still bounds him.
        unclip(seat);
        if (seat.getParent() instanceof ViewGroup) unclip((ViewGroup) seat.getParent());
        CameraJoybot cj = new CameraJoybot(bot);
        cj.dress();
        return cj;
    }

    private static void unclip(@NonNull ViewGroup g) {
        g.setClipChildren(false);
        g.setClipToPadding(false);
    }

    /** Hand a hold on him to the nearest view around him that takes holds (the preview card). */
    private static boolean holdAround(@NonNull View bot) {
        for (android.view.ViewParent p = bot.getParent(); p instanceof View; p = p.getParent()) {
            View v = (View) p;
            if (v.isLongClickable()) return v.performLongClick();
        }
        return false;
    }

    /** The old mascot's view stays in the layout (other code still holds it) but never shows again. */
    private static void hide(@Nullable View v) {
        if (v == null) return;
        v.animate().cancel();
        v.setVisibility(View.GONE);
        v.setAlpha(0f);
    }

    /** His animations open off the main thread; until then the screen shows nothing in his place (never a still). */
    private void dress() {
        final Context app = bot.getContext().getApplicationContext();
        IO.execute(() -> {
            final JoybotActs acts = JoybotActs.get(app);
            MAIN.post(() -> {
                if (acts == null) return;
                bot.setDirector(new JoybotDirector(bot, acts));
                JoybotDirector.noteRoom(bot, "camera");
                bot.markArrived();                       // his calm thruster rings on the seat
                ready = true;
                show(wantAwake, false);
            });
        });
    }

    @NonNull public JoybotView view() { return bot; }

    /**
     * Let every touch go past him to the screen underneath: for a screen that reads holds and taps itself over its
     * whole area (the fullscreen preview), where a tap of his own would swallow them. Returns this.
     */
    @NonNull
    public CameraJoybot passTouches() {
        bot.setOnClickListener(null);
        bot.setOnLongClickListener(null);
        bot.setClickable(false);
        bot.setLongClickable(false);
        return this;
    }

    /**
     * Awake ({@code awake}) or asleep. {@code animate}: the screen is changing now (the camera opening or closing), so he
     * acts it out (a start and "oopsies!" on waking, "zzz…" as he nods off); otherwise he just is that way.
     */
    public void show(boolean awake, boolean animate) {
        wantAwake = awake;
        if (!ready) return;
        boolean asleep = JoybotDirector.asleep(bot);
        if (awake) {
            if (!asleep) return;
            if (animate) JoybotDirector.tapped(bot);     // wakes with a start and a word
            else JoybotDirector.moment(bot, "wake");
        } else {
            if (asleep) return;
            JoybotDirector.trick(bot, "sleep");          // his sleeping act and "zzz…"
        }
    }
}
