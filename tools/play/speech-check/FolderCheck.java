package cc.joycreator.speechcheck;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.View;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * FR2-b: what the Play build has after "choose the folder the other build used". In the app's own process: each project it
 * brought back, and every file those projects name, opened with nothing but the Play app's own rights. Lines:
 * "PROJECT id | files that open | files that do not", "BROKEN id | link", "OPENS path in the folder | first bytes read".
 * The caller compares them with what is in the folder. With {@code -e choose true} it first opens the app's own folder screen and
 * presses "I already have one"; the caller picks the folder in Android's picker (log line "picker open").
 */
public class FolderCheck extends Instrumentation {
    private static final Pattern LINK = Pattern.compile("(content|file):(//[^\"\\\\<>]+)");

    private boolean choose;

    @Override public void onCreate(Bundle args) { super.onCreate(args); choose = args != null && "true".equals(args.getString("choose")); start(); }

    @Override public void onStart() {
        super.onStart();
        StringBuilder out = new StringBuilder("\n");
        try {
            Context app = getTargetContext().getApplicationContext();
            if (choose) out.append("CHOSE ").append(choose(app)).append('\n');
            Object tree = app.getClassLoader().loadClass("com.fadcam.joyfolder.android.JoyFolderHome").getMethod("treeUri", Context.class).invoke(null, app);
            out.append("FOLDER ").append(tree == null ? "none" : DocumentsContract.getTreeDocumentId((Uri) tree)).append('\n');
            File[] all = new File(app.getFilesDir(), "faditor/projects").listFiles();
            int projects = 0;
            Set<String> opened = new TreeSet<>();
            if (all != null) for (File d : all) {
                File json = new File(d, "project.json");
                if (!json.isFile()) continue;
                projects++;
                Set<String> links = new TreeSet<>();
                Matcher m = LINK.matcher(read(json).replace("\\/", "/").replace("\\u003d", "=").replace("\\u0026", "&").replace("\\u0027", "'"));
                while (m.find()) links.add(m.group());
                int ok = 0, bad = 0;
                for (String s : links) {
                    Uri u = Uri.parse(s);
                    int n = -1;
                    try (InputStream in = app.getContentResolver().openInputStream(u)) {
                        n = in == null ? -1 : in.read(new byte[4096]);
                    } catch (Exception e) {
                        // said below
                    }
                    if (n > 0) {
                        ok++;
                        if (DocumentsContract.isDocumentUri(app, u)) opened.add(DocumentsContract.getDocumentId(u) + " | " + n);
                    } else {
                        bad++;
                        out.append("BROKEN ").append(d.getName()).append(" | ").append(s).append('\n');
                    }
                }
                out.append("PROJECT ").append(d.getName()).append(" | ").append(ok).append(" | ").append(bad).append('\n');
            }
            for (String s : opened) out.append("OPENS ").append(s).append('\n');
            out.append("PROJECTS ").append(projects).append('\n');
        } catch (Throwable e) {
            out.append("FAILED ").append(e.getCause() != null ? e.getCause() : e).append('\n');
        }
        Bundle b = new Bundle();
        b.putString(REPORT_KEY_STREAMRESULT, out.toString());
        finish(Activity.RESULT_OK, b);
    }

    /** The app's own folder screen, "I already have one": the caller then picks the folder in Android's picker. What the screen says at the end. */
    private String choose(Context app) throws Exception {
        Activity a = startActivitySync(new Intent().setClassName(app, "com.fadcam.joyfolder.studio.JoyFolderSetupActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        final View have = seen(a, "I already have one");
        if (have == null) throw new Exception("no 'I already have one' on the folder screen");
        runOnMainSync(have::performClick);
        android.util.Log.i("SpeechCheck", "picker open");
        for (int i = 0; i < 1800; i++) {
            Thread.sleep(1000);
            View done = seen(a, "Done. ");
            if (done != null) return ((TextView) done).getText().toString().replace('\n', ' ');
            final View copy = seen(a, "Copy them too");
            if (copy != null && copy.isShown()) runOnMainSync(copy::performClick);
        }
        throw new Exception("the folder screen never said Done");
    }

    private View seen(Activity a, String words) {
        final ArrayList<View> found = new ArrayList<>();
        runOnMainSync(() -> a.getWindow().getDecorView().findViewsWithText(found, words, View.FIND_VIEWS_WITH_TEXT));
        return found.isEmpty() ? null : found.get(0);
    }

    private static String read(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }
}
