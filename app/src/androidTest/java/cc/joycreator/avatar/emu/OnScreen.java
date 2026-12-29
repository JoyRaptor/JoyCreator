package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.Intent;

/**
 * A screen opened on top of what is there, and put away again. ActivityScenario waits for the app to be idle first, and with
 * Joybot on it (he always moves) a slow emulator is never idle: two runs waited there until they were stopped (12-25).
 */
public final class OnScreen<A extends Activity> implements AutoCloseable {
    public final A it;

    private OnScreen(A a) { it = a; }

    public static <A extends Activity> OnScreen<A> open(Class<A> type, Intent i) {
        Activity was = Emu.resumed();
        // From the screen that is up: as a new task, a screen the app was begun with only brings the app forward, and never opens.
        if (was != null) Emu.ins().runOnMainSync(() -> was.startActivity(i));
        else Emu.ins().getTargetContext().startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        long end = System.currentTimeMillis() + 90_000;
        while (Emu.resumed() == was && System.currentTimeMillis() < end) Emu.sleep(200);
        return new OnScreen<>(Emu.resumed(type, 90_000));
    }

    public interface Job { void run() throws Exception; }

    /** On the main thread, in its turn. */
    public void main(Job j) throws Exception {
        Exception[] e = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                j.run();
            } catch (Exception x) {
                e[0] = x;
            }
        });
        if (e[0] != null) throw e[0];
    }

    @Override
    public void close() {
        Emu.ins().runOnMainSync(it::finish);
        for (int i = 0; i < 100 && !it.isDestroyed(); i++) Emu.sleep(200);
    }
}
