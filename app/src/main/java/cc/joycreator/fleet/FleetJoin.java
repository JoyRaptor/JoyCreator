package cc.joycreator.fleet;

import java.io.IOException;
import java.util.Collection;
import java.util.concurrent.Executor;
import java.util.function.Function;

/**
 * One try at adding a phone as a camera (REM-fleet). Both phones show a number and both owners are asked whether it is the
 * same one; the camera is kept once both have said Yes, in either order.
 *
 * <p>Until this phone's owner has said Yes nothing at all is sent, and nothing made with the secret until the other owner
 * seems to have answered too. What is kept is what was on the screen: the phone has to prove, with the secret behind that
 * number, that it still goes by the name shown, at the same address, within the minute. Anything else ends the try. No,
 * leaving and time running out keep nothing and send the refusal. Plain Java for the JVM harness: {@link FleetBase}
 * gives it the phone's clock, threads and store.
 */
public final class FleetJoin {

    /** What the screen hears, on the screen's own thread. */
    public interface Told {
        /** Both phones show {@link FleetJoin#number} now: ask this phone's owner, then {@link FleetJoin#yes} or {@link FleetJoin#stop}. */
        void onNumber(FleetJoin join);

        void onJoined(String name);

        /** @param why closed, no, busy, slow (no Yes here), late (no answer there), changed, full or away */
        void onNot(String why);
    }

    /** Where a joined camera is kept. */
    public interface Keep {
        /** Whether this phone could be kept now. Asked on the worker's thread too. */
        boolean room(String id);

        /** The last word. False when there is no room for one more. */
        boolean keep(String id, String name, String secret, String host, int port);
    }

    public interface Clock {
        long now();

        void sleep(long ms);
    }

    /** Room for a phone beside those kept: one that is among them takes its own place again. */
    public static boolean room(Collection<String> kept, String id, int most) {
        return kept.contains(id) || kept.size() < most;
    }

    static final long ASK_MS = 60_000L, LOOK_MS = 700L;

    private final FleetLine line;
    private final String myName;
    private final Clock clock;
    private final Executor worker, screen;
    private final Keep keep;
    private final Told told;
    private final Function<byte[], String> nameIn;
    private volatile boolean over, yes;
    private volatile FleetLine.Meeting met;
    /** When the try is over, and the moment from which a Yes here is no longer taken. */
    private volatile long end, until;

    /** @param nameIn the phone's name in what it says about itself (/fleet/about), or null */
    public FleetJoin(FleetLine line, String myName, Clock clock, Executor worker, Executor screen,
                     Function<byte[], String> nameIn, Keep keep, Told told) {
        this.line = line;
        this.myName = myName;
        this.clock = clock;
        this.worker = worker;
        this.screen = screen;
        this.nameIn = nameIn;
        this.keep = keep;
        this.told = told;
    }

    public String name() {
        return met.name;
    }

    public String number() {
        return met.number;
    }

    public void start() {
        worker.execute(this::run);
    }

    /** This phone's owner says the numbers are the same. Counts once, for this try, until its last moment; else false. */
    public boolean yes() {
        if (over || yes || met == null || clock.now() >= until) return false;
        yes = true;
        return true;
    }

    /** This phone's owner said No, or left. */
    public void stop() {
        over = true;
    }

    private void run() {
        try {
            end = clock.now() + ASK_MS;                            // from before the ask, so the other phone's minute ends later
            until = end - FleetGuard.LAST_MS;                      // a Yes that is taken is always looked into before the end
            FleetLine.Meeting m = line.meet(myName);
            screen.execute(() -> {
                if (over) return;
                if (!keep.room(m.id)) {                            // before anybody compares numbers for nothing
                    over = true;
                    told.onNot("full");
                    return;
                }
                met = m;
                told.onNumber(this);
            });
            while (true) {
                clock.sleep(LOOK_MS);
                if (over) {
                    line.refuse();
                    return;
                }
                if (clock.now() >= end) {
                    not(yes ? "late" : "slow");
                    line.refuse();
                    return;
                }
                if (yes && line.answered()) break;
            }
            if (over) {
                line.refuse();
                return;
            }
            if (!keep.room(m.id)) {                                // the other phone keeps this one from its next answer on
                not("full");
                line.refuse();
                return;
            }
            // The first request with the secret. Only the phone behind the number can answer it.
            String now = nameIn.apply(line.get("/fleet/about"));
            if (now == null || !m.name.equals(FleetGuard.cleanName(now))) {
                not("changed");
                return;
            }
            screen.execute(() -> {
                if (over) return;
                over = true;
                if (keep.keep(m.id, m.name, m.secret, line.host, line.port)) told.onJoined(m.name);
                else told.onNot("full");
            });
        } catch (FleetLine.Refused r) {
            not(r.code == 409 ? "busy" : r.stranger() ? "no" : "closed");
        } catch (IOException e) {
            not("away");
        }
    }

    private void not(String why) {
        screen.execute(() -> {
            if (over) return;
            over = true;
            told.onNot(why);
        });
    }
}
