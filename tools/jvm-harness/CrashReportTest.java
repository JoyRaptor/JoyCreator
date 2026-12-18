import cc.joycreator.crash.CrashReport;

/**
 * The crash report for the private beta (POINTS CRASH-1): what it holds, and that nothing personal gets out.
 *   bash tools/jvm-harness/run-crashreport.sh
 */
public final class CrashReportTest {

    private static int pass, fail;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    public static void main(String[] args) {
        String stack = "java.io.FileNotFoundException: /storage/emulated/0/JoyCreator/Projects/Secret Song.mp3 (No such file or directory)\n"
                + "\tat java.io.FileInputStream.open0(Native Method)\n"
                + "\tat com.fadcam.ui.faditor.FaditorEditorActivity.onCreate(FaditorEditorActivity.java:123)\n"
                + "\tat com.fadcam.util.Base64Utils.decode(Base64Utils.java:40)\n"
                + "Caused by: java.lang.IllegalStateException: no access to content://com.android.externalstorage.documents/tree/primary%3AJoyCreator for someone.name@example.com on R58M12ABCDE\n"
                + "\tat cc.joycreator.avatar.AvatarRoomActivity.lambda$layeredDoor$12(AvatarRoomActivity.java:5010)\n"
                + "Caused by: java.lang.RuntimeException: could not read 'Grandma birthday' from holiday.png or \"Baby first steps\"\n"
                + "\tat com.fadcam.joyfolder.JoyFolder.read(JoyFolder.java:88)\n";

        String s = CrashReport.scrub(stack);
        check(!s.contains("Secret") && !s.contains("Song") && !s.contains("/storage"), "a folder path (with spaces) is taken out");
        check(s.contains("java.io.FileNotFoundException: <path>"), "...and marked where it was");
        check(!s.contains("primary%3AJoyCreator") && s.contains("content://<removed>"), "a content:// address is taken out");
        check(!s.contains("example.com") && !s.contains("someone.name"), "an email address is taken out");
        check(!s.contains("R58M12ABCDE"), "a serial-like id is taken out");
        check(!s.contains("Grandma") && !s.contains("Baby first"), "quoted words in a message are taken out");
        check(!s.contains("holiday"), "a picture's file name is taken out");
        check(s.contains("\tat com.fadcam.ui.faditor.FaditorEditorActivity.onCreate(FaditorEditorActivity.java:123)"), "a stack line is kept whole");
        check(s.contains("Base64Utils.decode(Base64Utils.java:40)"), "a class name with digits is kept");
        check(s.contains("\tat cc.joycreator.avatar.AvatarRoomActivity.lambda$layeredDoor$12(AvatarRoomActivity.java:5010)"), "a lambda's frame in cc.joycreator is kept whole");
        check(CrashReport.scrub("\tat com.fadcam.ui.md.DocView.json(DocView.java:9)").equals("\tat com.fadcam.ui.md.DocView.json(DocView.java:9)"), "a package or method named like a file type is kept");
        check(s.contains("Caused by: java.lang.IllegalStateException"), "the causes are kept");

        String nat = CrashReport.scrub("#01 pc 0004f2a8  /data/app/~~Xy9_a1B2==/com.fadcam.beta-Qw3_e4==/lib/arm64/libjoybrush.so (render+40)");
        check(nat.contains("libjoybrush.so") && !nat.contains("com.fadcam.beta-Qw3"), "a native library keeps its name, not its install folder (" + nat + ")");

        String anr = "----- pid 1234 at 2026-12-17 10:00:00 -----\n"
                + "Cmd line: com.fadcam.beta\n\n"
                + "\"Signal Catcher\" daemon prio=10 tid=7 Runnable\n  | group=\"system\"\n  at dalvik.system.Other.run(Other.java:1)\n\n"
                + "\"main\" prio=5 tid=1 Sleeping\n  | group=\"main\" sCount=1\n  at java.lang.Thread.sleep(Native method)\n"
                + "  at com.fadcam.ui.faditor.FaditorEditorActivity.slow(FaditorEditorActivity.java:777)\n\n"
                + "\"RenderThread\" prio=7 tid=12 Native\n  at libhwui.so\n";
        String main = CrashReport.mainThreadOf(anr);
        check(main.startsWith("\"main\" prio=5 tid=1"), "a freeze's report starts at the main thread");
        check(main.contains("FaditorEditorActivity.slow(FaditorEditorActivity.java:777)"), "...with where it was stuck");
        check(!main.contains("Signal Catcher") && !main.contains("RenderThread"), "...and not the other threads");
        check(CrashReport.scrub(main).startsWith("\"main\" prio=5 tid=1"), "a thread's own name line survives the scrub");
        check(CrashReport.mainThreadOf("no threads here").isEmpty(), "no main thread: nothing");

        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 500; i++) big.append("\tat a.B.c(B.java:").append(i).append(")\n");
        String t = CrashReport.trim(big.toString());
        check(t.split("\n").length <= CrashReport.MAX_LINES + 1 && t.length() <= CrashReport.MAX_CHARS + 80, "a long stack is cut to fit a message");
        check(t.contains("more lines cut"), "...and says it was cut");

        String r = CrashReport.compose(CrashReport.CRASH, 1_797_500_000_000L, "4.0.0-beta10 (40000) default debug",
                "samsung SM-N960U", "10 (API 29)", "main", stack);
        check(r.startsWith("Joy Creator crash report"), "the report says what it is");
        check(r.contains("What happened: The app crashed"), "...what happened");
        check(r.contains("App: 4.0.0-beta10 (40000) default debug"), "...the app version");
        check(r.contains("Phone: samsung SM-N960U"), "...the phone model");
        check(r.contains("Android: 10 (API 29)"), "...the Android version");
        check(r.contains("Thread: main"), "...the thread");
        check(r.contains("When: 2026-12-17 09:33 UTC"), "...when, in UTC");
        check(r.contains("FaditorEditorActivity.java:123"), "...the stack");
        check(!r.contains("Secret Song") && !r.contains("example.com") && !r.contains("R58M12ABCDE"), "...scrubbed");
        check(r.contains("no file names"), "...and says what is not in it");
        check(CrashReport.compose(CrashReport.FREEZE, 0, "v", "p", "a", "main", "x").contains("The app froze"), "a freeze reads as a freeze");
        check(CrashReport.CRASH.equals(CrashReport.kindOf(r)), "the kind is read back from a report");
        check(CrashReport.FREEZE.equals(CrashReport.kindOf(CrashReport.compose(CrashReport.FREEZE, 0, "v", "p", "a", "main", "x"))), "...a freeze too");

        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
