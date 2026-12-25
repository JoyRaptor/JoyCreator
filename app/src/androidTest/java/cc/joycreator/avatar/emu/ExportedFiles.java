package cc.joycreator.avatar.emu;

import android.content.Context;

import java.io.File;
import java.io.IOException;

/** {@link Emu}'s way to an exported film, for tests in other packages. */
public final class ExportedFiles {
    private ExportedFiles() { }
    public static File copy(Context app, String reported, String name) throws IOException { return Emu.exportedFile(app, reported, name); }
    public static void away(Context app, String reported) { Emu.trashExported(app, reported); }
}
