package cc.joycreator.foldergone;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.foldergone.android.GoneHome;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.PresetMirror;
import com.fadcam.joyfolder.studio.StudioMirror;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.faditor.StudioDialog;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * {@link GonePass} on the phone: drawings, projects and presets. It looks when the app comes to the front, whatever screen that is,
 * and at a lobby visit. What it found is told in the lobby only: no message and no question come over a drawing or a film.
 */
public final class GoneLook {

    private static final String TAG = "GoneLook";

    private GoneLook() {}

    /** One for the whole run of the app: it remembers since when the folder has been still. */
    private static GonePass pass;

    private static synchronized GonePass pass(Context app) {
        if (pass == null) {
            List<Shelf> shelves = new ArrayList<>();
            Shelf drawings = cc.joycreator.joybrush.android.library.DrawingLibrary.goneShelf(app);
            if (drawings != null) shelves.add(drawings);
            shelves.add(StudioMirror.goneShelf(app, () -> com.fadcam.ui.faditor.export.ExportService.isRunning(app)));
            shelves.add(new PresetShelf(PresetMirror.store(app)));
            GonePass made = new GonePass(GoneHome.notes(app), shelves.toArray(new Shelf[0]));
            if (drawings == null) return made;   // the phone's storage is not ready: asked again at the next look
            pass = made;
        }
        return pass;
    }

    // ── when ─────────────────────────────────────────────────────────────

    private static final Looks LOOKS = new Looks();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Context app;
    private static final Runnable WHEN_DUE = () -> {
        if (LOOKS.isDue(SystemClock.elapsedRealtime())) JoyFolderHome.io().execute(() -> run(app));
    };

    /** At the start of the app, before anything writes into the folder: what was deleted before there were notes ({@link Mirrored#first}). */
    public static void onAppStart(@NonNull Context context) {
        Context c = context.getApplicationContext();
        if (!JoyFolderHome.isChosen(c)) return;
        JoyFolderHome.io().execute(() -> {
            try {
                JoyFolder jf = JoyFolderHome.open(c);
                if (jf != null) pass(c).first(jf);
            } catch (Exception e) {
                FLog.w(TAG, "what was gone before was not looked at", e);
            }
        });
    }

    /** The app has come to the front. Main thread. */
    public static void onFront(@NonNull Context context) {
        app = context.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return;
        next(LOOKS.front(SystemClock.elapsedRealtime()));
    }

    /** The app has gone behind. Main thread. */
    public static void onBehind() {
        LOOKS.behind();
        MAIN.removeCallbacks(WHEN_DUE);
    }

    private static void next(long in) {
        MAIN.removeCallbacks(WHEN_DUE);
        if (in >= 0) MAIN.postDelayed(WHEN_DUE, in + 50);
    }

    /** One look, and who is to hear of it. Folder thread. */
    public static void run(@NonNull Context context) {
        GonePass.Outcome o = null;
        try {
            o = look(context);
        } catch (Exception e) {
            FLog.w(TAG, "what is gone from the folder was not looked at", e);
        }
        GonePass.Outcome found = o;
        MAIN.post(() -> {
            next(LOOKS.looked(found == null ? -1 : found.again, SystemClock.elapsedRealtime()));
            if (found != null) tellLobby(found);
        });
    }

    // ── who hears of it ──────────────────────────────────────────────────

    private static Consumer<GonePass.Outcome> lobby;
    /** What the last looks found while no lobby was there to hear it. */
    private static GonePass.Outcome untold;

    /** The lobby is on the screen (null: it no longer is), and hears what was found meanwhile. Main thread. */
    public static void watch(@Nullable Consumer<GonePass.Outcome> hears) {
        lobby = hears;
        GonePass.Outcome o = untold;
        if (hears == null || o == null) return;
        untold = null;
        hears.accept(o);
    }

    private static void tellLobby(GonePass.Outcome o) {
        if (lobby != null) {
            lobby.accept(o);
            return;
        }
        if (untold != null) o.trashed += untold.trashed;
        untold = o.trashed > 0 || o.askItems > 0 ? o : null;
    }

    /**
     * Folder thread, after the looks for news. Null when the folder can't be reached, and while the question is on the screen:
     * its answer is for what it shows, so nothing may join it meanwhile.
     */
    @Nullable private static GonePass.Outcome look(@NonNull Context context) {
        Activity asking = showingOn.get();
        if (asking != null && !asking.isDestroyed()) return null;
        Context app = context.getApplicationContext();
        JoyFolder jf = JoyFolderHome.open(app);
        if (jf == null) {
            pass(app).away();
            return null;
        }
        PresetMirror.meet(app, jf);
        GonePass.Outcome o = pass(app).look(jf, SystemClock.elapsedRealtime(), System.currentTimeMillis());
        tell("look", o);
        return o;
    }

    private static void tell(String what, GonePass.Outcome o) {
        if (o.trashed + o.written + o.moved + o.failed + o.askItems > 0) {
            FLog.i(TAG, what + ": gone from the folder and in the Trash " + o.trashed + ", written again " + o.written + ", moved " + o.moved
                    + ", not possible now " + o.failed + ", to be asked " + o.askItems);
        }
    }

    /** The screen the question is on; a screen that was turned or closed took its question with it. Set on the main thread. */
    private static volatile WeakReference<Activity> showingOn = new WeakReference<>(null);

    /**
     * More than a handful is gone: the person says what becomes of it. It can't be waved away, and is asked again after a
     * restart until it is answered. {@code done} runs on the main thread, with null when the folder could not be reached.
     */
    public static void ask(@NonNull Activity a, @NonNull GonePass.Outcome o, @NonNull Consumer<GonePass.Outcome> done) {
        if (showingOn.get() == a || o.askItems == 0 || a.isFinishing() || a.isDestroyed()) return;
        showingOn = new WeakReference<>(a);
        StudioDialog.builder(a).kind(DialogKind.FORK)
                .setTitle(R.string.folder_gone_title)
                .setMessage(a.getResources().getQuantityString(R.plurals.folder_gone_items, o.askItems, o.askItems) + " "
                        + a.getResources().getQuantityString(R.plurals.folder_gone_files, o.askFiles, o.askFiles) + "\n\n"
                        + a.getString(R.string.folder_gone_still_here))
                .setPositiveButton(R.string.folder_gone_to_trash, (d, w) -> answer(a, true, done))
                .setNegativeButton(R.string.folder_gone_put_back, (d, w) -> answer(a, false, done))
                .setOnDismissListener(d -> { if (showingOn.get() == a) showingOn = new WeakReference<>(null); })
                .setCancelable(false)
                .show();
    }

    private static void answer(Activity a, boolean toTrash, Consumer<GonePass.Outcome> done) {
        Context app = a.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            JoyFolder jf = JoyFolderHome.open(app);
            GonePass.Outcome o = jf == null ? null : pass(app).answer(jf, toTrash, System.currentTimeMillis());
            if (o != null) tell("answer", o);
            MAIN.post(() -> {
                next(LOOKS.looked(GonePass.STILL_MS, SystemClock.elapsedRealtime()));   // no look ran while it was asked
                done.accept(o);
            });
        });
    }
}
