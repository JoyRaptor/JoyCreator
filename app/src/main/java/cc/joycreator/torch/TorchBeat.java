package cc.joycreator.torch;

/** How the torch shines: lit and dark by turns, in milliseconds, over and over. Saved by its place in this list. */
public enum TorchBeat {
    STEADY,
    STROBE(100, 100),
    /** Three short, three long, three short, and a rest. */
    SOS(200, 100, 200, 100, 200, 200, 500, 100, 500, 100, 500, 200, 200, 100, 200, 100, 200, 1000);

    private final int[] turns;
    private final int round;

    TorchBeat(int... turns) {
        this.turns = turns;
        int sum = 0;
        for (int t : turns) sum += t;
        round = sum;
    }

    public static TorchBeat saved(int n) {
        return n >= 0 && n < values().length ? values()[n] : STEADY;
    }

    public boolean litAt(long ms) {
        return round == 0 || turn(ms)[0] % 2 == 0;
    }

    /** How long from now until it changes; -1 when it never does. */
    public long next(long ms) {
        return round == 0 ? -1 : turn(ms)[1];
    }

    /** Which turn it is in, and what is left of it. */
    private int[] turn(long ms) {
        int at = (int) (ms % round), i = 0;
        while (at >= turns[i]) at -= turns[i++];
        return new int[]{i, turns[i] - at};
    }
}
