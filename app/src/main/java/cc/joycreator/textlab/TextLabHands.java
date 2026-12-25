package cc.joycreator.textlab;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;

import org.json.JSONObject;

import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Joybot's hands in TitleScreen for what is not a step of the look itself (R-TS1, R-TS2): the look's file (its name, whether it is
 * there at all), the light, the arrival played, and a picture or film made of it. The look's own changes are in {@link TextLabRoom}.
 */
public final class TextLabHands {
    private TextLabHands() { }

    private static <T> T inFolder(Callable<T> job) throws Exception { return JoyFolderHome.io().submit(job).get(); }

    // ── the look's file ──

    /** The person's own look on screen. */
    @WorkerThread
    @NonNull
    public static TextLookShelf.Item mine(boolean toRemove) throws TextLabRoom.Refused {
        Object[] on = TextLabRoom.onUi(null, null, r -> new Object[]{r.editing(), r.titleLook(), r.unsaved()});
        TextLookShelf.Item it = (TextLookShelf.Item) on[0];
        if ((Boolean) on[1]) throw new TextLabRoom.Refused("The look on screen belongs to a Studio title: that is changed in Studio.");
        if (it == null || it.from != TextLookShelf.From.MINE) throw new TextLabRoom.Refused("Only your own looks have a file of their own. Save this one first (textlab_save), then it can be renamed or deleted.");
        if (toRemove && (Boolean) on[2]) throw new TextLabRoom.Refused("There are changes on screen that aren't saved. Ask them to save them or take them back first.");
        return it;
    }

    @WorkerThread
    @NonNull
    public static String rename(@NonNull Context app, @NonNull String name) throws Exception {
        TextLookShelf.Item it = mine(false);
        TlLookFiles.Done d = inFolder(() -> TlLookFiles.rename(app, it, name));
        if (!d.ok() || d.rel == null) throw new TextLabRoom.Refused(d.problem == null ? "It couldn't be renamed." : d.problem);
        TextLabRoom.onUi(null, null, r -> {
            r.renamed(it, d.rel, name);
            return null;
        });
        AppUndo.did("new name for “" + it.name + "”", () -> there(app, d.rel) ? "there" : "gone", () -> {
            TlLookFiles.Done b = inFolder(() -> TlLookFiles.renamePath(app, d.rel, it.name));
            if (!b.ok() || b.rel == null) throw new TextLabRoom.Refused(b.problem == null ? "It couldn't be renamed back." : b.problem);
            onRoom(r -> {
                TextLookShelf.Item now = r.editing();
                if (now != null && d.rel.equals(now.path)) r.renamed(now, b.rel, it.name);
                else r.loadFolder(null, false);
            });
            return "It is called “" + it.name + "” again.";
        });
        return "It is called “" + name + "” now.";
    }

    private static boolean there(Context app, String rel) throws Exception {
        return inFolder(() -> {
            JoyFolder jf = JoyFolderHome.open(app);
            return jf != null && jf.fs.stat(rel) != null;
        });
    }

    /** Its file has gone to Trash: the room shows the built-in it stood for, or the first look. */
    public static void gone(@NonNull TextLookShelf.Item it) { onRoom(r -> r.afterRemoved(it)); }

    /** Its file is back: the room shows it again, unless something unsaved is on the screen. */
    public static void back(@NonNull TextLookShelf.Item it) { onRoom(r -> r.loadFolder(r.unsaved() ? null : it.path, false)); }

    private interface Job { void on(TextLabActivity r); }

    /** Nothing when the room is closed. */
    private static void onRoom(Job j) {
        new Handler(Looper.getMainLooper()).post(() -> {
            TextLabActivity r = TextLabActivity.current();
            if (r != null && !r.isFinishing()) j.on(r);
        });
    }

    // ── the light and the arrival ──

    /** live (follows the phone), still at x, y (-1 to 1) or sway. */
    @WorkerThread
    @NonNull
    public static String light(@NonNull String mode, @Nullable Double x, @Nullable Double y) throws TextLabRoom.Refused {
        String was = TextLabRoom.onUi(null, null, TextLabActivity::light);
        String[] w = was.split(" ");
        double tx = x == null ? Double.parseDouble(w[1]) : x, ty = y == null ? Double.parseDouble(w[2]) : y;
        String now = TextLabRoom.onUi(null, null, r -> {
            r.light(mode, (float) tx, (float) ty);
            return r.light();
        });
        if (!now.startsWith(mode)) throw new TextLabRoom.Refused("This phone has no motion sensor for the light to follow, so it stands still.");
        if (now.equals(was)) throw new TextLabRoom.Refused("The light is that way already.");
        AppUndo.did("light", () -> TextLabRoom.onUi(null, null, TextLabActivity::light), () -> {
            TextLabRoom.onUi(null, null, r -> {
                r.light(w[0], Float.parseFloat(w[1]), Float.parseFloat(w[2]));
                return null;
            });
            return "The light is as it was.";
        });
        return mode.equals("live") ? "The light follows the phone as it is tilted." : mode.equals(TitleLook.SWAY) ? "The light sways by itself." : "The light stands still.";
    }

    /** The burn, growth or break from the start; or held at a moment (0 to 1). It changes nothing of the look. */
    @WorkerThread
    @NonNull
    public static String arrival(@Nullable Double at) throws TextLabRoom.Refused {
        String what = TextLabRoom.onUi(null, null, r -> {
            String[] p = TlParts.progress(r.look());
            if (p == null) return null;
            if (at == null) r.playProgress();
            else r.holdProgress(at);
            return p[2];
        });
        if (what == null) throw new TextLabRoom.Refused("This look has nothing that arrives: a look with Burn, Vine, Sand or Shatter does (piece … on).");
        return at == null ? what + ": it plays from the start." : String.format(Locale.US, "%s: held at %d %%.", what, Math.round(at * 100));
    }

    // ── a picture or film of it ──

    /** Where it was put (its path in the folder, or words when there is no folder). */
    @WorkerThread
    @NonNull
    public static String make(@NonNull Context app, @NonNull JSONObject look, @NonNull String words, @NonNull LookExport.Kind kind,
                              int shape, int size, boolean clear, double seconds) throws Exception {
        int[] d = LookExportDialog.dims(kind == LookExport.Kind.VIDEO ? 1 : kind == LookExport.Kind.SHEET ? 2 : 0, shape, size);
        Boolean held = TextLabRoom.isOpen() ? TextLabRoom.onUi(null, null, r -> r.hold(true)) : null;
        String[] got = new String[2];
        CountDownLatch done = new CountDownLatch(1);
        LookExport job = LookExport.start(app, new LookExport.Job(look, words, kind, d[0], d[1], clear, LookExportDialog.lasts(look, words, seconds)), new LookExport.Listener() {
            @Override public void progress(float f) { }

            @Override public void done(@Nullable String where, @Nullable String problem) {
                got[0] = where;
                got[1] = problem;
                done.countDown();
            }
        });
        try {
            if (!done.await(20, TimeUnit.MINUTES)) {
                job.stop();
                throw new TextLabRoom.Refused("It took too long, so I stopped it.");
            }
        } catch (InterruptedException e) {
            job.stop();
            throw e;
        } finally {
            if (held != null) onRoom(r -> r.hold(held));
        }
        if (got[0] == null) throw new TextLabRoom.Refused(got[1] == null ? "It was stopped." : got[1]);
        return got[0];
    }

    /** What is on screen: {look, words}; or null when the room is closed. */
    @WorkerThread
    @Nullable
    public static Object[] onScreen() throws TextLabRoom.Refused {
        return !TextLabRoom.isOpen() ? null : TextLabRoom.onUi(null, null, r -> {
            try {
                return new Object[]{new JSONObject(r.look().toString()), r.words(), r.lookName(), r.editing() == null ? "textlab:" + r.lookName() : r.editing().key};
            } catch (org.json.JSONException e) {
                throw new IllegalStateException(e);
            }
        });
    }
}
