package cc.joycreator.avatar.emu;

import android.content.Context;

import java.io.File;

/** The emulator's empty Joy Creator folder, chosen in Android's own picker, for walks outside this package. */
public final class JoyFolderForWalks {
    private JoyFolderForWalks() { }

    public static void choose(Context app) throws Exception {
        File out = Emu.dir("folder-for-walks");
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
    }
}