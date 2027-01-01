package com.fadcam.ui.faditor.tools.sound;

import android.app.Activity;
import android.app.Dialog;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.audio.ClosedCopy;
import com.fadcam.ui.faditor.audio.EarlyBakeRepair;
import com.fadcam.ui.faditor.export.SoundHoles;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.undo.EditActions;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Cleaned sound that runs early (STU-cleanholes): a copy made before 2027-01 of a film whose recorder lost blocks of its sound. One line
 * says so as the project opens, and once more before an export, with one button, "Put it right". That is an edit like any other: the
 * copies are made under new names ({@link ClosedCopy}), then all the clips take theirs in one Undo step. The old copies stay.
 */
public final class EarlyCleanLine {
    private static final String TAG = "EarlyClean";
    /** An export waits no longer than this for the look at the clips, and then goes on as it always did. */
    static long MOST_MS = 10_000;

    /** What it needs from the editor. */
    public interface Host {
        @Nullable Timeline timeline();
        void record(@NonNull EditActions.LambdaAction step);
        /** These clips play another copy now: the players, the waves and the save. */
        void copiesChanged(@NonNull List<AudioParams> of);
    }

    /** A clip that plays a cleaned copy. */
    private static final class One {
        final AudioParams clip;
        final CleanUpTarget target;
        final String copy;
        final Uri film;

        One(AudioParams clip, CleanUpTarget target, String copy) {
            this.clip = clip;
            this.target = target;
            this.copy = copy;
            film = target.original();
        }
    }

    private static final ExecutorService LOOKS = Executors.newSingleThreadExecutor();
    /** Its own: a file that cannot be read to an end holds up no clip that is being put right. */
    private static final ExecutorService MAKES = Executors.newSingleThreadExecutor();

    private final Activity a;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Every copy looked at in this sitting, and the holes closed in it; empty = it is right. Main thread only. */
    private final Map<String, java.util.Optional<SoundHoles>> seen = new HashMap<>();

    public EarlyCleanLine(@NonNull Activity a, @NonNull Host host) {
        this.a = a;
        this.host = host;
    }

    /** The project is open. */
    public void opened() {
        List<One> all = cleaned();
        if (all.isEmpty()) return;
        look(all, () -> {
            int n = early().size();
            if (n == 0 || gone()) return;
            JoyToast.warn(a, says(n), JoyToast.LENGTH_LONG).action(a.getString(R.string.early_clean_put_right), () -> putRight(false)).show();
            FLog.i(TAG, "shown: " + n);
        });
    }

    /**
     * Before an export. Clips not looked at yet (cleaned, pasted or relinked since the project opened, or Export pressed at once) are
     * looked at first. {@code go} runs when nothing runs early, and on "Export anyway"; also when looking fails or takes too long.
     */
    public void beforeExport(@NonNull Runnable go) {
        List<One> open = new ArrayList<>();
        for (One o : cleaned()) if (!seen.containsKey(o.copy)) open.add(o);
        if (open.isEmpty()) { ask(go); return; }
        AtomicBoolean over = new AtomicBoolean();
        Wait wait = new Wait(R.string.early_clean_looking, () -> over.set(true));      // Cancel: no export
        Runnable on = () -> {
            if (over.getAndSet(true)) return;
            wait.close();
            if (!gone()) ask(go);
        };
        look(open, on);
        main.postDelayed(() -> {
            if (!over.get()) FLog.w(TAG, "the look at the cleaned copies takes too long; the export goes on");
            on.run();
        }, MOST_MS);
    }

    private void ask(@NonNull Runnable go) {
        int n = early().size();
        if (n == 0) { go.run(); return; }
        StudioDialog.builder(a).kind(DialogKind.FORK)
                .setTitle(says(n))
                .setMessage(R.string.early_clean_export)
                .setPositiveButton(R.string.early_clean_put_right, (d, w) -> putRight(true))
                .setNegativeButton(R.string.studio_ui_export_anyway, (d, w) -> go.run())
                .show();
    }

    @NonNull
    private String says(int n) { return a.getResources().getQuantityString(R.plurals.early_clean_says, n, n); }

    private boolean gone() { return a.isFinishing() || a.isDestroyed(); }

    @NonNull
    private List<One> cleaned() {
        List<One> l = new ArrayList<>();
        Timeline t = host.timeline();
        if (t == null) return l;
        List<AudioParams> all = new ArrayList<>(t.getAudioClips());
        for (int i = 0; i < t.getClipCount(); i++) all.add(t.getClip(i));
        all.addAll(t.getOverlayClips());
        for (AudioParams p : all) {
            CleanUpTarget c = CleanUpTarget.of(p);
            String copy = c == null ? null : c.copy();
            if (copy != null) l.add(new One(p, c, copy));
        }
        return l;
    }

    /** The clips whose copy is known to run early where they play it. */
    @NonNull
    private List<One> early() {
        List<One> l = new ArrayList<>();
        for (One o : cleaned()) {
            SoundHoles h = seen.containsKey(o.copy) ? seen.get(o.copy).orElse(null) : null;
            if (h != null && ClosedCopy.early(h, o.copy, o.clip.getOutPointMs())) l.add(o);
        }
        return l;
    }

    /** Looks at these clips' copies off the main thread; {@code then} runs on it, always. */
    private void look(@NonNull List<One> at, @NonNull Runnable then) {
        LOOKS.execute(() -> {
            Map<String, java.util.Optional<SoundHoles>> found = new HashMap<>();
            for (One o : at) {
                if (found.containsKey(o.copy)) continue;
                SoundHoles h = null;
                try {
                    // one from before 11-10 that begins at 0 has a repair of its own, which makes it anew
                    boolean old = o.clip instanceof AudioClip && EarlyBakeRepair.isEarly((AudioClip) o.clip);
                    if (!old) h = ClosedCopy.closed(a.getApplicationContext(), o.film, o.copy);
                } catch (Throwable t) {
                    FLog.w(TAG, "could not look at " + o.copy, t);
                }
                found.put(o.copy, java.util.Optional.ofNullable(h));
            }
            main.post(() -> {
                seen.putAll(found);
                then.run();
            });
        });
    }

    /** Makes the right copies; when every one is there, all the clips take theirs at once. */
    private void putRight(boolean fromExport) {
        List<One> all = early();
        Timeline of = host.timeline();
        if (all.isEmpty() || gone()) return;
        Map<String, SoundHoles> copies = new LinkedHashMap<>();
        for (One o : all) copies.put(o.copy, seen.get(o.copy).get());
        Wait wait = new Wait(R.string.early_clean_making, () -> { });
        make(copies, wait, end -> {
            wait.close();
            if (gone() || host.timeline() != of) return;
            if (wait.stopped) {      // also when the last copy was done just then; it lies there for another time
                JoyToast.done(a, R.string.early_clean_cancelled, JoyToast.LENGTH_LONG).show();
                return;
            }
            if (end != ClosedCopy.End.MADE) {
                int why = end == ClosedCopy.End.NO_ROOM ? R.string.early_clean_no_room : R.string.early_clean_failed;
                JoyToast.error(a, why, JoyToast.LENGTH_LONG).show();
                return;
            }
            int n = take(all);
            if (n > 0) JoyToast.done(a, a.getResources().getQuantityString(fromExport ? R.plurals.early_clean_done_export : R.plurals.early_clean_done, n, n),
                    JoyToast.LENGTH_LONG).show();
        });
    }

    private void make(@NonNull Map<String, SoundHoles> copies, @NonNull Wait wait, @NonNull Consumer<ClosedCopy.End> then) {
        MAKES.execute(() -> {
            ClosedCopy.End end = ClosedCopy.End.MADE;
            int nth = 0;
            for (Map.Entry<String, SoundHoles> e : copies.entrySet()) {
                try {
                    int before = nth++;
                    end = ClosedCopy.make(new File(e.getKey()), e.getValue(), new ClosedCopy.Waits() {
                        @Override public void at(float done) { wait.at((before + done) / copies.size()); }
                        @Override public boolean stopped() { return wait.stopped; }
                    });
                } catch (Throwable t) {
                    FLog.w(TAG, "could not put right " + e.getKey(), t);
                    end = ClosedCopy.End.FAILED;
                }
                if (end != ClosedCopy.End.MADE) break;
            }
            final ClosedCopy.End was = end;
            main.post(() -> then.accept(was));
        });
    }

    /** One Undo step for them all; a clip that plays something else by now is left as it is. */
    private int take(@NonNull List<One> all) {
        List<One> still = new ArrayList<>();
        for (One now : cleaned()) for (One o : all) if (o.clip == now.clip && o.copy.equals(now.copy)) still.add(now);
        if (still.isEmpty()) return 0;
        List<Object> before = new ArrayList<>(), after = new ArrayList<>();
        List<AudioParams> clips = new ArrayList<>();
        for (One o : still) {
            File right = ClosedCopy.right(new File(o.copy));
            before.add(o.target.snapshot());
            o.target.replaceCopy(right);
            after.add(o.target.snapshot());
            clips.add(o.clip);
            seen.put(right.getAbsolutePath(), java.util.Optional.empty());
        }
        host.record(new EditActions.LambdaAction(a.getString(R.string.early_clean_undo),
                () -> { for (int i = 0; i < still.size(); i++) still.get(i).target.restore(after.get(i)); host.copiesChanged(clips); },
                () -> { for (int i = 0; i < still.size(); i++) still.get(i).target.restore(before.get(i)); host.copiesChanged(clips); }));
        host.copiesChanged(clips);
        FLog.i(TAG, "put right: " + still.size());
        return still.size();
    }

    /** The house's card for work that takes a while, with a bar and Cancel. It goes with its screen. Main thread, but for {@link #at}. */
    private final class Wait implements DefaultLifecycleObserver {
        private final Dialog card;
        private final LinearProgressIndicator bar = new LinearProgressIndicator(a);
        private int shown;
        volatile boolean stopped;

        Wait(int words, @NonNull Runnable cancel) {
            bar.setMax(1000);
            bar.setIndeterminate(true);      // until something is known
            FrameLayout around = new FrameLayout(a);
            int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
            around.setPadding(pad, pad, pad, pad);
            around.addView(bar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            card = StudioDialog.builder(a).kind(DialogKind.WORKING)
                    .setTitle(words)
                    .setView(around)
                    .setNegativeButton(android.R.string.cancel, (d, w) -> { stopped = true; cancel.run(); })
                    .setCancelable(false)
                    .create();
            card.show();
            if (a instanceof LifecycleOwner) ((LifecycleOwner) a).getLifecycle().addObserver(this);
        }

        /** 0 to 1, from any thread. */
        void at(float done) {
            main.post(() -> {
                int to = Math.round(1000 * done);
                if (!card.isShowing() || to < shown + 10) return;
                shown = to;
                bar.setProgressCompat(to, false);
            });
        }

        void close() {
            if (a instanceof LifecycleOwner) ((LifecycleOwner) a).getLifecycle().removeObserver(this);
            if (card.isShowing()) card.dismiss();
        }

        @Override public void onDestroy(@NonNull LifecycleOwner owner) { close(); }
    }
}