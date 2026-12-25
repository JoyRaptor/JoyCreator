package cc.joycreator.fleet;

import java.io.IOException;
import java.util.concurrent.Executor;
import java.util.function.Function;

/**
 * One try at adding a phone as a camera (REM-fleet), from asking it to keeping it. Plain Java for the JVM harness:
 * {@link FleetBase} gives it the phone's clock, threads and store.
 */
public final class FleetJoin {

    /** What the screen hears, on the screen's own thread. */
    public interface Told {
        /** Both phones show {@link FleetJoin#number} now. */
        void onNumber(FleetJoin join);

        void onJoined(String name);

        /** @param why closed, no, busy, late, full or away */
        void onNot(String why);
    }

    /** Where a joined camera is kept. False when there is no room for one more. */
    public interface Keep {
        boolean keep(String id, String name, String secret, String host, int port);
    }

    public interface Clock {
        long now();

        void sleep(long ms);
    }

    static final long ASK_MS = 60_000L, LOOK_MS = 700L;

    private final FleetLine line;
    private final String myName;
    private final Clock clock;
    private final Executor worker, screen;
    private final Keep keep;
    private final Told told;
    private volatile boolean over;
    private FleetLine.Meeting met;

    /** @param nameIn the phone's name in what it says about itself (/fleet/about), or null */
    public FleetJoin(FleetLine line, String myName, Clock clock, Executor worker, Executor screen,
                     Function<byte[], String> nameIn, Keep keep, Told told) {
        this.line = line;
        this.myName = myName;
        this.clock = clock;
        this.worker = worker;
        this.screen = screen;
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

    /** This phone's owner says the numbers are the same. */
    public boolean yes() {
        return false;
    }

    /** This phone's owner said No, or left. */
    public void stop() {
        over = true;
    }

    private void run() {
        try {
            FleetLine.Meeting m = line.meet(myName);
            screen.execute(() -> {
                met = m;
                if (!over) told.onNumber(this);
            });
            long until = clock.now() + ASK_MS;
            while (!over && clock.now() < until) {
                clock.sleep(LOOK_MS);
                try {
                    line.get("/fleet/about");
                    screen.execute(() -> {
                        if (over) return;
                        if (keep.keep(m.id, m.name, m.secret, line.host, line.port)) told.onJoined(m.name);
                        else told.onNot("full");
                    });
                    return;
                } catch (FleetLine.Refused r) {
                    if (!r.waiting()) throw r;
                }
            }
            not("late");
        } catch (FleetLine.Refused r) {
            not(r.code == 409 ? "busy" : r.stranger() ? "no" : "closed");
        } catch (IOException e) {
            not("away");
        }
    }

    private void not(String why) {
        screen.execute(() -> {
            if (!over) told.onNot(why);
        });
    }
}
