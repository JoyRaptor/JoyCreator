import com.fadcam.joyfolder.DocLink;
import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.JoyFolder;

import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/** DOC-1v: a tapped link in a document: what it means, which note it opens, and what a missing one is called. */
public class DocLinkTests {
    static int pass, fail;

    static void eq(Object want, Object got, String what) {
        if (want == null ? got == null : want.equals(got)) pass++;
        else { fail++; System.out.println("FAIL " + what + ": want <" + want + "> got <" + got + ">"); }
    }

    static String of(String link) {
        DocLink l = DocLink.of(link);
        return l.kind + "|" + l.target + "|" + l.heading;
    }

    static final List<String> FOLDER = Arrays.asList("Light.md", "Talks/Light.md", "Talks/Genesis 1.md", "Talks/Old/Genesis 1.md",
            "Archive/Deep/Plan.md", "Archive/Plan.txt", "Archive/Plan.md", "Pictures/boat.png", "Cafe\u0301.md", "What now.md",
            "\u05D0\u05D5\u05E8.md", ".joycreator/Versions/Lost.md", "v1.2 notes.md");

    static String find(String from, String note) {
        return DocLink.find(from, note, FOLDER);
    }

    public static void main(String[] a) throws Exception {
        eq("NOTE|Genesis 1|null", of("Genesis 1"), "a note");
        eq("NOTE|Talks/Genesis 1|Verse 3", of("Talks/Genesis 1#Verse 3"), "a heading in a note");
        eq("NOTE|A|C", of("A#B#C"), "a heading under a heading");
        eq("NOTE|A|null", of("A#^3f2b"), "a block mark opens its note");
        eq("HEADING||What to say", of("#What to say"), "a heading on this page");
        eq("NOTE|My note.md|null", of("My%20note.md"), "an ordinary link writes spaces as codes");
        eq("NOTE|100% wool|null", of("100% wool"), "a percent sign is only a percent sign");
        eq("WEB|https://example.com/a#b|null", of("https://example.com/a#b"), "a web address");
        eq("WEB|https://www.example.com|null", of("www.example.com"), "a web address without its beginning");
        eq("NOWHERE|javascript:alert(1)|null", of("javascript:alert(1)"), "nothing else is followed");
        eq("NOWHERE|file:///sdcard/x.md|null", of("file:///sdcard/x.md"), "nor a file outside the folder");
        eq("NOWHERE||null", of("  "), "an empty link");

        eq("Talks/Light.md", find("Talks/Genesis 1.md", "light"), "beside the document first, capitals aside");
        eq("Light.md", find("Archive/Plan.md", "Light"), "then the folder's top");
        eq("Talks/Genesis 1.md", find("Light.md", "Genesis 1"), "then by name anywhere, the nearest");
        eq("Talks/Old/Genesis 1.md", find("Light.md", "Old/Genesis 1"), "part of the way names which one");
        eq("Archive/Plan.md", find("Light.md", "Plan"), "Markdown before plain text, near before deep");
        eq("Archive/Plan.txt", find("Light.md", "Plan.txt"), "unless its ending is written");
        eq("Light.md", find("Talks/Genesis 1.md", "../Light.md"), "one folder up");
        eq(null, find("Light.md", "../../etc/passwd"), "never out of the folder");
        eq("Cafe\u0301.md", find("Light.md", "Caf\u00E9"), "an accent typed either way");
        eq("\u05D0\u05D5\u05E8.md", find("Talks/Light.md", "\u05D0\u05D5\u05E8"), "a Hebrew name");
        eq("What now.md", find("Light.md", "What now?"), "a sign no file name can hold");
        eq("v1.2 notes.md", find("Light.md", "v1.2 notes"), "a dot in the name is not an ending");
        eq(null, find("Light.md", "boat.png"), "a picture is not a note");
        eq(null, find("Light.md", "Lost"), "earlier versions stay out of it");
        eq(null, find("Light.md", "enesis 1"), "half a name is not a name");

        eq("Notes on light.md", DocLink.nameFor("Notes on light"), "a new note's name");
        eq("What now.md", DocLink.nameFor("Ideas/What now?"), "as a file can be called");
        eq("Talks", DocLink.dirFor("Talks/Light.md", "New one"), "beside the document");
        eq("Ideas/Big", DocLink.dirFor("Talks/Light.md", "Ideas/Big/New one"), "or in the folder it names");
        eq("", DocLink.dirFor("Light.md", "New one"), "at the top");
        eq("", DocLink.dirFor("Talks/Light.md", "../New one"), "one folder up");
        eq("Talks", DocLink.dirFor("Talks/Light.md", "../../../New one"), "never out of the folder");
        eq("New one.md", DocLink.nameFor("../New one"), "a name without the way to it");
        eq(true, DocLink.sameHeading("What to say", "what  to say!"), "headings read the same");
        eq(false, DocLink.sameHeading("What to say", "What to do"), "headings that do not");

        // made, then found by the same link
        java.io.File root = Files.createTempDirectory("doclink").toFile();
        JoyFolder jf = JoyFolder.open(new FileJoyFs(root));
        for (String note : new String[]{"New one", "Ideas/What now?", "\u05D0\u05D5\u05E8 \u05D2\u05D3\u05D5\u05DC"}) {
            String dir = DocLink.dirFor("Talks/Light.md", note);
            if (!dir.isEmpty()) jf.fs.mkdirs(dir);
            String made = DocText.create(jf, dir, DocLink.nameFor(note), null);
            List<String> all = new java.util.ArrayList<>();
            for (com.fadcam.joyfolder.FolderIndex.Item it : jf.index.items()) all.add(it.path);
            eq(made, DocLink.find("Talks/Light.md", note, all), "a note made for a link is the one it opens");
        }
        System.out.println("DocLinkTests: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
