package com.fadcam.joyfolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * One Story Board (FLD-d): cards pinned from the Library, in story order, with tags and notes.
 *
 * <p>A card never holds a copy of anything. A FILE card points at a file in the Joy Creator folder
 * by path plus fingerprint, so a rename or move is found again ({@link StoryBoards#relink}) and
 * deleting a card never touches the file. A SNAPSHOT card points at one of Detect's snapshots by its
 * database id. A NOTE card is text written on the board.</p>
 *
 * <p>The list order is the story order (the rough cut's order). Every change is one method call, so
 * the screen's Undo can keep a {@link #copy()} from before each call: one press, one step.</p>
 *
 * <p>Plain Java, no Android, so the rules are tested off the phone (tools/joyfolder-tests).</p>
 */
public final class StoryBoard {

    public static final int FORMAT = 1;
    public static final int MAX_CARDS = 500;
    public static final int MAX_TAG = 40;
    public static final int MAX_NOTE = 4000;
    public static final int MAX_NAME = 80;

    public enum Kind { FILE, SNAPSHOT, NOTE }

    public static final class Card {
        public final String id;
        public final Kind kind;
        /** FILE: the file's path in the Joy Creator folder (updated by relink). */
        public String rel;
        /** FILE: {@link Fingerprint} of the file when pinned, or null if it could not be read. */
        public String fingerprint;
        /** SNAPSHOT: Detect's snapshot id (its {@code snapshot_uid}). */
        public String snapshot;
        /** NOTE: the text. Any card may carry a note; for a NOTE card it is the card. */
        public String note;
        public final List<String> tags = new ArrayList<>();
        /** FILE: true when relink could not find the file any more (shown as missing, never dropped). */
        public boolean missing;

        Card(String id, Kind kind) {
            this.id = id;
            this.kind = kind;
        }

        Card copy() {
            return copyAs(id);
        }

        Card copyAs(String newId) {
            Card c = new Card(newId, kind);
            c.rel = rel;
            c.fingerprint = fingerprint;
            c.snapshot = snapshot;
            c.note = note;
            c.tags.addAll(tags);
            c.missing = missing;
            return c;
        }
    }

    public final String id;
    public String name;
    public final long created;
    /** Detect's own board (owner's pick J2): Detect's door opens it and its pins land on it. One per folder. */
    public boolean detect;
    private final List<Card> cards = new ArrayList<>();
    private int nextCard = 1;

    StoryBoard(String id, String name, long created) {
        this.id = id;
        this.name = name;
        this.created = created;
    }

    /** The cards in story order (read-only). */
    public List<Card> cards() {
        return Collections.unmodifiableList(cards);
    }

    public Card card(String cardId) {
        for (Card c : cards) if (c.id.equals(cardId)) return c;
        return null;
    }

    /** 1-based place in the story, or 0 when the card is not on this board. */
    public int placeOf(String cardId) {
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).id.equals(cardId)) return i + 1;
        return 0;
    }

    /** The FILE card for {@code rel}, or null. */
    public Card cardFor(String rel) {
        for (Card c : cards) if (c.kind == Kind.FILE && rel.equals(c.rel)) return c;
        return null;
    }

    public boolean isPinned(String rel) {
        return cardFor(rel) != null;
    }

    /** No more cards fit. */
    public boolean isFull() {
        return cards.size() >= MAX_CARDS;
    }

    // ── changes (each one is one undo step) ─────────────────────────────

    /** False when the name is blank or the one it has. */
    public boolean rename(String to) {
        String n = cleanName(to);
        if (n.isEmpty() || n.equals(name)) return false;
        name = n;
        return true;
    }

    /** A board's name as it is kept: trimmed, and no longer than {@link #MAX_NAME}. */
    public static String cleanName(String name) {
        return clip(name == null ? "" : name.trim(), MAX_NAME);
    }

    /** Pin a file at the end of the story. A file already on the board is not pinned twice: its card is returned. */
    public Card pin(String rel, String fingerprint) {
        Card had = cardFor(rel);
        if (had != null) return had;
        if (rel == null || rel.isEmpty() || rel.startsWith(JoyFolder.HIDDEN) || cards.size() >= MAX_CARDS) return null;
        Card c = new Card(newId(), Kind.FILE);
        c.rel = rel;
        c.fingerprint = fingerprint;
        cards.add(c);
        return c;
    }

    /** Pin one of Detect's snapshots; once per snapshot. */
    public Card pinSnapshot(String snapshotUid) {
        if (snapshotUid == null || snapshotUid.trim().isEmpty()) return null;
        for (Card c : cards) if (c.kind == Kind.SNAPSHOT && snapshotUid.equals(c.snapshot)) return c;
        if (cards.size() >= MAX_CARDS) return null;
        Card c = new Card(newId(), Kind.SNAPSHOT);
        c.snapshot = snapshotUid;
        cards.add(c);
        return c;
    }

    /** A note card at {@code place} (1-based; anything out of range puts it at the end). */
    public Card addNote(String text, int place) {
        if (cards.size() >= MAX_CARDS) return null;
        Card c = new Card(newId(), Kind.NOTE);
        c.note = clip(text, MAX_NOTE);
        int at = place >= 1 && place <= cards.size() ? place - 1 : cards.size();
        cards.add(at, c);
        return c;
    }

    /** The words of a card's note, or none. False when that is what it says already. */
    public boolean setNote(String cardId, String text) {
        Card c = card(cardId);
        if (c == null) return false;
        String t = text == null || text.trim().isEmpty() ? null : clip(text, MAX_NOTE);
        if (c.kind == Kind.NOTE && t == null) t = "";
        if (java.util.Objects.equals(t, c.note)) return false;   // left as it was: no step for Undo
        c.note = t;
        return true;
    }

    /**
     * Puts on this board, at the end, the cards {@code read} has that are not among {@code known} (the ids both had
     * before): pinned from somewhere else while this one was being changed. Returns how many
     * found no room (the board is full), for the person to be told.
     */
    public int adopt(StoryBoard read, java.util.Set<String> known) {
        int noRoom = 0;
        for (Card c : read.cards) {
            if (known.contains(c.id) || shows(c)) continue;
            if (isFull()) noRoom++;
            else cards.add(c.copyAs(newId()));   // the same id may have gone to a card made here meanwhile
        }
        return noRoom;
    }

    /**
     * This board from before a change, as Undo is to show it on the board as it is {@code now}: only that change is
     * taken back. {@code after} is the ids the change left on the board, so a card in neither was pinned since and
     * stays, at the end, and one in both that is gone now was unpinned since and stays off. Where a card's file is, is
     * no change of the person's either. Null when there is no room for them all.
     */
    StoryBoard undone(StoryBoard now, java.util.Set<String> after) {
        StoryBoard b = copy();
        b.cards.removeIf(c -> after.contains(c.id) && now.card(c.id) == null);
        for (Card c : b.cards) {
            Card is = now.card(c.id);
            if (is == null || is.kind != Kind.FILE || c.kind != Kind.FILE) continue;
            c.rel = is.rel;
            c.fingerprint = is.fingerprint;
            c.missing = is.missing;
        }
        for (Card c : now.cards) {
            if (card(c.id) == null && !after.contains(c.id) && !b.shows(c)) b.cards.add(c.copy());
        }
        b.nextCard = Math.max(nextCard, now.nextCard);   // a new card never takes the number of one taken off
        return b.cards.size() > MAX_CARDS ? null : b;
    }

    /** The file or snapshot of {@code other} is on this board already. */
    private boolean shows(Card other) {
        for (Card c : cards) {
            if (c.kind != other.kind) continue;
            if (c.kind == Kind.FILE && c.rel.equals(other.rel)) return true;
            if (c.kind == Kind.SNAPSHOT && c.snapshot.equals(other.snapshot)) return true;
        }
        return false;
    }

    /** Take a card off the board. The file it points at is never touched. */
    public boolean remove(String cardId) {
        return cards.removeIf(c -> c.id.equals(cardId));
    }

    /** Unpin a file by path. */
    public boolean unpin(String rel) {
        Card c = cardFor(rel);
        return c != null && remove(c.id);
    }

    /** Move a card to {@code place} (1-based, clamped). False when nothing moved. */
    public boolean move(String cardId, int place) {
        int from = placeOf(cardId) - 1;
        if (from < 0) return false;
        int to = Math.max(0, Math.min(cards.size() - 1, place - 1));
        if (to == from) return false;
        cards.add(to, cards.remove(from));
        return true;
    }

    /** Tag a card. Tags are trimmed, compared without case, and kept once. */
    public boolean tag(String cardId, String tag) {
        Card c = card(cardId);
        String t = cleanTag(tag);
        if (c == null || t == null) return false;
        for (String have : c.tags) if (have.equalsIgnoreCase(t)) return false;
        c.tags.add(t);
        return true;
    }

    public boolean untag(String cardId, String tag) {
        Card c = card(cardId);
        return c != null && tag != null && c.tags.removeIf(t -> t.equalsIgnoreCase(tag.trim()));
    }

    /** Every tag on the board, once each, in the order first used. */
    public List<String> tags() {
        List<String> out = new ArrayList<>();
        for (Card c : cards) {
            for (String t : c.tags) {
                boolean seen = false;
                for (String o : out) if (o.equalsIgnoreCase(t)) { seen = true; break; }
                if (!seen) out.add(t);
            }
        }
        return out;
    }

    /** Cards carrying {@code tag}, in story order. */
    public List<Card> withTag(String tag) {
        List<Card> out = new ArrayList<>();
        for (Card c : cards) for (String t : c.tags) if (t.equalsIgnoreCase(tag)) { out.add(c); break; }
        return out;
    }

    /** The files in story order, for Send to Studio (missing files and non-file cards left out). */
    public List<String> filesInOrder() {
        List<String> out = new ArrayList<>();
        for (Card c : cards) if (c.kind == Kind.FILE && !c.missing && c.rel != null) out.add(c.rel);
        return out;
    }

    /** A deep copy, for Undo. */
    public StoryBoard copy() {
        StoryBoard b = new StoryBoard(id, name, created);
        b.detect = detect;
        for (Card c : cards) b.cards.add(c.copy());
        b.nextCard = nextCard;
        return b;
    }

    // ── file form ────────────────────────────────────────────────────────

    public byte[] toBytes() {
        JsonObject o = new JsonObject();
        o.addProperty("format", "joy-storyboard");
        o.addProperty("version", FORMAT);
        o.addProperty("id", id);
        o.addProperty("name", name);
        o.addProperty("created", created);
        o.addProperty("next", nextCard);
        if (detect) o.addProperty("detect", true);
        JsonArray arr = new JsonArray();
        for (Card c : cards) {
            JsonObject j = new JsonObject();
            j.addProperty("id", c.id);
            j.addProperty("kind", c.kind.name().toLowerCase(Locale.ROOT));
            if (c.rel != null) j.addProperty("rel", c.rel);
            if (c.fingerprint != null) j.addProperty("fingerprint", c.fingerprint);
            if (c.kind == Kind.SNAPSHOT) j.addProperty("snapshot", c.snapshot);
            if (c.note != null) j.addProperty("note", c.note);
            if (c.missing) j.addProperty("missing", true);
            if (!c.tags.isEmpty()) {
                JsonArray t = new JsonArray();
                for (String s : c.tags) t.add(s);
                j.add("tags", t);
            }
            arr.add(j);
        }
        o.add("cards", arr);
        return o.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Read a board file. Unknown fields are ignored; unreadable cards are skipped; null when it is not a board. */
    public static StoryBoard parse(byte[] data) {
        try {
            JsonObject o = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!"joy-storyboard".equals(str(o, "format"))) return null;
            String id = str(o, "id");
            if (id == null || !StoryBoards.validId(id)) return null;
            String name = str(o, "name");
            StoryBoard b = new StoryBoard(id, name == null || name.trim().isEmpty() ? "Story Board" : name,
                    o.has("created") ? o.get("created").getAsLong() : 0L);
            JsonElement cs = o.get("cards");
            if (cs != null && cs.isJsonArray()) {
                for (JsonElement e : cs.getAsJsonArray()) {
                    if (b.cards.size() >= MAX_CARDS) break;
                    Card c = readCard(e);
                    if (c != null && b.card(c.id) == null) b.cards.add(c);
                }
            }
            b.detect = o.has("detect") && o.get("detect").getAsBoolean();
            int next = o.has("next") ? o.get("next").getAsInt() : 1;
            for (Card c : b.cards) {
                if (c.id.startsWith("c")) {
                    try { next = Math.max(next, Integer.parseInt(c.id.substring(1)) + 1); } catch (NumberFormatException ignored) { }
                }
            }
            b.nextCard = next;
            return b;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Card readCard(JsonElement e) {
        if (e == null || !e.isJsonObject()) return null;
        JsonObject j = e.getAsJsonObject();
        String id = str(j, "id");
        String k = str(j, "kind");
        if (id == null || id.isEmpty() || k == null) return null;
        Kind kind;
        try { kind = Kind.valueOf(k.toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException x) { return null; }
        Card c = new Card(id, kind);
        c.rel = str(j, "rel");
        c.fingerprint = str(j, "fingerprint");
        c.note = str(j, "note");
        if (c.note != null) c.note = clip(c.note, MAX_NOTE);
        c.missing = j.has("missing") && j.get("missing").getAsBoolean();
        if (kind == Kind.FILE && (c.rel == null || c.rel.isEmpty() || c.rel.startsWith(JoyFolder.HIDDEN))) return null;
        if (kind == Kind.SNAPSHOT) {
            c.snapshot = str(j, "snapshot");
            if (c.snapshot == null || c.snapshot.trim().isEmpty()) return null;
        }
        if (kind == Kind.NOTE && c.note == null) c.note = "";
        JsonElement t = j.get("tags");
        if (t != null && t.isJsonArray()) {
            for (JsonElement te : t.getAsJsonArray()) {
                String s = te.isJsonPrimitive() ? cleanTag(te.getAsString()) : null;
                if (s == null) continue;
                boolean dup = false;
                for (String have : c.tags) if (have.equalsIgnoreCase(s)) { dup = true; break; }
                if (!dup) c.tags.add(s);
            }
        }
        return c;
    }

    private String newId() {
        return "c" + (nextCard++);
    }

    static String cleanTag(String tag) {
        if (tag == null) return null;
        String t = tag.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) return null;
        return clip(t, MAX_TAG);
    }

    /** At most {@code max} characters, never ending in half an emoji (it was saved as a question mark). */
    static String clip(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max > 0 && Character.isHighSurrogate(s.charAt(max - 1)) ? max - 1 : max);
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }
}
