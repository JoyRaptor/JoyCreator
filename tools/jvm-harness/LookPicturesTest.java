package com.fadcam.vislab.room;

import com.fadcam.joyfolder.FileJoyFs;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;

/**
 * W1-P086 (12-09): a VisLab look's sprite pictures travel with the look. The REAL LookPictures on temporary
 * folders: kept with the look in the Joy Creator folder, brought back on a "new phone" (empty app sheet store).
 */
public class LookPicturesTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what); }
    }

    static File write(File f, byte[] b) throws Exception {
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
        return f;
    }

    static int files(File dir) {
        int n = 0;
        File[] kids = dir.listFiles();
        if (kids != null) for (File k : kids) n += k.isDirectory() ? files(k) : 1;
        return n;
    }

    static String link(File f) { return "file://" + f.getAbsoluteFile().toURI().getRawPath(); }

    public static void main(String[] a) throws Exception {
        File tmp = Files.createTempDirectory("lookpics").toFile();
        File folder = new File(tmp, "Joy Creator");
        File oldPhone = new File(tmp, "old-phone/vislab/sheets");
        File newPhone = new File(tmp, "new-phone/vislab/sheets");
        byte[] sheetBytes = "PNG-sheet-pixels".getBytes("UTF-8");
        File sheet = write(new File(oldPhone, "3f2a9c.png"), sheetBytes);
        File f1 = write(new File(oldPhone, "aa01.png"), "frame-one".getBytes("UTF-8"));
        File f2 = write(new File(oldPhone, "aa02.webp"), "frame-two".getBytes("UTF-8"));
        FileJoyFs fs = new FileJoyFs(folder);
        String looks = "Supplies/Looks";

        JsonObject look = new JsonObject();
        look.addProperty("id", "calm");
        look.addProperty("name", "Calm Ocean");
        JsonArray layers = new JsonArray();
        JsonObject l1 = new JsonObject();
        JsonObject s1 = new JsonObject();
        s1.addProperty("sheetUri", link(sheet));
        s1.add("frameUris", new JsonArray());
        l1.add("sheet", s1);
        layers.add(l1);
        JsonObject l2 = new JsonObject();
        JsonObject s2 = new JsonObject();
        s2.addProperty("sheetUri", "");
        JsonArray fr = new JsonArray();
        fr.add(link(f1));
        fr.add(link(f2));
        fr.add("content://media/external/images/7");   // a phone picture: not a file, left alone
        s2.add("frameUris", fr);
        l2.add("sheet", s2);
        layers.add(l2);
        JsonObject words = new JsonObject();
        words.addProperty("type", "words");
        layers.add(words);
        look.add("layers", layers);

        // keep
        String kept = LookPictures.carry(fs, looks, "Calm Ocean", look.toString());
        check(!kept.equals(look.toString()), "keeping a look with sheet pictures changes what is written");
        File dir = new File(folder, "Supplies/Looks/Calm Ocean pictures");
        check(new File(dir, "Calm Ocean sheet.png").isFile(), "the sheet picture is in the folder under a readable name");
        check(new File(dir, "Calm Ocean 2 frame 001.png").isFile() && new File(dir, "Calm Ocean 2 frame 002.webp").isFile(),
                "frames keep their order and their kind of file");
        check(java.util.Arrays.equals(Files.readAllBytes(new File(dir, "Calm Ocean sheet.png").toPath()), sheetBytes),
                "the copy is the picture, byte for byte");
        JsonObject k = JsonParser.parseString(kept).getAsJsonObject();
        JsonObject ks1 = k.getAsJsonArray("layers").get(0).getAsJsonObject().getAsJsonObject("sheet");
        check("Calm Ocean pictures/Calm Ocean sheet.png".equals(ks1.get("folderSheet").getAsString()),
                "the sheet remembers its folder picture, relative to the looks folder");
        check(ks1.get("sheetUri").getAsString().equals(link(sheet)), "the old link stays, so an older app still reads it");
        JsonArray kf = k.getAsJsonArray("layers").get(1).getAsJsonObject().getAsJsonObject("sheet").getAsJsonArray("folderFrames");
        check(kf.size() == 3 && kf.get(2).isJsonNull(), "a phone picture link gets no folder copy");
        check(new File(dir, "").list().length == 3, "three pictures, no leftovers");

        // keep again: nothing doubles; a sheet rebuilt without its folder keys finds its picture by bytes
        check(LookPictures.carry(fs, looks, "Calm Ocean", kept).equals(kept), "keeping again writes nothing new");
        String forgot = look.toString();   // the keys lost, as SpriteSheet.toJson does after an edit
        String again = LookPictures.carry(fs, looks, "Calm Ocean", forgot);
        check(dir.list().length == 3, "a rebuilt sheet reuses the pictures already there (no 'sheet 2')");
        check(JsonParser.parseString(again).equals(k), "and records the same folder pictures");

        // new phone: the app's sheet store is empty
        JsonObject onNew = JsonParser.parseString(kept).getAsJsonObject();
        for (File f : oldPhone.listFiles()) f.delete();
        check(LookPictures.restore(fs, looks, onNew, newPhone), "a look whose pictures are gone is repointed");
        String back = onNew.getAsJsonArray("layers").get(0).getAsJsonObject().getAsJsonObject("sheet").get("sheetUri").getAsString();
        File bf = SheetCopies.fileOf(back);
        check(bf != null && bf.isFile() && bf.getAbsolutePath().startsWith(newPhone.getAbsolutePath()),
                "the sheet now points at a copy in the new phone's sheet store");
        check(java.util.Arrays.equals(Files.readAllBytes(bf.toPath()), sheetBytes), "and it is the same picture");
        JsonArray nf = onNew.getAsJsonArray("layers").get(1).getAsJsonObject().getAsJsonObject("sheet").getAsJsonArray("frameUris");
        check(SheetCopies.fileOf(nf.get(0).getAsString()).isFile() && SheetCopies.fileOf(nf.get(1).getAsString()).isFile(),
                "both frames come back");
        check("content://media/external/images/7".equals(nf.get(2).getAsString()), "the phone picture link is untouched");
        check(!SheetCopies.missing(onNew.getAsJsonArray("layers").get(0).getAsJsonObject().getAsJsonObject("sheet")),
                "the layer no longer says its sheet is missing");
        check(!LookPictures.restore(fs, looks, onNew, newPhone), "a second read changes nothing");

        // a picture still on the phone is never replaced; a hand edit cannot reach outside the looks folder
        JsonObject fine = JsonParser.parseString(kept).getAsJsonObject();
        File live = write(new File(oldPhone, "3f2a9c.png"), sheetBytes);
        LookPictures.restore(fs, looks, fine, newPhone);
        check(link(live).equals(fine.getAsJsonArray("layers").get(0).getAsJsonObject().getAsJsonObject("sheet")
                .get("sheetUri").getAsString()), "a picture still there keeps its link");
        JsonObject evil = JsonParser.parseString(kept).getAsJsonObject();
        JsonObject es = evil.getAsJsonArray("layers").get(0).getAsJsonObject().getAsJsonObject("sheet");
        es.addProperty("sheetUri", link(new File(tmp, "gone.png")));
        write(new File(folder, "secret.png"), "not a look picture".getBytes("UTF-8"));   // really there
        es.addProperty("folderSheet", "../../secret.png");
        LookPictures.restore(fs, looks, evil, newPhone);
        check(es.get("sheetUri").getAsString().equals(link(new File(tmp, "gone.png"))), "a path with .. is refused");
        check(LookPictures.carry(fs, looks, "X", "not json").equals("not json"), "a broken look is left as it is");

        // 12-25: a full phone. The look is kept as it was and no half picture stays in the folder or in the app
        File small = Files.createTempDirectory("lookpic-full").toFile();
        final String noRoom = "write failed: ENOSPC (No space left on device)";
        com.fadcam.joyfolder.JoyFs fullOut = new FileJoyFs(small) {
            @Override public java.io.OutputStream create(String rel) throws java.io.IOException {
                final java.io.OutputStream o = super.create(rel);
                return new java.io.OutputStream() {
                    @Override public void write(int b) throws java.io.IOException { throw new java.io.IOException(noRoom); }
                    @Override public void write(byte[] b, int off, int len) throws java.io.IOException { o.write(b, off, len / 2); throw new java.io.IOException(noRoom); }
                    @Override public void close() throws java.io.IOException { o.close(); }
                };
            }
        };
        File there = write(new File(oldPhone, "3f2a9c.png"), sheetBytes);
        String plain = "{\"name\":\"Full\",\"layers\":[{\"sheet\":{\"sheetUri\":\"" + link(there) + "\"}}]}";
        String same = LookPictures.carry(fullOut, looks, "Full", plain);
        check(JsonParser.parseString(same).equals(JsonParser.parseString(plain)), "a full phone: the look stays as it was");
        check(files(small) == 0, "and no half picture stays in the folder (" + files(small) + ")");
        com.fadcam.joyfolder.JoyFs cutIn = new FileJoyFs(folder) {
            @Override public java.io.InputStream open(String rel) throws java.io.IOException {
                final java.io.InputStream i = super.open(rel);
                return new java.io.InputStream() {
                    boolean gave;
                    @Override public int read() throws java.io.IOException { throw new java.io.IOException(noRoom); }
                    @Override public int read(byte[] b, int off, int len) throws java.io.IOException {
                        if (gave) throw new java.io.IOException(noRoom);
                        gave = true;
                        return i.read(b, off, 1);
                    }
                    @Override public void close() throws java.io.IOException { i.close(); }
                };
            }
        };
        for (File f : oldPhone.listFiles()) f.delete();
        File newer = Files.createTempDirectory("lookpic-newer").toFile();
        LookPictures.restore(cutIn, looks, JsonParser.parseString(kept).getAsJsonObject(), newer);
        check(files(newer) == 0, "nor in the app when it is brought back (" + files(newer) + ")");

        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
