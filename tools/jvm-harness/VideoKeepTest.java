import com.fadcam.ui.library.VideoKeep;
import com.fadcam.ui.player.PlayerRule;

/**
 * LIB-m1 / LIB-m2: the names and FFmpeg commands for keeping a video's sound or one frame. The controls are the
 * player's old frame name (PlayerRule.frameName: whole seconds, always .jpg), which cannot name two frames of the
 * same second apart and loses the moment the owner asked for.
 */
public class VideoKeepTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) pass++; else fail++;
        System.out.println((ok ? "ok   " : "FAIL ") + name);
    }

    public static void main(String[] a) {
        check("sound name: 'Lecture 3 - sound.m4a'", VideoKeep.soundName("Lecture 3.mp4", VideoKeep.Sound.M4A).equals("Lecture 3 - sound.m4a"));
        check("sound name: MP3", VideoKeep.soundName("Lecture 3.mp4", VideoKeep.Sound.MP3).equals("Lecture 3 - sound.mp3"));
        check("frame name: the exact moment, 'Lecture 3 @ 01m23.456s.png'",
                VideoKeep.frameName("Lecture 3.mp4", 83_456L, VideoKeep.Picture.PNG).equals("Lecture 3 @ 01m23.456s.png"));
        check("frame name: JPG", VideoKeep.frameName("Lecture 3.mp4", 83_456L, VideoKeep.Picture.JPG).endsWith(" @ 01m23.456s.jpg"));
        check("frame name: past an hour", VideoKeep.frameName("Long.mov", 3_723_004L, VideoKeep.Picture.PNG).equals("Long @ 1h02m03.004s.png"));
        String f1 = VideoKeep.frameName("v.mp4", 5_100L, VideoKeep.Picture.PNG), f2 = VideoKeep.frameName("v.mp4", 5_900L, VideoKeep.Picture.PNG);
        check("two frames of one second get two names (" + f1 + " / " + f2 + ")", !f1.equals(f2));
        String early = VideoKeep.frameName("v.mp4", 9_000L, VideoKeep.Picture.PNG), late = VideoKeep.frameName("v.mp4", 61_000L, VideoKeep.Picture.PNG);
        check("frames sort in time order by name (" + early + " < " + late + ")", early.compareTo(late) < 0);
        check("unsafe characters made plain", VideoKeep.soundName("a/b:c*?.mp4", VideoKeep.Sound.M4A).equals("a_b_c__ - sound.m4a"));
        check("no name: 'Video'", VideoKeep.soundName("", VideoKeep.Sound.M4A).equals("Video - sound.m4a"));
        check("a name with dots keeps them", VideoKeep.soundName("Trip v1.2.mp4", VideoKeep.Sound.M4A).equals("Trip v1.2 - sound.m4a"));

        String copy = VideoKeep.soundCommand("in.mp4", "out.m4a", VideoKeep.Sound.M4A, "audio/mp4a-latm");
        check("M4A from AAC copies the sound as it is: " + copy, copy.contains("-c:a copy") && copy.contains("-f mp4") && copy.contains("-vn"));
        String enc = VideoKeep.soundCommand("in.webm", "out.m4a", VideoKeep.Sound.M4A, "audio/opus");
        check("M4A from Opus encodes AAC", enc.contains("-c:a aac") && !enc.contains("copy"));
        String mp3 = VideoKeep.soundCommand("in.mp4", "out.mp3", VideoKeep.Sound.MP3, "audio/mp4a-latm");
        check("MP3 encodes with libmp3lame", mp3.contains("libmp3lame") && mp3.contains("-f mp3"));
        check("only the first sound track", copy.contains("-map 0:a:0"));
        check("a path with a quote stays one argument", VideoKeep.soundCommand("a\"b.mp4", "o.m4a", VideoKeep.Sound.M4A, null).contains("\"a\\\"b.mp4\""));

        // controls: the old name
        String old = PlayerRule.frameName("Lecture 3.mp4", 83_456L);
        check("CONTROL: the old frame name lost the milliseconds (" + old + ")", !old.contains(".456"));
        check("CONTROL: the old name gave two frames of one second the same name",
                PlayerRule.frameName("v.mp4", 5_100L).equals(PlayerRule.frameName("v.mp4", 5_900L)));
        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        if (fail != 0) System.exit(1);
    }
}
