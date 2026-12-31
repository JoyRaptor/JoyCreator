package cc.joycreator.avatar.emu;

import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;

import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.File;
import java.io.OutputStream;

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

    /** A file put into the chosen folder, as another app or a computer puts one there. */
    public static void write(Context app, String name, String words) throws Exception {
        Uri tree = JoyFolderHome.treeUri(app);
        Uri top = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        Uri made = DocumentsContract.createDocument(app.getContentResolver(), top, "application/octet-stream", name);
        try (OutputStream o = app.getContentResolver().openOutputStream(made)) {
            o.write(words.getBytes("UTF-8"));
        }
        String there = Emu.shell("ls -l " + PLACE);
        android.util.Log.i("CaptureWalk", "in the folder: " + there);
        if (!there.contains(name)) throw new AssertionError(name + " is not in the folder: " + there);
    }
}
