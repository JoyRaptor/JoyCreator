package cc.joycreator.wiki;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.ChromaKey;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The credit on a Wikipedia card, and the check that the film still gives it.
 *
 * <p>CC BY-SA 4.0 section 3(a) asks for the author, a link, the licence with its address, and word that changes were made;
 * Wikimedia's Terms of Use (7) accept a link to the article as naming its authors. The credit always says "adapted and
 * shortened": that is true of the card as it is made, and stays true when the person rewrites the points. The picture is
 * used as it is, so its line says nothing of changes until {@link #changed} sees one.</p>
 */
public final class CardCredit {

    private CardCredit() { }

    /** The credit's few words, in the app's language. */
    public interface Words {
        /** Adapted and shortened from the article {@code title} by Wikipedia contributors. */
        @NonNull String text(@NonNull String title);
        /** Picture {@code name} by {@code author}. */
        @NonNull String picture(@NonNull String name, @NonNull String author);
        /** The picture was changed. */
        @NonNull String pictureChanged();
    }

    @NonNull
    public static String of(@NonNull WikiSource s, boolean pictureChanged, @NonNull Words w) {
        WikiSource.Article a = s.article;
        StringBuilder out = new StringBuilder(w.text(title(a.title)))
                .append('\n').append(a.link())
                .append('\n').append(a.licence).append(" \u00b7 ").append(a.licenceUrl);
        WikiSource.Picture p = s.picture;
        if (p != null) {
            out.append('\n').append(w.picture(p.name, p.author));
            if (pictureChanged) out.append(" \u00b7 ").append(w.pictureChanged());
            out.append('\n').append(p.link)
                    .append('\n').append(p.licence);
            if (!p.licenceUrl.equals(p.link)) out.append(" \u00b7 ").append(p.licenceUrl);
        }
        return out.toString();
    }

    /** Shortened. After right-to-left words a direction mark keeps the sign of it at their end, though the line around them runs left to right. */
    private static String title(String whole) {
        String t = WikiRead.shorten(whole, 80);
        if (t.equals(whole) || t.length() < 2) return t;
        byte d = Character.getDirectionality(t.codePointBefore(t.length() - 1));
        return d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC ? t + '\u200f' : t;
    }

    /** One card whose parts are in the film without all of its credit. */
    public static final class Missing {
        /** From a part still in the film. */
        @NonNull public final WikiSource source;
        /** The credit object when it is still there (rewritten or hidden), else null. */
        @Nullable public final TextOverlayItem credit;
        public final boolean pictureChanged;
        public final long startMs, endMs;

        Missing(WikiSource source, TextOverlayItem credit, boolean pictureChanged, long startMs, long endMs) {
            this.source = source;
            this.credit = credit;
            this.pictureChanged = pictureChanged;
            this.startMs = startMs;
            this.endMs = endMs;
        }
    }

    /** The first card that lacks its credit, or null. Any words in the film count, so the credit may move to an end title. */
    @Nullable
    public static Missing missing(@NonNull Timeline tl, @NonNull Words w) {
        StringBuilder shown = new StringBuilder();
        Map<String, Card> cards = new LinkedHashMap<>();
        for (TextOverlayItem o : tl.getTextOverlays()) {
            boolean seen = !o.isHidden() && CardPlace.shown(tl, o) && !o.isProxy() && o.getOpacity() > 0.05f;
            if (seen && !o.isImage() && !o.isDocument()) shown.append(o.getText()).append('\n');
            WikiSource s = o.getWikiSource();
            if (s == null) continue;
            Card c = cards.get(s.card);
            if (c == null) cards.put(s.card, c = new Card());
            c.add(o, s, seen);
        }
        String all = squash(shown.toString());
        for (Card c : cards.values()) {
            if (c.part == null || c.credited(all, w)) continue;
            return new Missing(c.picture == null ? withoutPicture(c.part) : c.part, c.credit, c.pictureChanged, c.startMs, c.endMs);
        }
        return null;
    }

    /** Is the picture shown otherwise than its author made it? Only its place, size, turn and fades are left out of account. */
    static boolean changed(@NonNull TextOverlayItem o, @NonNull WikiSource.Picture p) {
        String uri = o.getImageUri();
        return uri == null || !new java.io.File(uri).getName().equals(p.file) || o.hasActiveFx() || o.hasExportMask() || o.hasMesh() || o.hasCornerPin()
                || o.hasMirror() || !"NORMAL".equals(o.getOverlayBlendMode()) || ChromaKey.isActive(o.getCompositing())
                || Math.abs(o.getScaleX() - o.getScaleY()) > 0.01f;
    }

    private static WikiSource withoutPicture(WikiSource s) {
        return new WikiSource(s.card, s.role, s.article, null);
    }

    /** Line breaks and letter case are the person's to choose. */
    private static String squash(String s) { return s.replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT); }

    private static final class Card {
        WikiSource part, picture;
        TextOverlayItem credit;
        boolean words, pictureChanged;
        long startMs = Long.MAX_VALUE, endMs;

        void add(TextOverlayItem o, WikiSource s, boolean seen) {
            if (WikiSource.CREDIT.equals(s.role)) {
                if (credit == null) credit = o;
                return;
            }
            if (!seen) return;
            if (part == null) part = s;
            startMs = Math.min(startMs, o.getStartMs());
            endMs = Math.max(endMs, o.getEndMs());
            if (WikiSource.PICTURE.equals(s.role) && s.picture != null) {
                picture = s;
                part = s;
                pictureChanged |= changed(o, s.picture);
            } else {
                words = true;
            }
        }

        boolean credited(String all, Words w) {
            WikiSource.Article a = part.article;
            if (words && !has(all, a.link(), a.licence, a.licenceUrl)) return false;
            if (picture == null) return true;
            WikiSource.Picture p = picture.picture;
            return has(all, p.author, p.link, p.licence, p.licenceUrl) && (!pictureChanged || has(all, w.pictureChanged()));
        }

        private static boolean has(String all, String... each) {
            // A line break inside an address or a name, the card's own or the person's, takes nothing from the credit.
            String tight = all.replace(" ", "");
            for (String e : each) if (!all.contains(squash(e)) && !tight.contains(squash(e).replace(" ", ""))) return false;
            return true;
        }
    }
}
