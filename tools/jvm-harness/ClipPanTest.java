import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import com.fadcam.ui.faditor.compositor.PreviewPan;
import com.fadcam.ui.faditor.export.VolumeAudioProcessor;
import com.fadcam.ui.faditor.model.*;
import com.fadcam.ui.faditor.project.ProjectStorage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * AUD-1b: a video clip's and a picture-in-picture's sound pan, through the REAL model, storage,
 * export processor and preview pan step. Off device; storage harness of run-workloss.sh.
 */
public class ClipPanTest extends WorkLossStorageTest {

    static final int SR = 48000;

    public static void main(String[] args) throws Exception {
        root = Files.createTempDirectory("clip-pan").toFile();

        // The model keeps it, and a copy (split, duplicate) carries it.
        FaditorProject project = video("Pan");
        Clip clip = project.getTimeline().getClip(0);
        clip.setPan(-0.5f);
        clip.setChannelMode(PanShape.SWAP);
        TreeMap<Long, Float> keys = new TreeMap<>();
        keys.put(0L, -1f);
        keys.put(1000L, 1f);
        clip.setPanKeys(keys);
        check(clip.getPan() == -0.5f && clip.getChannelMode() == PanShape.SWAP && clip.getPanKeys().size() == 2,
                "a video clip keeps its pan, channel choice and pan keys");
        Clip copy = new Clip(clip);
        check(copy.getPan() == -0.5f && copy.getChannelMode() == PanShape.SWAP && copy.getPanKeys().equals(keys),
                "a copy of the clip carries them");

        // Saved and reopened.
        ProjectStorage disk = storage();
        disk.save(project);
        FaditorProject back = storage().load(project.getId());
        Clip b = back == null ? null : back.getTimeline().getClip(0);
        check(b != null && b.getPan() == -0.5f && b.getChannelMode() == PanShape.SWAP && b.getPanKeys().equals(keys),
                "pan, channel choice and pan keys survive save and reopen");

        // A clip left at centre writes nothing new (older projects stay byte-identical).
        FaditorProject plain = video("Plain");
        String json = disk.toJson(plain);
        check(!json.contains("\"pan\"") && !json.contains("\"channelMode\"") && !json.contains("\"panKeys\""),
                "a centred clip saves no pan fields");

        // Export: a clip at full level but panned hard left still gets a volume step, and it pans.
        Clip left = new Clip(android.net.Uri.parse("file:///sdcard/Movies/a.mp4"), 10_000L);
        left.setPan(-1f);
        VolumeAudioProcessor vp = VolumeAudioProcessor.forPiece(left, 0L);
        check(vp != null, "export: a panned clip at full level still gets its pan step");
        if (vp != null) {
            double[] lr = levels(drive(vp, stereo(4800, 8000)));
            check(lr[0] > 7000 && lr[1] < 100, "export: hard left plays left only (L " + (int) lr[0] + ", R " + (int) lr[1] + ")");
        }

        // Export: pan keys read the clip's own clock, so a piece cut 1 s in starts on the 1 s key (right).
        Clip swept = new Clip(android.net.Uri.parse("file:///sdcard/Movies/a.mp4"), 10_000L);
        swept.setPanKeys(keys);
        VolumeAudioProcessor piece = VolumeAudioProcessor.forPiece(swept, 1000L);
        check(piece != null, "export: a keyed clip gets its pan step");
        if (piece != null) {
            double[] lr = levels(drive(piece, stereo(2400, 8000)));
            check(lr[1] > 7000 && lr[0] < 100, "export: a piece from 1 s in follows the key there (L " + (int) lr[0] + ", R " + (int) lr[1] + ")");
        }

        // Export: channel choice on its own (Left only puts the left on both sides).
        Clip lonly = new Clip(android.net.Uri.parse("file:///sdcard/Movies/a.mp4"), 10_000L);
        lonly.setChannelMode(PanShape.LEFT);
        VolumeAudioProcessor lp = VolumeAudioProcessor.forPiece(lonly, 0L);
        check(lp != null, "export: a channel choice alone gets its step");
        if (lp != null) {
            short[] in = new short[4800 * 2];
            for (int i = 0; i < in.length; i += 2) { in[i] = 8000; in[i + 1] = 0; }
            double[] lr = levels(drive(lp, in));
            check(lr[0] > 7000 && lr[1] > 7000, "export: Left only plays the left channel on both sides");
        }

        // An untouched clip still gets no step (unchanged files for everyone else).
        check(VolumeAudioProcessor.forPiece(new Clip(android.net.Uri.parse("file:///x.mp4"), 1000L), 0L) == null,
                "export: an untouched clip gets no extra step");

        // Preview: the pan step follows the keys at the playhead, as export does.
        PreviewPan pp = new PreviewPan();
        pp.apply(swept, 1000L);
        double[] at1 = levels(drive(pp.processor(), stereo(2400, 8000)));
        check(at1[1] > 7000 && at1[0] < 100, "preview: at 1 s the keyed clip is heard right");
        pp.apply(null, 0L);
        double[] centre = levels(drive(pp.processor(), stereo(2400, 8000)));
        check(Math.abs(centre[0] - 8000) < 2 && Math.abs(centre[1] - 8000) < 2, "preview: no clip = centre, untouched");

        System.out.println("ClipPanTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }

    static short[] stereo(int frames, int value) {
        short[] s = new short[frames * 2];
        java.util.Arrays.fill(s, (short) value);
        return s;
    }

    /** Mean absolute level of the left and right channels over the second half. */
    static double[] levels(short[] s) {
        double l = 0, r = 0;
        int n = 0;
        for (int i = s.length / 2 - (s.length / 2) % 2; i + 1 < s.length; i += 2) { l += Math.abs(s[i]); r += Math.abs(s[i + 1]); n++; }
        return new double[] {n == 0 ? 0 : l / n, n == 0 ? 0 : r / n};
    }

    static short[] drive(AudioProcessor p, short[] in) throws Exception {
        p.configure(new AudioProcessor.AudioFormat(SR, 2, C.ENCODING_PCM_16BIT));
        p.flush();
        List<Short> out = new ArrayList<>();
        ByteBuffer buf = ByteBuffer.allocateDirect(in.length * 2).order(ByteOrder.nativeOrder());
        for (short v : in) buf.putShort(v);
        buf.flip();
        p.queueInput(buf);
        ByteBuffer o = p.getOutput();
        while (o.remaining() > 1) out.add(o.getShort());
        short[] r = new short[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }
}
