import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import com.fadcam.ui.faditor.export.VolumeAudioProcessor;
import com.fadcam.ui.faditor.model.Clip;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * STU-E3: the sound of a transition piece (the outgoing clip's tail under the blend) must follow
 * the clip's volume curve and fade, read from where the piece starts on the clip's own clock.
 * Before, the piece carried only the flat level, so a clip that faded out at its end blasted
 * back to full level during the blend.
 */
public class TransitionVolumeTest {
    static int fails = 0;
    static void check(boolean c, String n) {
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (!c) fails++;
    }

    static Clip fadingClip() {
        Clip c = new Clip((android.net.Uri) null, 10_000L);
        c.setOutPointMs(10_000);
        c.addOrUpdateVolumeKeyframe(0, 1f);
        c.addOrUpdateVolumeKeyframe(8_000, 1f);
        c.addOrUpdateVolumeKeyframe(10_000, 0f);
        return c;
    }

    /** Runs 2 s of constant 10000-valued mono audio (1 kHz) through p; returns the output. */
    static short[] run(AudioProcessor p) throws Exception {
        p.configure(new AudioProcessor.AudioFormat(1000, 1, C.ENCODING_PCM_16BIT));
        p.flush();
        ByteBuffer in = ByteBuffer.allocateDirect(2000 * 2).order(ByteOrder.nativeOrder());
        for (int i = 0; i < 2000; i++) in.putShort((short) 10000);
        in.flip();
        p.queueInput(in);
        ByteBuffer out = p.getOutput();
        short[] r = new short[out.remaining() / 2];
        out.order(ByteOrder.nativeOrder()).asShortBuffer().get(r);
        return r;
    }

    public static void main(String[] args) throws Exception {
        Clip c = fadingClip();
        // A transition piece taken from the clip's last 2 s.
        VolumeAudioProcessor vp = VolumeAudioProcessor.forPiece(c, 8_000L);
        check(vp != null, "a fading clip gives its transition piece a volume processor");
        short[] o = run(vp);
        check(o.length == 2000, "all samples come out");
        check(Math.abs(o[0] - 10000) < 200, "piece starts at full level (" + o[0] + ")");
        check(Math.abs(o[1000] - 5000) < 200, "halfway through the piece it is half (" + o[1000] + ")");
        check(o[1999] < 100, "the piece ends silent (" + o[1999] + ")");

        // Flat clip, level 1: no processor needed.
        Clip flat = new Clip((android.net.Uri) null, 10_000L);
        check(VolumeAudioProcessor.forPiece(flat, 0L) == null, "flat full-level clip needs no processor");
        // Flat clip, level 0.5: constant half.
        flat.setVolumeLevel(0.5f);
        short[] f = run(VolumeAudioProcessor.forPiece(flat, 0L));
        check(Math.abs(f[10] - 5000) < 5 && Math.abs(f[1900] - 5000) < 5, "flat level kept");

        // Boosted base scales the curve (B1.Q).
        Clip boost = fadingClip();
        boost.setVolumeLevel(0.5f);
        short[] b = run(VolumeAudioProcessor.forPiece(boost, 8_000L));
        check(Math.abs(b[0] - 5000) < 200, "curve scales the slider level (" + b[0] + ")");

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
