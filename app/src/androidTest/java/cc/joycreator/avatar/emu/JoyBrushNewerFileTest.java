package cc.joycreator.avatar.emu;

import static cc.joycreator.avatar.emu.EdgeChecks.call;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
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

    /** No save of any drawing is being made or waited for: what a screen still writes as it goes is written. */
    private static boolean settled() {
        boolean[] none = {false};
        Emu.ins().runOnMainSync(() -> {
            try {
                Field saves = Class.forName("cc.joycreator.joybrush.android.JoyBrushActivityKt").getDeclaredField("workingSaves");
                saves.setAccessible(true);
                Object all = saves.get(null);
                Field paths = all.getClass().getDeclaredField("paths");
                paths.setAccessible(true);
                none[0] = true;
                for (Object one : ((Map<?, ?>) paths.get(all)).values()) {
                    Field pending = one.getClass().getDeclaredField("pending");
                    pending.setAccessible(true);
                    if (!((Collection<?>) pending.get(one)).isEmpty()) none[0] = false;
                }
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
        return none[0];
    }

    /** Something was drawn or changed that is not saved yet. */
    private boolean owes() {
        try {
            return (Boolean) call(jb, "owesASave");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    /** A new drawing with a line in it, saved, and then a newer app's save in its place while it is open. */
    private File newerUnderIt(String dir) throws Exception {
        newDrawing(dir);
        drag(.3, .4, .7, .4);
        File file = (File) call(jb, "workingFile");
        check(until(90_000, () -> file.isFile() && !owes()), "the drawing is saved");
        check(until(60_000, JoyBrushNewerFileTest::settled), "and nothing is being written");
        File made = new File(file.getPath() + ".made");
        newer(file, made);
        check(made.renameTo(file), "a newer app's save lies in its place");
        return file;
    }

    /** The save on leaving is refused, with nothing drawn since: nobody is asked about marks, and it opens with the right words. */
    @Test
    public void aRefusedSaveBefore_itStillSaysNewer() throws Exception {
        File file = newerUnderIt("jb-newer-refused");
        byte[] was = Files.readAllBytes(file.toPath());
        leave();
        check(until(60_000, JoyBrushNewerFileTest::settled), "its last save is answered");
        openIt();
        look("1-opened");
        check(Emu.find(WORDS, 20_000) != null, "it says: " + WORDS);
        check(Emu.find("=Open saved drawing", 1000) == null, "and does not offer what cannot be");
        Emu.clickText("Close", 10_000);
        check(until(60_000, jb::isDestroyed), "Close closes it");
        check(Arrays.equals(was, Files.readAllBytes(file.toPath())), "the newer file is as it was");
        end();
    }

    /** Drawn on since: Back says why it cannot be saved and offers a copy. */
    @Test
    public void drawnOnSince_backOffersACopy() throws Exception {
        File file = newerUnderIt("jb-newer-drawn-on");
        byte[] was = Files.readAllBytes(file.toPath());
        drag(.3, .6, .7, .6);
        back();
        check(Emu.find("=Leave anyway", 60_000) != null, "Back asks");
        look("1-back");
        check(Emu.find("A newer Joy Creator saved this drawing", 1000) != null, "and says what is the matter");
        check(Emu.find("free some room", 1000) == null, "and gives no advice that cannot help");
        check(Emu.find("=Save a copy", 3000) != null, "it offers a copy");
        Emu.clickText("=Stay", 10_000);
        Emu.sleep(1500);
        check(!jb.isFinishing(), "Stay stays");
        look("2-stayed");
        back();
        Emu.clickText("=Leave anyway", 60_000);
        check(until(60_000, jb::isDestroyed), "Leave anyway leaves");
        check(Arrays.equals(was, Files.readAllBytes(file.toPath())), "the newer file is as it was");
        end();
    }

    /** {@code to} gets {@code from} with one letter of its name another: the same size and date, as if made in the same second elsewhere. */
    private static void othersTwin(File from, File to) throws Exception {
        for (int pad = -1; pad < 200; pad++) {
            try (ZipFile zip = new ZipFile(from); ZipOutputStream out = new ZipOutputStream(new FileOutputStream(to))) {
                out.setLevel(9);
                if (pad >= 0) out.setComment(new String(new char[pad]).replace((char) 0, (char) 46));
                for (ZipEntry e : Collections.list(zip.entries())) {
                    byte[] b = all(zip.getInputStream(e));
                    if (e.getName().equals("document.json"))
                        b = new String(b, StandardCharsets.UTF_8).replaceFirst("\"name\": \"[^\"]", "\"name\": \"Q").getBytes(StandardCharsets.UTF_8);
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
            if (to.length() >= from.length()) break;
        }
        check0(to.length() == from.length() && to.setLastModified(from.lastModified()) && to.lastModified() == from.lastModified(),
            "the other file has the size and date of ours: " + to.length() + " and " + from.length());
    }

    private static void check0(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    /** Another device's drawing, of this same version, came onto our place in the second of our own save: our next save leaves it whole. */
    @Test
    public void anothersOfTheSameSecondAndSize_isKeptWhenOursIsSaved() throws Exception {
        newDrawing("jb-same-second");
        drag(.3, .4, .7, .4);
        File file = (File) call(jb, "workingFile");
        check(until(90_000, () -> file.isFile() && !owes()), "the drawing is saved");
        check(until(60_000, JoyBrushNewerFileTest::settled), "and nothing is being written");
        File made = new File(file.getPath() + ".made");
        othersTwin(file, made);
        byte[] theirs = Files.readAllBytes(made.toPath());
        check(!Arrays.equals(theirs, Files.readAllBytes(file.toPath())), "and is another drawing");
        check(made.renameTo(file), "it lies in our place");
        drag(.3, .6, .7, .6);
        check(until(90_000, () -> !owes()) && until(60_000, JoyBrushNewerFileTest::settled), "ours is saved again");
        look("1-drawn");
        check(!Arrays.equals(theirs, Files.readAllBytes(file.toPath())), "ours is in its place");
        int kept = 0;
        File[] versions = new File(new File(file.getParentFile(), "recent"), file.getName().replace(".joybrush", "")).listFiles();
        if (versions != null) for (File v : versions) if (Arrays.equals(theirs, Files.readAllBytes(v.toPath()))) kept++;
        check(kept == 1, "and the other one is among its earlier versions, whole: " + kept);
        leave();
        end();
    }

    @Test
    public void itSaysSoAndNothingIsWrittenOverIt() throws Exception {
        newDrawing("jb-newer-file");
        drag(.3, .4, .7, .4);
        File file = (File) call(jb, "workingFile");
        leave();
        check(until(60_000, () -> file.isFile() && settled()), "the drawing is saved, and nothing is still to be written");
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
        } catch (Exception e) {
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
