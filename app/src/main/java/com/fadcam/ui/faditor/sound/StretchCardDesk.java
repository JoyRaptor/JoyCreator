package com.fadcam.ui.faditor.sound;

import android.app.Activity;
import android.net.Uri;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.audio.BakedAudioCache;
import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.CleanPatchProcessor;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.undo.EditActions;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/** Clean, Quiet and Bleep on the picked stretch (W1-P014, pick E1). Quiet and Bleep are heard at once; Clean is made first. */
public final class StretchCardDesk implements StretchCards {

    /** What it needs from the editor. */
    public interface Host {
        @Nullable Timeline timeline();
        void record(@NonNull EditActions.LambdaAction step);
        /** These sounds' cards are others now: the players, the wave and the save. */
        void cardsChanged(@NonNull List<AudioClip> of);
        /** Only how it looks: a stretch being cleaned got further. */
        void redraw();
        @Nullable File projectDir();
    }

    private final Activity a;
    private final Host host;
    private final BakedAudioCache cache;
    private final List<Making> making = new CopyOnWriteArrayList<>();

    public StretchCardDesk(@NonNull Activity a, @NonNull Host host) {
        this.a = a;
        this.host = host;
        cache = new BakedAudioCache(a);
    }

    @Override public boolean can(@NonNull String kind) { return true; }

    @Override public boolean on(@NonNull String kind, @NonNull List<Part> parts) {
        for (Part p : parts) if (!StretchEdit.on(p.clip.getAudioFx(), kind, p.from, p.to)) return false;
        return !parts.isEmpty();
    }

    @NonNull @Override public List<Making> making() { return making; }

    @Override public void press(@NonNull String kind, @NonNull List<Part> parts) {
        boolean off = on(kind, parts);
        if (CLEAN.equals(kind) && !off) { clean(parts); return; }
        int name = CLEAN.equals(kind) ? R.string.sound_clean : QUIET.equals(kind) ? R.string.sound_quiet : R.string.sound_bleep;
        List<AudioClip> clips = new ArrayList<>();
        for (Part p : parts) clips.add(p.clip);
        edit(clips, a.getString(name), (i, s) -> {
            Part p = parts.get(i);
            if (off) StretchEdit.take(s, kind, p.from, p.to);
            else StretchEdit.put(s, kind, p.from, p.to, null);
        });
    }

    /** One step for all of them. */
    private void edit(@NonNull List<AudioClip> clips, @NonNull String step, @NonNull BiConsumer<Integer, AudioFxStack> change) {
        List<AudioFxStack> before = new ArrayList<>(), after = new ArrayList<>();
        for (int i = 0; i < clips.size(); i++) {
            AudioFxStack s = clips.get(i).getOrCreateAudioFx();
            before.add(s.copy());
            change.accept(i, s);
            after.add(s.copy());
        }
        host.record(new EditActions.LambdaAction(step, () -> put(clips, after), () -> put(clips, before)));
        host.cardsChanged(clips);
    }

    private void put(@NonNull List<AudioClip> clips, @NonNull List<AudioFxStack> stacks) {
        for (int i = 0; i < clips.size(); i++) clips.get(i).getOrCreateAudioFx().copyFrom(stacks.get(i));
        host.cardsChanged(clips);
    }

    // ── Clean ──

    /** One pressing of Clean: its stretches, made one after the other and put on together. */
    private static final class Job {
        final List<Making> parts = new ArrayList<>();
        final List<String> files = new ArrayList<>();
        int left;
        String failed;
    }

    private void clean(@NonNull List<Part> parts) {
        File dir = host.projectDir();
        Timeline tl = host.timeline();
        if (dir == null || tl == null) return;
        Job job = new Job();
        for (Part p : parts) {
            if (p.clip.isBakedSource()) {
                JoyToast.makeText(a, R.string.sound_clean_already, Toast.LENGTH_SHORT).show();
                return;
            }
            if (StretchEdit.on(p.clip.getAudioFx(), CLEAN, p.from, p.to)) continue;
            Making m = new Making(p.clip.getSourceUri(), p.clip.getLayerId(), p.from, p.to);
            for (Making o : making) if (o.in(p.clip) && o.from < p.to && o.to > p.from) return;   // it is being done
            job.parts.add(m);
            job.files.add(null);
        }
        job.left = job.parts.size();
        making.addAll(job.parts);
        for (int i = 0; i < job.parts.size(); i++) {
            int n = i;
            Making m = job.parts.get(i);
            cache.bakeAsync(dir, BakedAudioCache.stretch(m.source, m.from, m.to), f -> {
                m.done = Math.max(m.done, f);
                a.runOnUiThread(host::redraw);
            }, (made, error) -> a.runOnUiThread(() -> {
                making.remove(m);
                if (made != null) job.files.set(n, made.bakedFile.getPath());
                else job.failed = String.valueOf(error);
                if (--job.left == 0) finish(tl, job);
            }));
        }
        host.redraw();
    }

    /** A project was opened: a cleaned stretch whose copy is gone (another phone, a file lost) is made again, without a word. */
    public void opened() {
        File dir = host.projectDir();
        Timeline tl = host.timeline();
        if (dir == null || tl == null) return;
        CleanPatchProcessor.home = new File(dir, BakedAudioCache.BAKE_DIR);
        Set<String> asked = new HashSet<>();
        for (AudioClip c : tl.getAudioClips()) {
            if (c.isBakedSource() || c.getAudioFx() == null) continue;
            for (AudioFxCard k : c.getAudioFx().cards()) {
                if (!CLEAN.equals(StretchEdit.kind(k)) || k.file != null && CleanPatchProcessor.fileOf(k.file) != null) continue;
                Uri source = c.getSourceUri();
                long from = k.stretchFrom(), to = k.stretchTo();
                if (!asked.add(source + " " + from + " " + to)) continue;
                cache.bakeAsync(dir, BakedAudioCache.stretch(source, from, to), null, (made, error) -> a.runOnUiThread(() -> {
                    if (made == null || a.isDestroyed() || host.timeline() != tl) return;
                    List<AudioClip> now = new ArrayList<>();
                    for (AudioClip o : tl.getAudioClips()) {
                        if (o.getAudioFx() == null || !source.equals(o.getSourceUri())) continue;
                        for (AudioFxCard q : o.getAudioFx().cards()) {
                            if (!CLEAN.equals(StretchEdit.kind(q)) || q.stretchFrom() != from || q.stretchTo() != to) continue;
                            q.file = made.bakedFile.getPath();
                            now.add(o);
                        }
                    }
                    FLog.i("StretchCards", "made a cleaned stretch again: " + made.bakedFile.getName());
                    if (!now.isEmpty()) host.cardsChanged(now);
                }));
            }
        }
    }

    private void finish(@NonNull Timeline tl, @NonNull Job job) {
        if (a.isDestroyed() || host.timeline() != tl) return;
        if (job.failed != null) {
            JoyToast.warn(a, a.getString(R.string.lane_b_audio_bake_failed, job.failed), Toast.LENGTH_LONG).show();
            host.redraw();
            return;
        }
        // It may have been cut, or a piece put back, while it was made: every piece that plays the stretch now gets it.
        List<AudioClip> clips = new ArrayList<>();
        for (AudioClip c : tl.getAudioClips()) {
            for (Making m : job.parts) {
                if (!m.in(c) || c.isBakedSource() || StretchEdit.heard(c, m.from, m.to) == null) continue;
                clips.add(c);
                break;
            }
        }
        if (clips.isEmpty()) { host.redraw(); return; }
        edit(clips, a.getString(R.string.sound_clean), (i, s) -> {
            for (int k = 0; k < job.parts.size(); k++) {
                Making m = job.parts.get(k);
                if (StretchEdit.heard(clips.get(i), m.from, m.to) != null) StretchEdit.put(s, CLEAN, m.from, m.to, job.files.get(k));
            }
        });
        JoyToast.done(a, R.string.sound_clean_done, Toast.LENGTH_SHORT).show();
    }

}
