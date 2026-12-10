package cc.joycreator.avatar.perform;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The words Joybot's Avatar tools understand (BOT4-f), as pure rules with no Android in them: which character a name means, what
 * a character can be posed with (stances, buttons, colour sets, quick moves, moods) and which way a head-turn word points.
 * The room ({@code AvatarRoomActivity.joybot*}) does the pressing; this only decides what was meant.
 * Checked by tools/jvm-harness/JoybotReachTest.java.
 */
public final class JoybotReach {
    private JoybotReach() {}

    /** What a name matched: {@code index} of the one it means, or -1 with the close names (several that fit, or near misses). */
    public static final class Pick {
        public final int index;
        public final boolean several;
        public final List<String> close;
        /** Where each close name is in the list given. */
        final List<Integer> closeAt;

        Pick(int index, boolean several, List<String> close, List<Integer> closeAt) {
            this.index = index;
            this.several = several;
            this.close = close;
            this.closeAt = closeAt;
        }
    }

    /** Lower case, letters and digits only: "All fours" and "all-fours" are one name. */
    public static String norm(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char ch : s.toLowerCase(Locale.ROOT).toCharArray()) if (Character.isLetterOrDigit(ch)) b.append(ch);
        return b.toString();
    }

    /**
     * The name {@code asked} means among {@code names}: the same name (ignoring case, spaces and marks) wins; else the one name that
     * starts with it or holds it. Several that fit equally come back as {@code several}; none comes back with near misses.
     */
    public static Pick pick(String asked, List<String> names) {
        String a = norm(asked);
        List<String> none = new ArrayList<>();
        List<Integer> noneAt = new ArrayList<>();
        if (a.isEmpty() || names == null || names.isEmpty()) return new Pick(-1, false, none, noneAt);
        List<Integer> same = new ArrayList<>(), starts = new ArrayList<>(), holds = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            String n = norm(names.get(i));
            if (n.isEmpty()) continue;
            if (n.equals(a)) same.add(i);
            else if (n.startsWith(a)) starts.add(i);
            else if (n.contains(a)) holds.add(i);
        }
        for (List<Integer> tier : java.util.Arrays.asList(same, starts, holds)) {
            if (tier.size() == 1) return new Pick(tier.get(0), false, none, noneAt);
            if (tier.size() > 1) {
                List<String> c = new ArrayList<>();
                for (int i : tier) c.add(names.get(i));
                return new Pick(-1, true, c, tier);
            }
        }
        List<String> near = new ArrayList<>();
        List<Integer> nearAt = new ArrayList<>();
        int allow = Math.max(1, a.length() / 3);
        for (int i = 0; i < names.size(); i++) {
            if (near.size() < 5 && distance(norm(names.get(i)), a) <= allow) {
                near.add(names.get(i));
                nearAt.add(i);
            }
        }
        return new Pick(-1, false, near, nearAt);
    }

    /**
     * A character by name, built-in or the person's own ({@code builtIn[i]} says which). "built-in Topps" or "my Topps" chooses
     * between the two when both are called that; otherwise the same name on both is {@code several}, each labelled.
     */
    public static Pick pickCharacter(String asked, List<String> names, List<Boolean> builtIn) {
        String w = " " + (asked == null ? "" : asked.toLowerCase(Locale.ROOT)) + " ";
        Boolean want = null;
        String rest = w;
        for (String s : new String[]{"built in", "built-in", "builtin", "the app's"}) {
            if (rest.contains(s)) {
                want = Boolean.TRUE;
                rest = rest.replace(s, " ");
            }
        }
        for (String s : new String[]{" my own ", " my ", " mine ", " own "}) {
            if (rest.contains(s)) {
                want = Boolean.FALSE;
                rest = rest.replace(s, " ");
            }
        }
        List<String> kept = new ArrayList<>();
        List<Integer> at = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            if (want != null && builtIn.get(i) != want) continue;
            kept.add(names.get(i));
            at.add(i);
        }
        Pick p = pick(rest.trim(), kept);
        if (p.index >= 0) return new Pick(at.get(p.index), false, p.close, p.closeAt);
        List<String> labelled = new ArrayList<>();
        List<Integer> where = new ArrayList<>();
        for (int k = 0; k < p.close.size(); k++) {
            int i = at.get(p.closeAt.get(k));
            labelled.add(p.close.get(k) + (builtIn.get(i) ? " (built-in)" : " (yours)"));
            where.add(i);
        }
        return new Pick(-1, p.several, labelled, where);
    }

    /** One thing a character can be posed with, as its button in Motion and Perform shows it. */
    public static final class Pose {
        public static final String STANCE = "stance", BUTTON = "button", COLOURS = "colour set", MOVE = "quick move", MOOD = "mood";
        public final String kind, name, key;

        Pose(String kind, String name, String key) {
            this.kind = kind;
            this.name = name;
            this.key = key;
        }
    }

    /**
     * What this character can be posed with: its stances and colour sets (each pressed through its button), its other buttons,
     * the quick moves offered ({@link Behaviours} keys), and the moods ({@code moods}: empty when it has no eyelids).
     */
    public static List<Pose> poses(JSONObject doc, Collection<String> moves, Collection<String> moods) {
        List<Pose> out = new ArrayList<>();
        Set<String> used = new HashSet<>();
        JSONArray ps = doc == null ? null : doc.optJSONArray("poses");
        for (int i = 0; ps != null && i < ps.length(); i++) {
            JSONObject p = ps.optJSONObject(i);
            if (p == null || p.optString("trig").isEmpty()) continue;
            used.add(p.optString("trig"));
            out.add(new Pose(Pose.STANCE, p.optString("name", p.optString("id")), p.optString("trig")));
        }
        JSONArray cs = doc == null ? null : doc.optJSONArray("palettes");
        for (int i = 0; cs != null && i < cs.length(); i++) {
            JSONObject p = cs.optJSONObject(i);
            if (p == null || p.optString("trig").isEmpty()) continue;
            used.add(p.optString("trig"));
            out.add(new Pose(Pose.COLOURS, p.optString("name", p.optString("id")), p.optString("trig")));
        }
        JSONArray ts = doc == null ? null : doc.optJSONArray("triggers");
        for (int i = 0; ts != null && i < ts.length(); i++) {
            JSONObject t = ts.optJSONObject(i);
            if (t == null || t.optString("id").isEmpty() || used.contains(t.optString("id"))) continue;
            out.add(new Pose(Pose.BUTTON, t.optString("name", t.optString("id")), t.optString("id")));
        }
        if (moves != null) for (String m : moves) out.add(new Pose(Pose.MOVE, m.isEmpty() ? m : Character.toUpperCase(m.charAt(0)) + m.substring(1), m));
        if (moods != null) for (String m : moods) out.add(new Pose(Pose.MOOD, m, m));
        return out;
    }

    /** The pose {@code asked} means (see {@link #pick}). */
    public static Pick pickPose(String asked, List<Pose> poses) {
        List<String> names = new ArrayList<>();
        for (Pose p : poses) names.add(p.name);
        return pick(asked, names);
    }

    /** The poses in words for avatar_describe: "Stances: All fours. Buttons: smile. ... Head: left, right, up, down, centre." */
    public static String describe(List<Pose> poses) {
        StringBuilder b = new StringBuilder();
        String[][] kinds = {{Pose.STANCE, "Stances"}, {Pose.BUTTON, "Buttons"}, {Pose.COLOURS, "Colour sets"}, {Pose.MOVE, "Quick moves"}, {Pose.MOOD, "Moods"}};
        for (String[] k : kinds) {
            StringBuilder names = new StringBuilder();
            for (Pose p : poses) if (p.kind.equals(k[0])) names.append(names.length() == 0 ? "" : ", ").append(p.name);
            if (names.length() > 0) b.append(k[1]).append(": ").append(names).append(". ");
        }
        return b.append("Head: left, right, up, down or centre.").toString();
    }

    private static final Set<String> FILLER = new HashSet<>(java.util.Arrays.asList(
            "look", "looking", "turn", "turned", "turns", "head", "the", "to", "its", "his", "her", "and", "face", "hold", "a", "bit", "way"));

    /**
     * Where a head-turn word points the head, as the head pad's -1..1 each way (x: left -1, right 1; y: up -1, down 1, the pad's
     * own way round): "left", "up and right", "centre". Null when the words are not a turn.
     */
    public static double[] turn(String words) {
        if (words == null) return null;
        String[] tokens = words.toLowerCase(Locale.ROOT).replace('-', ' ').replace(',', ' ').trim().split("\\s+");
        double x = 0, y = 0;
        boolean dir = false, centre = false;
        for (String t : tokens) {
            if (t.isEmpty() || FILLER.contains(t)) continue;
            switch (t) {
                case "left": x = -1; dir = true; break;
                case "right": x = 1; dir = true; break;
                case "up": case "upward": case "upwards": y = -1; dir = true; break;
                case "down": case "downward": case "downwards": y = 1; dir = true; break;
                case "centre": case "center": case "middle": case "straight": case "front": case "ahead": case "forward": case "rest":
                    centre = true;
                    break;
                default:
                    return null;
            }
        }
        if (dir) return new double[]{x, y};
        return centre ? new double[]{0, 0} : null;
    }

    /** The turn in words for Joybot's answer: "left", "up and right", "the centre". */
    public static String turnWords(double[] xy) {
        if (xy == null) return "";
        String h = xy[0] < 0 ? "left" : xy[0] > 0 ? "right" : "", v = xy[1] < 0 ? "up" : xy[1] > 0 ? "down" : "";
        if (h.isEmpty() && v.isEmpty()) return "the centre";
        return h.isEmpty() ? v : v.isEmpty() ? h : v + " and " + h;
    }

    /** "a, b or c" for a refusal that lists names. */
    public static String orList(List<String> names) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < names.size(); i++) b.append(i == 0 ? "" : i == names.size() - 1 ? " or " : ", ").append(names.get(i));
        return b.toString();
    }

    private static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++)
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }
}
