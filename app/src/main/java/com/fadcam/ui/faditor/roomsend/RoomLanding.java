package com.fadcam.ui.faditor.roomsend;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;

/**
 * FX1-c (12-10): how a VisLab look or a TextLab title lands in a Studio project, the same way whether Joybot's tool
 * ({@code add_vislab_look} / {@code add_textlab_title}) or the rooms' Send to Studio buttons bring it. A look becomes a NEW
 * visualizer drawn by that look, moving with the project's sound; a title becomes a NEW title wearing its look, on its own
 * lane on top (as a placed picture), so nothing already there is covered or moved. Model only: the caller saves.
 */
public final class RoomLanding {
    private RoomLanding() { }

    /** As Studio's new text (five seconds from the playhead) and a placed picture. */
    public static final long TITLE_MS = 5000L;

    /** Something audible: its id, where it sits on the timeline and how to name it. */
    public static final class Sound {
        @NonNull public final String id, name;
        public final long start, end;

        Sound(@NonNull String id, @NonNull String name, long start, long end) {
            this.id = id;
            this.name = name;
            this.start = start;
            this.end = end;
        }
    }

    /** The song or clip with this id; null when there is none. Throws when it is a clip with no sound. */
    @Nullable
    public static Sound soundById(@NonNull Timeline tl, @NonNull String id) {
        for (AudioClip ac : tl.getAudioClips()) if (ac != null && ac.getId().equals(id)) return song(ac);
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (!c.getId().equals(id)) continue;
            if (c.isImageClip() || c.isAudioMuted()) throw new IllegalArgumentException("That clip has no sound to move with.");
            return clip(tl, i);
        }
        return null;
    }

    /** As Studio's visualizer button: the song under the moment, else the first song, else a clip you can hear there. */
    @Nullable
    public static Sound soundAt(@NonNull Timeline tl, long at) {
        AudioClip first = null;
        for (AudioClip ac : tl.getAudioClips()) {
            if (ac == null) continue;
            if (first == null) first = ac;
            if (at >= ac.getOffsetMs() && at < ac.getEndOnTimelineMs()) return song(ac);
        }
        if (first != null) return song(first);
        Sound any = null;
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (c.isImageClip() || c.isAudioMuted()) continue;
            Sound s = clip(tl, i);
            if (at >= s.start && at < s.end) return s;
            if (any == null) any = s;
        }
        return any;
    }

    /** True when the project has anything a look could move with. */
    public static boolean hasSound(@NonNull FaditorProject p) {
        return soundAt(p.getTimeline(), 0L) != null;
    }

    /**
     * A new visualizer drawn by the VisLab look {@code lookId}, moving with {@code s}, from {@code at} (clamped inside the
     * sound; null = the sound's start) to the sound's end. Placed as the music-visualiser template places a look: across
     * the frame, a little below the middle. A visualizer always gets its own timeline row. Returns it.
     */
    @NonNull
    public static WaveformOverlayInstance addLook(@NonNull FaditorProject p, @NonNull String lookId, @NonNull Sound s,
                                                  @Nullable Long at) {
        long start = at == null ? s.start : Math.max(s.start, Math.min(at, s.end - 100));
        WaveformOverlayInstance wo = new WaveformOverlayInstance("spectrum_mirror");
        wo.setAudioSourceRef(s.id);
        wo.setTimeRange(start, s.end);
        wo.setCenter(0.5f, 0.68f);
        wo.setSize(1.0f, 0.6f);
        wo.setVisLook(lookId);
        p.getTimeline().addWaveformOverlay(wo);
        return wo;
    }

    /** A new title's letter size: a share of the picture's height. */
    public static final float TITLE_SIZE = 0.10f;
    /** The share of the picture a title's words may fill. */
    private static final float ROOM = 0.9f;   // (a sign's board reaches a little past its words)

    /**
     * The letter size for words {@code em} letter sizes wide and high in a picture {@code aspect} (width over height): the
     * usual one, or smaller when they would run off its edges, as TitleScreen fits them on its own stage (12-24). Null: the
     * usual one.
     */
    public static float titleSize(@Nullable double[] em, float aspect) {
        if (em == null || em[0] <= 0 || em[1] <= 0 || !(aspect > 0f)) return TITLE_SIZE;
        return (float) Math.min(TITLE_SIZE, Math.min(ROOM * aspect / em[0], ROOM / em[1]));
    }

    /**
     * How long a new title stays: the usual time, or as long as its look needs to write the words out and leave them to be
     * read (a pen takes most of a second a letter: "Summer holiday" was gone at "Summ", 12-24). Never past the end of a film
     * that is already there, unless the usual time is.
     */
    public static long titleMs(@NonNull Timeline tl, @NonNull cc.joycreator.textlab.TitleLook look, @NonNull String words, long at) {
        long needs = look.settledMs(words, 0) + 1500, left = tl.getTotalDurationMs() - at;
        return Math.max(TITLE_MS, left > 0 ? Math.min(needs, left) : needs);
    }

    /** A new title saying {@code words}, wearing {@code look}, centred, from {@code at} for {@code lenMs}, on its own lane on top. */
    @NonNull
    public static TextOverlayItem addTitle(@NonNull FaditorProject p, @NonNull cc.joycreator.textlab.TitleLook look,
                                           @NonNull String words, long at, long lenMs, float size) {
        Timeline tl = p.getTimeline();
        // White as a literal, as Studio's new text: the colour is burned into the video, never a UI token.
        TextOverlayItem item = new TextOverlayItem(words, 0xFFFFFFFF, 0.5f, 0.5f, size, 0f);
        item.setTextLook(look);
        item.setTimeRange(Math.max(0L, at), Math.max(0L, at) + Math.max(100L, lenMs));
        item.setLayerId(newTopLane(tl, "Title " + look.name));
        tl.addTextOverlay(item);
        return item;
    }

    /** A new lane above everything (as placing a picture), so the arrival covers nothing and moves nothing. */
    @NonNull
    public static String newTopLane(@NonNull Timeline tl, @NonNull String name) {
        int top = topLayerZIndex(tl) + 1;
        String id = tl.createLayerTrack(TrackKind.LAYER, name);
        tl.getOrCreateTrackFlags(id).zIndex = top;
        return id;
    }

    /** The editor's topLayerZIndex: the highest lane's z order, 0 with none. */
    public static int topLayerZIndex(@NonNull Timeline timeline) {
        int max = 0;
        boolean any = false;
        for (Track t : timeline.getVisualBand()) {   // a moved visualizer row counts (12-13)
            if (!any || t.getZIndex() > max) { max = t.getZIndex(); any = true; }
        }
        return any ? max : 0;
    }

    private static Sound song(@NonNull AudioClip ac) {
        String label = ac.getLabel();
        String name = label == null || label.trim().isEmpty() ? "the song" : "“" + label.trim() + "”";
        return new Sound(ac.getId(), name, ac.getOffsetMs(), ac.getEndOnTimelineMs());
    }

    private static Sound clip(@NonNull Timeline tl, int i) {
        Clip c = tl.getClip(i);
        long start = tl.getClipStartMs(i);
        long dur = c.hasLoopExtension() ? c.getVisualDurationMs() : c.getTrimmedDurationMs();
        return new Sound(c.getId(), "clip " + (i + 1) + "'s sound", start, start + dur);
    }
}
