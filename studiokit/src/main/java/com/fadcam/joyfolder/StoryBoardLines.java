package com.fadcam.joyfolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A Story Board's cards changed by words (12-24): what holding and dragging a card, and its sheet's note, tags and Take off
 * the board do. One line each: "move 3 to 1", "remove beach", "note 2 = starts slowly", "tag 2 #opening", "untag 2 opening".
 * A card is its place in the story, or its name. All or nothing: a line that can't be done leaves the board as it was.
 */
public final class StoryBoardLines {
    private StoryBoardLines() { }

    /** A line that can't be done; the message is for a person. */
    public static final class Refused extends Exception {
        Refused(String why) { super(why); }
    }

    private static final Pattern MOVE = Pattern.compile("(?i)move\\s+(.+)\\s+to\\s+(?:place\\s+)?(\\d+|first|last|start|end|the start|the end)");
    private static final Pattern NOTE = Pattern.compile("(?is)note\\s+(.+?)\\s*=\\s*(.*)");
    private static final Pattern REMOVE = Pattern.compile("(?i)(?:remove|delete|take off)\\s+(.+)");
    private static final Pattern TAG = Pattern.compile("(?i)(tag|untag)\\s+(.+?)\\s+(?:#\\s*(.+)|(\\S+))");

    /** Does every line on {@code board} and says what each did ("already" lines say so); empty changes nothing. */
    public static List<String> run(StoryBoard board, List<String> lines, Function<StoryBoard.Card, String> name) throws Refused {
        one(board.copy(), lines, name);   // tried on a copy first
        return one(board, lines, name);
    }

    private static List<String> one(StoryBoard b, List<String> lines, Function<StoryBoard.Card, String> name) throws Refused {
        // "move 3 to 1", "remove 4": the numbers mean the board as it was read, not as the line before left it.
        final List<StoryBoard.Card> asRead = new ArrayList<>(b.cards());
        List<String> said = new ArrayList<>();
        for (String raw : lines) {
            String line = raw == null ? "" : raw.trim();
            if (line.isEmpty()) continue;
            Matcher m;
            if ((m = MOVE.matcher(line)).matches()) {
                StoryBoard.Card c = card(b, asRead, m.group(1), name);
                String to = m.group(2).toLowerCase(Locale.ROOT);
                int place = to.matches("\\d{1,6}") ? Integer.parseInt(to) : to.matches("first|(the )?start") ? 1 : b.cards().size();
                boolean moved = b.move(c.id, place);
                said.add(q(name.apply(c)) + (moved ? " is card " : " is already card ") + b.placeOf(c.id) + (moved ? " now." : "."));
            } else if ((m = NOTE.matcher(line)).matches()) {
                StoryBoard.Card c = card(b, asRead, m.group(1), name);
                String was = q(name.apply(c));
                String words = m.group(2).trim();
                boolean same = words.equals(c.note == null ? "" : c.note);
                if (!same) b.setNote(c.id, words);
                said.add(same ? "The note on " + was + " is already that." : words.isEmpty() ? "Cleared the note on " + was + "." : "Changed the note on " + was + ".");
            } else if ((m = REMOVE.matcher(line)).matches()) {
                StoryBoard.Card c = card(b, asRead, m.group(1), name);
                String was = q(name.apply(c));
                b.remove(c.id);
                said.add("Took " + was + " off the board" + (c.kind == StoryBoard.Kind.NOTE ? "." : "; its file stays in the Library."));
            } else if ((m = TAG.matcher(line)).matches()) {
                StoryBoard.Card c = card(b, asRead, m.group(2), name);
                String tag = (m.group(3) != null ? m.group(3) : m.group(4)).trim();
                boolean on = m.group(1).equalsIgnoreCase("tag");
                boolean done = on ? b.tag(c.id, tag) : b.untag(c.id, tag);
                said.add(q(name.apply(c)) + (done ? on ? " is tagged #" + tag + "." : " lost the tag #" + tag + "."
                        : on ? " already has the tag #" + tag + "." : " has no tag #" + tag + "."));
            } else {
                throw new Refused("I don't know “" + line + "”. Say: move <card> to <place>, remove <card>, note <card> = <words>, tag <card> #<tag>, or untag <card> #<tag>.");
            }
        }
        return said;
    }

    private static String q(String s) { return "“" + (s == null ? "" : s.length() > 60 ? StoryBoard.clip(s, 57).trim() + "…" : s) + "”"; }

    private static StoryBoard.Card card(StoryBoard b, List<StoryBoard.Card> asRead, String ref, Function<StoryBoard.Card, String> name) throws Refused {
        String r = ref.trim().replaceFirst("(?i)^(card|number)\\s+(?=\\d)", "").replaceAll("^[\"“]|[\"”]$", "");
        if (r.matches("\\d{1,6}")) {
            int n = Integer.parseInt(r);
            if (n < 1 || n > asRead.size()) throw new Refused("There is no card " + n + ": the board has " + asRead.size() + ". Nothing changed.");
            return still(b, asRead.get(n - 1), r);
        }
        List<StoryBoard.Card> same = new ArrayList<>(), part = new ArrayList<>();
        String want = r.toLowerCase(Locale.ROOT);
        for (StoryBoard.Card c : asRead) {
            String n = String.valueOf(name.apply(c)).toLowerCase(Locale.ROOT);
            if (n.equals(want)) same.add(c);
            else if (n.contains(want)) part.add(c);
        }
        List<StoryBoard.Card> hit = same.isEmpty() ? part : same;
        if (hit.size() == 1) return still(b, hit.get(0), r);
        if (hit.isEmpty()) throw new Refused("No card is called “" + r + "”. Nothing changed.");
        StringBuilder places = new StringBuilder();
        for (StoryBoard.Card c : hit) places.append(places.length() == 0 ? "" : ", ").append(asRead.indexOf(c) + 1);
        throw new Refused("More than one card fits “" + r + "”: cards " + places + ". Which one? Nothing changed.");
    }

    private static StoryBoard.Card still(StoryBoard b, StoryBoard.Card c, String ref) throws Refused {
        if (b.card(c.id) == null) throw new Refused("“" + ref + "” is named twice, and the first line took it off. Nothing changed.");
        return c;
    }
}
