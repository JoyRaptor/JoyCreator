package com.fadcam.joyfolder.studio;

import android.content.Context;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * How a test saves a project on a phone in use: the mark first ({@link StaysInApp}), then the project, so that nothing of it goes into
 * the person's Joy Creator folder. And how it is taken away for good again: {@link #clear}, at the start and the end of every such test.
 */
public final class TestProject {
    private static final String OURS = "TEST ";

    private TestProject() {}

    /**
     * @param test the test's own name, beginning "TEST "; the project's name begins with it
     * @throws IOException before anything is saved, when the project is not new or the mark could not be written
     */
    public static void save(Context app, FaditorProject p, String test) throws IOException {
        if (!test.startsWith(OURS) || test.length() < OURS.length() + 3 || !p.getName().startsWith(test)) throw new IOException("not a test's name: " + p.getName());
        String id = p.getId();
        if (project(app, id).exists() || new File(app.getFilesDir(), "faditor/put_away/" + id).exists()) throw new IOException("this project was there before: " + id);
        File mark = mark(app, id);
        if (mark.exists()) throw new IOException("there is a mark already: " + id);
        mark.getParentFile().mkdirs();
        Files.write(mark.toPath(), (id + "\n" + test).getBytes(StandardCharsets.UTF_8));
        if (!StaysInApp.is(app, id)) throw new IOException("the app does not see the mark: " + id);
        if (!new ProjectStorage(app).save(p)) throw new IOException("not saved: " + id);
    }

    /**
     * Takes every marked project away, without the Trash, and its mark after it. Only what is proved a test's own: the mark holds that same
     * id and a test's name, and the saved project's name begins with it. Not on the main thread.
     *
     * @return what was left where it is, and why
     */
    public static List<String> clear(Context app) {
        List<String> left = new ArrayList<>();
        File[] marks = new File(app.getFilesDir(), StaysInApp.DIR).listFiles();
        if (marks == null) return left;
        for (File mark : marks) {
            String id = mark.getName();
            try {
                String[] says = new String(Files.readAllBytes(mark.toPath()), StandardCharsets.UTF_8).split("\n");
                if (says.length != 2 || !says[0].equals(id) || !says[1].startsWith(OURS)) throw new IOException("its mark is not a test's");
                // An empty folder of that id says nothing, and nothing is lost with it: ProjectStorage.projectDir makes one when it is only asked.
                if (project(app, id).exists() && !project(app, id).delete()) {
                    String name = JsonParser.parseString(new String(Files.readAllBytes(new File(project(app, id), "project.json").toPath()),
                            StandardCharsets.UTF_8)).getAsJsonObject().get("name").getAsString();
                    if (!name.startsWith(says[1])) throw new IOException("its name is not the test's: " + name);
                    if (!new ProjectStorage(app).delete(id)) throw new IOException("it could not be deleted");
                }
                if (!mark.delete()) throw new IOException("its mark could not be deleted");
            } catch (IOException | RuntimeException e) {
                left.add(id + ": " + e.getMessage());
            }
        }
        return left;
    }

    public static File mark(Context app, String id) { return new File(app.getFilesDir(), StaysInApp.DIR + "/" + id); }

    /** What a build that is no debug build says of the same project. */
    public static boolean staysInARelease(Context app, String id) { return StaysInApp.is(false, app.getFilesDir(), id); }

    private static File project(Context app, String id) { return new File(app.getFilesDir(), ProjectStorage.PROJECTS_DIR + "/" + id); }
}
