package cc.joycreator.wiki;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.layers.LayerTrackDef;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.pick.Together;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Puts a card, or a lost credit, on the timeline as one step: a lane of its own for each part, on top, all kept together. */
public final class CardPlace {

    private final List<Runnable> redo = new ArrayList<>(), undo = new ArrayList<>();

    private CardPlace() { }

    public void redo() { for (Runnable r : redo) r.run(); }

    public void undo() { for (int i = undo.size() - 1; i >= 0; i--) undo.get(i).run(); }

    /** Done when this returns. {@code card} is back to front; {@code names} are its lanes' names, in the same order. */
    @NonNull
    public static CardPlace add(@NonNull Timeline tl, @NonNull List<TextOverlayItem> card, @NonNull List<String> names) {
        CardPlace p = new CardPlace();
        Set<String> ids = new LinkedHashSet<>();
        for (int i = 0; i < card.size(); i++) {
            p.lane(tl, card.get(i), names.get(i));
            ids.add(card.get(i).getId());
        }
        p.join(tl, ids);
        return p;
    }

    /** Makes the credit true again: the person's own credit object gets its words back, or a new one is made. */
    @Nullable
    public static CardPlace putBack(@NonNull Timeline tl, @NonNull CardCredit.Words words, @NonNull ExplainerCard layout, @NonNull String name) {
        CardPlace p = new CardPlace();
        Set<String> done = new LinkedHashSet<>();
        for (CardCredit.Missing m = CardCredit.missing(tl, words); m != null && done.add(m.source.card); m = CardCredit.missing(tl, words)) {
            final String text = CardCredit.of(m.source, m.pictureChanged, words);
            // Its lane may be hidden, or it may show at another time: a new one is then the plain way.
            if (m.credit != null && shown(tl, m.credit)) {
                final TextOverlayItem o = m.credit;
                final String before = o.getText();
                final boolean hidden = o.isHidden();
                final float opacity = o.getOpacity();
                p.now(() -> { o.setText(text); o.setHidden(false); o.setOpacity(1f); },
                        () -> { o.setText(before); o.setHidden(hidden); o.setOpacity(opacity); });
                continue;
            }
            TextOverlayItem o = layout.credit(m.source, rightToLeft(m.source.article.title), text);
            o.setTimeRange(m.startMs, m.endMs);
            p.lane(tl, o, name);
            Set<String> ids = new LinkedHashSet<>();
            for (TextOverlayItem other : tl.getTextOverlays()) {
                if (other.getWikiSource() != null && other.getWikiSource().card.equals(m.source.card)) ids.add(other.getId());
            }
            p.join(tl, ids);
        }
        return p.redo.isEmpty() ? null : p;
    }

    /** Does its lane show? */
    static boolean shown(@NonNull Timeline tl, @NonNull TextOverlayItem o) {
        com.fadcam.ui.faditor.layers.TrackFlags f = tl.getTrackFlags(o.getLayerId() == null ? "text" : o.getLayerId());
        return f == null || !f.hidden;
    }

    private void lane(Timeline tl, TextOverlayItem o, String name) {
        final String id = tl.createLayerTrack(TrackKind.LAYER, name);
        final LayerTrackDef def = tl.getLayerTrackDef(id);
        final int z = top(tl) + 1;
        tl.removeLayerTrackDef(id);
        o.setLayerId(id);
        o.setName(name);
        now(() -> {
            tl.restoreLayerTrackDef(def);
            tl.getOrCreateTrackFlags(id).zIndex = z;
            tl.addTextOverlay(o);
        }, () -> {
            tl.removeTextOverlay(o);
            tl.removeLayerTrackDef(id);
            tl.setTrackFlags(id, null);
        });
    }

    private void join(Timeline tl, Set<String> ids) {
        Together.Step s = Together.join(tl, ids);
        if (s == null) return;
        redo.add(s::redo);
        undo.add(s::undo);
    }

    private void now(Runnable does, Runnable undoes) {
        does.run();
        redo.add(does);
        undo.add(undoes);
    }

    private static int top(Timeline tl) {
        List<Integer> z = new ArrayList<>();
        for (Track t : tl.getVisualBand()) z.add(t.getZIndex());
        return z.isEmpty() ? 0 : Collections.max(z);
    }

    /** By its first letter that has a direction. */
    static boolean rightToLeft(@NonNull String s) {
        for (int i = 0; i < s.length(); i++) {
            byte d = Character.getDirectionality(s.charAt(i));
            if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return true;
        }
        return false;
    }
}
