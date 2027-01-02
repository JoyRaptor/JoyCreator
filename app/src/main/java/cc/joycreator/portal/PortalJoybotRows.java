package cc.joycreator.portal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the page says Joybot can set (portal/LOOK.md, "What Joybot can set"): a sentence and rows, and a second set with everything.
 * Knows no row by name. Pure Java, tested off the phone; {@link PortalJoybot} draws it.
 */
final class PortalJoybotRows {

    static final int SWITCH = 0, CHOICE = 1, GROUP = 2, GO = 3, DO = 4, ASK = 5, FIX = 6, LEVEL = 7;
    private static final List<String> KINDS =
            java.util.Arrays.asList("switch", "choice", "group", "go", "do", "ask", "fix", "level");

    static final class Row {
        String id = "", words = "", note = "", now = "", sure = "", yes = "", no = "", other = "", asks = "";
        int kind;
        boolean on, open;
        /** {value, words} of a choice. */
        final List<String[]> choices = new ArrayList<>();
        /** {id, words} of what an "ask" would take along, under {@link #asks}; all are kept until he takes a tick away. */
        final List<String[]> ticks = new ArrayList<>();
        final List<Row> rows = new ArrayList<>();

        /** What a choice is now, in words. */
        @NonNull String nowWords() {
            for (String[] c : choices) if (c[0].equals(now)) return c[1];
            return kind == CHOICE ? "" : now;
        }
    }

    static final class Card {
        final String say;
        final List<Row> rows;

        Card(String say, List<Row> rows) {
            this.say = say;
            this.rows = rows;
        }
    }

    @NonNull private Card page = new Card("", Collections.emptyList());
    @Nullable private Card all;
    /** "All settings" was tapped. */
    boolean everything;
    /** What did not work, to be said once over the rows; empty when all is well. */
    @NonNull String wrong = "";
    /** Rows that stand unfolded. */
    final Set<String> open = new HashSet<>();
    /** Ticks he took away, of the question that stands open. */
    private final Set<String> unticked = new HashSet<>();
    /** Switches he touched, until the page says how they are. */
    private final Map<String, Boolean> touched = new HashMap<>();

    /** The page he was called on. */
    void begin(@NonNull JSONObject from) {
        everything = false;
        open.clear();
        touched.clear();
        unticked.clear();
        wrong = "";
        take(from);
        openFirst(page.rows);
    }

    /** The same page as it is now. */
    void update(@NonNull JSONObject from) {
        take(from);
        wrong = text(from, "wrong");
        if (all == null) everything = false;
        Map<String, Boolean> is = new HashMap<>();
        switches(page.rows, is);
        if (all != null) switches(all.rows, is);
        touched.entrySet().removeIf(t -> !wrong.isEmpty() || !is.containsKey(t.getKey()) || is.get(t.getKey()).equals(t.getValue()));
    }

    private void take(JSONObject from) {
        page = card(from);
        JSONObject more = from.optJSONObject("all");
        all = more == null ? null : card(more);
    }

    @NonNull Card shown() { return everything && all != null ? all : page; }

    /** Whether the quiet button "All settings" belongs under the rows. */
    boolean hasMore() { return !everything && all != null && !all.rows.isEmpty(); }

    void showAll() {
        everything = true;
        open.clear();
    }

    /** Back to what belongs to the page he was called on. */
    void showPage() {
        everything = false;
        open.clear();
        openFirst(page.rows);
    }

    void touch(@NonNull String id, boolean on) { touched.put(id, on); }

    /** The page did not answer in time: the switch says again what the page said last. True when that changes something. */
    boolean forget(@NonNull String id) { return touched.remove(id) != null; }

    boolean isOn(@NonNull Row r) {
        Boolean t = touched.get(r.id);
        return t == null ? r.on : t;
    }

    /** Unfolds a row or folds it. Of the {@code beside} it, only one group or question stands open. */
    void fold(@NonNull Row r, @NonNull List<Row> beside) {
        boolean was = open.contains(r.id);
        unticked.clear();
        for (Row o : beside) if (o.kind != CHOICE || r.kind == CHOICE) open.remove(o.id);
        if (!was) open.add(r.id);
    }

    boolean kept(@NonNull String tick) { return !unticked.contains(tick); }

    void tick(@NonNull String tick) {
        if (!unticked.remove(tick)) unticked.add(tick);
    }

    /** Those of its ticks that are still there; null where nothing was asked. */
    @Nullable JSONArray keeps(@NonNull Row r) {
        if (r.ticks.isEmpty()) return null;
        JSONArray out = new JSONArray();
        for (String[] t : r.ticks) if (kept(t[0])) out.put(t[0]);
        return out;
    }

    private void openFirst(List<Row> rows) {
        for (Row r : rows) if (r.open) open.add(r.id);
    }

    private static void switches(List<Row> rows, Map<String, Boolean> into) {
        for (Row r : rows) {
            if (r.kind == SWITCH) into.put(r.id, r.on);
            switches(r.rows, into);
        }
    }

    private static Card card(JSONObject o) { return new Card(text(o, "say"), rows(o.optJSONArray("rows"), 0)); }

    private static List<Row> rows(@Nullable JSONArray from, int deep) {
        List<Row> out = new ArrayList<>();
        for (int i = 0; from != null && i < from.length(); i++) {
            JSONObject o = from.optJSONObject(i);
            int kind = o == null ? -1 : KINDS.indexOf(text(o, "kind"));
            if (kind < 0 || text(o, "id").isEmpty() || text(o, "words").isEmpty() || kind == GROUP && deep > 0) continue;
            Row r = new Row();
            r.kind = kind;
            r.id = text(o, "id");
            r.words = text(o, "words");
            r.note = text(o, "note");
            r.now = text(o, "now");
            r.sure = text(o, "sure");
            r.yes = text(o, "yes");
            r.no = text(o, "no");
            r.other = text(o, "other");                 // a second way to say yes, of an "ask"; may be missing
            r.asks = text(o, "asks");
            JSONArray ticks = o.optJSONArray("ticks");
            for (int k = 0; ticks != null && k < ticks.length(); k++) {
                JSONArray t = ticks.optJSONArray(k);
                if (t != null && t.length() > 1) r.ticks.add(new String[]{t.optString(0), t.optString(1)});
            }
            r.on = o.optBoolean("on");
            r.open = o.optBoolean("open");
            JSONArray all = o.optJSONArray("all");
            for (int k = 0; all != null && k < all.length(); k++) {
                JSONArray c = all.optJSONArray(k);
                if (c != null && c.length() > 1) r.choices.add(new String[]{c.optString(0), c.optString(1)});
            }
            if (kind == GROUP) r.rows.addAll(rows(o.optJSONArray("rows"), deep + 1));
            // A question without its words could take something away unasked.
            if (kind == ASK && (r.sure.isEmpty() || r.yes.isEmpty() || r.no.isEmpty())) continue;
            if (kind == CHOICE && r.choices.isEmpty() || kind == GROUP && r.rows.isEmpty()) continue;
            out.add(r);
        }
        return out;
    }

    private static String text(JSONObject o, String key) { return o.isNull(key) ? "" : o.optString(key); }
}
