package cc.joycreator.avatar.emu;

import android.content.Context;

import java.io.File;

/** STATE walk of Capture: a Joy Creator folder is chosen by the app's own step and Android's picker, as a person has one. */
public final class StateWalkFolder {
    public static final String PLACE = "/sdcard/JoyTest";

    private StateWalkFolder() { }

    public static void choose(Context app) throws Exception {
        Emu.shell("mkdir -p " + PLACE);
        File out = Emu.dir("walk-capture-folder");
        StringBuilder said = new StringBuilder();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, said);
        } finally {
            android.util.Log.i("CaptureWalk", "the folder: " + said);
        }
    }
}