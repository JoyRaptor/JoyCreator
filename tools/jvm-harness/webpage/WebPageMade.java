package cc.joycreator.webpage;

import java.io.File;

/** A small saved page for host tests: 3 strips, a sentence at 0, 500 and 1500 px. */
public final class WebPageMade {

    public static WebPageFile of(File f) throws Exception {
        WebPageText t = WebPageText.read("{\"title\":\"Made\",\"w\":540,\"h\":1300,\"pw\":false,\"blocks\":["
                + "{\"l\":1,\"p\":[\"Top.\",10,0,80,20]},{\"l\":0,\"p\":[\"Middle.\",10,250,80,20]},{\"l\":0,\"p\":[\"Low.\",10,750,80,20]}]}", 1080, 2600);
        f.getParentFile().mkdirs();
        try (WebPageFile.Writer w = new WebPageFile.Writer(f)) {
            for (int i = 0; i < WebPageFile.count(2600); i++) w.strip(new byte[]{1});
            w.finish(2600, false, 5L, t.title, "https://example.com/made", t.passages);
        }
        return new WebPageFile(f);
    }
}
