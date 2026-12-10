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
}
