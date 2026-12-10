package com.fadcam.ui.studio.templates;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Copies a plan's stand-ins out of the template's home into a new project's own {@code assets/} folder. Copy, never
 * move or link: the template's files are only ever read. Pure Java (java.io), so the host test runs it.
 */
public final class TemplateCopier {

    /** Reads a file from a template's home (the app's assets, or a pack's folder). */
    public interface Home {
        InputStream open(String rel) throws IOException;
    }

    private TemplateCopier() {}

    /** Copies every stand-in the plan uses into {@code projectDir/assets/}; the copied files, in plan order. */
    public static File[] copyInto(TemplatePlan plan, Home home, File projectDir) throws IOException {
        File assets = new File(projectDir, TemplatePlan.ASSETS);
        if (!assets.isDirectory() && !assets.mkdirs()) throw new IOException("no assets folder in the project");
        File[] out = new File[plan.copies.size()];
        for (int i = 0; i < out.length; i++) {
            TemplatePlan.Copy c = plan.copies.get(i);
            File dest = new File(assets, c.to);
            try (InputStream in = home.open(c.from); OutputStream o = new FileOutputStream(dest)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            }
            out[i] = dest;
        }
        return out;
    }
}
