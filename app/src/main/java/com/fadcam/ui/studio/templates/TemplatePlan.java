package com.fadcam.ui.studio.templates;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What one new project made from a template will hold: worked out fresh from the template and the person's picks,
 * every time, without changing the template. Pure Java, so the host test checks it.
 *
 * <p>A slot the person filled points at their file. A slot left empty points at a COPY of the template's stand-in,
 * made in the new project's own {@code assets/} folder ({@link #copies}); nothing in a made project ever points back
 * into the template, so editing, replacing or deleting anything in the project leaves the template as it was, and
 * the next project starts from the same template again.</p>
 */
public final class TemplatePlan {

    /** Where a made project keeps its copied stand-ins, inside its own folder. */
    public static final String ASSETS = "assets";

    /** The person's own file for a slot. */
    public static final class Fill {
        public final String uri;
        /** A picture (a still), whatever slot it went into. */
        public final boolean picture;
        /** The name shown for it ("beach.jpg"), or null. */
        public final String shown;

        public Fill(String uri, boolean picture, String shown) {
            this.uri = uri;
            this.picture = picture;
            this.shown = shown;
        }
    }

    /** A stand-in to copy from the template's home into the new project. */
    public static final class Copy {
        /** Relative to the template's home. */
        public final String from;
        /** A file name in the project's {@code assets/} folder. */
        public final String to;

        Copy(String from, String to) {
            this.from = from;
            this.to = to;
        }
    }

    /** Where a clip's media comes from: the person's file, or a copied stand-in in the project. */
    public static final class Media {
        /** The person's URI; null for a stand-in. */
        public final String uri;
        /** The copied stand-in's file name in the project's {@code assets/}; null for the person's file. */
        public final String copied;

        Media(String uri, String copied) {
            this.uri = uri;
            this.copied = copied;
        }

        public boolean standIn() {
            return copied != null;
        }
    }

    /** One clip on the main track. */
    public static final class Clip {
        public final String slot;
        public final Media media;
        /** A still: shown for {@link #stillMs}. Otherwise a video, as long as the file is. */
        public final boolean still;
        public final long stillMs;
        /** The clip's name on the timeline: the slot's label for a stand-in, the file's name for a pick. */
        public final String label;

        Clip(String slot, Media media, boolean still, long stillMs, String label) {
            this.slot = slot;
            this.media = media;
            this.still = still;
            this.stillMs = stillMs;
            this.label = label;
        }
    }

    /** The song. */
    public static final class Song {
        public final Media media;
        public final String label;
        public final long fadeInMs, fadeOutMs;

        Song(Media media, String label, long fadeInMs, long fadeOutMs) {
            this.media = media;
            this.label = label;
            this.fadeInMs = fadeInMs;
            this.fadeOutMs = fadeOutMs;
        }
    }

    /** A text box with its final words (the person's, when they typed some). */
    public static final class Words {
        public final TemplateSpec.Text spec;
        public final String text;

        Words(TemplateSpec.Text spec, String text) {
            this.spec = spec;
            this.text = text;
        }
    }

    public final TemplateSpec template;
    public final List<Copy> copies;
    public final List<Clip> track;
    public final Song song;
    public final List<Words> words;

    private TemplatePlan(TemplateSpec template, List<Copy> copies, List<Clip> track, Song song, List<Words> words) {
        this.template = template;
        this.copies = Collections.unmodifiableList(copies);
        this.track = Collections.unmodifiableList(track);
        this.song = song;
        this.words = Collections.unmodifiableList(words);
    }

    /**
     * The plan for one new project.
     *
     * @param fills   slot id -> the person's file (missing or null = keep the stand-in)
     * @param typed   text index -> the person's words for an editable text (missing, null or blank = the default)
     * @param resolve turns "@string/..." words into the screen's language (identity in tests)
     */
    public static TemplatePlan of(TemplateSpec t, Map<String, Fill> fills, Map<Integer, String> typed,
                                  java.util.function.Function<String, String> resolve) {
        List<Copy> copies = new ArrayList<>();
        List<Clip> track = new ArrayList<>();
        for (String sid : t.track) {
            TemplateSpec.Slot s = t.slot(sid);
            Fill f = fills == null ? null : fills.get(sid);
            if (f != null) {
                boolean still = f.picture;
                track.add(new Clip(sid, new Media(f.uri, null), still, s.stillMs,
                        f.shown != null ? f.shown : resolve.apply(s.label)));
            } else {
                Copy c = copyOf(s);
                copies.add(c);
                // A stand-in is always a still picture, even in a video slot: it stands for "your video here".
                track.add(new Clip(sid, new Media(null, c.to), true, s.stillMs, resolve.apply(s.label)));
            }
        }
        Song song = null;
        if (t.music != null) {
            TemplateSpec.Slot s = t.slot(t.music.slot);
            Fill f = fills == null ? null : fills.get(s.id);
            Media media;
            String label;
            if (f != null) {
                media = new Media(f.uri, null);
                label = f.shown != null ? f.shown : resolve.apply(s.label);
            } else {
                Copy c = copyOf(s);
                copies.add(c);
                media = new Media(null, c.to);
                label = resolve.apply(s.label);
            }
            song = new Song(media, label, t.music.fadeInMs, t.music.fadeOutMs);
        }
        List<Words> words = new ArrayList<>();
        for (int i = 0; i < t.texts.size(); i++) {
            TemplateSpec.Text x = t.texts.get(i);
            String mine = typed == null || x.field == null ? null : typed.get(i);
            words.add(new Words(x, mine != null && !mine.trim().isEmpty() ? mine.trim() : resolve.apply(x.text)));
        }
        return new TemplatePlan(t, copies, track, song, words);
    }

    /** The copy of a slot's stand-in: "template-<slot>.<ending>", one per slot, so names never clash. */
    private static Copy copyOf(TemplateSpec.Slot s) {
        String name = s.standIn.substring(s.standIn.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        String ending = dot >= 0 ? name.substring(dot).toLowerCase(Locale.ROOT) : "";
        return new Copy(s.standIn, "template-" + s.id + ending);
    }

    /** How many slots the person still has to fill (the rest keep their stand-ins). */
    public static int open(TemplateSpec t, Map<String, Fill> fills) {
        int n = 0;
        for (TemplateSpec.Slot s : t.slots) if (fills == null || fills.get(s.id) == null) n++;
        return n;
    }
}
