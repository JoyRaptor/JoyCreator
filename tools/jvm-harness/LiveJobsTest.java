import com.fadcam.ui.livestrip.LiveJobs;
import com.fadcam.ui.livestrip.LiveJobs.Kind;
import com.fadcam.ui.livestrip.LiveJobs.Job;

/** The live strip's brain: which running job it shows, how long a finished one lingers, what a failure does. */
public class LiveJobsTest {
    static int bad = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS  " : "FAIL  ") + n); if (!ok) bad++; }

    public static void main(String[] a) {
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

        // SHELL-20 tap-through: a running job opens, a finished one is tapped away.
        LiveJobs t = new LiveJobs();
        check("tap on no pill does nothing", LiveJobs.tapFor(t.lead(0)) == LiveJobs.Tap.NONE);
        t.start(Kind.EXPORT, 0);
        check("tap on a running export opens it", LiveJobs.tapFor(t.lead(10)) == LiveJobs.Tap.OPEN);
        t.start(Kind.RECORDING, 0); t.pause(Kind.RECORDING);
        check("tap on a paused recording opens it", LiveJobs.tapFor(t.lead(10)) == LiveJobs.Tap.OPEN
                && t.lead(10).kind == Kind.RECORDING);
        t.dismiss(Kind.RECORDING); t.finish(Kind.EXPORT, 100);
        check("tap on a finished export hides it", LiveJobs.tapFor(t.lead(200)) == LiveJobs.Tap.DISMISS);
        t.start(Kind.AI, 300); t.fail(Kind.AI, 400);
        check("tap on a failure hides it", LiveJobs.tapFor(t.lead(500)) == LiveJobs.Tap.DISMISS
                && t.lead(500).state == LiveJobs.State.FAILED);

        // Export progress arrives as a fraction 0..1 (float extra), not a percent.
        check("fraction 0.42 reads 42%", LiveJobs.percentOf(0.42f) == 42);
        check("fraction 0 and 1 read 0% and 100%", LiveJobs.percentOf(0f) == 0 && LiveJobs.percentOf(1f) == 100);
        check("over 1 clamps to 100%", LiveJobs.percentOf(1.7f) == 100);
        check("negative or NaN means unknown", LiveJobs.percentOf(-1f) == -1 && LiveJobs.percentOf(Float.NaN) == -1);

        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
