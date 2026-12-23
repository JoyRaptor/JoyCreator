import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ShareInRoute;
import com.fadcam.joyfolder.Versions;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/** DOC-1c: plain documents (.md, .txt): the Library preview, share-in routing, new files, and saving only on change. */
public class DocTextTests {
    static int pass, fail;

    public static void main(String[] a) throws Exception {
        kinds();
        preview();
        bytes();
        store();
        merges();
        names();
        System.out.println("DocTextTests: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }

    static void check(boolean ok, String what) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what); }
    }

    static void eq(Object want, Object got, String what) {
        check(want == null ? got == null : want.equals(got), what + ": want <" + want + "> got <" + got + ">");
    }

    static void kinds() {
        check(DocText.isDoc("Intro.md") && DocText.isDoc("a/B.MARKDOWN") && DocText.isDoc("notes.txt"), "md, markdown, txt are documents");
        check(!DocText.isDoc(".md") && !DocText.isDoc("x.pdf") && !DocText.isDoc("x.json") && !DocText.isDoc(null), "not documents");
        check(DocText.isDocMime("text/plain; charset=utf-8") && DocText.isDocMime("text/markdown") && !DocText.isDocMime("text/html"), "doc mimes");
        eq(ShareInRoute.Home.DOCUMENT, ShareInRoute.of("Script.md", "application/octet-stream"), "a .md shared as bytes");
        eq(ShareInRoute.Home.DOCUMENT, ShareInRoute.of("notes.txt", "text/plain"), "a .txt");
        eq(ShareInRoute.Home.DOCUMENT, ShareInRoute.of("Note from Keep", "text/plain"), "text with no ending, declared plain");
        eq(ShareInRoute.Home.MEDIA, ShareInRoute.of("photo.jpg", "image/jpeg"), "a picture is unchanged");
        eq(ShareInRoute.Home.UNSUPPORTED, ShareInRoute.of("paper.pdf", "application/pdf"), "a PDF is still not kept");
        eq(Placement.What.NEW_WORK, ShareInRoute.placementOf(ShareInRoute.Home.DOCUMENT), "documents are new work (the top)");
    }

    static List<String> lines(String text, String name) {
        return DocText.preview(text, name, 8).lines;
    }

    static void preview() {
        DocText.Preview p = DocText.preview("# Wet on **wet**\n\nToday: three *tricks*.\n\n## Tip two\n- Load the brush\n- [x] Tape\n1. First\n", "a.md", 8);
        eq("Wet on wet", p.title, "first heading is the title, emphasis out");
        eq(Arrays.asList("Today: three tricks.", "Tip two", "• Load the brush", "☑ Tape", "1. First"), p.lines, "body lines");
        eq("Script", DocText.preview("just words\nmore", "Docs/Script.md", 8).title, "no heading: the file name");
        eq(Arrays.asList("just words", "more"), lines("just words\nmore", "Script.md"), "plain lines kept");
        eq("Notes", DocText.preview("﻿---\ntitle: x\ntags: [a]\n---\n# Notes\nBody", "n.md", 8).title, "front matter and BOM skipped");
        eq(Arrays.asList("Body"), lines("---\ntitle: x\n---\n# Notes\nBody", "n.md"), "front matter not in the lines");
        eq(Arrays.asList("Brush · Size", "Mop · 12"), lines("# T\n| Brush | Size |\n|---|:--:|\n| Mop | 12 |\n", "t.md"), "table rows read as cells");
        eq(Arrays.asList("see the guide and Page", "code line"), lines("# T\nsee [the guide](http://x) and [[Page]] ![pic](a.png)\n```js\ncode line\n```\n", "t.md"), "links keep words, images go, fences keep code");
        eq("Big title", DocText.preview("Big title\n=========\nnext", "t.md", 8).title, "setext heading");
        eq(Arrays.asList("# not a heading", "- not a list"), lines("# not a heading\n- not a list", "plain.txt"), "a .txt is shown as written");
        eq(3, DocText.preview("# T\na\nb\nc\nd\ne", "t.md", 3).lines.size(), "at most maxLines");
        eq("Untitled", DocText.preview("", null, 8).title, "nothing at all");
        eq(Arrays.asList("quoted"), lines("# T\n> quoted\n\n---\n<!-- hidden -->", "t.md"), "quotes, rules, comments");
        eq("a_b_c and 2*3*4", DocText.preview("a_b_c and 2*3*4", "t.md", 8).lines.get(0), "underscores inside words are not emphasis");
    }

    static void bytes() {
        byte[] crlf = "﻿# T\r\nline\r\n".getBytes(StandardCharsets.UTF_8);
        DocText.Text t = DocText.decode(crlf);
        check(t.bom, "bom remembered");
        eq("\r\n", t.newline, "CRLF remembered");
        eq("# T\nline\n", t.body, "body has plain line ends");
        check(Arrays.equals(crlf, DocText.encode(t.body, t)), "re-encoded byte for byte");
        byte[] lf = "a\nb".getBytes(StandardCharsets.UTF_8);
        check(Arrays.equals(lf, DocText.encode(DocText.decode(lf).body, DocText.decode(lf))), "LF file byte for byte");
    }

    static JoyFolder folder() throws IOException {
        File dir = Files.createTempDirectory("docs").toFile();
        dir.deleteOnExit();
        return JoyFolder.open(new FileJoyFs(dir));
    }

    static void store() throws IOException {
        JoyFolder jf = folder();
        String a = DocText.create(jf, "", "Untitled.md", null);
        String b = DocText.create(jf, "", "Untitled.md", "Intro");
        eq("Untitled.md", a, "first new document");
        eq("Untitled 2.md", b, "a taken name is told apart");
        eq("", new String(jf.readAll(a), StandardCharsets.UTF_8), "new document is empty");
        eq("# Intro\n", new String(jf.readAll(b), StandardCharsets.UTF_8), "first line becomes a heading");
        eq("Plan.md", DocText.create(jf, "", "Plan", null), "an ending is added");
        eq("Plain.txt", DocText.create(jf, "", "Plain.txt", "Hi"), "a .txt keeps its ending");
        eq("Hi\n", new String(jf.readAll("Plain.txt"), StandardCharsets.UTF_8), "a .txt gets no heading mark");

        byte[] orig = "﻿# Script\r\nLine one\r\n".getBytes(StandardCharsets.UTF_8);
        jf.writeAtomic("Script.md", orig);
        long before = jf.fs.stat("Script.md").modified;
        DocText.Text t = DocText.decode(jf.readAll("Script.md"));
        check(!DocText.save(jf, "Script.md", t, t.body), "unchanged words are not written");
        check(Arrays.equals(orig, jf.readAll("Script.md")), "file byte for byte after open and close");
        eq(before, jf.fs.stat("Script.md").modified, "file time untouched");
        check(DocText.save(jf, "Script.md", t, t.body + "Line two\n"), "changed words are written");
        eq("﻿# Script\r\nLine one\r\nLine two\r\n", new String(jf.readAll("Script.md"), StandardCharsets.UTF_8), "kept BOM and CRLF");
    }

    static void merges() {
        eq("A new\nb\nc more", DocText.merge("a\nb\nc".replace("a\n", "A\n"), "A\nb\nc more", "A new\nb\nc"), "changes in two places both stay");
        eq("A new\nb\nc more", DocText.merge("A\nb\nc", "A new\nb\nc", "A\nb\nc more"), "whichever side made them");
        eq("x", DocText.merge("a", "a", "x"), "only they changed it");
        eq("x", DocText.merge("a", "x", "a"), "only I changed it");
        eq("x", DocText.merge("a", "x", "x"), "both made the same change");
        check(DocText.merge("one two three", "one 2 three", "one zwei three") == null, "the same words changed twice: one has to win");
        int[] d = DocText.change("hello there", "hello new there");
        eq(4, d[2] - d[0], "the change is just what was added");
        eq(0, d[1] - d[0], "and nothing taken away");
    }

    static void names() {
        check(Versions.keeps("Notes/Script.md"), "an edited .md keeps its replaced copy as an earlier version");
        check(Versions.keeps("Plan.txt"), "an edited .txt keeps its replaced copy");
        check(!Versions.keeps("Manual.pdf"), "other documents (never edited here) keep no versions");
        eq("Groceries.md", DocText.nameForText("Groceries\n- milk"), "first line names shared text");
        eq("Shopping list.md", DocText.nameForText("\n\n## **Shopping** list\nx"), "marks out of the name");
        eq("Shared link.md", DocText.nameForText("https://example.com/page?a=1"), "a bare link");
        eq("Shared note.md", DocText.nameForText("  \n "), "nothing usable");
        String longOne = DocText.nameForText("This is a very long first line that goes on and on well past sixty characters for sure");
        check(longOne.length() <= 64 && longOne.endsWith(".md") && !longOne.contains("  "), "a long first line is cut at a word: " + longOne);
        eq("a b.md", DocText.nameForText("a/b"), "slashes never make folders");
    }
}
