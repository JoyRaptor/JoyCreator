package cc.joycreator.avatar.file;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The characters that come with the app, and what Joybot's walk-through offers at each question (body, face, hair, colours).
 *
 * <p>The characters are data, not code (owner 12-22: his own characters are the default ones):</p>
 * <ul>
 *   <li>{@code assets/avatar/mine/}: the owner's own. A file dropped in, "1 Zip.character.json", is a character everywhere: the highest
 *   number is the one the room opens on, and each is a body and a face in the walk-through too.</li>
 *   <li>{@code assets/avatar/characters.json}: the rest, in the order shown (Topps, the drawn starters, Pip), and the faces.</li>
 * </ul>
 *
 * <p>Pure Java (FirstRunWalkTest checks the list and that every entry applies and still moves); {@link CharacterAssets#set} reads it.</p>
 */
public final class StarterSet {
    /** One choice. {@code asset} for a body or a face; {@code colour} is a hue turn in degrees (0 as drawn) or a hair colour (below 0 as drawn). */
    public static final class Entry {
        public final GuidedWalk.Step kind;
        public final String id, name, asset;
        public final int colour;

        Entry(GuidedWalk.Step kind, String id, String name, String asset, int colour) {
            this.kind = kind;
            this.id = id;
            this.name = name;
            this.asset = asset;
            this.colour = colour;
        }
    }

    public static final String DIR = "avatar/", LIST = DIR + "characters.json", MINE = DIR + "mine", FILE_END = ".character.json";
    private static final Pattern NUMBERED = Pattern.compile("(?:(\\d{1,9})[ ._-]+)?(.+)");

    private final List<Entry> all = new ArrayList<>();
    private final int mine;

    /** {@code list}: characters.json (null when it cannot be read); {@code mineFiles}: the names of the files in {@link #MINE}. */
    public StarterSet(JSONObject list, String[] mineFiles) {
        List<Entry> own = own(mineFiles);
        mine = own.size();
        all.addAll(own);
        add(GuidedWalk.Step.BODY, list == null ? null : list.optJSONArray("characters"));
        for (Entry e : own) all.add(new Entry(GuidedWalk.Step.FACE, e.id + "-face", e.name + "\u2019s face", e.asset, 0));
        add(GuidedWalk.Step.FACE, list == null ? null : list.optJSONArray("faces"));
        all.add(new Entry(GuidedWalk.Step.HAIR, "hair-natural", "Natural", null, -1));
        all.add(new Entry(GuidedWalk.Step.HAIR, "hair-black", "Black", null, 0x2A2230));
        all.add(new Entry(GuidedWalk.Step.HAIR, "hair-brown", "Brown", null, 0x7A4A2B));
        all.add(new Entry(GuidedWalk.Step.HAIR, "hair-blonde", "Blonde", null, 0xEDBE62));
        all.add(new Entry(GuidedWalk.Step.HAIR, "hair-ginger", "Ginger", null, 0xDC6C2C));
        all.add(new Entry(GuidedWalk.Step.HAIR, "hair-silver", "Silver", null, 0xD9D6E4));
        all.add(new Entry(GuidedWalk.Step.HAIR, "hair-pink", "Pink", null, 0xFF7DB4));
        all.add(new Entry(GuidedWalk.Step.HAIR, "hair-blue", "Blue", null, 0x4C8EF0));
        all.add(new Entry(GuidedWalk.Step.COLOURS, "as-drawn", "As drawn", null, 0));
        all.add(new Entry(GuidedWalk.Step.COLOURS, "sunny", "Sunny", null, 40));
        all.add(new Entry(GuidedWalk.Step.COLOURS, "moss", "Moss", null, 100));
        all.add(new Entry(GuidedWalk.Step.COLOURS, "sea", "Sea", null, 180));
        all.add(new Entry(GuidedWalk.Step.COLOURS, "plum", "Plum", null, 260));
    }

    /** The owner's files, the highest number first; of two with one name only the first (a later number is a newer version). */
    private static List<Entry> own(String[] files) {
        List<String> names = new ArrayList<>();
        if (files != null) for (String f : files) if (f != null && f.endsWith(FILE_END) && f.length() > FILE_END.length()) names.add(f);
        Collections.sort(names, (a, b) -> {
            int c = Integer.compare(number(b), number(a));
            return c != 0 ? c : a.compareTo(b);
        });
        List<Entry> out = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (String f : names) {
            String name = split(f).group(2).trim(), id = "mine-" + name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "-");
            if (ids.add(id)) out.add(new Entry(GuidedWalk.Step.BODY, id, name, MINE + "/" + f, 0));
        }
        return out;
    }

    private static int number(String file) {
        String n = split(file).group(1);
        return n == null ? 0 : Integer.parseInt(n);
    }

    private static Matcher split(String file) {
        Matcher m = NUMBERED.matcher(file.substring(0, file.length() - FILE_END.length()));
        if (!m.matches()) throw new IllegalStateException(file);             // (any name of at least one letter matches)
        return m;
    }

    private void add(GuidedWalk.Step kind, JSONArray a) {
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !o.optString("id").isEmpty() && !o.optString("file").isEmpty())
                all.add(new Entry(kind, o.optString("id"), o.optString("name", o.optString("id")), DIR + o.optString("file"), 0));
        }
    }

    /** The choices for one question, in the order shown. */
    public List<Entry> of(GuidedWalk.Step kind) {
        List<Entry> l = new ArrayList<>();
        for (Entry e : all) if (e.kind == kind) l.add(e);
        return Collections.unmodifiableList(l);
    }

    /** Every character that comes with the app; the first is the default. */
    public List<Entry> characters() {
        return of(GuidedWalk.Step.BODY);
    }

    /** The character with this id, or null (a scene's "stock", a file's "demo"). */
    public Entry character(String id) {
        for (Entry e : characters()) if (e.id.equals(id)) return e;
        return null;
    }

    /** The character kept in this asset file, or null. */
    public Entry ofAsset(String asset) {
        for (Entry e : characters()) if (e.asset.equals(asset)) return e;
        return null;
    }

    /** How many of {@link #characters} (the first ones) are the owner's own. */
    public int mine() {
        return mine;
    }
}
