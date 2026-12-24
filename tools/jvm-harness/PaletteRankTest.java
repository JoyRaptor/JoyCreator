import com.fadcam.ui.nav.NavTarget;
import com.fadcam.ui.nav.PaletteEntry;
import com.fadcam.ui.nav.PaletteEntry.Kind;
import com.fadcam.ui.nav.PaletteRank;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The search palette's brain (DR2-e, NAV_SPEC P2): what matches, in what order, and what shows before typing. */
public class PaletteRankTest {
    static int bad = 0, n = 0;
    static void check(String name, boolean ok) { n++; System.out.println((ok ? "PASS  " : "FAIL  ") + name); if (!ok) bad++; }

    static final long NOW = 1_800_000_000_000L;
    static final long H = 60L * 60 * 1000;

    static PaletteEntry room(String key, String title, String names) {
        return new PaletteEntry("room:" + key, Kind.ROOM, title, "Room", names, "x", 0, NavTarget.room(key));
    }
    static PaletteEntry act(String id, String title, String names) {
        return new PaletteEntry("act:" + id, Kind.ACTION, title, "Do", names, "x", 0, NavTarget.tab(0));
    }
    static PaletteEntry set(String key, String title, String section, String names) {
        return new PaletteEntry("set:" + key, Kind.SETTING, title, section, names, "x", 0, NavTarget.setting(key));
    }
    static PaletteEntry work(String key, String title, String tag, long modified) {
        return new PaletteEntry("work:" + key, Kind.WORK, title, tag, "", "x", modified, NavTarget.work(key, key));
    }

    static List<PaletteEntry> catalog() {
        List<PaletteEntry> all = new ArrayList<>();
        all.add(room("room_studio", "Studio", "video edit editor timeline"));
        all.add(room("room_capture", "Capture", "camera record recording video"));
        all.add(room("room_joybrush", "Joy Brush", "paint draw drawing sketch"));
        all.add(room("room_sprite_lab", "Sprite Lab", "sprite sheet animation"));
        all.add(room("room_avatar", "Avatar", "character puppet"));
        all.add(room("room_viz_lab", "Viz Lab", "music visual visualiser"));
        all.add(room("room_textlab", "TextLab", "text words title"));
        all.add(act("new_drawing", "New drawing", "paint sketch draw"));
        all.add(act("record", "Record a video", "camera capture shoot"));
        all.add(set("TORCH", "Torch", "Shortcuts and tools", "flashlight light lamp"));
        all.add(set("APPEARANCE", "Appearance", "Appearance", "theme colour dark"));
        all.add(set("CAMERA_VIDEO", "Camera and video", "Recording", "resolution fps quality"));
        all.add(set("EDITOR", "Studio", "Studio", "editor timeline"));
        all.add(work("rec1", "Beach day", "Recording", NOW - H));
        all.add(work("draw1", "Beach sketch", "Drawing", NOW - 30 * 24 * H));
        all.add(work("sheet1", "Dragon walk", "Sheet", NOW - 3 * 24 * H));
        all.add(work("proj1", "Café opening", "Project", NOW - 2 * H));
        for (int i = 0; i < 12; i++) all.add(work("old" + i, "Old clip " + i, "Clip", NOW - (40 + i) * 24 * H));
        return all;
    }

    static String first(List<PaletteEntry> r) { return r.isEmpty() ? "(none)" : r.get(0).key; }
    static int indexOf(List<PaletteEntry> r, String key) {
        for (int i = 0; i < r.size(); i++) if (r.get(i).key.equals(key)) return i;
        return -1;
    }

    public static void main(String[] a) throws Exception {
        List<PaletteEntry> all = catalog();
        Map<String, Long> none = new HashMap<>();

        check("'torch' finds the Torch setting first", first(PaletteRank.rank(all, "torch", none, NOW, 30)).equals("set:TORCH"));
        check("'flashlight' (another name) finds Torch", first(PaletteRank.rank(all, "flashlight", none, NOW, 30)).equals("set:TORCH"));
        check("case and accents do not matter ('TÖRCH')", first(PaletteRank.rank(all, "TÖRCH", none, NOW, 30)).equals("set:TORCH"));
        check("'cafe' finds 'Café opening'", first(PaletteRank.rank(all, "cafe", none, NOW, 30)).equals("work:proj1"));
        check("one slip still finds it ('tourch')", first(PaletteRank.rank(all, "tourch", none, NOW, 30)).equals("set:TORCH"));
        check("half-typed with a slip ('apear') finds Appearance", first(PaletteRank.rank(all, "apear", none, NOW, 30)).equals("set:APPEARANCE"));
        check("initials ('jb') find Joy Brush", first(PaletteRank.rank(all, "jb", none, NOW, 30)).equals("room:room_joybrush"));
        check("matches as you type ('spr' finds Sprite Lab)", first(PaletteRank.rank(all, "spr", none, NOW, 30)).equals("room:room_sprite_lab"));
        check("a plural finds its singular ('drawings')", indexOf(PaletteRank.rank(all, "drawings", none, NOW, 30), "act:new_drawing") >= 0);
        check("every word must match ('beach dragon' finds nothing)", PaletteRank.rank(all, "beach dragon", none, NOW, 30).isEmpty());
        check("nonsense finds nothing", PaletteRank.rank(all, "zzqx", none, NOW, 30).isEmpty());
        check("a room can be found by what it makes ('paint' -> Joy Brush first)",
                first(PaletteRank.rank(all, "paint", none, NOW, 30)).equals("room:room_joybrush"));

        List<PaletteEntry> beach = PaletteRank.rank(all, "beach", none, NOW, 30);
        check("newer work ranks first ('Beach day' changed an hour ago before 'Beach sketch')",
                indexOf(beach, "work:rec1") == 0 && indexOf(beach, "work:draw1") == 1);
        Map<String, Long> picked = new HashMap<>();
        picked.put("work:draw1", NOW - 5 * 60 * 1000L);
        beach = PaletteRank.rank(all, "beach", picked, NOW, 30);
        check("what you picked from the palette today ranks first", indexOf(beach, "work:draw1") == 0);

        List<PaletteEntry> rec = PaletteRank.rank(all, "record", none, NOW, 30);
        check("a much better match beats recency ('Record a video' before the recording tagged Recording)",
                indexOf(rec, "act:record") < indexOf(rec, "work:rec1") && indexOf(rec, "work:rec1") >= 0);
        List<PaletteEntry> studio = PaletteRank.rank(all, "studio", none, NOW, 30);
        check("a tie goes to the room ('studio': the room before the setting)",
                indexOf(studio, "room:room_studio") == 0 && indexOf(studio, "set:EDITOR") == 1);
        check("results never exceed the cap", PaletteRank.rank(all, "o", none, NOW, 5).size() == 5);

        // Nothing typed: last picked (newest first), then the five newest things, then the rooms.
        Map<String, Long> two = new HashMap<>();
        two.put("set:TORCH", NOW - 2 * H);
        two.put("room:room_avatar", NOW - H);
        List<PaletteEntry> idle = PaletteRank.rank(all, "  ", two, NOW, 30);
        check("idle: the last picked comes first", indexOf(idle, "room:room_avatar") == 0 && indexOf(idle, "set:TORCH") == 1);
        check("idle: then the newest work, newest first", indexOf(idle, "work:rec1") == 2 && indexOf(idle, "work:proj1") == 3);
        int works = 0;
        for (PaletteEntry e : idle) if (e.kind == Kind.WORK) works++;
        check("idle: at most " + PaletteRank.RECENT_WORK + " things", works == PaletteRank.RECENT_WORK);
        check("idle: the rooms follow, Studio among them", indexOf(idle, "room:room_studio") > indexOf(idle, "work:rec1"));
        Set<String> seen = new HashSet<>();
        boolean dupe = false;
        for (PaletteEntry e : idle) dupe |= !seen.add(e.key);
        check("idle: nothing listed twice (a picked room is not repeated with the rooms)", !dupe);
        check("idle: settings that were never picked stay out", indexOf(idle, "set:APPEARANCE") < 0);

        Method slip = PaletteRank.class.getDeclaredMethod("oneSlip", String.class, String.class);
        slip.setAccessible(true);
        check("slip: one letter added", (Boolean) slip.invoke(null, "tourch", "torch"));
        check("slip: one letter dropped", (Boolean) slip.invoke(null, "trch", "torch"));
        check("slip: one letter changed", (Boolean) slip.invoke(null, "torcj", "torch"));
        check("slip: two neighbours swapped", (Boolean) slip.invoke(null, "tocrh", "torch"));
        check("slip: the same word is not a slip", !(Boolean) slip.invoke(null, "torch", "torch"));
        check("slip: two letters off is not one slip", !(Boolean) slip.invoke(null, "tarck", "torch"));

        // 12-24: the way people look. When, kind, words said in it, and what is in Trash comes last.
        List<PaletteEntry> look = catalog();
        look.add(work("tour", "House tour", "Project", NOW - 9 * 24 * H).holding(true, new com.fadcam.ui.library.Find.Words("we carried the old piano upstairs")));
        look.add(work("pic1", "Dragon one", "Drawing", NOW - 50 * 24 * H).holding(true));
        look.add(work("pic2", "Dragon two", "Drawing", NOW - 45 * 24 * H).holding(true));
        look.add(new PaletteEntry("trash:t1", Kind.TRASH, "Piano notes", "In Trash", "drawing", "x", NOW - H, NavTarget.trash("t1")));
        List<PaletteEntry> r = PaletteRank.rank(look, "piano", new HashMap<>(), NOW, 30);
        check("a word said in a project finds it, before a deleted thing named so", r.size() == 2 && r.get(0).key.equals("work:tour") && r.get(1).key.equals("trash:t1"));
        r = PaletteRank.rank(look, "drawings", new HashMap<>(), NOW, 30);
        check("a kind lists its things newest first, the deleted last", indexOf(r, "work:pic2") >= 0 && indexOf(r, "work:pic2") < indexOf(r, "work:pic1") && r.get(r.size() - 1).key.equals("trash:t1"));
        r = PaletteRank.rank(look, "9 days ago", new HashMap<>(), NOW, 30);
        check("a day finds what was changed then, and no room", r.size() == 1 && r.get(0).key.equals("work:tour"));
        r = PaletteRank.rank(look, "dragon 45 days ago", new HashMap<>(), NOW, 30);
        check("a name and a day together", r.size() == 1 && r.get(0).key.equals("work:pic2"));
        Map<String, Long> thrown = new HashMap<>();
        thrown.put("trash:t1", NOW);
        check("a deleted thing is never offered unasked", indexOf(PaletteRank.rank(look, "", thrown, NOW, 30), "trash:t1") < 0);
        System.out.println((bad == 0 ? "ALL PASS" : bad + " FAILED") + " (" + n + " checks)");
        System.exit(bad == 0 ? 0 : 1);
    }
}
