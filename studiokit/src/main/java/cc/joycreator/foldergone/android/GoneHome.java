package cc.joycreator.foldergone.android;

import android.content.Context;

import cc.joycreator.foldergone.Mirrored;

import java.io.File;

/** Where this phone keeps what it has seen in the Joy Creator folder: never in a backup, never on the person's next phone. */
public final class GoneHome {

    private GoneHome() {}

    public static Mirrored notes(Context c) {
        return Mirrored.at(new File(c.getApplicationContext().getNoBackupFilesDir(), "folder_gone.json"));
    }
}
