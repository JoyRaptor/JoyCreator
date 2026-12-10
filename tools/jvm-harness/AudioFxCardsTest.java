import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxCardChain;
import com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.audio.fx.EchoProcessor;
import com.fadcam.ui.faditor.audio.fx.ReverbProcessor;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Audio effect cards (owner ruling 12-09): the card model, the Echo and Reverb processors, and
 * the chain wiring every drawer option will use.
 *
 * <p>The REAL processors run on synthetic 16-bit PCM, driven through configure / queueInput /
 * queueEndOfStream in irregular chunks like the export pipeline does. Each effect is judged on
 * what it must do (the echo repeats at the delay and decays by the feedback; the room's tail
 * decays), what it must NOT do (touch the sound at mix 0, leave full scale, leak across
 * channels) and whether the chain runs the cards in order, skips a switched-off one, and leaves
 * a clip with no cards exactly as it was.</p>
 */
public class AudioFxCardsTest {
    static int fails = 0, total = 0;

    static void check(boolean c, String n) {
        total++;
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (!c) fails++;
    }

    static final int SR = 48000;
    static final int[] CHUNKS = {997, 2048, 331};

    static ByteBuffer buf(short[] a) {
        ByteBuffer b = ByteBuffer.allocate(a.length * 2).order(ByteOrder.nativeOrder());
        for (short v : a) b.putShort(v);
        b.flip();
        return b;
    }

    static short[] drive(AudioProcessor p, short[] in, int channels, int sr) throws Exception {
        p.configure(new AudioProcessor.AudioFormat(sr, channels, C.ENCODING_PCM_16BIT));
        p.flush();
        return feed(p, in, channels, true);
    }

    static short[] feed(AudioProcessor p, short[] in, int channels, boolean eos) {
        List<Short> out = new ArrayList<>();
        int ci = 0;
        for (int off = 0; off < in.length; ) {
            int len = Math.min(CHUNKS[ci++ % CHUNKS.length], in.length - off);
            len -= len % channels;
            if (len <= 0) len = Math.min(channels, in.length - off);
            short[] part = Arrays.copyOfRange(in, off, off + len);
            p.queueInput(buf(part));
            ByteBuffer o = p.getOutput().order(ByteOrder.nativeOrder());
            while (o.remaining() > 1) out.add(o.getShort());
            off += len;
        }
        if (eos) {
            p.queueEndOfStream();
            ByteBuffer o = p.getOutput().order(ByteOrder.nativeOrder());
            while (o.remaining() > 1) out.add(o.getShort());
        }
        short[] r = new short[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    static short[] impulse(int n, int at, short amp) {
        short[] s = new short[n];
        s[at] = amp;
        return s;
    }

    static short[] noise(int n, long seed, double amp) {
        java.util.Random r = new java.util.Random(seed);
        short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = (short) Math.round((r.nextDouble() * 2 - 1) * amp * 32767);
        return s;
    }

    static double energy(short[] s, int from, int to, int stride, int ch) {
        double e = 0;
        for (int i = from; i < to && i * stride + ch < s.length; i++) {
            double v = s[i * stride + ch];
            e += v * v;
        }
        return e;
    }

    static int maxAbs(short[] s) {
        int m = 0;
        for (short v : s) m = Math.max(m, Math.abs((int) v));
        return m;
    }

    static EchoProcessor echo(float d, float fb, float mix) {
        EchoProcessor e = new EchoProcessor();
        e.setParams(d, fb, mix);
        return e;
    }

    static ReverbProcessor reverb(float room, float damp, float mix) {
        ReverbProcessor r = new ReverbProcessor();
        r.setParams(room, damp, mix);
        return r;
    }

    static boolean hasClass(List<AudioProcessor> chain, Class<?> k) {
        for (AudioProcessor p : chain) if (k.isInstance(p)) return true;
        return false;
    }

    static int indexOf(List<AudioProcessor> chain, Class<?> k) {
        for (int i = 0; i < chain.size(); i++) if (k.isInstance(chain.get(i))) return i;
        return -1;
    }

    public static void main(String[] args) throws Exception {

        // ── 1. Echo: repeats at the delay, each one feedback times the last ──────────
        int n = SR * 2;
        short[] imp = impulse(n, 100, (short) 16384);
        short[] e1 = drive(echo(100f, 0.5f, 1f), imp, 1, SR);
        int D = SR / 10;
        check(e1.length == n, "echo: one sample out per sample in (" + e1.length + ")");
        check(e1[100] == 16384, "echo: the dry impulse passes at full level (" + e1[100] + ")");
        check(Math.abs(e1[100 + D] - 16384) <= 1, "echo: first repeat lands exactly at 100 ms ("
                + e1[100 + D] + ")");
        check(Math.abs(e1[100 + 2 * D] - 8192) <= 1, "echo: second repeat is feedback (0.5) times"
                + " the first (" + e1[100 + 2 * D] + ")");
        check(Math.abs(e1[100 + 3 * D] - 4096) <= 1, "echo: third repeat decays again ("
                + e1[100 + 3 * D] + ")");
        boolean quietBetween = true;
        for (int i = 101; i < 100 + D; i++) if (e1[i] != 0) { quietBetween = false; break; }
        check(quietBetween, "echo: silence between the dry sound and the first repeat");

        // Sample-rate aware: 100 ms is 4410 frames at 44.1 kHz.
        short[] e44 = drive(echo(100f, 0.5f, 1f), impulse(44100, 10, (short) 16384), 1, 44100);
        check(Math.abs(e44[10 + 4410] - 16384) <= 1 && e44[10 + 4800] == 0,
                "echo: delay follows the sample rate (44.1 kHz repeat at 4410 frames)");

        // Stereo: each channel echoes itself; nothing leaks across.
        short[] st = new short[n * 2];
        st[200] = 16384; // left channel, frame 100
        short[] es = drive(echo(100f, 0.5f, 1f), st, 2, SR);
        check(Math.abs(es[2 * (100 + D)] - 16384) <= 1, "echo stereo: left repeats on the left");
        check(energy(es, 0, n, 2, 1) == 0, "echo stereo: right channel stays silent");

        // ── 2. Reverb: a tail that decays ────────────────────────────────────────────
        short[] rv = drive(reverb(0.5f, 0.5f, 1f), impulse(SR * 3, 100, (short) 20000), 1, SR);
        int w = SR / 5; // 200 ms windows
        double r1 = energy(rv, w, 2 * w, 1, 0), r2 = energy(rv, 3 * w, 4 * w, 1, 0),
                r3 = energy(rv, 6 * w, 7 * w, 1, 0);
        System.out.println("      reverb tail energy 0.2s=" + r1 + " 0.6s=" + r2 + " 1.2s=" + r3);
        check(r1 > 0, "reverb: an impulse leaves a tail");
        check(r1 > r2 && r2 > r3, "reverb: the tail energy decays over time");
        short[] rvBig = drive(reverb(1f, 0.5f, 1f), impulse(SR * 3, 100, (short) 20000), 1, SR);
        check(energy(rvBig, 6 * w, 7 * w, 1, 0) > r3, "reverb: a bigger room rings longer");
        short[] rs = new short[SR * 2 * 2];
        rs[200] = 20000;
        short[] rvs = drive(reverb(0.5f, 0.5f, 1f), rs, 2, SR);
        check(energy(rvs, w, 2 * w, 2, 0) > 0 && energy(rvs, 0, SR * 2, 2, 1) == 0,
                "reverb stereo: each channel reverberates itself, mono-safe");

        // ── 3. mix = 0 is bit-exact ──────────────────────────────────────────────────
        short[] nz = noise(SR, 7, 0.95);
        check(Arrays.equals(drive(echo(250f, 0.9f, 0f), nz, 1, SR), nz),
                "echo mix 0: every sample passes bit-exact");
        short[] nz2 = noise(SR * 2, 8, 0.95);
        check(Arrays.equals(drive(reverb(1f, 0f, 0f), nz2, 2, SR), nz2),
                "reverb mix 0: every sample passes bit-exact (stereo)");

        // ── 4. Never beyond full scale ───────────────────────────────────────────────
        short[] sq = new short[SR];
        for (int i = 0; i < sq.length; i++) sq[i] = (short) (((i / 240) % 2 == 0) ? 32767 : -32768);
        short[] eLoud = drive(echo(20f, 0.9f, 1f), sq, 1, SR);
        short[] rLoud = drive(reverb(1f, 0f, 1f), sq, 1, SR);
        boolean noWrap = true;
        for (int i = SR / 2; i < SR; i++) {
            if (sq[i] > 0 && eLoud[i] < 0 && Math.abs(eLoud[i]) > 30000) noWrap = false;
        }
        check(maxAbs(eLoud) <= 32768 && noWrap,
                "echo at max feedback on a full-scale square: bent, never wrapped (peak "
                        + maxAbs(eLoud) + ")");
        check(maxAbs(rLoud) <= 32768, "reverb at max room on full scale stays in range");
        short[] quiet = noise(SR / 2, 9, 0.3);
        short[] eq = drive(echo(30f, 0.5f, 0.5f), quiet, 1, SR);
        check(maxAbs(eq) < 32000, "a quiet clip with echo is not pushed to full scale");

        // ── 5. Deterministic, and a flush empties the line ───────────────────────────
        check(Arrays.equals(drive(reverb(0.7f, 0.3f, 0.5f), nz, 1, SR),
                        drive(reverb(0.7f, 0.3f, 0.5f), nz, 1, SR)),
                "reverb: same input, same output");
        EchoProcessor ef = echo(100f, 0.5f, 1f);
        drive(ef, impulse(D / 2, 10, (short) 16384), 1, SR);   // echo still pending
        ef.flush();
        short[] after = feed(ef, new short[SR], 1, true);
        check(maxAbs(after) == 0, "echo: a flush (seek) drops pending repeats");
        ReverbProcessor rf = reverb(1f, 0f, 1f);
        drive(rf, impulse(SR / 10, 10, (short) 20000), 1, SR);
        rf.flush();
        check(maxAbs(feed(rf, new short[SR / 2], 1, true)) == 0, "reverb: a flush empties the room");

        // ── 6. The card model ────────────────────────────────────────────────────────
        AudioFxStack s = new AudioFxStack();
        AudioFxCard ec = s.add(AudioFxTypes.ECHO);
        s.setParam(0, "delayMs", 250f);
        s.setParam(0, "feedback", 5f);              // clamped to 0.9
        s.add(AudioFxTypes.REVERB);
        s.setEnabled(1, false);
        check(ec.get("feedback") == 0.9f, "card: a knob is clamped into its range");
        check(s.get(1).get("roomSize") == 0.5f, "card: an untouched knob reads its default");
        check(s.hasActive(), "stack: an enabled echo counts as active");
        String json = s.toJson().toString();
        System.out.println("      json " + json);
        AudioFxStack back = AudioFxStack.fromJson(com.google.gson.JsonParser.parseString(json).getAsJsonObject());
        check(back.equals(s) && back.toJson().toString().equals(json), "JSON round-trip is exact");
        check(json.contains("\"off\":true") && !json.contains("roomSize"),
                "JSON: off written only when off, untouched knobs not written");
        AudioFxStack future = AudioFxStack.fromJson(com.google.gson.JsonParser.parseString(
                "{\"cards\":[{\"id\":\"chorus\",\"slot\":4,\"v\":{\"rate\":2.5}},{\"id\":\"echo\",\"slot\":1}],\"nextSlot\":2}")
                .getAsJsonObject());
        check(future.size() == 2 && future.toJson().toString().contains("\"rate\":2.5"),
                "JSON: a card from a newer build is kept, values and all");
        AudioFxCard added = future.add(AudioFxTypes.ECHO);
        check(added.slot == 5, "slots never collide with a loaded card (" + added.slot + ")");
        check(AudioFxStack.fromJson(null).isEmpty()
                        && AudioFxStack.fromJson(com.google.gson.JsonParser.parseString("{\"cards\":7}").getAsJsonObject()).isEmpty(),
                "JSON: missing or broken stack loads empty, never throws");
        AudioFxStack mv = s.copy();
        mv.move(0, 1);
        check(mv.get(0).id.equals(AudioFxTypes.REVERB) && s.get(0).id.equals(AudioFxTypes.ECHO),
                "move reorders the copy, the original untouched (deep copy)");
        mv.remove(0);
        check(mv.size() == 1 && s.size() == 2, "remove takes one card");
        AudioFxStack restored = new AudioFxStack();
        restored.copyFrom(s);
        check(restored.equals(s), "copyFrom restores in place (undo)");

        // Copies travel with the clip, deep.
        AudioClip ac = new AudioClip((android.net.Uri) null, 6000);
        ac.getOrCreateAudioFx().add(AudioFxTypes.ECHO);
        AudioClip acCopy = new AudioClip(ac);
        check(acCopy.getAudioFx() != null && acCopy.getAudioFx() != ac.getAudioFx()
                        && acCopy.getAudioFx().equals(ac.getAudioFx()),
                "audio clip split/duplicate: cards copied, not shared");
        Clip vc = new Clip((android.net.Uri) null, 10_000L);
        vc.getOrCreateAudioFx().add(AudioFxTypes.REVERB);
        Clip vcCopy = new Clip(vc, "copy-id");
        check(vcCopy.getAudioFx() != null && vcCopy.getAudioFx() != vc.getAudioFx()
                        && vcCopy.getAudioFx().equals(vc.getAudioFx()),
                "video clip split/duplicate: cards copied, not shared");
        check(new Clip((android.net.Uri) null, 1000L).getAudioFx() == null
                        && new AudioClip((android.net.Uri) null, 1000).getAudioFx() == null,
                "a new clip has no cards (old projects unchanged)");

        // ── 7. The card chain: order, bypass, live edits ─────────────────────────────
        short[] src = noise(SR, 11, 0.5);
        AudioFxStack er = new AudioFxStack();
        er.add(AudioFxTypes.ECHO);
        er.setParam(0, "mix", 0.6f);
        er.add(AudioFxTypes.REVERB);
        er.setParam(1, "mix", 0.4f);
        short[] chainOut = drive(new AudioFxCardChain(er), src, 1, SR);
        short[] manual = drive(reverb(0.5f, 0.5f, 0.4f),
                drive(echo(300f, 0.35f, 0.6f), src, 1, SR), 1, SR);
        check(Arrays.equals(chainOut, manual), "chain = echo then reverb, in card order");
        AudioFxStack re = er.copy();
        re.move(0, 1);
        check(!Arrays.equals(drive(new AudioFxCardChain(re), src, 1, SR), chainOut),
                "reordering the cards changes the sound");
        AudioFxStack off = er.copy();
        off.setEnabled(0, false);
        off.setEnabled(1, false);
        check(Arrays.equals(drive(new AudioFxCardChain(off), src, 1, SR), src),
                "switched-off cards are a bit-exact bypass");
        AudioFxStack half = er.copy();
        half.setEnabled(0, false);
        check(Arrays.equals(drive(new AudioFxCardChain(half), src, 1, SR),
                        drive(reverb(0.5f, 0.5f, 0.4f), src, 1, SR)),
                "one card off: the other still runs, alone");
        check(Arrays.equals(drive(new AudioFxCardChain(new AudioFxStack()), src, 2, SR), src),
                "empty card chain copies sound through bit-exact");

        // Live: a chain mounted with no cards hears a card added later (the preview case).
        AudioFxCardChain live = new AudioFxCardChain(null);
        live.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
        live.flush();
        short[] firstHalf = feed(live, impulse(SR / 2, 10, (short) 16384), 1, false);
        check(maxAbs(Arrays.copyOfRange(firstHalf, 20, firstHalf.length)) == 0,
                "live: no card, no echo");
        AudioFxStack add = new AudioFxStack();
        add.add(AudioFxTypes.ECHO).set("delayMs", 100f);
        add.setParam(0, "mix", 1f);
        live.setStack(add);
        short[] second = feed(live, impulse(SR / 2, 10, (short) 16384), 1, true);
        check(Math.abs(second[10 + D] - 16384 * 1) <= 1,
                "live: a card added mid-play is heard at the next buffer");

        // ── 8. Factory wiring: no cards = today's chain; cards before volume ─────────
        AudioClip plain = new AudioClip((android.net.Uri) null, 6000);
        List<AudioProcessor> cPlain = AudioFxChainFactory.buildLaneChain(plain, SR, SR, false);
        check(!hasClass(cPlain, AudioFxCardChain.class), "export lane: no cards, no card chain");
        AudioClip offOnly = new AudioClip((android.net.Uri) null, 6000);
        offOnly.getOrCreateAudioFx().add(AudioFxTypes.ECHO).enabled = false;
        check(!hasClass(AudioFxChainFactory.buildLaneChain(offOnly, SR, SR, false), AudioFxCardChain.class),
                "export lane: only switched-off cards, still no card chain");
        AudioClip withFx = new AudioClip((android.net.Uri) null, 6000);
        withFx.getOrCreateAudioFx().add(AudioFxTypes.REVERB);
        List<AudioProcessor> cFx = AudioFxChainFactory.buildLaneChain(withFx, 44100, SR, false, true);
        int iCards = indexOf(cFx, AudioFxCardChain.class);
        int iVol = indexOf(cFx, com.fadcam.ui.faditor.export.VolumeAudioProcessor.class);
        int iRs = indexOf(cFx, com.fadcam.ui.faditor.export.ResamplingAudioProcessor.class);
        check(iCards >= 0 && iRs < iCards && iCards < iVol,
                "export lane: resample, then cards, then volume (" + iRs + "," + iCards + "," + iVol + ")");
        List<AudioProcessor> pPlain = AudioFxChainFactory.buildPreviewLaneChain(plain, SR, SR, false, false);
        check(hasClass(pPlain, AudioFxCardChain.class),
                "preview lane: card chain mounted even with no cards (a later card is heard)");
        plain.getOrCreateAudioFx().add(AudioFxTypes.ECHO);
        AudioFxChainFactory.refreshLaneChain(pPlain, plain);
        AudioFxCardChain pc = (AudioFxCardChain) pPlain.get(indexOf(pPlain, AudioFxCardChain.class));
        check(pc.stack().size() == 1, "refreshLaneChain hands the preview the new cards");
        List<AudioProcessor> spine = new ArrayList<>();
        AudioFxChainFactory.addCardsTo(spine, vc);
        check(spine.size() == 1 && spine.get(0) instanceof AudioFxCardChain,
                "spine/PiP: addCardsTo adds the video clip's cards");
        List<AudioProcessor> none = new ArrayList<>();
        AudioFxChainFactory.addCardsTo(none, new Clip((android.net.Uri) null, 1000L));
        check(none.isEmpty(), "spine/PiP: a video clip with no cards adds nothing");
        vc.setMuted(true);
        List<AudioProcessor> muted = new ArrayList<>();
        AudioFxChainFactory.addCardsTo(muted, vc);
        check(muted.isEmpty(), "a muted clip gets no cards");

        // ── 9. E5: every exported piece of a clip gets the same sound (ClipPieceSound) ──────
        // The piece under a transition had only VolumeAudioProcessor.forPiece: its echo cards and
        // voice chain dropped out for the length of the blend. Control first: that old chain.
        Clip pc9 = new Clip((android.net.Uri) null, 10_000L);
        pc9.getOrCreateAudioFx().add(AudioFxTypes.ECHO);
        pc9.addOrUpdateVolumeKeyframe(0, 1f);
        pc9.addOrUpdateVolumeKeyframe(10_000, 0f);
        pc9.setVoiceFxEnabled(true);
        List<AudioProcessor> oldPiece = new ArrayList<>();
        oldPiece.add(com.fadcam.ui.faditor.export.VolumeAudioProcessor.forPiece(pc9, 8_000L));
        check(!hasClass(oldPiece, AudioFxCardChain.class)
                        && !hasClass(oldPiece, com.fadcam.ui.faditor.audio.fx.FxChain.class),
                "control: the old transition piece had no cards and no voice chain");
        List<AudioProcessor> piece = new ArrayList<>();
        com.fadcam.ui.faditor.export.ClipPieceSound.addTo(piece, pc9, 8_000L, false, SR);
        int pCards = indexOf(piece, AudioFxCardChain.class);
        int pVol = indexOf(piece, com.fadcam.ui.faditor.export.VolumeAudioProcessor.class);
        int pVoice = indexOf(piece, com.fadcam.ui.faditor.audio.fx.FxChain.class);
        // 12-10 order ruling: voice clean-up, then cards, then volume curve and fades.
        check(pVoice >= 0 && pCards > pVoice && pVol > pCards,
                "piece: voice chain, then cards, then volume curve (" + pVoice + "," + pCards + "," + pVol + ")");
        // The curve is read from where the piece starts: 8 s into a 10 s fade-out = 20%.
        com.fadcam.ui.faditor.export.VolumeAudioProcessor pv =
                (com.fadcam.ui.faditor.export.VolumeAudioProcessor) piece.get(pVol);
        short[] k9 = new short[SR / 10];
        Arrays.fill(k9, (short) 10000);
        short[] pOut = drive(pv, k9, 1, SR);
        check(Math.abs(pOut[0] - 2000) < 150, "piece volume read from 8 s on the clip's clock (" + pOut[0] + ")");
        Clip bare9 = new Clip((android.net.Uri) null, 10_000L);
        List<AudioProcessor> bare = new ArrayList<>();
        com.fadcam.ui.faditor.export.ClipPieceSound.addTo(bare, bare9, 0L, false, SR);
        check(bare.isEmpty(), "piece: a plain full-volume clip adds nothing (sound unchanged)");

        System.out.println(fails == 0 ? ("ALL GREEN (" + total + "/" + total + ")")
                : (fails + " FAILED of " + total));
        if (fails != 0) System.exit(1);
    }
}
