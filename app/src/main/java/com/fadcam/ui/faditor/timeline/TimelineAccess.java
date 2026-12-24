package com.fadcam.ui.faditor.timeline;

import android.graphics.Rect;
import android.graphics.RectF;
import android.icu.text.MeasureFormat;
import android.icu.util.Measure;
import android.icu.util.MeasureUnit;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.RangeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.fadcam.R;
import com.fadcam.ui.faditor.layers.LinkGroup;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.pick.FilmState;
import com.fadcam.ui.faditor.pick.Stitches;
import com.fadcam.ui.faditor.pick.Together;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Studio's timeline for someone who has the screen read out (ACC-1a). The timeline is one painted view; this gives the
 * reader the playhead, the film, each layer and each sound lane, top to bottom, every item with its name, time and
 * length, and actions to pick, move by a step, split and delete.
 *
 * <p>Nothing here edits. Every action goes to {@link Host}, which does what a finger or the toolbar does, so locks,
 * questions, groups and Undo are theirs. With no screen reader on, nothing here runs.</p>
 */
public final class TimelineAccess extends ExploreByTouchHelper {

    /** What the editor does for the reader. */
    public interface Host {
        /** Something else has the timeline (words being timed): nothing can be picked or changed. */
        boolean busy();
        /** As a tap on it. */
        void pick(@NonNull String id);
        /**
         * One step earlier (-1) or later (+1), it or all it is kept together with. {@code said} gets what happened, at
         * once or after a question.
         */
        void move(@NonNull String id, int direction, @NonNull Moved said);
        void split(@NonNull String id);
        void delete(@NonNull String id);
        /** What it follows, by name, or null. */
        @Nullable String follows(@NonNull String id);
    }

    /** {@code movedMs} 0 = no room; {@code others} moved as its group; {@code wentAlong} were carried by the film. */
    public interface Moved { void by(long movedMs, int others, int wentAlong); }

    /** What the view knows. */
    interface Place {
        @Nullable Timeline timeline();
        @NonNull List<Track> layers();
        @NonNull List<Track> sounds();
        @NonNull String name(@NonNull String id);
        boolean isPicked(@NonNull String id);
        /** Where it is drawn, in the view; null when that is out of sight. */
        @Nullable RectF bar(@NonNull String id);
        /** The strip of the view that a kind of row is in: {@link #RULER}, {@link #FILM}, {@link #LAYERS}, {@link #SOUNDS}. */
        @NonNull RectF strip(int which);
        @Nullable String at(float x, float y);
        long playheadMs();
        long endMs();
        void seek(long ms);
        void show(@NonNull String id, long startMs);
        @NonNull List<Long> marks();
    }

    static final int RULER = 0, FILM = 1, LAYERS = 2, SOUNDS = 3;
    private static final String PLAYHEAD = "playhead", FILM_HEADING = "film", LANE = "lane:";
    private static final long SEEK_STEP_MS = 1000L;

    /** One stop for the reader: the playhead, a heading, a film clip, or an item in a lane. */
    private static final class Stop {
        final String key;
        final int strip;
        @Nullable Track track;
        @Nullable TimedItem item;
        int number, of;
        Stop(String key, int strip) { this.key = key; this.strip = strip; }
    }

    private final EditorTimelineView view;
    private final Place place;
    @Nullable private Host host;

    /** A stop keeps its number for as long as the timeline lives, so the reader stays on a thing that moves. */
    private final Map<String, Integer> numbers = new HashMap<>();
    private final Map<Integer, String> keys = new HashMap<>();
    private int nextNumber = 1;
    @Nullable private LinkedHashMap<String, Stop> stops;
    @Nullable private String deleting;

    TimelineAccess(@NonNull EditorTimelineView view, @NonNull Place place) {
        super(view);
        view.setFocusable(false);               // the helper turns this on for keys, which the timeline has never taken
        this.view = view;
        this.place = place;
        androidx.core.view.ViewCompat.setAccessibilityDelegate(view, this);
    }

    public void setHost(@NonNull Host host) { this.host = host; }

    /** The timeline was fed again. */
    void changed() {
        if (stops == null && deleting == null) return;          // nobody is reading
        stops = null;
        if (deleting != null && !stops().containsKey(deleting)) {
            deleting = null;
            say(text(R.string.tla_said_deleted));
        }
        invalidateRoot();
    }

    // ── what there is, in the order it is read ─────────────────────────────────────────────────────────────────

    @NonNull
    private Map<String, Stop> stops() {
        if (stops != null) return stops;
        LinkedHashMap<String, Stop> out = new LinkedHashMap<>();
        stops = out;
        Timeline tl = place.timeline();
        if (tl == null) return out;
        out.put(PLAYHEAD, new Stop(PLAYHEAD, RULER));
        int n = FilmState.realCount(tl);
        if (n > 0) {
            Stop h = new Stop(FILM_HEADING, FILM);
            h.of = n;
            out.put(h.key, h);
        }
        for (int i = 0; i < n; i++) {
            Clip c = tl.getClip(i);
            Stop s = new Stop(c.getId(), FILM);
            s.item = TimedItem.ofClip(c, tl.getClipStartMs(i));
            s.number = i + 1;
            s.of = n;
            out.put(s.key, s);
        }
        lanes(out, place.layers(), LAYERS);
        lanes(out, place.sounds(), SOUNDS);
        return out;
    }

    private static void lanes(@NonNull Map<String, Stop> out, @NonNull List<Track> tracks, int strip) {
        int number = 0;
        for (Track t : tracks) {
            Stop h = new Stop(LANE + t.getId(), strip);
            h.track = t;
            h.number = ++number;
            h.of = tracks.size();
            out.put(h.key, h);
            List<TimedItem> items = new ArrayList<>(t.getItems());
            Collections.sort(items, (a, b) -> Long.compare(a.getTimelineStartMs(), b.getTimelineStartMs()));
            for (TimedItem it : items) {
                Stop s = new Stop(it.getId(), strip);
                s.track = t;
                s.item = it;
                out.put(s.key, s);
            }
        }
    }

    private int numberOf(@NonNull String key) {
        Integer n = numbers.get(key);
        if (n == null) {
            n = nextNumber++;
            numbers.put(key, n);
            keys.put(n, key);
        }
        return n;
    }

    @Nullable
    private Stop stop(int number) {
        String key = keys.get(number);
        return key == null ? null : stops().get(key);
    }

    @Override
    protected int getVirtualViewAt(float x, float y) {
        String id = place.at(x, y);
        if (id != null && stops().containsKey(id)) return numberOf(id);
        return place.strip(RULER).contains(x, y) && stops().containsKey(PLAYHEAD) ? numberOf(PLAYHEAD) : INVALID_ID;
    }

    @Override
    protected void getVisibleVirtualViews(@NonNull List<Integer> ids) {
        for (String key : stops().keySet()) ids.add(numberOf(key));
    }

    // ── what is said about each ────────────────────────────────────────────────────────────────────────────────

    @Override
    @SuppressWarnings("deprecation") // ExploreByTouchHelper requires parent bounds on every node
    protected void onPopulateNodeForVirtualView(int number, @NonNull AccessibilityNodeInfoCompat node) {
        Stop s = stop(number);
        node.setClassName(android.view.View.class.getName());
        node.setBoundsInParent(box(s));
        if (s == null) {                                        // it went while the reader was on it
            node.setContentDescription("");
            return;
        }
        if (s.key.equals(PLAYHEAD)) {
            playhead(node);
        } else if (s.item == null) {
            node.setHeading(true);
            node.setContentDescription(heading(s));
        } else {
            node.setContentDescription(words(s));
            node.setSelected(place.isPicked(s.key));
            node.setClassName(android.widget.Button.class.getName());
            node.addAction(new AccessibilityActionCompat(AccessibilityNodeInfoCompat.ACTION_CLICK, text(R.string.tla_do_pick)));
            if (host == null || host.busy() || s.item.getCaptionSpan() != null) return;    // captions belong to their clip
            node.addAction(action(R.id.tla_earlier, R.string.tla_do_earlier));
            node.addAction(action(R.id.tla_later, R.string.tla_do_later));
            if (playheadInside(s)) node.addAction(action(R.id.tla_split, R.string.tla_do_split));
            node.addAction(action(R.id.tla_delete, R.string.tla_do_delete));
        }
    }

    private void playhead(@NonNull AccessibilityNodeInfoCompat node) {
        long at = place.playheadMs(), end = Math.max(1L, place.endMs());
        node.setClassName(android.widget.SeekBar.class.getName());
        node.setContentDescription(text(R.string.tla_playhead));
        node.setStateDescription(time(at));
        node.setRangeInfo(RangeInfoCompat.obtain(RangeInfoCompat.RANGE_TYPE_FLOAT, 0f, end, Math.min(at, end)));
        if (at < end) node.addAction(AccessibilityActionCompat.ACTION_SCROLL_FORWARD);
        if (at > 0) node.addAction(AccessibilityActionCompat.ACTION_SCROLL_BACKWARD);
        node.addAction(action(R.id.tla_next_cut, R.string.tla_do_next_cut));
        node.addAction(action(R.id.tla_previous_cut, R.string.tla_do_previous_cut));
        if (place.marks().isEmpty()) return;
        node.addAction(action(R.id.tla_next_mark, R.string.tla_do_next_mark));
        node.addAction(action(R.id.tla_previous_mark, R.string.tla_do_previous_mark));
    }

    @NonNull
    private String heading(@NonNull Stop s) {
        if (s.track == null) return text(R.string.tla_film_heading, count(R.plurals.tla_clips, s.of));
        StringBuilder b = new StringBuilder(text(s.strip == SOUNDS ? R.string.tla_sound_heading : R.string.tla_layer_heading,
                s.number, s.of, what(s.track)));
        if (s.track.isHidden()) add(b, text(R.string.tla_hidden));
        if (s.track.isLocked()) add(b, text(R.string.tla_locked));
        if (s.track.isMuted()) add(b, text(R.string.tla_muted));
        return b.toString();
    }

    /** "title, 4 items"; only the number when a lane holds several kinds. */
    @NonNull
    private String what(@NonNull Track t) {
        String items = count(R.plurals.tla_items, t.getItems().size());
        int kind = 0;
        for (TimedItem it : t.getItems()) {
            int k = kind(it);
            if (kind != 0 && k != kind) return items;
            kind = k;
        }
        return kind == 0 || kind == R.string.move_name_sound ? items : text(kind) + ", " + items;
    }

    private static int kind(@NonNull TimedItem it) {
        if (it.getTextOverlay() != null) return it.getTextOverlay().isImage() ? R.string.move_name_picture : R.string.move_name_title;
        if (it.getSprite() != null) return R.string.move_name_sprite;
        if (it.getAudioClip() != null) return R.string.move_name_sound;
        if (it.getWaveform() != null) return R.string.move_name_visualizer;
        if (it.getAdjustment() != null) return R.string.move_name_adjustment;
        if (it.getCaptionSpan() != null) return R.string.tla_captions;
        return it.getClip() != null && it.getClip().isImageClip() ? R.string.move_name_picture : R.string.move_name_clip;
    }

    @NonNull
    private String words(@NonNull Stop s) {
        StringBuilder b = new StringBuilder();
        TimedItem it = s.item;
        String name = it.getCaptionSpan() != null ? text(R.string.tla_captions) : place.name(s.key);
        if (s.strip != FILM) {
            b.append(name);
        } else if (FilmState.isGap(it.getClip())) {
            b.append(text(R.string.tla_film_gap, s.number, s.of));
        } else {
            b.append(text(R.string.tla_film_clip, s.number, s.of));
            if (!name.isEmpty() && !name.equalsIgnoreCase(text(R.string.move_name_clip))) b.append(", ").append(name);
        }
        add(b, text(R.string.tla_when, time(startMs(s)), time(lengthMs(s))));
        if (it.isPayloadLocked()) add(b, text(R.string.tla_locked));
        int others = others(s.key);
        if (others > 0) add(b, count(R.plurals.tla_together, others));
        Timeline tl = place.timeline();
        if (it.getAudioClip() != null && tl != null && !it.getAudioClip().isFreeOfFilm()
                && Stitches.canTie(tl, it.getAudioClip())) add(b, text(R.string.tla_stitched));
        String follows = host == null ? null : host.follows(s.key);
        if (follows != null) add(b, text(R.string.tla_follows, follows));
        return b.toString();
    }

    private int others(@NonNull String id) {
        Timeline tl = place.timeline();
        LinkGroup g = tl == null ? null : Together.of(tl, id);
        return g == null ? 0 : Together.ids(tl, g).size() - 1;
    }

    /** From the film itself for a film clip: a trim or a new length does not feed the timeline again. */
    private long startMs(@NonNull Stop s) {
        Timeline tl = place.timeline();
        int i = s.strip != FILM || tl == null ? -1 : tl.indexOfClip(s.item.getClip());
        return i < 0 ? s.item.getTimelineStartMs() : tl.getClipStartMs(i);
    }

    private long lengthMs(@NonNull Stop s) { return s.item.getDisplayDurationMs(place.endMs()); }

    private boolean playheadInside(@NonNull Stop s) {
        long at = place.playheadMs(), from = startMs(s);
        return at > from && at < from + lengthMs(s);
    }

    /** "4.5 seconds", "1 minute, 12 seconds", in the phone's own language. */
    @NonNull
    private String time(long ms) {
        Locale l = view.getResources().getConfiguration().getLocales().get(0);
        long tenths = Math.round(Math.max(0L, ms) / 100.0);
        Measure s = tenths % 10 == 0 ? new Measure(tenths % 600 / 10, MeasureUnit.SECOND)
                : new Measure(tenths % 600 / 10.0, MeasureUnit.SECOND);
        MeasureFormat f = MeasureFormat.getInstance(l, MeasureFormat.FormatWidth.WIDE);
        if (tenths < 600) return f.formatMeasures(s);
        Measure m = new Measure(tenths / 600, MeasureUnit.MINUTE);
        return tenths % 600 == 0 ? f.formatMeasures(m) : f.formatMeasures(m, s);
    }

    // ── where it is ────────────────────────────────────────────────────────────────────────────────────────────

    /**
     * Never empty and never out of sight: a reader skips what it cannot see, and most of a long film is off to one side.
     * Such a clip gets a sliver at that side until the reader is on it; then {@link Place#show} brings it in.
     */
    @NonNull
    private Rect box(@Nullable Stop s) {
        Rect seen = new Rect();
        if (!view.getLocalVisibleRect(seen) || seen.width() < 4 || seen.height() < 4) {
            seen.set(0, 0, Math.max(4, view.getWidth()), Math.max(4, view.getHeight()));
        }
        if (s == null) return new Rect(seen.left, seen.top, seen.left + 1, seen.top + 1);
        RectF bar = s.item == null ? null : place.bar(s.key);
        RectF r = new RectF(bar != null ? bar : place.strip(s.strip));
        if (s.item == null && s.track != null && !s.track.getItems().isEmpty()) {
            RectF first = place.bar(s.track.getItems().get(0).getId());         // the heading is as high as its own lane
            if (first != null) {
                r.top = first.top;
                r.bottom = first.bottom;
            }
        }
        int left = Math.max(seen.left, Math.min(Math.round(r.left), seen.right - 2));
        int top = Math.max(seen.top, Math.min(Math.round(r.top), seen.bottom - 2));
        return new Rect(left, top, Math.max(left + 2, Math.min(Math.round(r.right), seen.right)),
                Math.max(top + 2, Math.min(Math.round(r.bottom), seen.bottom)));
    }

    /** The reader has come to something: bring it into view. The playhead's time does not change. */
    @Override
    protected void onPopulateEventForVirtualView(int number, @NonNull AccessibilityEvent event) {
        super.onPopulateEventForVirtualView(number, event);
        if (event.getEventType() != AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) return;
        view.post(() -> {
            Stop s = stop(number);
            if (s == null || s.item == null) return;
            place.show(s.key, startMs(s));
            invalidateVirtualView(number);
        });
    }

    // ── what it can be asked to do ─────────────────────────────────────────────────────────────────────────────

    @Override
    protected boolean onPerformActionForVirtualView(int number, int action, @Nullable Bundle arguments) {
        Stop s = stop(number);
        if (s == null) return false;
        if (s.key.equals(PLAYHEAD)) return movePlayhead(number, action);
        if (s.item == null || host == null || host.busy()) return false;
        String id = s.key;
        if (action == AccessibilityNodeInfoCompat.ACTION_CLICK) {
            host.pick(id);
            boolean on = place.isPicked(id);
            say(sentence(on ? others(id) : 0, text(on ? R.string.tla_said_picked : R.string.tla_said_let_go)));
        } else if (action == R.id.tla_earlier || action == R.id.tla_later) {
            int way = action == R.id.tla_earlier ? -1 : 1;
            host.move(id, way, (moved, others, along) -> said(id, way, moved, others, along));
        } else if (action == R.id.tla_split) {
            int before = stops().size();
            long from = startMs(s);
            host.split(id);
            stops = null;
            if (stops().size() > before) {
                stayOnFirstHalf(number, id, s.strip, from);
                say(text(R.string.tla_said_split));
            }
        } else if (action == R.id.tla_delete) {
            int others = others(id);
            if (others > 0) say(count(R.plurals.tla_together, others));
            deleting = id;                      // said once it is really gone: there may be a question first
            host.delete(id);
            if (deleting != null) changed();
        } else {
            return false;
        }
        invalidateRoot();
        return true;
    }

    private void said(@NonNull String id, int way, long moved, int others, int along) {
        stops = null;
        Stop s = stops().get(id);
        if (s == null) return;
        String what = moved == 0L ? text(way < 0 ? R.string.tla_said_no_earlier : R.string.tla_said_no_later)
                : s.strip == FILM ? text(R.string.tla_said_place, s.number, s.of, time(startMs(s)))
                : text(R.string.tla_said_moved, time(startMs(s)));
        StringBuilder b = new StringBuilder(sentence(others, what));
        if (moved != 0L && along > 0) add(b, count(R.plurals.tla_said_went_along, along));
        say(b.toString());
        place.show(id, startMs(s));
        invalidateRoot();
    }

    /** "Together with 2 others. Moved to 4.5 seconds": who else it touches comes first. */
    @NonNull
    private String sentence(int others, @NonNull String what) {
        return others > 0 ? count(R.plurals.tla_together, others) + ". " + what : what;
    }

    /** Both halves of a cut may be new things; the reader stays where it was, on the one that starts there. */
    private void stayOnFirstHalf(int number, @NonNull String was, int strip, long fromMs) {
        if (stops().containsKey(was)) return;
        for (Stop s : stops().values()) {
            if (s.item == null || s.strip != strip || startMs(s) != fromMs || numbers.containsKey(s.key)) continue;
            numbers.remove(was);
            numbers.put(s.key, number);
            keys.put(number, s.key);
            return;
        }
    }

    private boolean movePlayhead(int number, int action) {
        long at = place.playheadMs(), to;
        if (action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD) to = Math.min(place.endMs(), at + SEEK_STEP_MS);
        else if (action == AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD) to = Math.max(0L, at - SEEK_STEP_MS);
        else if (action == R.id.tla_next_cut) to = next(cuts(), at, 1);
        else if (action == R.id.tla_previous_cut) to = next(cuts(), at, -1);
        else if (action == R.id.tla_next_mark) to = next(place.marks(), at, 1);
        else if (action == R.id.tla_previous_mark) to = next(place.marks(), at, -1);
        else return false;
        if (to >= 0) place.seek(to);
        long now = place.playheadMs();
        invalidateVirtualView(number);
        say(now == at ? text(R.string.tla_said_no_more) : time(now));
        return true;
    }

    @NonNull
    private List<Long> cuts() {
        List<Long> out = new ArrayList<>();
        Timeline tl = place.timeline();
        int n = tl == null ? 0 : FilmState.realCount(tl);
        for (int i = 0; i < n; i++) out.add(tl.getClipStartMs(i));
        return out;
    }

    /** The nearest of these after (+1) or before (-1) a time; -1 = none. */
    private static long next(@NonNull List<Long> times, long at, int way) {
        long best = -1L;
        for (long t : times) {
            if (way > 0 ? t > at && (best < 0 || t < best) : t < at && t > best) best = t;
        }
        return best;
    }

    // ── small change ───────────────────────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("deprecation") // the one way to say the result of an action that shows nothing by itself
    private void say(@NonNull String words) { view.announceForAccessibility(words); }

    @NonNull private AccessibilityActionCompat action(int id, int label) { return new AccessibilityActionCompat(id, text(label)); }
    @NonNull private String text(int res, Object... with) { return view.getResources().getString(res, with); }
    @NonNull private String count(int res, int n) { return view.getResources().getQuantityString(res, n, n); }
    private static void add(@NonNull StringBuilder b, @NonNull String sentence) { b.append(". ").append(sentence); }
}
