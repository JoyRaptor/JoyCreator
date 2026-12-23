package cc.joycreator.avatar.ui;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The thread that draws card pictures which never touch the folder: the built-in characters (read from the app), a look worn on a
 * copy, the first-run door's little Topps and the walk-through's starters (AVA-u, 12-10). On the shared folder queue they waited
 * behind the room opening a character (about 40 s on the emulator) and the cards showed empty. A card of the person's own character
 * reads the folder, so it stays on the folder's own thread.
 */
final class CardPictures {
    private CardPictures() {}

    static final ExecutorService RUN = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "avatar-card-pictures");
        t.setDaemon(true);
        return t;
    });

    private static final java.util.ArrayDeque<Runnable> WAITING = new java.util.ArrayDeque<>();
    private static boolean busy;

    /**
     * The folder's own thread, one picture at a time: the next one queues only when the last is done, so whatever the person taps
     * goes in between. Sixteen characters' pictures at once kept a tapped body waiting 7 s on a Note 9 (12-23).
     */
    static final java.util.concurrent.Executor FOLDER = r -> {
        synchronized (WAITING) {
            WAITING.add(r);
            if (busy) return;
            busy = true;
        }
        next();
    };

    private static void next() {
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
            Runnable r;
            synchronized (WAITING) {
                r = WAITING.poll();
                if (r == null) {
                    busy = false;
                    return;
                }
            }
            try {
                r.run();
            } finally {
                next();
            }
        });
    }
}
