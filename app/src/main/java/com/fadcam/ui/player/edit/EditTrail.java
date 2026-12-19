package com.fadcam.ui.player.edit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which files the player toolkit wrote, and from what (PTK-trail, owner 12-17; PTK-r 12-18): edits are a recipe on
 * the original ({@link EditStack}), so files exist only when asked for: "Save as new video", a shrunk copy to send, a
 * GIF. After several saved versions of one original Joybot offers to tidy the older ones. Only versions recorded here
 * are ever offered for removal (never a GIF or a copy to send, never a file the toolkit did not make); the original
 * goes only when you pick "only the newest". Keys are the files' places in the Joy Creator folder (or their links
 * when outside it). Pure; {@code TrailStore} keeps it on the phone.
 */
public final class EditTrail {

    /** Saved versions of one original before the first offer, and again after each answer. */
    public static final int OFFER_EVERY = 3;
    /** The tool of a "Save as new video" file: the only kind the offer counts. */
    public static final String SAVE_NEW = "save_new";

    public enum Choice { KEEP_ORIGINAL_AND_FINAL, ONLY_FINAL, DONT_TOUCH }

    static final class Link {
        final String copy, from, root, tool;
        final long at;
        boolean gone;

        Link(String copy, String from, String root, String tool, long at, boolean gone) {
            this.copy = copy;
            this.from = from;
            this.root = root;
            this.tool = tool;
            this.at = at;
            this.gone = gone;
        }
    }

    /** What Joybot offers: the original, the newest copy, and the copies in between it would remove. */
    public static final class Offer {
        public final String original, last;
        public final List<String> between;

        Offer(String original, String last, List<String> between) {
            this.original = original;
            this.last = last;
            this.between = between;
        }
    }

    private final Map<String, Link> links = new LinkedHashMap<>();
    /** Per original: how many edits there were when Joybot last asked. */
    private final Map<String, Integer> asked = new LinkedHashMap<>();

    /** A new copy {@code copy} was made from {@code from} by {@code tool}. */
    public void made(String copy, String from, String tool, long at) {
        Link parent = links.get(from);
        String root = parent != null ? parent.root : from;
        links.put(copy, new Link(copy, from, root, tool, at, false));
    }

    /** True when this file is a copy the toolkit made (and still there). */
    public boolean madeHere(String key) {
        Link l = links.get(key);
        return l != null && !l.gone;
    }

    /** The original a copy came from (itself when it is not a copy). */
    public String originalOf(String key) {
        Link l = links.get(key);
        return l != null ? l.root : key;
    }

    /** The copy {@code key} was made from, or null. */
    public String madeFrom(String key) {
        Link l = links.get(key);
        return l != null ? l.from : null;
    }

    /** Every copy of this original still there, oldest first. */
    public List<String> copiesOf(String original) {
        List<String> out = new ArrayList<>();
        for (Link l : links.values()) if (!l.gone && l.root.equals(original)) out.add(l.copy);
        return out;
    }

    /** Saved versions of this original still there, oldest first. */
    public List<String> versionsOf(String original) {
        List<String> out = new ArrayList<>();
        for (Link l : links.values()) if (!l.gone && SAVE_NEW.equals(l.tool) && l.root.equals(original)) out.add(l.copy);
        return out;
    }

    /** Every saved version of this original ever made (gone ones too): what the offer counts from. */
    private int versionsMade(String original) {
        int n = 0;
        for (Link l : links.values()) if (SAVE_NEW.equals(l.tool) && l.root.equals(original)) n++;
        return n;
    }

    /** Forgets every file made from this original and when Joybot last asked about it (the count starts again). */
    public void forget(String original) {
        links.values().removeIf(l -> l.root.equals(original));
        asked.remove(original);
    }

    /** The offer to make now that version {@code last} was saved, or null (too few, or asked too recently). */
    public Offer offer(String last) {
        Link l = links.get(last);
        if (l == null || l.gone || !SAVE_NEW.equals(l.tool)) return null;
        String root = l.root;
        int made = versionsMade(root);
        Integer before = asked.get(root);
        if (made < OFFER_EVERY || (before != null && made - before < OFFER_EVERY)) return null;
        List<String> between = versionsOf(root);
        between.remove(last);
        if (between.isEmpty()) return null;
        return new Offer(root, last, between);
    }

    /** Joybot's question, in plain words. */
    public static String offerWords(Offer o) {
        int x = o.between.size();
        return "You've saved a few versions of this. Keep only your original and the newest, and remove the "
                + (x == 1 ? "1 older saved version" : x + " older saved versions") + "? Or only the newest?"
                + " Or I don't touch anything. (Removed ones go to Recently deleted.)";
    }

    /** Joybot asked (whatever the answer): the next offer waits for {@link #OFFER_EVERY} more saved versions. */
    public void askedNow(String last) { String r = originalOf(last); asked.put(r, versionsMade(r)); }

    /**
     * What a choice removes: the copies in between, plus the original for "only the final" (when
     * {@code originalRemovable}: a file of the Joy Creator folder). Never a file the toolkit did not make otherwise.
     */
    public static List<String> toRemove(Offer o, Choice c, boolean originalRemovable) {
        List<String> out = new ArrayList<>();
        if (c == Choice.DONT_TOUCH) return out;
        out.addAll(o.between);
        if (c == Choice.ONLY_FINAL && originalRemovable) out.add(o.original);
        return out;
    }

    /** It went to Recently deleted (or was taken back by Undo). */
    public void gone(String key) {
        Link l = links.get(key);
        if (l != null) l.gone = true;
    }

    /** It came back (Undo of a removal). */
    public void back(String key) {
        Link l = links.get(key);
        if (l != null) l.gone = false;
    }

    /** A file was renamed or moved: its links follow it. */
    public void renamed(String was, String now) {
        Map<String, Link> copy = new LinkedHashMap<>();
        for (Link l : links.values()) {
            String c = l.copy.equals(was) ? now : l.copy;
            String f = l.from.equals(was) ? now : l.from;
            String r = l.root.equals(was) ? now : l.root;
            copy.put(c, new Link(c, f, r, l.tool, l.at, l.gone));
        }
        links.clear();
        links.putAll(copy);
        if (asked.containsKey(was)) asked.put(now, asked.remove(was));
    }

    // ── kept as plain text lines (no JSON library needed in the harness) ─────

    public String save() {
        StringBuilder b = new StringBuilder();
        for (Link l : links.values()) {
            b.append("L\t").append(esc(l.copy)).append('\t').append(esc(l.from)).append('\t').append(esc(l.root))
                    .append('\t').append(esc(l.tool)).append('\t').append(l.at).append('\t').append(l.gone ? 1 : 0).append('\n');
        }
        for (Map.Entry<String, Integer> e : asked.entrySet())
            b.append("A\t").append(esc(e.getKey())).append('\t').append(e.getValue()).append('\n');
        return b.toString();
    }

    public static EditTrail load(String text) {
        EditTrail t = new EditTrail();
        if (text == null) return t;
        for (String line : text.split("\n")) {
            String[] p = line.split("\t", -1);
            try {
                if (p.length == 7 && "L".equals(p[0])) {
                    t.links.put(un(p[1]), new Link(un(p[1]), un(p[2]), un(p[3]), un(p[4]), Long.parseLong(p[5]), "1".equals(p[6])));
                } else if (p.length == 3 && "A".equals(p[0])) {
                    t.asked.put(un(p[1]), Integer.parseInt(p[2]));
                }
            } catch (NumberFormatException ignored) {
                // a damaged line is skipped, never the whole trail
            }
        }
        return t;
    }

    /** Oldest links dropped past this many (a trail is for recent work). */
    public void trim(int max) {
        while (links.size() > max) links.remove(links.keySet().iterator().next());
    }

    private static String esc(String s) { return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n"); }

    private static String un(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char d = s.charAt(++i);
                b.append(d == 't' ? '\t' : d == 'n' ? '\n' : d);
            } else b.append(c);
        }
        return b.toString();
    }
}
