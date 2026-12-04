import com.fadcam.joyfolder.studio.SharedStart;
import com.fadcam.joyfolder.studio.SharedStart.Kind;

import java.util.Arrays;

/** "Start a project" from shared files: pictures and clips on the strip, sounds on the sound lane. */
public class SharedStartTest {
    static int fails = 0, oks = 0;

    static void check(boolean ok, String what) {
        if (ok) oks++;
        else { fails++; System.out.println("FAIL: " + what); }
    }

    public static void main(String[] args) {
        check(SharedStart.kindOf("image/png", "a") == Kind.PICTURE, "a png is a picture");
        check(SharedStart.kindOf("audio/mpeg", "a") == Kind.SOUND, "an mp3 is a sound");
        check(SharedStart.kindOf("video/mp4", "a") == Kind.VIDEO, "an mp4 is a video");
        check(SharedStart.kindOf(null, "Voice.M4A") == Kind.SOUND, "no MIME: the name says sound");
        check(SharedStart.kindOf("application/octet-stream", "cat.jpg") == Kind.PICTURE, "vague MIME: the name says picture");
        check(SharedStart.kindOf(null, "x") == Kind.VIDEO, "unknown stays a video, as before");

        SharedStart.Plan one = SharedStart.plan(Arrays.asList(Kind.SOUND), new long[]{12000}, 5000);
        check(one.strip.isEmpty() && one.sounds.size() == 1 && one.sounds.get(0).startMs == 0,
                "a shared sound goes on the sound lane, not the strip");

        SharedStart.Plan mix = SharedStart.plan(
                Arrays.asList(Kind.PICTURE, Kind.SOUND, Kind.VIDEO, Kind.SOUND), new long[]{0, 3000, 7000, 4000}, 5000);
        check(mix.strip.size() == 2 && mix.strip.get(0).index == 0 && mix.strip.get(1).index == 2, "strip keeps shared order");
        check(mix.strip.get(1).startMs == 5000, "the clip follows the picture");
        check(mix.sounds.size() == 2 && mix.sounds.get(1).startMs == 3000, "sounds follow each other");
        check(mix.strip.get(0).durationMs == 5000, "with a video on the strip no picture is stretched");

        SharedStart.Plan song = SharedStart.plan(Arrays.asList(Kind.PICTURE, Kind.PICTURE, Kind.SOUND),
                new long[]{0, 0, 30000}, 5000);
        check(song.strip.get(0).durationMs == 5000 && song.strip.get(1).durationMs == 25000,
                "pictures with a longer sound: the last picture holds until it ends");

        SharedStart.Plan bad = SharedStart.plan(Arrays.asList(Kind.VIDEO, Kind.SOUND, Kind.PICTURE), new long[]{0, -1, 0}, 5000);
        check(bad.strip.size() == 1 && bad.strip.get(0).index == 2 && bad.sounds.isEmpty(), "unreadable clip and sound left out");

        System.out.println("shared start: " + oks + " ok, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
