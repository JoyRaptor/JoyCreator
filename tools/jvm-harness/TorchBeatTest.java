import cc.joycreator.torch.TorchBeat;
import cc.joycreator.torch.TorchRun;

import java.util.ArrayList;
import java.util.List;

/** The torch without a phone: its patterns, its time to go out, and that it never says "on" of a lamp that refused. */
public final class TorchBeatTest {
    private static int pass, fail;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    /** A lamp, a clock that goes only when told, and what was heard. */
    private static final class Bench implements TorchRun.Lamps, TorchRun.Later, TorchRun.Ear {
        long now = 1000;
        boolean burns, refuses;
        int changes, refusals;
        final StringBuilder seen = new StringBuilder();
        final List<Object[]> plans = new ArrayList<>();
        final TorchRun run = new TorchRun(this, this, this);

        @Override public boolean light(boolean on) {
            if (on && refuses) return false;
            if (on != burns) seen.append(on ? '+' : '-').append(now - 1000).append(' ');
            burns = on;
            return true;
        }
        @Override public long now() { return now; }
        @Override public void run(long in, Runnable r) { plans.add(new Object[]{now + in, r}); }
        @Override public void forget(Runnable r) { plans.removeIf(p -> p[1] == r); }
        @Override public void changed() { changes++; }
        @Override public void refused() { refusals++; }

        void go(long ms) {
            long end = now + ms;
            while (true) {
                Object[] first = null;
                for (Object[] p : plans) if ((Long) p[0] <= end && (first == null || (Long) p[0] < (Long) first[0])) first = p;
                if (first == null) break;
                plans.remove(first);
                now = Math.max(now, (Long) first[0]);
                ((Runnable) first[1]).run();
            }
            now = end;
        }
    }

    public static void main(String[] a) {
        check("steady: always lit, nothing to wait for", TorchBeat.STEADY.litAt(0) && TorchBeat.STEADY.litAt(99999) && TorchBeat.STEADY.next(5) < 0);
        check("strobe: a tenth on, a tenth off", TorchBeat.STROBE.litAt(0) && TorchBeat.STROBE.litAt(99) && !TorchBeat.STROBE.litAt(100)
                && !TorchBeat.STROBE.litAt(199) && TorchBeat.STROBE.litAt(200) && TorchBeat.STROBE.next(30) == 70);
        StringBuilder s = new StringBuilder();
        boolean lit = false;
        long since = 0, whole = 0;
        for (long t = 0; whole == 0 && t < 20000; t++) {
            if (TorchBeat.SOS.litAt(t) == lit) continue;
            if (lit) s.append(t - since > 300 ? '_' : '.');
            else if (t > 0 && t - since > 600) whole = t;
            lit = !lit;
            since = t;
        }
        check("SOS: three short, three long, three short (" + s + ")", "...___...".contentEquals(s));
        check("then a rest, and again", whole > 0 && TorchBeat.SOS.litAt(whole) && !TorchBeat.SOS.litAt(whole - 1));
        check("a saved pattern is found again, an odd one is steady", TorchBeat.saved(0) == TorchBeat.STEADY && TorchBeat.saved(1) == TorchBeat.STROBE
                && TorchBeat.saved(2) == TorchBeat.SOS && TorchBeat.saved(7) == TorchBeat.STEADY && TorchBeat.saved(-1) == TorchBeat.STEADY);

        Bench b = new Bench();
        b.run.turn(true);
        check("on", b.run.on() && b.burns && b.changes == 1);
        b.run.turn(false);
        check("off", !b.run.on() && !b.burns && b.changes == 2);

        b = new Bench();
        b.refuses = true;
        b.run.turn(true);
        check("a lamp that refuses is not called on, and it is said", !b.run.on() && b.refusals == 1 && b.changes == 0);

        b = new Bench();
        b.run.beat(TorchBeat.STROBE);
        check("a pattern chosen in the dark lights nothing", !b.burns && b.run.beat() == TorchBeat.STROBE);
        b.run.turn(true);
        b.go(450);
        check("it blinks (" + b.seen + ")", "+0 -100 +200 -300 +400 ".contentEquals(b.seen));
        check("and is still on while the lamp is dark", b.run.on());
        b.go(60);
        check("dark", !b.burns && b.run.on() && !b.run.lit());
        b.run.beat(TorchBeat.STEADY);
        b.go(5000);
        check("steady again at once", b.burns && b.run.lit() && b.plans.isEmpty());
        b.run.beat(TorchBeat.STROBE);
        b.go(100);
        b.run.turn(false);
        b.go(1000);
        check("off stays off", !b.burns && b.plans.isEmpty());

        b = new Bench();
        b.run.beat(TorchBeat.STROBE);
        b.run.turn(true);
        b.go(150);
        b.refuses = true;
        b.go(500);
        check("a camera takes the lamp in the middle: off, and said", !b.run.on() && b.refusals == 1 && b.plans.isEmpty());

        b = new Bench();
        b.run.turn(true);
        b.run.offAfter(30000);
        b.go(10000);
        check("20 seconds left", b.run.left() == 20000 && b.run.on());
        b.go(20000);
        check("out by itself", !b.run.on() && !b.burns && b.run.left() == 0);
        b.run.turn(true);
        b.go(99999);
        check("the time was for that once", b.run.on());

        b = new Bench();
        b.run.offAfter(60000);
        check("a time chosen in the dark waits", b.run.left() == 60000);
        b.go(50000);
        b.run.turn(true);
        b.go(59999);
        check("and counts from when it is lit", b.run.on());
        b.go(1);
        check("then out", !b.run.on());

        b = new Bench();
        b.run.turn(true);
        b.run.offAfter(30000);
        b.run.offAfter(60000);
        b.go(45000);
        check("another time takes the place of the first", b.run.on());
        b.run.offAfter(0);
        b.go(99999);
        check("no time: it stays on", b.run.on() && b.run.left() == 0);
        b.run.offAfter(30000);
        b.run.putOut();
        check("somebody else put it out", !b.run.on() && b.run.left() == 0 && b.plans.isEmpty());

        check("the time left in words", "0:30".equals(TorchRun.clock(30000)) && "0:01".equals(TorchRun.clock(1)) && "5:00".equals(TorchRun.clock(299001))
                && "1:00:00".equals(TorchRun.clock(3600000)) && "0:00".equals(TorchRun.clock(0)));

        System.out.println("TorchBeatTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
