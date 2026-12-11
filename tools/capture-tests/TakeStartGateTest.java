import com.fadcam.services.TakeStartGate;

/**
 * The recorder's double start (Z Fold 4, queue 287): while a take is STARTING, the camera-opened callback and a preview
 * surface change each post a start. Exactly one may initialise the take; a new take may start again.
 */
public class TakeStartGateTest {
    static int fails = 0, checks = 0;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) { fails++; System.out.println("FAIL " + what); }
    }

    /** The recorder's startRecording as far as the gate goes: counts the takes really initialised. */
    static int initialised = 0;
    static void startRecording(TakeStartGate gate) {
        if (!gate.tryBegin()) return;   // duplicate start ignored
        initialised++;
    }

    public static void main(String[] a) {
        TakeStartGate gate = new TakeStartGate();

        // take 1 enters STARTING; both triggers fire before it is under way
        gate.newTake();
        initialised = 0;
        startRecording(gate);   // camera opened -> attemptStartRecordingIfReady -> post
        startRecording(gate);   // preview surface changed -> attemptStartRecordingIfReady -> post
        check(initialised == 1, "two triggers during STARTING give exactly one start (got " + initialised + ")");

        // a third late trigger in the same take still does nothing
        startRecording(gate);
        check(initialised == 1, "a late third trigger in the same take is ignored (got " + initialised + ")");

        // take 2: a fresh STARTING may initialise again, once
        gate.newTake();
        startRecording(gate);
        startRecording(gate);
        check(initialised == 2, "the next take initialises once more, and only once (got " + initialised + ")");

        // a take whose start never came still lets the next take start
        gate.newTake();
        gate.newTake();
        startRecording(gate);
        check(initialised == 3, "a take reset twice before its start still starts once (got " + initialised + ")");

        // a gate fresh out of the box lets the first start through (service just created)
        TakeStartGate fresh = new TakeStartGate();
        check(fresh.tryBegin(), "a fresh gate lets the first start through");
        check(!fresh.tryBegin(), "and only the first");

        System.out.println((checks - fails) + "/" + checks + " take start checks passed");
        if (fails > 0) System.exit(1);
    }
}
