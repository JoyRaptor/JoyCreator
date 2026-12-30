package cc.joycreator.wiki;

import android.content.Context;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * DEBUG BUILDS ONLY: recorded answers in place of Wikipedia, so a walk on the emulator does not depend on the live site.
 * Used while the app's own files hold a folder "wiki_recorded" (only adb's run-as can make it): search.json, meanings.json,
 * article.json, imageinfo.json, picture; "article_&lt;Title&gt;.json" goes before article.json. A file "slow" makes each answer
 * wait (60 s at most, or until the file is gone), a file "busy" makes each one BUSY; what is not there answers as no internet.
 */
final class WikiStandIn {

    private WikiStandIn() { }

    static WikiNet net(Context c) {
        final File dir = new File(c.getFilesDir(), "wiki_recorded");
        if (!dir.isDirectory()) return null;
        return new WikiNet() {
            private volatile boolean stopped;

            @Override
            public Answer get(String address, boolean picture) {
                for (int i = 0; i < 600 && new File(dir, "slow").exists() && !stopped; i++) SystemClock.sleep(100);
                if (stopped) return Answer.failed(How.STOPPED);
                if (new File(dir, "busy").exists()) return Answer.failed(How.BUSY);
                String title = address.replaceFirst(".*&titles=", "");
                File f = new File(dir, picture ? "picture" : address.contains("generator=search") ? "search.json"
                        : address.contains("generator=links") ? "meanings.json" : address.contains("prop=imageinfo") ? "imageinfo.json"
                        : "article_" + title + ".json");
                if (!f.exists() && f.getName().startsWith("article_")) f = new File(dir, "article.json");
                try (InputStream in = new FileInputStream(f)) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] some = new byte[8192];
                    for (int n = in.read(some); n > 0; n = in.read(some)) out.write(some, 0, n);
                    return Answer.ok(out.toByteArray());
                } catch (IOException e) {
                    return Answer.failed(How.NO_INTERNET);
                }
            }

            @Override
            public void stop() { stopped = true; }
        };
    }
}
