package cc.joycreator.foldergone.android;

import android.content.Context;

import cc.joycreator.foldergone.Mirrored;

import java.io.File;

/** Where this phone keeps what it has seen in the Joy Creator folder: never in a backup, never on the person's next phone. */
public final class GoneHome {

    private GoneHome() {}

    /** With them goes what the sync tool wrote down (files/joyportal/synced-....json): only ever read here. */
    public static Mirrored notes(Context c) {
        Context app = c.getApplicationContext();
        return Mirrored.at(new File(app.getNoBackupFilesDir(), "folder_gone.json"), new File(app.getFilesDir(), "joyportal"));
    }
}
