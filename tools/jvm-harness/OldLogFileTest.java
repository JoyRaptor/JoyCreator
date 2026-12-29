package cc.joycreator.log;

import android.content.ContentResolver.Row;
import android.content.Context;
import android.net.Uri;
import android.os.Build;

import com.fadcam.Log;
import com.fadcam.SharedPreferencesManager;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.concurrent.ExecutorService;

/**
 * A log an older version wrote, uncleaned, still lies on the phone. The app's real LogBook, LogFile and Log on a small stand-in for the
 * phone's list of downloads (oldlog-stubs): the app's own old log is cleaned once, whole or not at all, and only then offered to other
 * apps; nobody else's file is touched and nothing is deleted unasked. See run-debuglog.sh.
 */
public class OldLogFileTest {
    static int failed = 0, passed = 0;

    static final String LINE = "prewarmFragmentIfMissing: Failed for position ";       // one the app really has (FragmentNav)
    static final String OLD = "<font color=\"34495e\">2026-01-02 03:04:05 INFO: [RecordingService]Using location for SAF recording: 52.370216, 4.895168</font><br>"
            + "<font color=\"34495e\">2026-01-02 03:04:06 INFO: [DocEdit]could not read /storage/emulated/0/Rosa/our trip.mp4</font><br>"
            + "<font color=\"f1c40f\">2026-01-02 03:04:07 WARNING: [FragmentNav]" + LINE + "7</font><br>";
    static final String[] PRIVATE = {"52.37", "4.89", "Rosa", "trip", "storage"};

    static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (ok) passed++; else failed++;
    }

    static boolean clean(String s) {
        if (s == null) return false;
        for (String p : PRIVATE) if (s.contains(p)) return false;
        return s.startsWith(LogLine.CLEAN);
    }

    static boolean whole(String s) { return clean(s) && s.contains("03:04:05") && s.contains(LINE + "7"); }

    static void forget() throws Exception {
        LogBook.on(false);
        settle();
        for (String f : new String[]{"place", "opened"}) {
            Field x = LogBook.class.getDeclaredField(f);
            x.setAccessible(true);
            x.set(null, f.equals("opened") ? (Object) false : null);
        }
        LogBook.started = false;
    }

    /** Until the log's own thread has done all it was asked. */
    static void settle() throws Exception {
        Field w = LogBook.class.getDeclaredField("worker");
        w.setAccessible(true);
        for (int i = 0; i < 2; i++) {
            ((ExecutorService) w.get(null)).submit(() -> { }).get();
            Thread.sleep(300);                           // (a line is written a quarter of a second after it was said)
        }
        ((ExecutorService) w.get(null)).submit(() -> { }).get();
    }

    static Context phone() throws Exception {
        forget();
        Context c = new Context(Files.createTempDirectory("oldlog").toFile());
        LogBook.app = c;
        return c;
    }

    /** The app is opened: today, or again another day. */
    static void start(Context c, boolean on) throws Exception {
        forget();
        SharedPreferencesManager.on = on;
        LogBook.app = null;
        Log.init(c);
    }

    static Row put(Context c, String name, String owner, String holds) {
        Row r = new Row(c.downloads.rows.size() + 1, name, owner, holds);
        c.downloads.rows.add(r);
        return r;
    }

    static Row put(Context c, String name, String owner) { return put(c, name, owner, OLD); }

    static boolean deleteAll(Context c) { return Log.deleteLogs(c, Log.ownLogs(c).keySet()); }

    static String shared(Context c) throws Exception {
        Uri u = Log.getSharableLogUri(c);
        return u == null ? null : c.downloads.row(u).text();
    }

    public static void main(String[] a) throws Exception {
        onTheFirstStart();
        onlyItsOwn();
        killedOrFull();
        fullForGood();
        newLinesMeanwhile();
        whatTheLinesHold();
        bigAndBroken();
        olderPhones();
        deletedFromThePage();
        thePageSaysSo();
        System.out.println(passed + " passed, " + failed + " failed");
        System.exit(failed > 0 ? 1 : 0);
    }

    static void onTheFirstStart() throws Exception {
        Context c = phone();
        Row old = put(c, LogFile.NAME, "app.test");
        start(c, false);
        settle();
        check("the first start cleans the old log, also with the log off and its page never opened: " + old.text(), whole(old.text()));
        check("times and the app's own words stay", old.text().contains("2026-01-02 03:04:05") && old.text().contains("Using location for SAF recording"));
        int times = c.downloads.rewritten;
        start(c, false);
        settle();
        check("once, not at every start", times == 1 && c.downloads.rewritten == 1);
        check("then it can be shared and is what the page shows", whole(shared(c)) && Log.readLogAsHtml(c).equals(old.text()));
        check("no second copy is left in the app", c.inside.list().length == 0);

        c = phone();
        put(c, LogFile.NAME, "app.test");
        check("shared before any start has cleaned it: cleaned first", whole(shared(c)));

        c = phone();
        start(c, true);
        settle();
        Row now = c.downloads.rows.get(0);
        now.holds = (now.text() + OLD).getBytes(StandardCharsets.UTF_8);              // an older version was put back for a day
        start(c, false);
        check("lines an older version wrote after ours are cleaned before it is shared", whole(shared(c)));
    }

    static void onlyItsOwn() throws Exception {
        Context c = phone();
        Row before = put(c, LogFile.NAME, null), other = put(c, "JoyCreator_debug (1).html", "some.other.app"), named = put(c, "FADCAM_debug.html", "app.test"),
                film = put(c, "my notes.html", "app.test");
        start(c, false);
        settle();
        check("a log of an earlier install and one of another app are not touched", before.text().equals(OLD) && other.text().equals(OLD));
        check("nor is any other file of the app", film.text().equals(OLD));
        check("the app's own log under its first name is cleaned", whole(named.text()));
        check("none of them is offered or shown", Log.getSharableLogUri(c) == null && Log.readLogAsHtml(c).isEmpty());
        check("and none deleted", c.downloads.rows.size() == 4);
        start(c, true);
        settle();
        check("the new log is a file of its own", clean(shared(c)) && c.downloads.rows.size() == 5 && before.text().equals(OLD));
        String mine = c.downloads.rows.get(4).name;
        check("the question before deleting names the app's own two logs: " + Log.ownLogs(c).values(),
                new java.util.ArrayList<>(Log.ownLogs(c).values()).equals(java.util.Arrays.asList("Download/Joy Creator/" + mine, "Download/Joy Creator/FADCAM_debug.html")));
        check("deleting them takes those alone", deleteAll(c) && c.downloads.rows.equals(java.util.Arrays.asList(before, other, film)));

        c = phone();
        Row first = put(c, LogFile.NAME, "app.test"), second = put(c, "JoyCreator_debug (1).html", "app.test");
        start(c, false);
        settle();
        check("of two old logs of its own both are cleaned", whole(first.text()) && whole(second.text()));
    }

    static void killedOrFull() throws Exception {
        for (int n : new int[]{0, 10, LogLine.CLEAN.length() + 1, 200}) {
            Context c = phone();
            Row old = put(c, LogFile.NAME, "app.test");
            c.downloads.dieAfter = n;
            start(c, false);
            settle();
            check("killed after " + n + " bytes: the half file is not offered", old.holds.length == n && Log.getSharableLogUri(c) == null && Log.readLogAsHtml(c).isEmpty());
            check("the whole clean copy lies inside the app, where backups do not go", c.inside.list().length == 1
                    && whole(new String(Files.readAllBytes(c.inside.listFiles()[0].toPath()), StandardCharsets.UTF_8)));
            c.downloads.dieAfter = -1;
            start(c, false);
            settle();
            check("and the next start makes it whole, with every line", whole(old.text()) && whole(shared(c)) && c.inside.list().length == 0);
        }

        Context c = phone();
        put(c, LogFile.NAME, "app.test");
        c.downloads.dieAfter = 10;
        start(c, false);
        settle();
        c.downloads.dieAfter = -1;
        c.downloads.rows.clear();
        start(c, false);
        settle();
        check("a person deletes the half file: the copy inside the app goes too, and no new file is made", c.inside.list().length == 0 && c.downloads.rows.isEmpty());

        c = phone();
        Row old = put(c, LogFile.NAME, "app.test");
        c.downloads.full = true;
        start(c, false);
        settle();
        check("a full phone: not offered, not lost", old.text().equals(OLD) && Log.getSharableLogUri(c) == null && Log.readLogAsHtml(c).isEmpty());
        c.downloads.full = false;
        start(c, false);
        settle();
        check("with room again it is cleaned", whole(shared(c)));

        c = phone();
        old = put(c, LogFile.NAME, "app.test");
        File room = c.inside;
        c.inside = new File(room, "none/there");
        start(c, true);
        Log.w("FragmentNav", LINE + "8");
        settle();
        check("no room inside the app: the old log stays as it is and new lines get a file of their own",
                old.text().equals(OLD) && c.downloads.rows.size() == 2 && clean(shared(c)) && shared(c).contains(LINE + "8") && !shared(c).contains("03:04:05"));
    }

    static void fullForGood() throws Exception {
        Context c = phone();
        Row old = put(c, LogFile.NAME, "app.test");
        c.downloads.full = true;
        for (int i = 0; i < 10; i++) {
            start(c, i % 2 == 1);                      // with the log off and on
            settle();
        }
        int tried = c.downloads.asked;
        for (int i = 0; i < 5; i++) {
            start(c, false);
            settle();
        }
        check("a phone that stays full: tried at three starts, then no more (" + tried + ", then " + (c.downloads.asked - tried) + ")", c.downloads.asked == tried);
        check("no empty files are left behind: " + c.downloads.rows.size(), c.downloads.rows.size() == 1);
        check("it is not offered, and the page is told so", Log.getSharableLogUri(c) == null && Log.oldLogLeft(c) && old.text().equals(OLD));
        c.downloads.full = false;
        start(c, false);
        settle();
        check("a start still leaves it", old.text().equals(OLD));
        check("but opening the page tries again, and then nothing is left to tell", whole(Log.readLogAsHtml(c)) && !Log.oldLogLeft(c) && whole(shared(c)));

        c = phone();
        put(c, LogFile.NAME, null);
        check("of a log the app cannot see it is not told that one is left", !Log.oldLogLeft(c));
    }

    static void newLinesMeanwhile() throws Exception {
        Context c = phone();
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 2000; i++) many.append(OLD);
        Row old = put(c, LogFile.NAME, "app.test", many.toString());
        start(c, true);
        for (int i = 1000; i < 1300; i++) {
            Log.w("FragmentNav", LINE + i);
            if (i % 10 == 0) Thread.sleep(1);
        }
        settle();
        String s = old.text();
        int at = s.lastIndexOf(LINE + "7<"), n = 0;
        for (int i = 1000; i < 1300; i++) {
            int next = s.indexOf(LINE + i, at);
            if (next > at) n++;
            at = Math.max(at, next);
        }
        check("lines said while it was being cleaned all follow the old ones, in order: " + n + " of 300", n == 300 && clean(s));
        check("and it is not longer than a log may be: " + LogLine.count(s), LogLine.count(s) <= 6000 && c.downloads.rows.size() == 1);
    }

    static void whatTheLinesHold() throws Exception {
        String[] in = {
                "<font color=\"34495e\">2026-01-02 03:04:01 INFO: [Any]note &lt;b&gt;Rosa&amp;Tim&lt;/b&gt; &quot;our trip&quot;</font><br>",
                "<font color=\"34495e\">2026-01-02 03:04:02 INFO: [FragmentNav]" + LINE.replace(" ", "&#160;").replace("&#160;for", " for") + "1</font><br>",
                "<font color=\"e74c3c\">2026-01-02 03:04:03 ERROR: [DocEdit]could not read Rosajava.io.IOException: our trip\n\tat com.fadcam.Log.d(Log.java:12)<br>\tat a.b.C.d(E.java:3)</font><br>",
                "<font color=\"#f1c40f\">Dropped 9 debug lines due to backpressure, said Rosa</font><br>",
                "<font color=\"34495e\">\u0662\u0660\u0662\u0666-\u0660\u0661-\u0660\u0662 \u0660\u0663:\u0660\u0664:\u0660\u0665 INFO: [FragmentNav]" + LINE + "4</font><br>",
                "<font color=\"34495e\">2026-01-02 03:04:08 INFO: [Any]Rosa <font color=\"red\">our trip</font> storage</font><br>",
                "<b>Rosa's own words</b> our trip<br>",
                "<font color=\"34495e\">2026-01-02 03:04:09 INFO: [RecordingService]METADATA_CHECK: Found location data in video: +52.3702+004.8952/</font><br>",
                "<font color=\"34495e\">2026-01-02 03:04:10 INFO: [FragmentedMp4MuxerWrap]Location metadata set: 52.0, 4.9</font><br>",
                "<font color=\"34495e\">2026-01-02 03:04:11 INFO: [FragmentNav]" + LINE + "5</font><br>",
        };
        Context c = phone();
        Row old = put(c, LogFile.NAME, "app.test", String.join("", in));
        start(c, false);
        settle();
        String s = old.text();
        System.out.println(s);
        check("no private word is left, however the line is written", clean(s) && !s.contains("Tim") && !s.contains("52.0") && !s.contains("4.9<"));
        check("lines around it stay", s.contains(LINE + "4") && s.contains(LINE + "5"));
        check("the code of a fault stays, one row each", s.contains("at com.fadcam.Log.d(Log.java:12)</font><br>") && s.contains("at a.b.C.d(E.java:3)</font><br>"));
        check("the old words around a place stay, the place goes", s.contains("METADATA_CHECK: Found location data in video: ") && s.contains("Location metadata set: "));
    }

    static void bigAndBroken() throws Exception {
        StringBuilder big = new StringBuilder();
        while (big.length() < 30_000_000) big.append("<font color=\"34495e\">2026-01-02 03:04:01 INFO: [Any]Rosa and no end of the line ");
        big.append("</font><br>").append(OLD);
        Context c = phone();
        Row old = put(c, LogFile.NAME, "app.test", big.toString());
        forget();
        SharedPreferencesManager.on = false;
        long t = System.nanoTime();
        Log.init(c);
        long began = (System.nanoTime() - t) / 1_000_000;
        settle();
        long all = (System.nanoTime() - t) / 1_000_000;
        check("30 MB of broken lines: the start waits " + began + " ms, all done after " + all + " ms", began < 100 && all < 30_000);
        check("what can be read of it is there, cleaned and short", whole(old.text()) && old.holds.length < 4_000_000);

        c = phone();
        old = put(c, LogFile.NAME, "app.test", "");
        old.holds = new byte[3_000_000];
        new java.util.Random(1).nextBytes(old.holds);
        start(c, true);
        Log.w("FragmentNav", LINE + "8");
        settle();
        check("a file of noise: nothing of it stays, and the log goes on", clean(old.text()) && shared(c).contains(LINE + "8") && old.holds.length < 2000);
    }

    static void olderPhones() throws Exception {
        Build.VERSION.SDK_INT = 28;
        Context c = phone();
        File own = new File(new File(c.own, "Download"), LogFile.NAME);
        own.getParentFile().mkdirs();
        Files.write(own.toPath(), OLD.getBytes(StandardCharsets.UTF_8));
        start(c, false);
        settle();
        check("before Android 10, in the app's own folder, too", whole(new String(Files.readAllBytes(own.toPath()), StandardCharsets.UTF_8)));
        check("and can be shared", Log.getSharableLogUri(c) != null);
        check("deleted and begun anew it is clean", Log.ownLogs(c).size() == 1 && deleteAll(c) && !own.exists());
        start(c, true);
        settle();
        check("with the new line only", Log.readLogAsHtml(c).contains("Debug logging enabled") && !Log.readLogAsHtml(c).contains("03:04:05"));

        c = phone();
        own = new File(new File(c.own, "Download"), LogFile.NAME);
        own.getParentFile().mkdirs();
        Files.write(own.toPath(), OLD.getBytes(StandardCharsets.UTF_8));
        c.inside = new File(c.inside, "none/there");
        start(c, true);
        settle();
        check("one that cannot be cleaned there is neither offered nor written over", Log.getSharableLogUri(c) == null
                && new String(Files.readAllBytes(own.toPath()), StandardCharsets.UTF_8).equals(OLD));
        Build.VERSION.SDK_INT = 30;
    }

    /** A log that cannot be cleaned: the page says one can delete it here, so here it must go. */
    static void deletedFromThePage() throws Exception {
        Context c = phone();
        Row old = put(c, LogFile.NAME, "app.test"), first = put(c, "FADCAM_debug.html", "app.test");
        Row before = put(c, "JoyCreator_debug (1).html", null), other = put(c, "JoyCreator_debug (2).html", "some.other.app"), notes = put(c, "my notes.html", "app.test");
        c.downloads.full = true;
        start(c, false);
        settle();
        check("on a full phone an old log is left", Log.oldLogLeft(c) && old.text().equals(OLD));
        java.util.Set<String> asked = Log.ownLogs(c).keySet();
        check("two are asked about, and a yes to none deletes none", asked.size() == 2 && !Log.deleteLogs(c, Collections.emptySet()) && c.downloads.rows.size() == 5);
        Row since = put(c, "JoyCreator_debug (3).html", "app.test");
        boolean said = Log.deleteLogs(c, asked);
        check("one that came after the question stays", c.downloads.rows.remove(since));
        check("the page's own Delete takes it, and the one of the first name", said && !c.downloads.rows.contains(old) && !c.downloads.rows.contains(first) && !Log.oldLogLeft(c));
        check("a log of an earlier install, another app's file and another file of this app stay",
                c.downloads.rows.size() == 3 && before.text().equals(OLD) && other.text().equals(OLD) && notes.text().equals(OLD));
    }

    static void thePageSaysSo() throws Exception {
        File said = new File("app/src/main/res/values/strings_debug_log.xml");
        String words = said.isFile() ? new String(Files.readAllBytes(said.toPath()), StandardCharsets.UTF_8) : "";
        String page = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/fadcam/ui/DebugLogBottomSheetFragment.java")), StandardCharsets.UTF_8);
        check("the log page says that an older log may hold places, where it lies and that it can be deleted",
                words.matches("(?s).*name=\"debug_log_older\">[^<]*older[^<]*Downloads[^<]*places[^<]*delete.*") && page.contains("R.string.debug_log_older"));
        check("and, when one could not be cleaned, that it is not shared", words.matches("(?s).*name=\"debug_log_not_clean\">[^<]*not shared.*")
                && page.contains("Log.oldLogLeft(") && page.contains("R.string.debug_log_not_clean"));
        check("and that Delete on this page takes it: the button is on for it, and asks by name", words.matches("(?s).*name=\"debug_log_not_clean\">[^<]*delete it here[^<]*%1\\$s.*")
                && page.contains("enable(delete, any)") && page.contains("R.string.debug_log_delete_ask") && !page.contains("setMessage(R.string.debug_log_delete_subtitle)"));
    }
}
