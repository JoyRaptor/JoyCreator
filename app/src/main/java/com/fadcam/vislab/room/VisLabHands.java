package com.fadcam.vislab.room;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.roomsend.RoomSend;
import com.fadcam.vislab.audio.MicSource;

import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Joybot's hands on what MusicScape plays (R-MS2): pause, play, the demo song, the microphone, and the song to send along. */
public final class VisLabHands {
    private VisLabHands() { }

    /** Why it can't be done, in words for the person. */
    public static final class Cannot extends Exception {
        Cannot(String why) { super(why); }
    }

    public enum Play { PLAY, PAUSE, DEMO_SONG, MICROPHONE }

    /** Does it; what he says about it. The microphone needs Android's permission, which only the person gives. */
    @WorkerThread
    @NonNull
    public static String play(@NonNull Context app, @NonNull Play what) throws Exception {
        VisLabSession s = VisLabSession.get(app);
        VisLabActivity.Heard was = onRoom(s, VisLabActivity::heard), to;
        String said, noun;
        switch (what) {
            case PAUSE:
                to = new VisLabActivity.Heard(was.kind, was.song, true);
                said = "Paused.";
                noun = "pause";
                break;
            case DEMO_SONG:
                to = new VisLabActivity.Heard(VisLabActivity.DEMO_SONG, was.song, false);
                said = "The demo song plays.";
                noun = "demo song";
                break;
            case MICROPHONE:
                if (!MicSource.hasPermission(app)) throw new Cannot("Android hasn't let Joy Creator use the microphone yet, and only you can: tap the microphone at the bottom of MusicScape.");
                to = new VisLabActivity.Heard(VisLabActivity.MICROPHONE, was.song, false);
                said = "MusicScape listens to the microphone while it is on the screen.";
                noun = "microphone";
                break;
            default:
                to = new VisLabActivity.Heard(was.kind, was.song, false);
                said = "It plays.";
                noun = "play";
        }
        if (to.toString().equals(was.toString())) throw new Cannot(what == Play.PAUSE ? "It is paused already." : "That plays already.");
        onRoom(s, r -> {
            r.hear(to);
            return null;
        });
        if (!onRoom(s, VisLabActivity::heard).toString().equals(to.toString())) throw new Cannot("MusicScape couldn't play that.");
        AppUndo.did(noun, () -> onRoom(s, VisLabActivity::heard).toString(), () -> {
            onRoom(s, r -> {
                r.hear(was);
                return null;
            });
            return "MusicScape is as it was.";
        });
        return said;
    }

    /** The song in the room; with the room closed, the demo song. */
    @WorkerThread
    @NonNull
    public static RoomSend.Song song(@NonNull Context app) {
        try {
            return onRoom(VisLabSession.get(app), VisLabActivity::song);
        } catch (Exception e) {
            return new RoomSend.Song(null, "vislab/demo/vislab_demo.m4a", app.getString(R.string.room_send_demo_song));
        }
    }

    private interface Ask<T> { @Nullable T of(@NonNull VisLabActivity r) throws Exception; }

    private static <T> T onRoom(@NonNull VisLabSession s, @NonNull Ask<T> ask) throws Exception {
        Callable<T> c = () -> {
            VisLabActivity r = s.roomNow();
            if (r == null || r.isFinishing()) throw new Cannot("MusicScape isn't open (open_room vislab opens it).");
            return ask.of(r);
        };
        if (Looper.myLooper() == Looper.getMainLooper()) return c.call();
        FutureTask<T> t = new FutureTask<>(c);
        new Handler(Looper.getMainLooper()).post(t);
        try {
            return t.get(8, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof Exception) throw (Exception) e.getCause();
            throw e;
        }
    }
}
