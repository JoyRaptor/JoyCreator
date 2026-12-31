import com.fadcam.joyfolder.FileKind;
import com.fadcam.ui.library.LibraryClassifier;
import com.fadcam.ui.library.LibraryClassifier.Capture;
import com.fadcam.ui.library.LibraryClock;
import com.fadcam.ui.library.LibraryFilter;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.VideoLengthRule;
import com.fadcam.ui.library.LibraryKind;
import com.fadcam.ui.library.LibrarySections;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Tests for the Library's pure logic (app/src/main/java/com/fadcam/ui/library): which kind a
 * folder file is, what each filter keeps, the chip counts, name order, and the date bands.
 * Plain Java, no Gradle: see run.sh.
 */
public final class LibraryTests {

    private static int passed, failed;
    private static final long DAY = 24L * 60 * 60 * 1000;
    private static final long TODAY = 1791849600000L;   // a local midnight, any will do

    public static void main(String[] args) {
        run("kinds: work, supplies, documents by ending", LibraryTests::kindsByEnding);
        run("kinds: recordings, photos, exports, clips by maker", LibraryTests::kindsByMaker);
        run("kinds: project media copies and voiceovers are hidden", LibraryTests::kindsProjectMedia);
        run("shared in: share-in and import, not joybot", LibraryTests::sharedInOrigins);
        run("filter: All skips project media, its own chip shows it", LibraryTests::filterAllAndHidden);
        run("filter: shared in any / only / hide", LibraryTests::filterShared);
        run("filter: search every word, case and accent blind", LibraryTests::filterSearch);
        run("counts: per kind under search and shared, All total", LibraryTests::counts);
        run("sort: newest, then name in number order", LibraryTests::sort);
        run("bands: today, yesterday, week, month, earlier", LibraryTests::bands);
        run("bands: rows carry headers only when banded", LibraryTests::bandRows);
        run("clock: m:ss, then h:mm:ss, as the lobby writes it", LibraryTests::clock);
        run("sheets: a look and its PNG or WebP preview are one card; the newer of two wins", LibraryTests::sheets);
        run("refresh: an identical card is the same card; any shown field makes it a different one (R3-LIB-04)", LibraryTests::sameShown);
        run("refresh: one of 5,000 cards pinned, or taken off again, is the only one drawn again", LibraryTests::onePinnedOfMany);
        run("lengths: a card copied with a running time keeps every other field; when a video is measured; FFprobe seconds read (REB-REC 12-10)", LibraryTests::lengths);
        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void kindsByEnding() {
        eq(LibraryKind.PROJECTS, k("Promo.joyproject", "mirror"));
        eq(LibraryKind.DRAWINGS, k("Dino walk.joybrush", null));
        eq(LibraryKind.SPRITE_SHEETS, k("Run cycle.sprite.json", null));
        eq(LibraryKind.AVATARS, k("Bunny.avatar.json", null));
        eq(LibraryKind.SUPPLIES, k("Soft pencil.brush.json", null));
        eq(LibraryKind.SUPPLIES, k("Archivo.ttf", null));
        eq(LibraryKind.SUPPLIES, k("Warm.cube", null));
        eq(LibraryKind.DOCUMENTS, k("Lecture 3.srt", null));
        eq(LibraryKind.DOCUMENTS, k("notes.json", null));
        eq(LibraryKind.OTHER, k("archive.zip", null));
    }

    static void kindsByMaker() {
        eq(LibraryKind.RECORDINGS, LibraryClassifier.kindOf("Screen recording 2026-10-13 14.32.mp4", null, Capture.RECORDING));
        eq(LibraryKind.RECORDINGS, k("take.mp4", "recording"));
        eq(LibraryKind.PHOTOS, LibraryClassifier.kindOf("Photo 2026-10-13 14.32.jpg", null, Capture.PHOTO));
        eq(LibraryKind.EXPORTS, k("Promo.mp4", "export"));
        eq(LibraryKind.EXPORTS, LibraryClassifier.kindOf("Merged 2026-10-13.mp4", null, Capture.STUDIO_OUTPUT));
        eq(LibraryKind.CLIPS, k("from whatsapp.mp4", "share-in"));
        eq(LibraryKind.CLIPS, k("dropped in.mov", null));
        eq(LibraryKind.IMAGES, k("cat.png", "share-in"));
        eq(LibraryKind.IMAGES, k("joybot idea.png", "joybot"));
        eq(LibraryKind.AUDIO, k("song.mp3", "share-in"));
        eq(LibraryKind.RECORDINGS, k("mic take.m4a", "recording"));
    }

    static void kindsProjectMedia() {
        eq(LibraryKind.PROJECT_MEDIA, k("Lecture 3 image.jpg", "mirror"));
        eq(LibraryKind.PROJECT_MEDIA, k("Lecture 3 clip.mp4", "mirror"));
        eq(LibraryKind.PROJECT_MEDIA, k("Voiceover 1.wav", "voiceover"));
        check(LibraryKind.PROJECT_MEDIA.hiddenByDefault(), "project media hidden by default");
        check(!LibraryKind.IMAGES.hiddenByDefault(), "images shown");
    }

    static void sharedInOrigins() {
        check(LibraryClassifier.isSharedIn("share-in"), "share-in");
        check(LibraryClassifier.isSharedIn("import"), "import");
        check(!LibraryClassifier.isSharedIn("joybot"), "joybot is made here");
        check(!LibraryClassifier.isSharedIn("mirror"), "mirror");
        check(!LibraryClassifier.isSharedIn(null), "null");
    }

    static void filterAllAndHidden() {
        List<LibraryItem> all = sample();
        LibraryFilter f = new LibraryFilter();
        List<LibraryItem> shown = f.apply(all);
        for (LibraryItem it : shown) check(it.kind != LibraryKind.PROJECT_MEDIA, "All hides project media");
        eq(all.size() - 1, shown.size());
        f.setKind(LibraryKind.PROJECT_MEDIA);
        eq(1, f.apply(all).size());
        f.setKind(LibraryKind.IMAGES);
        eq(2, f.apply(all).size());
    }

    static void filterShared() {
        List<LibraryItem> all = sample();
        LibraryFilter f = new LibraryFilter();
        f.setShared(LibraryFilter.Shared.ONLY);
        List<LibraryItem> only = f.apply(all);
        eq(2, only.size());
        for (LibraryItem it : only) check(it.sharedIn, "only shared");
        f.setShared(LibraryFilter.Shared.HIDE);
        for (LibraryItem it : f.apply(all)) check(!it.sharedIn, "none shared");
        eq(LibraryFilter.Shared.ONLY, LibraryFilter.Shared.ANY.next());
        eq(LibraryFilter.Shared.HIDE, LibraryFilter.Shared.ONLY.next());
        eq(LibraryFilter.Shared.ANY, LibraryFilter.Shared.HIDE.next());
    }

    static void filterSearch() {
        List<LibraryItem> all = sample();
        LibraryFilter f = new LibraryFilter();
        f.setQuery("  CAFE  ");
        eq(Arrays.asList("Café sign"), names(f.apply(all)));
        f.setQuery("run restore");          // one word in the name, one in its project
        eq(Arrays.asList("Run cycle"), names(f.apply(all)));
        f.setQuery("untitled");             // shown by its video's file name, found by its stored name
        eq(Arrays.asList("Beach clip.mp4"), names(f.apply(all)));
        f.setQuery("nothing like this");
        eq(0, f.apply(all).size());
        check(f.narrowed(), "a query narrows");
        f.setQuery("");
        check(!f.narrowed(), "empty query does not");
    }

    static void counts() {
        List<LibraryItem> all = sample();
        LibraryFilter f = new LibraryFilter();
        Map<LibraryKind, Integer> c = f.counts(all);
        eq(2, c.get(LibraryKind.IMAGES));
        eq(1, c.get(LibraryKind.PROJECT_MEDIA));
        eq(0, c.get(LibraryKind.AVATARS));
        eq(all.size() - 1, f.allCount(all));
        // 12-23: the app's own looks are under Supplies, not among the person's things, until searched for.
        List<LibraryItem> more = new java.util.ArrayList<>(all);
        LibraryItem outrun = new LibraryItem("folder:Supplies/Looks/Outrun.vis.json", LibraryKind.SUPPLIES, "Outrun", 9, 9, false);
        outrun.builtIn = true;
        more.add(outrun);
        eq(all.size() - 1, f.allCount(more));
        check(!f.apply(more).contains(outrun), "All leaves the app's own look out");
        eq(c.get(LibraryKind.SUPPLIES) + 1, f.counts(more).get(LibraryKind.SUPPLIES));
        f.setQuery("outrun");
        eq(Arrays.asList("Outrun"), names(f.apply(more)));
        eq(1, f.allCount(more));
        f.setQuery("");
        f.setKind(LibraryKind.SUPPLIES);
        check(f.apply(more).contains(outrun), "its own chip shows it");
        f.setKind(LibraryKind.PROJECTS);              // the kind chosen never changes the counts
        eq(c, f.counts(all));
        f.setShared(LibraryFilter.Shared.ONLY);
        Map<LibraryKind, Integer> s = f.counts(all);
        eq(1, s.get(LibraryKind.IMAGES));
        eq(1, s.get(LibraryKind.CLIPS));
        eq(2, f.allCount(all));
    }

    static void sort() {
        List<LibraryItem> all = new ArrayList<>();
        all.add(item("Take 10", LibraryKind.CLIPS, TODAY + 3, false));
        all.add(item("take 2", LibraryKind.CLIPS, TODAY + 1, false));
        all.add(item("Take 1", LibraryKind.CLIPS, TODAY + 2, false));
        all.add(item("Ábaco", LibraryKind.CLIPS, TODAY, false));
        LibraryFilter f = new LibraryFilter();
        eq(Arrays.asList("Take 10", "Take 1", "take 2", "Ábaco"), names(f.apply(all)));
        f.setSort(LibraryFilter.Sort.NAME);
        eq(Arrays.asList("Ábaco", "Take 1", "take 2", "Take 10"), names(f.apply(all)));
        // REB-REC 12-09: the classic Records sort, oldest first (biggest first is P083's, below).
        f.setSort(LibraryFilter.Sort.OLDEST);
        eq(Arrays.asList("\u00c1baco", "take 2", "Take 1", "Take 10"), names(f.apply(all)));
        eq(LibraryFilter.Sort.OLDEST, LibraryFilter.Sort.SIZE.next());
        eq(LibraryFilter.Sort.NEWEST, LibraryFilter.Sort.OLDEST.next());
        eq(0, LibraryFilter.naturalCompare("Take 02", "Take 2"));
        check(LibraryFilter.naturalCompare("a", "a1") < 0, "shorter first");
        // P083 free up space: biggest first, unknown sizes last, and the header cycle visits all three
        List<LibraryItem> sized = new ArrayList<>();
        sized.add(new LibraryItem("a", LibraryKind.CLIPS, "Small", TODAY + 1, 10, false));
        sized.add(new LibraryItem("b", LibraryKind.CLIPS, "Unknown", TODAY + 9, -1, false));
        sized.add(new LibraryItem("c", LibraryKind.CLIPS, "Huge", TODAY, 5_000_000, false));
        sized.add(new LibraryItem("d", LibraryKind.CLIPS, "Middle", TODAY + 2, 4_000, false));
        for (LibraryItem it : sized) it.fileKind = FileKind.OTHER;
        f.setSort(LibraryFilter.Sort.SIZE);
        eq(Arrays.asList("Huge", "Middle", "Small", "Unknown"), names(f.apply(sized)));
        eq(LibraryFilter.Sort.NAME, LibraryFilter.Sort.NEWEST.next());
        eq(LibraryFilter.Sort.SIZE, LibraryFilter.Sort.NAME.next());
        // (SIZE -> OLDEST -> NEWEST: checked above with the classic Records sorts)
    }

    static void bands() {
        eq(LibrarySections.Band.TODAY, LibrarySections.bandOf(TODAY + 5, TODAY));
        eq(LibrarySections.Band.YESTERDAY, LibrarySections.bandOf(TODAY - 1, TODAY));
        eq(LibrarySections.Band.YESTERDAY, LibrarySections.bandOf(TODAY - DAY, TODAY));
        eq(LibrarySections.Band.THIS_WEEK, LibrarySections.bandOf(TODAY - DAY - 1, TODAY));
        eq(LibrarySections.Band.THIS_WEEK, LibrarySections.bandOf(TODAY - 6 * DAY, TODAY));
        eq(LibrarySections.Band.THIS_MONTH, LibrarySections.bandOf(TODAY - 7 * DAY, TODAY));
        eq(LibrarySections.Band.EARLIER, LibrarySections.bandOf(TODAY - 40 * DAY, TODAY));
    }

    static void bandRows() {
        List<LibraryItem> sorted = new ArrayList<>();
        sorted.add(item("a", LibraryKind.CLIPS, TODAY + 10, false));
        sorted.add(item("b", LibraryKind.CLIPS, TODAY + 5, false));
        sorted.add(item("c", LibraryKind.CLIPS, TODAY - 3 * DAY, false));
        List<LibrarySections.Row> rows = LibrarySections.rows(sorted, true, TODAY);
        eq(5, rows.size());
        check(rows.get(0).isHeader() && rows.get(0).band == LibrarySections.Band.TODAY, "today first");
        eq(2, rows.get(0).bandCount);
        check(rows.get(3).isHeader() && rows.get(3).band == LibrarySections.Band.THIS_WEEK, "then this week");
        eq(3, LibrarySections.rows(sorted, false, TODAY).size());
    }

    static void clock() {
        eq("0:00", LibraryClock.of(0));
        eq("0:00", LibraryClock.of(-5));
        eq("0:47", LibraryClock.of(47_999));          // cut, not rounded
        eq("2:05", LibraryClock.of(125_000));
        eq("59:59", LibraryClock.of(3_599_000));
        eq("1:00:00", LibraryClock.of(3_600_000));
        eq("1:02:03", LibraryClock.of(3_723_000));
    }

    // ── helpers ────────────────────────────────────────────────────────────────────

    static LibraryKind k(String name, String origin) {
        return LibraryClassifier.kindOf(name, origin, Capture.NONE);
    }

    static List<LibraryItem> sample() {
        List<LibraryItem> all = new ArrayList<>();
        all.add(item("Restore video test", LibraryKind.PROJECTS, TODAY + 9, false));
        LibraryItem sheet = item("Run cycle", LibraryKind.SPRITE_SHEETS, TODAY + 8, false);
        sheet.parentName = "Restore video test";
        all.add(sheet);
        // A project shown by its video's file name still answers to its stored name "Untitled".
        LibraryItem unnamed = item("Beach clip.mp4", LibraryKind.PROJECTS, TODAY + 7, false);
        unnamed.searchAlias = "Untitled";
        all.add(unnamed);
        all.add(item("Café sign", LibraryKind.IMAGES, TODAY + 7, true));
        all.add(item("Joybot idea", LibraryKind.IMAGES, TODAY + 6, false));
        all.add(item("From a friend", LibraryKind.CLIPS, TODAY + 5, true));
        all.add(item("Screen recording 2026-10-13", LibraryKind.RECORDINGS, TODAY + 4, false));
        all.add(item("Lecture 3 image", LibraryKind.PROJECT_MEDIA, TODAY + 3, false));
        return all;
    }

    static LibraryItem file(String path, long modified) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        LibraryItem it = new LibraryItem("folder:" + path, LibraryKind.SUPPLIES, name, modified, 1, false);
        it.fileName = name;
        it.folderPath = path;
        it.uri = "uri:" + path;
        return it;
    }

    static void sheets() {
        List<LibraryItem> items = new ArrayList<>(Arrays.asList(
                file("Supplies/Looks/Dust.text.json", 10_000),
                file("Supplies/Looks/Dust.5x4.sprite.png", 5_000),      // the old preview
                file("Supplies/Looks/Dust.5x4.sprite.webp", 11_000),    // the new one
                file("Supplies/Looks/Gold.text.json", 10_000),
                file("Supplies/Looks/Gold.5x4.sprite.png", 10_500),     // only an old PNG: still its preview
                file("Supplies/Looks/Ice.text.json", 20_000),
                file("Supplies/Looks/Ice.5x4.sprite.webp", 1_000),      // older than its look: made again
                file("Supplies/Looks/Ink.text.json", 1_000),            // no preview at all: made again
                file("Pictures/Run.4x2.sprite.webp", 1_000),            // a sheet of its own plays on its card
                file("Pictures/Dust.5x4.sprite.webp", 1_000)));         // another folder: not Dust's preview
        List<String> stale = com.fadcam.ui.library.SheetLinks.link(items);
        List<String> names = new ArrayList<>();
        for (LibraryItem it : items) names.add(it.folderPath);
        eq(Arrays.asList("Supplies/Looks/Dust.text.json", "Supplies/Looks/Gold.text.json", "Supplies/Looks/Ice.text.json",
                "Supplies/Looks/Ink.text.json", "Pictures/Run.4x2.sprite.webp", "Pictures/Dust.5x4.sprite.webp"), names);
        eq("Dust.5x4.sprite.webp", items.get(0).thumbSheet);
        eq("uri:Supplies/Looks/Dust.5x4.sprite.webp", items.get(0).thumb);
        eq("Gold.5x4.sprite.png", items.get(1).thumbSheet);
        eq("Run.4x2.sprite.webp", items.get(4).thumbSheet);
        eq(Arrays.asList("Supplies/Looks/Ice.text.json", "Supplies/Looks/Ink.text.json"), stale);
    }

    static void sameShown() {
        LibraryItem a = item("Dust", LibraryKind.SPRITE_SHEETS, 100, false);
        a.thumb = "file:///x/Dust.5x4.sprite.png";
        a.thumbSheet = "Dust.5x4.sprite.png";
        LibraryItem b = item("Dust", LibraryKind.SPRITE_SHEETS, 100, false);
        b.thumb = "file:///x/Dust.5x4.sprite.png";
        b.thumbSheet = "Dust.5x4.sprite.png";
        check(a.sameShown(b) && b.sameShown(a), "identical cards are the same");
        check(!a.sameShown(null), "null is different");
        b.thumb = "file:///x/Dust2.5x4.sprite.png";
        check(!a.sameShown(b), "a new picture is a different card");
        b.thumb = a.thumb;
        LibraryItem c = item("Dust", LibraryKind.SPRITE_SHEETS, 101, false);
        c.thumb = a.thumb;
        c.thumbSheet = a.thumbSheet;
        check(!a.sameShown(c), "a newer file (same path) is a different card: its picture must reload");
        LibraryItem d = item("Dust", LibraryKind.SPRITE_SHEETS, 100, false);
        d.thumb = a.thumb;
        d.thumbSheet = a.thumbSheet;
        d.layers = 3;
        check(!a.sameShown(d), "facts that arrive later (layers) make a different card");
        d.layers = -1;
        check(a.sameShown(d), "and back");
        d.pinned = true;
        check(!a.sameShown(d) && !d.sameShown(a), "pinned to a Story Board, or taken off it: the card shows or loses its pin");
    }

    static void onePinnedOfMany() {
        List<LibraryItem> before = many(-1), pinned = many(3210), after = many(-1);   // read again each time: new objects
        eq(Arrays.asList(), drawnAgain(before, after));
        eq(Arrays.asList(3210), drawnAgain(before, pinned));
        eq(Arrays.asList(), drawnAgain(pinned, many(3210)));
        eq(Arrays.asList(3210), drawnAgain(pinned, after));
    }

    static List<LibraryItem> many(int pinned) {
        List<LibraryItem> out = new ArrayList<>();
        for (int i = 0; i < 5000; i++) {
            LibraryItem it = item("Picture " + i, LibraryKind.values()[i % LibraryKind.values().length], 100 + i, i % 3 == 0);
            it.folderPath = "Photos/Picture " + i + ".png";
            it.pinned = i == pinned;
            out.add(it);
        }
        return out;
    }

    /** The places whose card is drawn again, by the question LibraryAdapter.submit asks of each. */
    static List<Integer> drawnAgain(List<LibraryItem> old, List<LibraryItem> now) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < old.size(); i++) if (!old.get(i).sameShown(now.get(i))) out.add(i);
        return out;
    }

    static void lengths() throws Exception {
        LibraryItem a = new LibraryItem("media:x", LibraryKind.RECORDINGS, "Back camera", 1000L, 4096L, true);
        int set = 0;
        for (java.lang.reflect.Field f : LibraryItem.class.getDeclaredFields()) {
            int m = f.getModifiers();
            if (java.lang.reflect.Modifier.isStatic(m) || java.lang.reflect.Modifier.isFinal(m) || java.lang.reflect.Modifier.isTransient(m)) continue;
            Class<?> t = f.getType();
            if (t == String.class) f.set(a, "v-" + f.getName());
            else if (t == int.class) f.setInt(a, 7);
            else if (t == long.class) f.setLong(a, 77L);
            else if (t == float.class) f.setFloat(a, 7.5f);
            else if (t == boolean.class) f.setBoolean(a, true);
            else if (t == FileKind.class) f.set(a, FileKind.VIDEO);
            else if (t == LibraryItem.Trouble.class) f.set(a, LibraryItem.Trouble.COPY);
            else if (t == com.fadcam.ui.library.Find.Words.class) f.set(a, new com.fadcam.ui.library.Find.Words("v " + f.getName()));
            else if (t == List.class) f.set(a, java.util.Arrays.asList("p-" + f.getName()));
            else throw new IllegalStateException("lengths test does not know field type " + t + " of " + f.getName());
            set++;
        }
        check(set >= 20, "every changeable field was given a value (" + set + ")");
        LibraryItem b = a.withDuration(252000L);
        check(b != a, "a new object, so the list sees a change");
        eq(77L, a.durationMs);
        eq(252000L, b.durationMs);
        for (java.lang.reflect.Field f : LibraryItem.class.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || java.lang.reflect.Modifier.isTransient(f.getModifiers()) || f.getName().equals("durationMs")) continue;
            check(java.util.Objects.equals(f.get(a), f.get(b)), "copy keeps " + f.getName());
        }
        check(!a.sameShown(b), "a new running time is a different card");
        check(a.sameShown(a.withDuration(a.durationMs)), "the same running time is the same card");

        long now = 10_000_000L;
        check(VideoLengthRule.shouldMeasure(true, "content://v", false, now - 60_000L, now, false), "a quiet video with no length is measured");
        check(!VideoLengthRule.shouldMeasure(true, "content://v", false, now - 5_000L, now, false), "a file still being written is not");
        check(!VideoLengthRule.shouldMeasure(true, "content://v", false, now - 60_000L, now, true), "nor one already tried at this size");
        check(!VideoLengthRule.shouldMeasure(true, "content://v", true, now - 60_000L, now, false), "nor one whose length is known");
        check(!VideoLengthRule.shouldMeasure(false, "content://v", false, now - 60_000L, now, false), "nor a picture");
        check(!VideoLengthRule.shouldMeasure(true, null, false, now - 60_000L, now, false), "nor one with no link");

        // emulator run 51788837623: a film still being filmed, 9 s after its last write; the list looked at it 30 s before
        class Film implements VideoLengthRule.Film {
            long size = 5000, modified = now - 9_000L, ms = 12_000L;
            boolean grows;
            int probed;
            public long size() { return size; }
            public long modified() { return modified; }
            public long probe() {
                probed++;
                if (grows) { size += 900; modified = now; }
                return ms;
            }
        }
        Film f = new Film();
        eq(VideoLengthRule.NOT_YET, VideoLengthRule.measure(f, 5000, now));
        eq(0, f.probed);
        f.modified = now - 40_000L;
        eq(VideoLengthRule.LIST_BEHIND, VideoLengthRule.measure(f, 3000, now));   // quiet, but not the film the list knows
        eq(0, f.probed);
        f.grows = true;
        eq(VideoLengthRule.NOT_YET, VideoLengthRule.measure(f, 5000, now));   // filmed on while it was measured
        f = new Film();
        f.modified = now - 40_000L;
        eq(12_000L, VideoLengthRule.measure(f, 5000, now));
        f.size = f.modified = -1;                                             // an online folder: only the list knows
        eq(12_000L, VideoLengthRule.measure(f, 5000, now));

        // a length is kept with what it was measured of
        String of = VideoLengthRule.of(5000, 77);
        check(VideoLengthRule.sure(12_000L, of, 5000, 77), "of the film as it is");
        eq(12_000L, VideoLengthRule.shown(12_000L, of, 5000, 77));
        eq(-1L, VideoLengthRule.shown(12_000L, of, 9000, 99));                // the film went on: no part-length on its card
        check(!VideoLengthRule.sure(12_000L, of, 9000, 99), "and it is measured again");
        for (String unknown : new String[]{null, "/storage/old/thumb.jpg"}) { // saved before this was kept
            eq(12_000L, VideoLengthRule.shown(12_000L, unknown, 5000, 77));
            check(!VideoLengthRule.sure(12_000L, unknown, 5000, 77), "shown, and measured again");
        }
        // FFprobe is asked only where its ARM code is the machine's own, not where a translator would run it
        check(VideoLengthRule.ffprobeRuns(new String[]{"arm64-v8a", "armeabi-v7a", "armeabi"}), "a phone");
        check(VideoLengthRule.ffprobeRuns(new String[]{"armeabi-v7a", "armeabi"}), "an old phone");
        check(!VideoLengthRule.ffprobeRuns(new String[]{"x86_64", "x86", "arm64-v8a", "armeabi-v7a"}), "not a Chromebook that translates ARM");
        check(!VideoLengthRule.ffprobeRuns(new String[]{"x86"}), "nor an x86 tablet");
        check(!VideoLengthRule.ffprobeRuns(new String[0]) && !VideoLengthRule.ffprobeRuns(null), "nor one that does not say");
        eq(12480L, VideoLengthRule.millis("12.480000"));
        eq(600000L, VideoLengthRule.millis(" 600 "));
        for (String bad : new String[]{null, "", "abc", "0", "-3.2", "NaN", "Infinity"}) {
            eq(-1L, VideoLengthRule.millis(bad));
        }
    }
    static LibraryItem item(String name, LibraryKind kind, long modified, boolean shared) {
        LibraryItem it = new LibraryItem(kind + ":" + name, kind, name, modified, -1, shared);
        it.fileKind = FileKind.OTHER;
        return it;
    }

    static List<String> names(List<LibraryItem> items) {
        List<String> out = new ArrayList<>();
        for (LibraryItem it : items) out.add(it.name);
        return out;
    }

    interface Body { void run() throws Exception; }

    static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("PASS  " + name);
        } catch (Throwable t) {
            failed++;
            System.out.println("FAIL  " + name + "\n      " + t);
        }
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }
}
