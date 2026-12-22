package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Only the help that fits the question goes to the model (BOT2-b). The whole {@link HelpBook} is about
 * 56,000 characters, which every request used to carry; now a request carries the few topics its words
 * match (the book's own matcher), the previous message's topics (so "yes" or "how?" keeps them), and an
 * index of every other topic id, which the model can read with the {@code help_topic} action.
 * Nothing matched and nothing carried: the room's own first few topics. Pure Java, tested off-device.
 */
public final class HelpPick {
    private HelpPick() { }

    /** Topics a message's own words bring in. */
    static final int MAX_PICKED = 3;
    /** Topics a room brings in when nothing matched. */
    static final int ROOM_FALLBACK = 4;

    /** The topic ids the words of {@code text} match, best first (at most {@link #MAX_PICKED}). */
    @NonNull
    public static List<String> matches(@NonNull String text) { return matches(text, IdeaEngine.Room.LOBBY); }

    /** {@link #matches(String)} asked in {@code room}: its own topics win between ones that fit about as well. */
    @NonNull
    public static List<String> matches(@NonNull String text, @NonNull IdeaEngine.Room room) {
        String q = HelpBook.normalise(text);
        List<HelpBook.Topic> hits = new ArrayList<>();
        List<Integer> scores = new ArrayList<>();
        for (HelpBook.Topic t : HelpBook.TOPICS) {
            if (!HelpBook.shown(t)) continue;
            int s = HelpBook.score(t, q);
            if (s == 0) continue;
            s += HelpBook.here(t, room);
            int at = 0;
            while (at < scores.size() && scores.get(at) >= s) at++;   // stable: book order on a tie
            hits.add(at, t);
            scores.add(at, s);
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < hits.size() && out.size() < MAX_PICKED; i++) out.add(hits.get(i).id);
        return out;
    }

    /**
     * The topics this request is sent: its own matches, then the previous message's, else the room's own.
     * Never empty while the book has a topic for the room.
     */
    @NonNull
    public static List<String> choose(@NonNull String text, @NonNull IdeaEngine.Room room,
                                      @Nullable List<String> previous) {
        Set<String> out = new LinkedHashSet<>(matches(text, room));
        if (previous != null) out.addAll(previous);
        if (out.isEmpty()) out.addAll(roomTopics(room));
        return new ArrayList<>(out);
    }

    /** What the NEXT message carries: this one's own matches, or (a bare "yes") what it carried itself. */
    @NonNull
    public static List<String> carry(@NonNull String text, @Nullable List<String> previous) {
        return carry(text, previous, IdeaEngine.Room.LOBBY);
    }

    @NonNull
    public static List<String> carry(@NonNull String text, @Nullable List<String> previous,
                                     @NonNull IdeaEngine.Room room) {
        List<String> own = matches(text, room);
        return own.isEmpty() && previous != null ? previous : own;
    }

    /** The room's first few topics, in book order; the lobby's are the ones that belong to no room. */
    @NonNull
    static List<String> roomTopics(@NonNull IdeaEngine.Room room) {
        String route = room == IdeaEngine.Room.LOBBY ? null : room.name().toLowerCase(java.util.Locale.US);
        List<String> out = new ArrayList<>();
        for (HelpBook.Topic t : HelpBook.TOPICS) {
            if (out.size() >= ROOM_FALLBACK) break;
            if (HelpBook.shown(t) && (route == null ? t.route == null : route.equals(t.route))) out.add(t.id);
        }
        return out;
    }

    /** The help part of the instructions: the chosen answers, then the ids of every other topic. */
    @NonNull
    public static String forModel(@NonNull List<String> ids) {
        StringBuilder b = new StringBuilder("HOW THE APP IS LAID OUT (use these exact names when explaining):\n");
        List<String> seen = new ArrayList<>();
        for (String id : ids) {
            HelpBook.Topic t = topic(id);
            if (t == null || seen.contains(t.answer)) continue;
            seen.add(t.answer);
            b.append("- ").append(t.answer).append('\n');
        }
        b.append("OTHER HELP TOPICS (before explaining anything not answered above, read its topic with"
                + " help_topic and the id): ");
        boolean first = true;
        for (HelpBook.Topic t : HelpBook.TOPICS) {
            if (!HelpBook.shown(t) || ids.contains(t.id)) continue;
            b.append(first ? "" : ", ").append(t.id);
            first = false;
        }
        return b.append('\n').toString();
    }

    /**
     * {@code system} with the whole book (as the chat writes it, {@link HelpBook#forModel()}) swapped for
     * only {@code ids}' help. Instructions without the book come back as they were.
     */
    @NonNull
    public static String swap(@NonNull String system, @NonNull List<String> ids) {
        String whole = HelpBook.forModel();
        return system.contains(whole) ? system.replace(whole, forModel(ids)) : system;
    }

    /** One topic for the help_topic action, by id or else by the book's best match for the words; null if none. */
    @Nullable
    public static String read(@NonNull String idOrWords) {
        HelpBook.Topic t = topic(idOrWords.trim());
        if (t == null) t = HelpBook.find(idOrWords);
        return t == null ? null : t.id + ": " + t.answer;
    }

    @Nullable
    private static HelpBook.Topic topic(@NonNull String id) {
        for (HelpBook.Topic t : HelpBook.TOPICS) if (HelpBook.shown(t) && t.id.equals(id)) return t;
        return null;
    }
}
