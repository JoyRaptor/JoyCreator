package com.fadcam.ui.faditor.transcript;

import android.content.Context;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The captions of every OTHER captioned sound at the playhead.
 *
 * <p>The film draws the captions of all sounds that play (CompositeExportOverlay), the editor's own caption layers hold
 * one sound's: two voices at once, or a song's words under a voice-over, showed one of the two (12-24). The first sound
 * keeps the editor's full layers (drag, resize, menus); the rest are drawn here, and a tap on one makes it the first.</p>
 */
public final class OtherSoundCaptions extends FrameLayout {

    /** What this needs from the editor. */
    public interface Host {
        /** Where the canvas is on the preview. */
        @NonNull RectF canvasRect();

        /** True where a text box being typed in has the stronger claim on a touch. */
        boolean yieldsTouchAt(float x, float y);

        /** One of these captions was tapped. */
        void onTapped(@NonNull AudioClip sound, int track);
    }

    private final Host host;
    /** One view per drawn track, by sound id and track number. */
    private final Map<String, CaptionOverlayView> views = new HashMap<>();
    /** The words each view was given. */
    private final Map<String, Transcript> given = new HashMap<>();

    public OtherSoundCaptions(@NonNull Context context, @NonNull Host host) {
        super(context);
        this.host = host;
    }

    /** The sounds at {@code ms} whose captions the film draws, in the film's order. */
    @NonNull
    public static List<AudioClip> captionedAt(@NonNull List<AudioClip> sounds, long ms) {
        List<AudioClip> out = new ArrayList<>();
        for (AudioClip a : sounds) {
            if (ms >= a.getOffsetMs() && ms < a.getEndOnTimelineMs() && draws(a)) out.add(a);
        }
        return out;
    }

    /** Whether the film draws any caption of this sound. */
    public static boolean draws(@NonNull AudioClip a) {
        List<AudioClip.CaptionBinding> tracks = a.getCaptionBindings();
        if (tracks.isEmpty()) return a.isCaptionsEnabled() && a.hasTranscript() && !"hidden".equals(a.getCaptionStyleId());
        for (AudioClip.CaptionBinding b : tracks) if (wordsOf(a, b) != null) return true;
        return false;
    }

    /** Draws these sounds' captions at {@code ms}; the views of any others go. */
    public void show(@NonNull List<AudioClip> sounds, long ms) {
        Map<String, CaptionOverlayView> left = new HashMap<>(views);
        for (AudioClip a : sounds) {
            List<AudioClip.CaptionBinding> tracks = a.getCaptionBindings();
            if (tracks.isEmpty()) {
                place(left, a, 0, a.getTranscript(), a.getCaptionStyleId(), a.getCaptionCenterX(), a.getCaptionCenterY(),
                        a.getCaptionSizeFraction(), null, ms);
                continue;
            }
            for (int i = 0; i < tracks.size(); i++) {
                AudioClip.CaptionBinding b = tracks.get(i);
                Transcript words = wordsOf(a, b);
                if (words != null) place(left, a, i, words, b.styleId, b.centerX, b.centerY, b.sizeFraction, b, ms);
            }
        }
        for (Map.Entry<String, CaptionOverlayView> gone : left.entrySet()) {
            removeView(gone.getValue());
            views.remove(gone.getKey());
            given.remove(gone.getKey());
        }
        int seen = views.isEmpty() ? View.GONE : View.VISIBLE;
        if (getVisibility() != seen) setVisibility(seen);
    }

    /** The words this track draws, or null when it draws none. */
    @Nullable
    private static Transcript wordsOf(@NonNull AudioClip a, @NonNull AudioClip.CaptionBinding b) {
        if (!b.enabled || "hidden".equals(b.styleId)) return null;
        NamedTranscript nt = a.transcriptForBinding(b);
        return nt == null || nt.transcript.isEmpty() ? null : nt.transcript;
    }

    private void place(@NonNull Map<String, CaptionOverlayView> left, @NonNull AudioClip a, int track, @Nullable Transcript words,
                       @NonNull String styleId, float x, float y, float size, @Nullable AudioClip.CaptionBinding b, long ms) {
        if (words == null) return;
        String key = a.getId() + '#' + track;
        left.remove(key);
        CaptionOverlayView v = views.get(key);
        CaptionStyle style = CaptionStyle.byId(styleId);
        if (v == null) {
            v = new CaptionOverlayView(getContext());
            v.setTapOnly(true);
            addView(v, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            views.put(key, v);
        }
        if (given.get(key) != words) {
            given.put(key, words);
            v.setData(words, a.getInPointMs(), a.getOutPointMs(), style, new CaptionOverlayView.Callback() {
                @NonNull @Override public RectF getVideoContentRect() { return host.canvasRect(); }
                @Override public void onMoved() { }
                @Override public boolean yieldsTouchAt(float tx, float ty) { return host.yieldsTouchAt(tx, ty); }
                @Override public void onTapped() { host.onTapped(a, track); }
            });
        } else {
            v.setWindow(a.getInPointMs(), a.getOutPointMs());
            v.setStyle(style);
        }
        v.setCenter(x, y);
        v.setSizeFraction(size);
        v.setBoxWidthFraction(b == null ? 0.9f : b.boxWidthFraction);
        v.setAnchor(b == null ? 0 : b.anchor);
        v.setJustify(b == null ? 0 : b.justify);
        v.setCaptionFade(b == null ? 0 : b.fadeInMs, b == null ? 0 : b.fadeOutMs, Math.max(1L, a.getTrimmedDurationMs()));
        v.setCaptionAnimation(a.getCaptionAnimPreset(), a.getCaptionAnimGranularity(), a.getCaptionAnimInPct(), a.getCaptionAnimOutPct());
        v.setActiveSourceMs(a.timelineToSourceMs(ms), ms - a.getOffsetMs());
    }
}
