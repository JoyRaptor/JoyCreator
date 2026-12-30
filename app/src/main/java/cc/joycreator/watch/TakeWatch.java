package cc.joycreator.watch;

import android.content.Context;
import android.media.Image;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.SharedPreferencesManager;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;

/**
 * Our own watching for a take that waits for movement, in one piece for whatever records: pictures go in, "start" and "stop" come
 * out. It never opens a camera or a microphone and never starts or stops anything itself; the recorder does, when told.
 *
 * <p>It stands beside the old watching (com.fadcam.motion), which stays the one in use until ours has been compared on a real
 * phone: {@link #chosen} says which. How a recorder is joined to it: tasks/specs/DETECT_MOTION_HOOK.md.</p>
 *
 * <p>One thread calls {@link #look}; {@link #warmUp} may be called from another.</p>
 */
public final class TakeWatch implements AutoCloseable {
    /** Which watching a take uses when the person has not chosen. The one constant to change when ours becomes the usual one. */
    public static final boolean OURS_BY_DEFAULT = false;
    public static final String KEY = "detect_watch_ours";
    /**
     * "Keep filming while a person is in view": somebody who came in and sits still is filmed on, see {@link Watcher}. As it
     * comes: yes. Switched off, a take ends the set time after the last movement, whoever is still there.
     */
    public static final boolean PERSON_KEEPS_BY_DEFAULT = true;
    public static final String KEY_PERSON_KEEPS = "detect_watch_person_keeps";

    /** What one look found, for the recorder and for whatever shows it. */
    public static final class Seen {
        /** What the recorder is to do now. */
        @NonNull public final StartStop.Say say;
        @NonNull public final StartStop.Stage stage;
        /** How much moves, 0 to 1, smoothed: the number that is held against {@link Watcher#start} and {@link Watcher#hold}. */
        public final float level;
        @NonNull public final Movement.Look moves;
        /** Who and what was recognised; empty where this device cannot tell. */
        @NonNull public final List<Thing> things;
        /** The picture itself, for a snapshot; null when only brightness was given. */
        @Nullable public final CameraPicture picture;

        Seen(StartStop.Say say, StartStop.Stage stage, float level, Movement.Look moves, List<Thing> things, CameraPicture picture) {
            this.say = say;
            this.stage = stage;
            this.level = level;
            this.moves = moves;
            this.things = things;
            this.picture = picture;
        }
    }

    private final Context app;
    private final Movement movement = new Movement();
    private final Watcher watcher = new Watcher();
    private volatile Names names;
    private volatile boolean closed;

    public TakeWatch(@NonNull Context c) {
        app = c.getApplicationContext();
    }

    /** Whether takes on this device use our watching. */
    public static boolean chosen(@NonNull Context c) {
        return SharedPreferencesManager.getInstance(c).sharedPreferences.getBoolean(KEY, OURS_BY_DEFAULT);
    }

    public static void choose(@NonNull Context c, boolean ours) {
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putBoolean(KEY, ours).apply();
    }

    /** Whether a person in view keeps a running take going on this device. */
    public static boolean personKeeps(@NonNull Context c) {
        return SharedPreferencesManager.getInstance(c).sharedPreferences.getBoolean(KEY_PERSON_KEEPS, PERSON_KEEPS_BY_DEFAULT);
    }

    /** Takes that run notice it at their next look. */
    public static void personKeeps(@NonNull Context c, boolean keeps) {
        SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putBoolean(KEY_PERSON_KEEPS, keeps).apply();
    }

    /**
     * Loads what tells people and things apart. It takes a moment, so not on the thread that looks; until it is done, and on a
     * device where it does not work, movement alone is watched.
     */
    public void warmUp() {
        if (names != null || closed) return;
        Names made = new Names(app);
        synchronized (this) {
            if (names == null && !closed && made.works()) {
                names = made;
                return;
            }
        }
        made.close();
    }

    /** This device tells people and things apart, and that is loaded. */
    public boolean tellsApart() {
        return names != null;
    }

    /**
     * One picture from the camera. The picture is copied; the caller closes its {@code Image} as before.
     *
     * @param nowMs  a clock that only goes forward (elapsedRealtime)
     * @param easily how easily a take begins, 0 to 100
     * @param lastMs movement has to last this long
     * @param tailMs the take goes on this long after everything stands still
     */
    @NonNull public Seen look(@NonNull Image image, long nowMs, int easily, int lastMs, int tailMs) {
        Image.Plane light = image.getPlanes()[0];
        Movement.Look moves = movement.look(light.getBuffer(), image.getWidth(), image.getHeight(), light.getRowStride(), light.getPixelStride(), nowMs);
        CameraPicture picture = CameraPicture.of(image);
        Names n = names;
        List<Thing> things = n != null && picture != null ? n.in(picture) : Collections.<Thing>emptyList();
        return decide(moves, things, picture, nowMs, easily, lastMs, tailMs);
    }

    /** The same from bare brightness, for a recorder that has no camera {@code Image}; people and things are not told apart. */
    @NonNull public Seen look(@NonNull ByteBuffer luma, int width, int height, int rowStride, int pixelStride, long nowMs, int easily, int lastMs, int tailMs) {
        return decide(movement.look(luma, width, height, rowStride, pixelStride, nowMs), Collections.<Thing>emptyList(), null, nowMs, easily, lastMs, tailMs);
    }

    private Seen decide(Movement.Look moves, List<Thing> things, CameraPicture picture, long nowMs, int easily, int lastMs, int tailMs) {
        watcher.keepWhilePerson(personKeeps(app));
        StartStop.Say say = watcher.look(moves, things, nowMs, easily, lastMs, tailMs);
        return new Seen(say, watcher.stage(), watcher.level(), moves, things, picture);
    }

    /** Another place or another take: what was learned of the room is forgotten, and it waits again. */
    public void forget() {
        movement.forget();
        watcher.forget();
    }

    @Override public void close() {
        Names n;
        synchronized (this) {
            closed = true;
            n = names;
            names = null;
        }
        if (n != null) n.close();
    }
}
