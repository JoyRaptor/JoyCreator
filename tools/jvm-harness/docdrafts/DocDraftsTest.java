package com.fadcam.ui.library;

import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.JoyFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;

/** Edge hunt 12-22, a full phone: the words typed are kept in the room set aside, and a refused write leaves no half file. */
public class DocDraftsTest {
    static int pass, fail;

    static void check(String what, boolean ok) {
        if (ok) pass++; else fail++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
    }

    static final class Phone extends DocDrafts {
        boolean full;
        Phone(File d) { super(d); }
        @Override FileOutputStream create(File f) throws IOException {
            if (!full) return super.create(f);
            super.create(f).close();                      // the name is made, then there is no room for the bytes
            throw new IOException("ENOSPC");
        }
    }

    public static void main(String[] a) throws Exception {
        File d = new File(Files.createTempDirectory("drafts").toFile(), "doc_drafts");
        Phone p = new Phone(d);
        p.reserve();
        check("room is set aside", new File(d, "room").length() == DocDrafts.ROOM);
        check("nothing kept yet", p.read("Notes/A.md") == null);
        check("kept with room", p.keep("Notes/A.md", "one") && "one".equals(p.read("Notes/A.md")));
        p.full = true;
        check("kept on a full phone", p.keep("Notes/A.md", "two \u00e9") && "two \u00e9".equals(p.read("Notes/A.md")));
        check("the room is spent: a second note is refused, and says so", !p.keep("Notes/B.md", "x") && p.read("Notes/B.md") == null);
        check("a refusal leaves the earlier copy whole", !p.keep("Notes/A.md", "three") && "two \u00e9".equals(p.read("Notes/A.md")));
        check("no half-written file stays", !new File(d, "writing").exists());
        p.reserve();
        StringBuilder big = new StringBuilder();
        while (big.length() <= DocDrafts.ROOM) big.append("0123456789");
        check("more than the room holds is refused, not cut",
                !p.keep("Notes/A.md", big.toString()) && "two \u00e9".equals(p.read("Notes/A.md")));
        p.drop("Notes/A.md");
        check("let go once saved", p.read("Notes/A.md") == null);

        // the folder's own files: a write the phone has no room for
        File root = Files.createTempDirectory("full").toFile();
        JoyFolder jf = JoyFolder.open(new FileJoyFs(root));
        jf.writeAtomic("Note.md", "old".getBytes("UTF-8"));
        boolean threw = false;
        try {
            jf.writeAtomicFrom("Note.md", new InputStream() {
                int n;
                @Override public int read() throws IOException { throw new IOException("ENOSPC"); }
                @Override public int read(byte[] b, int o, int l) throws IOException {
                    if (n++ == 0) { b[o] = 'x'; return 1; }
                    throw new IOException("ENOSPC");
                }
            });
        } catch (IOException e) {
            threw = true;
        }
        check("a write that ran out of room says so", threw);
        check("the file keeps what it had", "old".equals(new String(jf.readAll("Note.md"), "UTF-8")));
        check("no .joytmp is left beside it", !new File(root, "Note.md.joytmp").exists());
        System.out.println("DocDraftsTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
