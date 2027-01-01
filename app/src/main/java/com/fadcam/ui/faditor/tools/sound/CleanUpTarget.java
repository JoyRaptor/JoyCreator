package com.fadcam.ui.faditor.tools.sound;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.audio.CleanSpan;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.Clip;

import java.io.File;

/**
 * AUD-1: what a clean-up card (Studio Voice, Reduce noise, Fix audio, Normalize) changes, for the two kinds of
 * sound that have one, so the card, its On/Off box, x (Revert) and Undo are one piece of code.
 * <ul>
 *   <li>A sound clip ({@link AudioClip}) plays its clean copy by pointing its source at it (as since C2.E).</li>
 *   <li>A video clip or picture-in-picture ({@link Clip}, AUD-1c) keeps its source (the picture) and plays the copy
 *       in place of the file's own sound ({@code Clip.cleanSoundFile}; CleanSoundSource in preview and export).
 *       Its copy covers the whole source, so trimming, loops and speed changes never step outside it.</li>
 * </ul>
 * Every copy is on the source's clock (file time T = source time T).
 */
public abstract class CleanUpTarget {

    /** The target for {@code p}, or null when it cannot carry a clean-up. */
    @Nullable
    public static CleanUpTarget of(@NonNull AudioParams p) {
        if (p instanceof AudioClip) return new ForSound((AudioClip) p);
        if (p instanceof Clip && !((Clip) p).isImageClip()) return new ForVideo((Clip) p);
        return null;
    }

    /** The card shows (On or Off). */
    public abstract boolean hasCard();

    /** The clean copy plays. */
    public abstract boolean isOn();

    /** What made it ("Reduce noise", ...), or null. */
    @Nullable
    public abstract String kind();

    /** The sound a new clean-up is made from: the original, never an earlier copy. */
    @NonNull
    public abstract Uri original();

    /** The stretch of the source a new copy covers, in source ms. */
    public abstract long bakeStartMs();

    public abstract long bakeEndMs();

    /** The stretch of the source the clip plays, in source ms: where a preview is taken from. */
    public long playsFromMs() { return bakeStartMs(); }

    public long playsToMs() { return bakeEndMs(); }

    /** The copy that plays, when the clip has since been dragged wider than it: silent past it. Null when it covers the clip. */
    @Nullable
    public CleanSpan outgrown() { return null; }

    /** Plays {@code copy} from now on, named {@code kind}, On; an Off copy is replaced. */
    public abstract void apply(@NonNull File copy, @NonNull String kind);

    /** Off plays the original and keeps the copy; On brings it back. False when nothing changed. */
    public abstract boolean setOn(boolean on);

    /** The file of the copy that plays; null when none does, or an old project does not say which. */
    @Nullable
    public abstract String copy();

    /** The same clean-up from another file: only the file changes. */
    public abstract void replaceCopy(@NonNull File with);

    /** True when Off cannot keep the copy (an old project's bake with no file on record): Off means Revert there. */
    public boolean offLosesCopy() {
        return false;
    }

    /** x: the original sound and no card. The copy stays on disk for Undo. */
    public abstract void revert();

    /** Everything above, for an undo step. */
    @NonNull
    public abstract Object snapshot();

    public abstract void restore(@NonNull Object snapshot);

    /** The clip's own source changed (a sound clip's waveform must be read again). */
    public abstract boolean swapsSource();

    // ── a sound clip: the source itself points at the copy ───────────────────────────────

    static final class ForSound extends CleanUpTarget {
        final AudioClip c;

        ForSound(AudioClip c) {
            this.c = c;
        }

        @Override public boolean hasCard() { return c.hasCleanUpCard(); }
        @Override public boolean isOn() { return c.isBakedSource(); }
        @Nullable @Override public String kind() { return c.getBakeKind(); }
        @NonNull @Override public Uri original() {
            return c.isBakedSource() && c.getBakedFromUri() != null ? Uri.parse(c.getBakedFromUri()) : c.getSourceUri();
        }
        // a little past each edge, so moving an edge a little later still has clean sound under it
        @Override public long bakeStartMs() { return CleanSpan.from(c.getInPointMs()); }
        @Override public long bakeEndMs() { return CleanSpan.to(c.getOutPointMs(), c.getSourceDurationMs()); }
        @Override public long playsFromMs() { return c.getInPointMs(); }
        @Override public long playsToMs() { return c.getOutPointMs(); }
        @Nullable @Override public CleanSpan outgrown() {
            CleanSpan s = c.isBakedSource() ? CleanSpan.of(c.getBakedFromFile()) : null;
            return s != null && s.misses(c.getInPointMs(), c.getOutPointMs()) ? s : null;
        }
        @Override public boolean swapsSource() { return true; }

        @Override
        public void apply(@NonNull File copy, @NonNull String kind) {
            String orig = original().toString();
            c.setSourceUri(Uri.fromFile(copy));
            c.setBakedFrom(orig, copy.getAbsolutePath());
            c.setParkedBakeFile(null);
            c.setBakeKind(kind);
        }

        @Nullable @Override public String copy() { return c.isBakedSource() ? c.getBakedFromFile() : null; }

        @Override
        public void replaceCopy(@NonNull File with) {
            String orig = original().toString();
            c.setSourceUri(Uri.fromFile(with));
            c.setBakedFrom(orig, with.getAbsolutePath());
        }

        @Override
        public boolean offLosesCopy() {
            return c.isBakedSource() && c.getBakedFromFile() == null;
        }

        @Override
        public boolean setOn(boolean on) {
            if (on) {
                String parked = c.getParkedBakeFile();
                if (parked == null || c.isBakedSource()) return false;
                String orig = c.getSourceUri().toString();
                c.setSourceUri(Uri.fromFile(new File(parked)));
                c.setBakedFrom(orig, parked);
                c.setParkedBakeFile(null);
                return true;
            }
            if (!c.isBakedSource() || c.getBakedFromFile() == null) return false;
            String baked = c.getBakedFromFile();
            c.setSourceUri(Uri.parse(c.getBakedFromUri()));
            c.setBakedFrom(null, null);
            c.setParkedBakeFile(baked);
            return true;
        }

        @Override
        public void revert() {
            if (c.isBakedSource()) c.setSourceUri(Uri.parse(c.getBakedFromUri()));
            c.setBakedFrom(null, null);
            c.setParkedBakeFile(null);
            c.setBakeKind(null);
        }

        @NonNull
        @Override
        public Object snapshot() {
            return new String[]{c.getSourceUri().toString(), c.getBakedFromUri(), c.getBakedFromFile(),
                    c.getParkedBakeFile(), c.getBakeKind()};
        }

        @Override
        public void restore(@NonNull Object snapshot) {
            String[] s = (String[]) snapshot;
            c.setSourceUri(Uri.parse(s[0]));
            c.setBakedFrom(s[1], s[2]);
            c.setParkedBakeFile(s[3]);
            c.setBakeKind(s[4]);
        }
    }

    // ── a video clip or picture-in-picture: the copy replaces the file's sound only ────────

    static final class ForVideo extends CleanUpTarget {
        final Clip c;

        ForVideo(Clip c) {
            this.c = c;
        }

        @Override public boolean hasCard() { return c.hasCleanSound(); }
        @Override public boolean isOn() { return c.getCleanSoundFile() != null; }
        @Nullable @Override public String kind() { return c.getCleanSoundKind(); }
        @NonNull @Override public Uri original() { return c.getSourceUri(); }
        @Override public long bakeStartMs() { return 0L; }
        @Override public long bakeEndMs() { return Math.max(1L, c.getSourceDurationMs()); }
        @Override public long playsFromMs() { return c.getInPointMs(); }
        @Override public long playsToMs() { return c.getOutPointMs() > c.getInPointMs() ? c.getOutPointMs() : bakeEndMs(); }
        @Override public boolean swapsSource() { return false; }
        @Nullable @Override public String copy() { return c.getCleanSoundFile(); }
        @Override public void replaceCopy(@NonNull File with) { c.setCleanSoundFile(with.getAbsolutePath()); }

        @Override
        public void apply(@NonNull File copy, @NonNull String kind) {
            c.setCleanSoundFile(copy.getAbsolutePath());
            c.setParkedCleanSound(null);
            c.setCleanSoundKind(kind);
        }

        @Override
        public boolean setOn(boolean on) {
            if (on) {
                if (c.getParkedCleanSound() == null || c.getCleanSoundFile() != null) return false;
                c.setCleanSoundFile(c.getParkedCleanSound());
                c.setParkedCleanSound(null);
                return true;
            }
            if (c.getCleanSoundFile() == null) return false;
            c.setParkedCleanSound(c.getCleanSoundFile());
            c.setCleanSoundFile(null);
            return true;
        }

        @Override
        public void revert() {
            c.setCleanSoundFile(null);
            c.setParkedCleanSound(null);
            c.setCleanSoundKind(null);
        }

        @NonNull
        @Override
        public Object snapshot() {
            return new String[]{c.getCleanSoundFile(), c.getParkedCleanSound(), c.getCleanSoundKind()};
        }

        @Override
        public void restore(@NonNull Object snapshot) {
            String[] s = (String[]) snapshot;
            c.setCleanSoundFile(s[0]);
            c.setParkedCleanSound(s[1]);
            c.setCleanSoundKind(s[2]);
        }
    }
}
