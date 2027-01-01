import android.net.Uri;

import com.fadcam.ui.faditor.gif.HalfFilms;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** What only the code with the note can do; see GifNoteTest. */
public class GifNoteWrite {
    static void write(File id) throws Exception {
        FaditorProject p = WorkLossStorageTest.video("with a GIF");
        File assets = new File(WorkLossStorageTest.projectDir(p.getId()), "assets");
        assets.mkdirs();
        File film = new File(assets, "made.mp4"), gif = new File(assets, "own.gif");
        Files.write(film.toPath(), new byte[]{1});
        Files.write(gif.toPath(), new byte[]{2});
        Clip c = new Clip(Uri.fromFile(film), 5_200);
        c.setAudioMuted(true);
        c.setGif(Uri.fromFile(gif));
        c.setOutPointMs(3_000);
        c.setInPointMs(400);
        p.getTimeline().addClip(c);
        GifNoteTest.check(WorkLossStorageTest.storage().save(p), "saved");
        Files.write(id.toPath(), p.getId().getBytes(StandardCharsets.UTF_8));

        String text = WorkLossStorageTest.text(new File(WorkLossStorageTest.projectDir(p.getId()), "project.json"));
        // (a path of Windows is not taken for one inside the project)
        if (File.separatorChar == '/') GifNoteTest.check(text.contains("project://assets/own.gif") && text.contains("project://assets/made.mp4"), "both are named as files of the project");

        // The app was killed while a film was being made; another is being made now.
        File old = new File(assets, "a.mp4" + HalfFilms.ROUND), older = new File(assets, "a.mp4" + HalfFilms.FILM), now = new File(assets, "b.mp4" + HalfFilms.ROUND);
        for (File f : new File[]{old, older, now}) Files.write(f.toPath(), new byte[]{3});
        long hourAgo = System.currentTimeMillis() - 3_600_000;
        for (File f : new File[]{old, older, film, gif}) f.setLastModified(hourAgo);

        Clip again = WorkLossStorageTest.storage().load(p.getId()).getTimeline().getClip(1);
        GifNoteTest.check(!old.exists() && !older.exists(), "what was left half made is gone at the next opening");
        GifNoteTest.check(now.exists() && film.exists() && gif.exists(), "what is being made, the film and the GIF stay");
        GifNoteTest.check(again.getGif() != null && again.getGif().toString().endsWith("own.gif"), "the clip knows its GIF again: " + again.getGif());
        GifNoteTest.check(new Clip(again).getGif() != null, "and so does its copy, as a cut makes two");
        Clip other = again.relinked(Uri.parse("file:///sdcard/other.mp4"));
        GifNoteTest.check(other.getGif() == null, "on another film it has none");
        GifNoteTest.check(WorkLossStorageTest.storage().load(p.getId()).getTimeline().getClip(0).getGif() == null, "nor has any other clip");
        GifNoteTest.read(p.getId());
    }
}