import com.fadcam.ui.livestrip.LiveJobs;
import com.fadcam.ui.livestrip.LiveJobs.Kind;
import com.fadcam.ui.livestrip.LiveJobs.Job;

/** The live strip's brain: which running job it shows, how long a finished one lingers, what a failure does. */
public class LiveJobsTest {
    static int bad = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS  " : "FAIL  ") + n); if (!ok) bad++; }
    static String read(String path) {
        try { return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8"); }
        catch (java.io.IOException e) { return ""; }
    }

    public static void main(String[] a) {
        // SHELL-20 12-09: ExportService sends a 0..1 float; it was read as an int (always the default, no percent shown)
        check("percent: 0.33 is 33", LiveJobs.percentOf(0.33f) == 33);
        check("percent: 1.0 is 100", LiveJobs.percentOf(1f) == 100);
        check("percent: none is -1", LiveJobs.percentOf(-1f) == -1 && LiveJobs.percentOf(Float.NaN) == -1);
        check("percent: never past 100", LiveJobs.percentOf(1.4f) == 100);
        String strip = read("app/src/main/java/com/fadcam/ui/livestrip/LiveStrip.java");
        String lobby = read("app/src/main/java/com/fadcam/ui/lobby/LobbyFragment.java");
        check("percent: the pill reads the extra as a float", strip.contains("getFloatExtra(ExportService.EXTRA_PROGRESS")
                && !strip.contains("getIntExtra(ExportService.EXTRA_PROGRESS"));
        check("percent: the lobby hairline reads it as a float", lobby.contains("LiveJobs.percentOf(i.getFloatExtra(")
                && !lobby.contains("showHairline(i.getIntExtra("));
        LiveJobs j = new LiveJobs();
        check("empty: nothing to show", j.lead(0) == null && j.runningCount() == 0);

        j.start(Kind.EXPORT, 1000);
        Job l = j.lead(1500);
        check("export running is shown", l != null && l.kind == Kind.EXPORT && l.state == LiveJobs.State.RUNNING);
        check("export starts with unknown percent", l.percent == -1);
        j.progress(Kind.EXPORT, 40);
        check("progress is kept", j.lead(1600).percent == 40);
        j.progress(Kind.EXPORT, 250);
        check("percent clamps to 100", j.lead(1700).percent == 100);
        j.progress(Kind.EXPORT, -5);
        check("negative percent means unknown", j.lead(1700).percent == -1);

        j.start(Kind.RECORDING, 2000);
        check("recording outranks export", j.lead(2100).kind == Kind.RECORDING);
        check("two running", j.runningCount() == 2);
        j.pause(Kind.RECORDING);
        check("paused recording still leads and is not 'running' text", j.lead(2200).kind == Kind.RECORDING && j.lead(2200).state == LiveJobs.State.PAUSED);
        j.finish(Kind.RECORDING, 3000);
        check("after recording ends, the export leads again", j.lead(3001).kind == Kind.EXPORT);

        j.progress(Kind.EXPORT, 70);
        j.finish(Kind.EXPORT, 4000);
        Job d = j.lead(4500);
        check("a finished job lingers as DONE", d != null && d.state == LiveJobs.State.DONE && d.kind == Kind.EXPORT);
        check("done is not counted as running", j.runningCount() == 0);
        check("done goes away after the linger", j.lead(4000 + LiveJobs.DONE_LINGER_MS + 1) == null);

        j.start(Kind.EXPORT, 10000);
        j.fail(Kind.EXPORT, 11000);
        check("failure stays well past the done linger", j.lead(11000 + LiveJobs.DONE_LINGER_MS * 10) != null
                && j.lead(11000 + LiveJobs.DONE_LINGER_MS * 10).state == LiveJobs.State.FAILED);
        j.dismiss(Kind.EXPORT);
        check("dismissing a failure clears it", j.lead(11001) == null);

        j.start(Kind.TRANSCRIBE, 20000);
        j.start(Kind.EXPORT, 20001);
        check("export outranks transcribe", j.lead(20002).kind == Kind.EXPORT);
        j.start(Kind.EXPORT, 99999);
        check("starting again keeps the original start time", j.lead(100000).sinceMs == 20001);

        j.finish(Kind.EXPORT, 30000);
        j.start(Kind.EXPORT, 30500);
        check("a new run after done is a fresh run", j.lead(30600).state == LiveJobs.State.RUNNING && j.lead(30600).sinceMs == 30500);

        final int[] calls = {0};
        LiveJobs.Listener li = () -> calls[0]++;
        j.addListener(li);
        j.progress(Kind.EXPORT, 10);
        j.progress(Kind.EXPORT, 10);
        check("listener hears a change once, not an unchanged repeat", calls[0] == 1);
        j.removeListener(li);
        j.progress(Kind.EXPORT, 20);
        check("removed listener hears nothing", calls[0] == 1);

        LiveJobs z = new LiveJobs(); z.progress(Kind.EXPORT, 5); z.pause(Kind.AI);
        check("progress or pause on a job that never started is ignored", z.lead(0) == null);
        check("elapsed text", LiveJobs.elapsed(65000).equals("1:05") && LiveJobs.elapsed(3725000).equals("1:02:05") && LiveJobs.elapsed(-5).equals("0:00"));

        // 12-22: "Recording saved" is only ever said about a recording that exists
        LiveJobs r = new LiveJobs();
        r.start(Kind.RECORDING, 0); r.stopped(Kind.RECORDING, true, 1000);
        check("a take that filmed is saved", r.lead(1001).state == LiveJobs.State.DONE);
        r.notKept(Kind.RECORDING);
        check("an empty one stops being called saved", r.lead(1002) == null);
        r.start(Kind.RECORDING, 2000); r.stopped(Kind.RECORDING, false, 3000);
        check("a take that never began is not saved", r.lead(3001) == null);
        r.start(Kind.RECORDING, 4000); r.stopped(Kind.RECORDING, true, 5000); r.stopped(Kind.RECORDING, false, 5100);
        check("a second Stop leaves a saved take saved", r.lead(5101).state == LiveJobs.State.DONE);
        r.start(Kind.RECORDING, 6000); r.notKept(Kind.RECORDING);
        check("the next take is left alone", r.isLive(Kind.RECORDING));

        // CAP-savedtoosoon: a take whose film is still being closed is not called saved
        LiveJobs f = new LiveJobs();
        f.start(Kind.RECORDING, 0);
        Object one = f.saving(Kind.RECORDING);
        check("nothing is shown while the film is closed", f.lead(1000) == null && f.runningCount() == 0 && !f.isLive(Kind.RECORDING));
        f.stopped(Kind.RECORDING, true, 1000); f.finish(Kind.RECORDING, 1000); f.stopped(Kind.RECORDING, false, 1000); f.notKept(Kind.RECORDING);
        check("nobody else ends the saving", f.lead(1001) == null);
        f.closed(Kind.RECORDING, one, true, 9000);
        check("saved once it is closed", f.lead(9001).state == LiveJobs.State.DONE);

        f.start(Kind.RECORDING, 10000); one = f.saving(Kind.RECORDING);
        f.start(Kind.RECORDING, 12000);
        check("a take begun meanwhile has its own time", f.lead(12001).state == LiveJobs.State.RUNNING && f.lead(12001).sinceMs == 12000);
        f.closed(Kind.RECORDING, one, true, 13000);
        check("the older film says nothing over it", f.lead(13001).state == LiveJobs.State.RUNNING);

        one = f.saving(Kind.RECORDING);
        f.start(Kind.RECORDING, 14000);
        Object two = f.saving(Kind.RECORDING);
        f.closed(Kind.RECORDING, two, true, 15000);
        check("not saved while the older one is open", f.lead(15001) == null);
        f.closed(Kind.RECORDING, one, true, 16000);
        check("saved when both are closed", f.lead(16001).state == LiveJobs.State.DONE);

        f.start(Kind.RECORDING, 20000); one = f.saving(Kind.RECORDING);
        f.start(Kind.RECORDING, 21000); two = f.saving(Kind.RECORDING);
        f.closed(Kind.RECORDING, one, false, 22000); f.closed(Kind.RECORDING, two, true, 23000);
        check("one of two is not certain: not called saved", f.lead(23001) == null);
        f.start(Kind.RECORDING, 30000); one = f.saving(Kind.RECORDING); f.closed(Kind.RECORDING, one, true, 31000);
        check("and the next take is its own", f.lead(31001).state == LiveJobs.State.DONE);

        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
