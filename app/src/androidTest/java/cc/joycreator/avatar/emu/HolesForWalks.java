package cc.joycreator.avatar.emu;

import android.media.MediaFormat;

import com.fadcam.looks.StateWalkFilmMaker;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** The films of {@link SoundWalkHolesTest} for the walks of other packages, with few pictures: an emulator needs up to half a second for each. */
public final class HolesForWalks {
    public static final int SECONDS = SoundWalkHolesTest.SECONDS, FPS = 5;
    /** A click may be off by this, ms. */
    public static final double MAY = SoundWalkHolesTest.MAY;

    private HolesForWalks() { }

    /** {without holes, with ten of 171 ms}: a click of its own pitch at each second from 1 on. */
    public static File[] films() throws Exception {
        SoundWalkRig w = new SoundWalkRig("holes-once-more");
        File silent = new File(w.app.getFilesDir(), "TEST_holes_silent5.mp4");
        StateWalkFilmMaker.make(silent, FPS, SECONDS * FPS, false, i -> i % FPS == 0 ? 220 : 0);
        List<byte[]> pieces = new ArrayList<>();
        MediaFormat f = SoundWalkHolesTest.sound(pieces);
        File[] two = {SoundWalkHolesTest.film(w, "once more none", silent, f, pieces, false, t -> false).file,
                SoundWalkHolesTest.film(w, "once more many", silent, f, pieces, false, t -> t % 2 >= 0.3 && t % 2 < 0.47).file};
        w.end();
        return two;
    }

    /** In an exported film: second -> ms at which its click begins. */
    public static TreeMap<Integer, Double> clicks(File film) throws Exception {
        SoundWalkRig.Film f = new SoundWalkRig.Film(film, false);
        TreeMap<Integer, Double> ms = new TreeMap<>();
        SoundWalkHolesTest.clicks(f.left, f.rate).forEach((second, sample) -> ms.put(second, sample * 1000.0 / f.rate));
        return ms;
    }
}
