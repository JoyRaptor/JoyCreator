package cc.joycreator.avatar.emu;

import static cc.joycreator.avatar.emu.EdgeChecks.call;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import cc.joycreator.joybrush.android.library.DrawingLayers;
import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * A drawing that a newer app saved, with this app's older backup beside it: opened, it says so in plain words, no older picture comes up in
 * its place, and neither leaving, opening it again, the Library's picture nor a room that takes its layers changes the file.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushNewerFileTest extends JoyBrushHands {
    private static final String WORDS = "This drawing was saved by a newer Joy Creator. Update the app to open it. Your drawing is safe.";

    private static byte[] all(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[1 << 16];
        for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
        return out.toByteArray();
    }

    /** {@code to} gets the drawing {@code from} as a newer app would write it: with a later version number. */
    private static void newer(File from, File to) throws Exception {
        try (ZipFile zip = new ZipFile(from); ZipOutputStream out = new ZipOutputStream(new FileOutputStream(to))) {
            for (ZipEntry e : Collections.list(zip.entries())) {
                byte[] b = all(zip.getInputStream(e));
                if (e.getName().equals("document.json"))
                    b = new String(b, StandardCharsets.UTF_8).replaceFirst("\"version\": \\d+", "\"version\": 999").getBytes(StandardCharsets.UTF_8);
                ZipEntry put = new ZipEntry(e.getName());
                if (e.getMethod() == ZipEntry.STORED) {
                    put.setMethod(ZipEntry.STORED);
                    put.setSize(e.getSize());
                    put.setCompressedSize(e.getSize());
                    put.setCrc(e.getCrc());
                }
                out.putNextEntry(put);
                out.write(b);
                out.closeEntry();
            }
        }
    }

    private void leave() {
        cc.joycreator.joybrush.android.JoyBrushActivity was = jb;
        for (int i = 0; i < 4 && !was.isFinishing(); i++) { back(); Emu.sleep(1500); }
        check(until(60_000, was::isDestroyed), "the screen is gone");
    }

    @Test
    public void itSaysSoAndNothingIsWrittenOverIt() throws Exception {
        newDrawing("jb-newer-file");
        drag(.3, .4, .7, .4);
        File file = (File) call(jb, "workingFile");
        leave();
        check(until(60_000, file::isFile), "the drawing is saved");
        File bak = new File(file.getPath() + ".bak"), made = new File(file.getPath() + ".made");
        newer(file, made);
        Files.copy(file.toPath(), bak.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        check(made.renameTo(file), "a newer app's save lies in its place");
        byte[] was = Files.readAllBytes(file.toPath()), behind = Files.readAllBytes(bak.toPath());

        openIt();
        look("1-opened");
        check(Emu.find(WORDS, 20_000) != null, "it says: " + WORDS);
        check(Emu.find("Recovered your drawing", 1000) == null, "no older picture is brought up in its place");
        check(Emu.find("=Try again", 1000) == null, "and does not offer to try again");
        Emu.ins().runOnMainSync(jb::recreate);                                              // as when the phone is turned
        Emu.sleep(8000);
        jb = (cc.joycreator.joybrush.android.JoyBrushActivity) Emu.resumed();
        look("2-turned");
        check(Emu.find(WORDS, 20_000) != null, "turned, it still says so");
        Emu.clickText("Close", 10_000);
        check(until(60_000, jb::isDestroyed), "Close closes it");
        Emu.sleep(5000);
        check(Arrays.equals(was, Files.readAllBytes(file.toPath())), "the file is as it was after opening, turning and closing");
        check(Arrays.equals(behind, Files.readAllBytes(bak.toPath())), "and so is the backup");

        new File(new File(file.getParentFile(), "thumbs"), file.getName() + ".png").delete();
        DrawingLibrary.fillMissingThumbnails(app);
        File layers = new File(app.getCacheDir(), "newer-layers.psd");
        String said = "";
        try {
            DrawingLayers.write(app, drawing, layers);
        } catch (java.io.IOException | RuntimeException e) {
            said = String.valueOf(e.getMessage());
        }
        check(said.startsWith(WORDS), "a room that asks for its layers hears the same: " + said);
        check(!layers.isFile(), "and gets no half of it");
        check(Arrays.equals(was, Files.readAllBytes(file.toPath())), "neither the Library's picture nor the layers changed the file");

        openIt();
        check(Emu.find(WORDS, 20_000) != null, "opened once more it says so again");
        look("3-again");
        Emu.clickText("New drawing", 10_000);
        Emu.sleep(8000);
        look("4-new");
        jb = (cc.joycreator.joybrush.android.JoyBrushActivity) Emu.resumed();
        File next = (File) call(jb, "workingFile");
        check(!next.equals(file), "New drawing is a drawing of its own");
        drag(.3, .5, .7, .5);
        leave();
        check(Arrays.equals(was, Files.readAllBytes(file.toPath())), "and what is drawn in it does not touch the other");
        check(Arrays.equals(behind, Files.readAllBytes(bak.toPath())), "nor its backup");
        end();
    }
}
