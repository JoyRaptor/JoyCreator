package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** The key bar against portal/KEYBAR_SPEC.md; the numbers of its acceptance checks stand in the names. */
public class PortalKeysTest {

    private final List<String> did = new ArrayList<>();
    private final PortalProfiles profiles = profiles("");
    private final PortalKeys keys = new PortalKeys(profiles, new PortalKeys.Out() {
        @Override public void carry(List<JSONObject> events) {
            for (JSONObject e : events) did.add(words(e));
        }

        @Override public void changed() { }
    });
    private long now = 10_000;

    private static String words(JSONObject e) {
        switch (e.optString("t")) {
            case "key":
                return e.optString("k") + (e.optBoolean("down") ? "+" : "-");
            case "text":
                return "'" + e.optString("s") + "'";
            case "bar":
                String more = e.optString("s") + e.optString("window") + e.optString("app") + e.optString("ask")
                        + e.optString("key");
                return e.optString("do") + (more.isEmpty() ? "" : ":" + more);
            default:
                return e.optString("t");
        }
    }

    private static PortalProfiles profiles(String own) {
        try {
            File f = new File("portal/ui/keybar-profiles.json");
            for (int i = 0; i < 3 && !f.exists(); i++) f = new File("../".repeat(i + 1) + "portal/ui/keybar-profiles.json");
            return new PortalProfiles(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8), own);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String did() {
        String all = String.join(" ", did);
        did.clear();
        return all;
    }

    private void front(String profile, int open) {
        List<PortalKeys.Window> list = new ArrayList<>();
        for (int i = 0; i < open; i++) list.add(new PortalKeys.Window("w" + i, "a" + i, "App " + i, ""));
        keys.front("w0", profile, "Some program", profile, list, now);
        now += 1000;
    }

    private PortalKeys.Key find(String label) {
        PortalKeys.Row r = keys.row(now);
        for (PortalKeys.Key k : r.pinned) if (k.label.equals(label)) return k;
        for (PortalKeys.Key k : r.keys) if (k.label.equals(label)) return k;
        return null;
    }

    private void tap(String... labels) {
        for (String l : labels) {
            PortalKeys.Key k = find(l);
            assertNotNull("no key " + l, k);
            now += 400;
            keys.press(k, now);
        }
    }

    private String labels() {
        StringBuilder out = new StringBuilder();
        for (PortalKeys.Key k : keys.row(now).keys) out.append(out.length() > 0 ? " " : "").append(k.label);
        return out.toString();
    }

    @Test public void check1_altTabCyclesThenPicks() {
        tap("Alt", "Tab", "Tab", "Alt");
        assertEquals("alt+ tab+ tab- tab+ tab- alt-", did());
        assertFalse(keys.armed());
        tap("Alt", "Tab");
        did();
        keys.right();
        assertEquals("escape+ escape- alt-", did());
        tap("Alt", "Tab", "Shift", "Tab");
        assertEquals("alt+ tab+ tab- shift+ tab+ tab-", did());
        keys.clicked();
        assertEquals("shift- alt-", did());
    }

    @Test public void altThenTabThenAltQuicklyIsNotADoubleTap() {
        keys.press(find("Alt"), now);
        keys.press(find("Tab"), now + 100);
        keys.press(find("Alt"), now + 200);
        assertFalse(keys.armed());
    }

    @Test public void check2_ctrlAndATypedBigVPastes() {
        tap("Ctrl");
        assertTrue(keys.takesKeys());
        keys.typed("V");
        assertEquals("ctrl+ v+ v- ctrl-", did());
        assertFalse(keys.armed());
    }

    @Test public void check3_lockedCtrlStaysThroughClicks() {
        keys.press(find("Ctrl"), now);
        keys.press(find("Ctrl"), now + 200);
        assertEquals(PortalKeys.LOCKED, keys.lit("ctrl"));
        keys.clicked();
        keys.clicked();
        keys.clicked();
        assertEquals("ctrl+", did());
        now += 1000;
        tap("Ctrl");
        assertEquals("ctrl-", did());
    }

    @Test public void check4_altThenAClickOpensNoMenu() {
        tap("Alt");
        keys.clicked();
        assertEquals("alt+ mask alt-", did());
    }

    @Test public void check5_winPutAwaySendsNothing() {
        tap("Win");
        assertNotNull(find("Start"));
        keys.right();
        tap("Win");
        tap("Win");
        assertEquals("", did());
        tap("Win", "Start");
        assertEquals("win+ win-", did());
        tap("Win", "D");
        assertEquals("win+ d+ d- win-", did());
    }

    @Test public void check6_flicksChangeModeAndDragsDoNot() {
        PortalRowSwipe s = new PortalRowSwipe();
        s.down(100, 10, 0);
        assertEquals(PortalRowSwipe.Said.RIGHT, s.up(150, 12, 200, true, true));
        s.down(100, 10, 0);
        assertEquals(PortalRowSwipe.Said.LEFT, s.up(50, 12, 200, true, true));
        s.down(100, 10, 0);
        assertEquals(PortalRowSwipe.Said.NOTHING, s.up(20, 12, 400, true, true));
        assertEquals("nothing out of sight: any swipe", PortalRowSwipe.Said.LEFT, s.up(20, 12, 400, false, true));
        s.down(100, 10, 0);
        assertEquals(PortalRowSwipe.Said.NOTHING, s.up(150, 12, 200, true, false));
        s.down(100, 10, 0);
        assertEquals(PortalRowSwipe.Said.PRESS, s.up(104, 12, 200, true, true));

        front("photoshop", 3);
        keys.swipe(true, false);
        assertEquals(PortalKeys.Page.APP, keys.page());
        keys.go(PortalKeys.Page.KEYS);
        keys.swipe(false, false);
        assertEquals(PortalKeys.Page.TASKBAR, keys.page());
        keys.go(PortalKeys.Page.KEYS);
        keys.swipe(false, true);
        assertEquals(PortalKeys.Page.APP, keys.page());
    }

    @Test public void check7_oneWindowSkipsTheTaskbar() {
        front("photoshop", 1);
        assertEquals(PortalKeys.Page.FAVORITES, keys.near(1));
        front("photoshop", 2);
        assertEquals(PortalKeys.Page.TASKBAR, keys.near(1));
        keys.go(PortalKeys.Page.FAVORITES);
        assertEquals("the ring closes", PortalKeys.Page.MEDIA, keys.near(1));
    }

    @Test public void check8_whatTheComputerLetGoIsOutHereToo() {
        tap("Ctrl");
        did();
        keys.lost();
        assertFalse(keys.armed());
        assertEquals("", did());
        tap("Alt");
        keys.letGo();
        assertEquals("alt+ mask alt- letgo", did());
    }

    @Test public void check9_dictationWhileArmedIsText() {
        keys.press(find("Ctrl"), now);
        keys.press(find("Ctrl"), now + 100);
        new PortalKeyFeed(feed()).commit("Save all of this");
        assertEquals("ctrl+ ctrl- 'Save all of this'", did());
    }

    private PortalKeyFeed.Out feed() {
        return new PortalKeyFeed.Out() {
            @Override public void typed(String c) {
                keys.typed(c);
            }

            @Override public void text(String w) {
                keys.text(w);
            }

            @Override public void backspace() {
                keys.backspace();
            }
        };
    }

    @Test public void keyboardsThatBuildWordsGiveOneKeyALetter() {
        front("photoshop", 1);
        did();
        PortalKeyFeed f = new PortalKeyFeed(feed());
        f.composing("b");
        f.composing("bi");
        f.commit("bi");
        assertEquals("chars:b chars:i", did());
        f.composing("hello");                       // glided: one word at once, and it may still change
        assertEquals("", did());
        f.commit("hello");
        assertEquals("'hello'", did());
        f.composing("t");
        f.composing("te");
        f.composing("t");
        f.commit("the");
        assertEquals("chars:t chars:e backspace+ backspace- 'he'", did());
        f.delete(2);
        assertEquals("backspace+ backspace- backspace+ backspace-", did());
    }

    @Test public void rowsAreInTheSpecsOrder() {
        assertEquals("Win Ctrl Alt Shift Tab Fn Esc ← ↑ ↓ → Del", labels());
        keys.go(PortalKeys.Page.NAV);
        assertEquals("Esc ← ↑ ↓ → Del Home End PgUp PgDn Ins PrtSc", labels());
        keys.go(PortalKeys.Page.MEDIA);
        assertEquals("Prev Play Next Vol − Vol + Mute", labels());
        keys.go(PortalKeys.Page.PC);
        assertEquals("Tasks Lock Move Desk Snip Files Clips", labels());
        keys.go(PortalKeys.Page.APP);
        assertEquals("Copy Paste Undo Cut Select Save Find +", labels());
        front("youtube", 1);
        assertTrue(labels().startsWith("Back Play Skip Full CC Mute"));
        assertTrue("then its parent's", labels().contains("0 Back Close New Reopen"));
    }

    @Test public void suggestionsPutWhatAPhoneLacksFirst() {
        tap("Ctrl");
        assertEquals("Tab ← → Enter ⌫ Del Home End C V Z X A S F Fn", labels());
        front("excel", 1);
        String now_ = labels();
        assertTrue(now_, now_.startsWith("PgUp PgDn ↓ → "));
        assertTrue(now_, now_.indexOf(" ; ") < now_.indexOf(" Z "));
        assertTrue("the program's letters before the rest", now_.indexOf(" D ") < now_.indexOf(" C "));
        assertTrue(now_.endsWith(" Fn"));
        assertEquals(4, keys.row(now).pinned.size());
    }

    @Test public void functionKeysKeepWhatIsArmed() {
        tap("Alt", "Fn");
        assertTrue(labels().startsWith("F1 F2"));
        tap("F4");
        assertEquals("alt+ f4+ f4- alt-", did());
        assertFalse(keys.busy());
    }

    @Test public void programKeys() {
        front("photoshop", 1);
        keys.go(PortalKeys.Page.APP);
        tap("Redo");
        assertEquals("ctrl+ shift+ z+ z- shift- ctrl-", did());
        front("visualstudio", 1);
        tap("Un");
        assertEquals("ctrl+ k+ k- ctrl- ctrl+ u+ u- ctrl-", did());
        front("claudecode", 1);
        tap("/clear");
        assertEquals("", did());
        assertNotNull(find("Sure?"));
        tap("Sure?");
        assertEquals("'/clear' enter+ enter-", did());
        tap("/clear");
        now += 2100;
        assertNotNull("it asked for two seconds only", find("/clear"));
        front("spotify", 1);
        tap("Play");
        assertEquals("media:play", did());
        front("obs", 1);
        tap("Rec");
        assertEquals("obs:ToggleRecord", did());
    }

    @Test public void holdKeysStayWithTheProgram() {
        front("zbrush", 1);
        keys.go(PortalKeys.Page.APP);
        tap("Smooth");
        assertEquals("shift+", did());
        assertFalse(keys.busy());
        assertTrue(keys.escape());
        keys.clicked();
        tap("Undo");
        assertEquals("Undo, not Redo", "shift- ctrl+ z+ z- ctrl- shift+", did());
        tap("Smooth");
        assertEquals("shift-", did());
        tap("Sub");
        did();
        front("notepad", 1);
        assertEquals("it does not follow into another program", "mask alt-", did());
    }

    @Test public void viewKeysAreToggles() {
        front("max3ds", 1);
        keys.go(PortalKeys.Page.APP);
        tap("Orbit");
        assertEquals("middle", keys.dragStart());
        assertEquals("alt+", did());
        keys.dragEnd();
        assertEquals("mask alt-", did());
        tap("Orbit");
        assertEquals(null, keys.dragStart());
    }

    @Test public void anotherProgramCameUnderTheFinger() {
        front("photoshop", 1);
        keys.go(PortalKeys.Page.APP);
        keys.front("w1", "blender", "Blender", "blender", List.of(), now);
        PortalKeys.Key undo = find("Undo");
        keys.press(undo, now + 299);
        assertEquals("", did());
        keys.press(undo, now + 300);
        assertEquals("ctrl+ z+ z- ctrl-", did());
        assertEquals("the mode stays", PortalKeys.Page.APP, keys.page());
    }

    @Test public void repeatingKeepsWhatIsArmed() {
        tap("Shift");
        PortalKeys.Key right = find("→");
        assertTrue(right.repeat);
        keys.repeat(right, now);
        keys.repeat(right, now);
        keys.repeated();
        assertEquals("shift+ right+ right- right+ right- shift-", did());
    }

    @Test public void aDraftWaitsAndComesBack() {
        front("word", 1);
        keys.draft("Dear");
        assertTrue(keys.showsDraft());
        keys.park();
        assertTrue(keys.escape());
        tap("Ctrl", "Home");
        assertEquals("ctrl+ home+ home- ctrl-", did());
        assertTrue("still parked", keys.parked());
        keys.right();
        assertTrue(keys.showsDraft());
        keys.right();
        assertEquals("'Dear' enter+ enter-", did());
        assertFalse(keys.showsDraft());
    }

    @Test public void typingDefaultsAndChoicesAreKept() {
        front("photoshop", 1);
        assertTrue(keys.direct());
        keys.direct(false);
        assertFalse(keys.direct());
        keys.favor(new PortalKeys.Window("w0", "blender", "Blender", "x"));
        assertEquals("pin:blender", did());
        String kept = keys.choices();
        PortalKeys again = new PortalKeys(profiles, new PortalKeys.Out() {
            @Override public void carry(List<JSONObject> e) { }

            @Override public void changed() { }
        });
        again.choices(kept);
        again.front("w", "photoshop", "Photoshop", "photoshop", List.of(), 0);
        assertFalse(again.direct());
        assertTrue(again.favorite("blender"));
    }

    @Test public void ownKeysComeFirstAndSurviveNewData() {
        assertTrue(profiles.add("photoshop", "Mine", "Ctrl+Alt+M"));
        assertFalse(profiles.add("photoshop", "Bad", "Ctrl+Nope"));
        PortalProfiles.Entry undo = profiles.keys("photoshop", "photoshop").get(3);
        assertEquals("Undo", undo.label);
        profiles.hide("photoshop", undo);
        PortalProfiles.Entry size = profiles.keys("photoshop", "photoshop").get(1);
        assertTrue(profiles.edit("photoshop", size, "Smaller", "Shift+["));
        List<PortalProfiles.Entry> next = profiles(profiles.own()).keys("photoshop", "photoshop");
        assertEquals("Mine", next.get(0).label);
        assertEquals("Smaller", next.get(1).label);
        assertEquals("Redo", next.get(3).label);
        profiles.restore("photoshop");
        assertEquals("Undo", profiles.keys("photoshop", "photoshop").get(3).label);
    }

    /** One place for each deed, whatever the player: he learns it once. */
    @Test public void playersKeepOneOrder() throws Exception {
        PortalProfiles all = profiles("");
        for (String id : new String[]{"youtube", "vlc", "netflix", "mpv", "mpchc", "kodi", "spotify"}) {
            List<String> order = id.equals("spotify") ? PortalPlayerSign.MUSIC : PortalPlayerSign.VIDEO;
            int at = -1;
            for (PortalProfiles.Entry e : all.keys(id, id)) {
                if (e.act.isEmpty()) continue;
                assertTrue(id + " " + e.act, order.indexOf(e.act) > at);
                at = order.indexOf(e.act);
            }
            assertTrue(id, at >= 5);
        }
        PortalProfiles.Entry back = all.keys("youtube", "youtube").get(0);
        assertEquals(10, back.jump);
        assertTrue(all.edit("youtube", back, "Rewind", back.send));
        assertEquals("his own name is to be read", "", all.keys("youtube", "youtube").get(0).act);
    }

    @Test public void everyKeyOfTheFileCanBeSent() throws Exception {
        File f = new File("portal/ui/keybar-profiles.json");
        for (int i = 0; i < 3 && !f.exists(); i++) f = new File("../".repeat(i + 1) + "portal/ui/keybar-profiles.json");
        JSONArray all = new JSONArray(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        int n = 0;
        for (int i = 0; i < all.length(); i++) {
            JSONArray k = all.getJSONObject(i).getJSONArray("keys");
            for (int j = 0; j < k.length(); j++, n++) {
                assertNotNull(k.getJSONObject(j).toString(), PortalShortcut.read(k.getJSONObject(j).getString("send")));
            }
        }
        assertEquals(52, all.length());
        assertTrue(n >= 600);
    }
}
