import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.audio.bus.AudioBusPlan;
import com.fadcam.ui.faditor.audio.bus.AudioGroup;
import com.fadcam.ui.faditor.audio.bus.AudioGroupChain;
import com.fadcam.ui.faditor.audio.bus.AudioGroups;
import com.fadcam.ui.faditor.audio.fx.AudioFxCardChain;
import com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.audio.fx.EchoProcessor;
import com.fadcam.ui.faditor.audio.fx.FxChain;
import com.fadcam.ui.faditor.export.StemPlan;
import com.fadcam.ui.faditor.export.VolumeAudioProcessor;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonObject;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * W1-P020 sound GROUPS (buses) and the 12-10 per-clip order ruling (voice clean-up, then the
 * effect cards, then volume and fades, on every path).
 *
 * <ol>
 *   <li>Routing model and its JSON, through the REAL ProjectStorage (absent when empty).</li>
 *   <li>No groups: the export plan is the plan from before groups (every gain 1, nothing left
 *       out, no sub-mix, no composition chain).</li>
 *   <li>Group sub-mix math on synthetic 16-bit PCM: two lanes summed, then the group's REAL
 *       chain once; it is not the same sound as the chain per lane.</li>
 *   <li>StemPlan with groups.</li>
 *   <li>Chain order on every path (the lane chain and preview lane chain run for real; the
 *       export spine, master, loop, transition and PiP paths and the preview sinks are checked
 *       in the source, region by region).</li>
 * </ol>
 */
public class AudioBusesTest {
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

    /** Through configure / queueInput (irregular chunks) / queueEndOfStream, like export. */
    static short[] drive(AudioProcessor p, short[] in) throws Exception {
        p.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
        p.flush();
        List<Short> out = new ArrayList<>();
        int ci = 0;
        for (int off = 0; off < in.length; ) {
            int len = Math.min(CHUNKS[ci++ % CHUNKS.length], in.length - off);
            p.queueInput(buf(Arrays.copyOfRange(in, off, off + len)));
            ByteBuffer o = p.getOutput().order(ByteOrder.nativeOrder());
            while (o.remaining() > 1) out.add(o.getShort());
            off += len;
        }
        p.queueEndOfStream();
        ByteBuffer o = p.getOutput().order(ByteOrder.nativeOrder());
        while (o.remaining() > 1) out.add(o.getShort());
        short[] r = new short[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    static short[] driveAll(List<AudioProcessor> chain, short[] in) throws Exception {
        short[] s = in;
        for (AudioProcessor p : chain) s = drive(p, s);
        return s;
    }

    /** What Media3's 16-bit mixer does with two inputs: add, clamp. */
    static short[] mix(short[] a, short[] b) {
        short[] m = new short[Math.max(a.length, b.length)];
        for (int i = 0; i < m.length; i++) {
            int v = (i < a.length ? a[i] : 0) + (i < b.length ? b[i] : 0);
            m[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v));
        }
        return m;
    }

    static short[] tone(int n, double hz, double amp, double phase) {
        short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = (short) Math.round(Math.sin(2 * Math.PI * hz * i / SR + phase) * amp * 32767);
        return s;
    }

    static int maxDiff(short[] a, short[] b) {
        int m = Math.abs(a.length - b.length) * 100000;
        for (int i = 0; i < Math.min(a.length, b.length); i++) m = Math.max(m, Math.abs(a[i] - b[i]));
        return m;
    }

    static int indexOf(List<AudioProcessor> chain, Class<?> k) {
        for (int i = 0; i < chain.size(); i++) if (k.isInstance(chain.get(i))) return i;
        return -1;
    }

    static String read(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    /** The body of the first method whose declaration matches {@code decl}, to the next "\n    }". */
    static String region(String src, String decl) {
        int i = src.indexOf(decl);
        if (i < 0) return "";
        int end = src.indexOf("\n    }", i);
        return end < 0 ? src.substring(i) : src.substring(i, end);
    }

    static boolean before(String s, String a, String b) {
        int ia = s.indexOf(a), ib = s.indexOf(b);
        return ia >= 0 && ib >= 0 && ia < ib;
    }

    public static void main(String[] args) throws Exception {
        final String SRC = "app/src/main/java/com/fadcam/ui/faditor/";

        // ── 1. Routing model ────────────────────────────────────────────────────────────
        AudioGroups gs = new AudioGroups();
        check(gs.isEmpty() && gs.gainFor("audio") == 1f && gs.groupOf(AudioGroups.FILM) == null,
                "no groups: nothing routed, gain 1");
        AudioGroup fx = gs.add("Room");
        AudioGroup quiet = gs.add("Quiet");
        check(!fx.id.equals(quiet.id), "each group gets its own id");
        check(gs.route("l2", fx.id) && gs.route(AudioGroups.FILM, quiet.id), "route a lane and the film");
        check(!gs.route("l2", fx.id), "routing again to the same group changes nothing");
        check(!gs.route("l3", "nope") && gs.groupOf("l3") == null, "a route to a missing group is no route");
        check(AudioGroups.laneSource(null).equals("audio") && AudioGroups.laneSource("l9").equals("l9"),
                "lane source = layer id, 'audio' for the default lane");
        quiet.setVolume(0.5f);
        check(gs.gainFor(AudioGroups.FILM) == 0.5f && gs.gainFor("l7") == 1f, "gainFor: group volume, 1 elsewhere");
        quiet.setVolume(5f);
        check(quiet.getVolume() == 2f, "volume clamps to 2");
        quiet.setVolume(-1f);
        check(quiet.getVolume() == 0f, "volume clamps to 0");
        quiet.setVolume(0.5f);
        quiet.setMuted(true);
        check(gs.gainFor(AudioGroups.FILM) == 0f, "a muted group's gain is 0");
        quiet.setMuted(false);
        check(gs.members(fx.id).equals(Collections.singletonList("l2")), "members of a group");
        fx.getAudioFx().add(AudioFxTypes.ECHO);
        check(fx.needsSubmix() && !quiet.needsSubmix(), "a group needs a sub-mix only with a switched-on card");

        // JSON round trip
        JsonObject j = gs.toJson();
        AudioGroups back = AudioGroups.fromJson(j);
        check(back.equals(gs), "AudioGroups JSON round trip is equal");
        check(back.toJson().toString().equals(j.toString()), "AudioGroups JSON round trip is byte-identical");
        AudioGroups snap = gs.copy();
        gs.remove(fx.id);
        check(gs.groupOf("l2") == null && gs.get(fx.id) == null, "removing a group un-routes its members");
        gs.copyFrom(snap);
        check(gs.equals(snap) && gs.groupOf("l2") != null, "undo snapshot (copy/copyFrom) restores groups and routes");
        AudioGroup again = gs.add("New");
        check(!again.id.equals(fx.id) && !again.id.equals(quiet.id), "ids are never reused");
        gs.remove(again.id);
        check(AudioGroups.fromJson(null).isEmpty(), "missing JSON loads as no groups");
        JsonObject broken = new JsonObject();
        broken.addProperty("groups", "not an array");
        check(AudioGroups.fromJson(broken).isEmpty(), "a broken entry never breaks the load");

        // The REAL ProjectStorage pair (also the undo-snapshot serializer).
        final File root = new File(System.getProperty("java.io.tmpdir"), "audiobuses-test");
        root.mkdirs();
        ProjectStorage ps = new ProjectStorage(new android.content.Context() {
            @Override public File getFilesDir() { return root; }
        });
        FaditorProject p = new FaditorProject("Buses");
        AudioClip lane = new AudioClip(android.net.Uri.parse("file:///sdcard/Music/a.mp3"), 60_000L);
        lane.setLayerId("l2");
        p.getTimeline().addAudioClip(lane, false);
        String plain = ps.toJson(p);
        check(!plain.contains("audioGroups"), "no groups: the project file has no audioGroups entry");
        p.getTimeline().getAudioGroups().copyFrom(snap);
        String withG = ps.toJson(p);
        check(withG.contains("\"audioGroups\""), "groups are written to the project file");
        FaditorProject q = ps.fromJson(withG);
        check(q != null && q.getTimeline().getAudioGroups().equals(snap), "groups and routes survive save -> load");
        check(q != null && ps.toJson(q).replaceAll("\"lastModified\"\\s*:\\s*-?\\d+", "")
                        .equals(withG.replaceAll("\"lastModified\"\\s*:\\s*-?\\d+", "")),
                "save -> load -> save is byte-identical with groups");

        // ── 2. No groups = the plan from before groups ────────────────────────────────────
        AudioBusPlan none = AudioBusPlan.of(new AudioGroups(), null);
        check(none.isInert() && none.sourceGain("audio") == 1f && none.sourceGain(AudioGroups.FILM) == 1f
                        && none.includes("l2") && none.includes(AudioGroups.FILM)
                        && none.submixGroups().isEmpty() && none.sumGroup() == null,
                "no groups: every source included at gain 1, no sub-mix, no sum chain");
        AudioBusPlan nullPlan = AudioBusPlan.of(null, null);
        check(nullPlan.isInert() && nullPlan.sourceGain("x") == 1f, "null groups = no groups");
        AudioGroups empty = new AudioGroups();
        empty.add("Unused").getAudioFx().add(AudioFxTypes.REVERB);
        check(AudioBusPlan.of(empty, null).submixGroups().isEmpty() && AudioBusPlan.of(empty, null).isInert(),
                "a group nothing is routed to changes nothing (no sub-mix pass)");
        AudioBusPlan laneStem = AudioBusPlan.of(new AudioGroups(), "l2");
        check(laneStem.includes("l2") && !laneStem.includes("l3") && !laneStem.includes(AudioGroups.FILM),
                "no groups: a lane stem keeps only its lane, as before");
        String em = read(SRC + "export/ExportManager.java");
        String addBus = region(em, "private static void addBusGain(");
        check(addBus.contains("if (gain == 1f) return;"), "group gain 1 adds no processor (export chain unchanged)");
        String comp = region(em, "private Composition buildAudioOnlyComposition(@NonNull FaditorProject project,\r\n");
        if (comp.isEmpty()) comp = region(em, "private Composition buildAudioOnlyComposition(@NonNull FaditorProject project,\n");
        check(comp.contains("if (sumGroup != null)") && comp.contains("cb.setEffects("),
                "composition-level chain only for a group's own pass");

        // ── 3. Group sub-mix math on synthetic PCM ───────────────────────────────────────
        int n = SR / 2;
        short[] laneA = tone(n, 220, 0.55, 0);
        short[] laneB = tone(n, 330, 0.5, 1.0);
        short[] sum = mix(laneA, laneB);

        AudioGroup gain = new AudioGroup("g", "Half");
        gain.setVolume(0.5f);
        short[] once = driveAll(AudioGroupChain.build(gain), sum);
        boolean halfOnce = once.length == sum.length;
        for (int i = 0; halfOnce && i < sum.length; i++) halfOnce = Math.abs(once[i] - Math.round(sum[i] * 0.5f)) <= 1;
        check(halfOnce, "gain group: the summed lanes at x0.5, once (not x0.25)");
        check(AudioGroupChain.build(new AudioGroup("u", "Unity")).isEmpty(), "unity group with no card: empty chain");

        AudioGroup echoG = new AudioGroup("e", "Echo");
        echoG.getAudioFx().add(AudioFxTypes.ECHO);
        echoG.getAudioFx().setParam(0, "delayMs", 50f);
        echoG.getAudioFx().setParam(0, "feedback", 0.5f);
        echoG.getAudioFx().setParam(0, "mix", 0.8f);
        echoG.setVolume(0.7f);
        List<AudioProcessor> chain = AudioGroupChain.build(echoG);
        check(chain.size() == 2 && chain.get(0) instanceof AudioFxCardChain
                        && chain.get(1) instanceof VolumeAudioProcessor,
                "group chain = its cards, then its volume");
        short[] groupOut = driveAll(chain, sum);
        // Reference, built by hand: the same echo on the SUM, then x0.7.
        EchoProcessor ref = new EchoProcessor();
        ref.setParams(50f, 0.5f, 0.8f);
        short[] refEcho = drive(ref, sum);
        short[] refOut = new short[refEcho.length];
        for (int i = 0; i < refEcho.length; i++) {
            refOut[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(refEcho[i] * 0.7f)));
        }
        check(maxDiff(groupOut, refOut) <= 1, "group chain on the sum = echo(sum) x0.7 (diff " + maxDiff(groupOut, refOut) + ")");
        // The same chain per lane, then mixed, is a DIFFERENT sound: the echo bends each loud lane
        // through its own soft limit. This is why the group runs on the sum.
        short[] perLane = mix(driveAll(AudioGroupChain.build(echoG), laneA),
                driveAll(AudioGroupChain.build(echoG), laneB));
        check(maxDiff(perLane, groupOut) > 50, "per-lane copies of the chain differ from one chain on the sum (diff "
                + maxDiff(perLane, groupOut) + ")");

        // The plan: who goes where.
        AudioGroups rg = new AudioGroups();
        AudioGroup room = rg.add("Room");
        room.getAudioFx().add(AudioFxTypes.REVERB);
        AudioGroup fader = rg.add("Fader");
        fader.setVolume(0.25f);
        rg.route("l1", room.id);
        rg.route("l2", room.id);
        rg.route("l3", fader.id);
        rg.route(AudioGroups.FILM, room.id);
        AudioBusPlan mixPlan = AudioBusPlan.of(rg, null);
        check(mixPlan.submixGroups().size() == 1 && mixPlan.submixGroups().get(0) == room,
                "normal mix: the group with a card is pre-mixed, the gain-only group is not");
        check(mixPlan.sourceGain("l1") == 0f && !mixPlan.includes("l1") && !mixPlan.includes(AudioGroups.FILM),
                "normal mix: members of a pre-mixed group are left out (heard in its sub-mix)");
        check(mixPlan.sourceGain("l3") == 0.25f && mixPlan.includes("l3"),
                "normal mix: a gain-only group's member gets the group gain");
        check(mixPlan.sourceGain("l4") == 1f && mixPlan.includes("l4"), "normal mix: an ungrouped lane is untouched");
        check(mixPlan.sumGroup() == null, "normal mix: no chain on the whole mix");
        check(mixPlan.submixStemKeys().get(room.id).equals(StemPlan.groupKey(room.id)),
                "the sub-mix pass is the group's stem");
        AudioBusPlan pass = AudioBusPlan.of(rg, StemPlan.groupKey(room.id));
        check(pass.sumGroup() == room && pass.includes("l1") && pass.includes("l2")
                        && pass.includes(AudioGroups.FILM) && !pass.includes("l3") && !pass.includes("l4"),
                "group pass: its members only, its chain on the sum");
        check(pass.sourceGain("l1") == 1f, "group pass: members untouched (the group volume runs once, on the sum)");
        check(pass.submixGroups().isEmpty(), "a stem never nests a sub-mix pass");
        fader.setMuted(true);
        check(!AudioBusPlan.of(rg, null).includes("l3"), "muted group: its members are left out");
        fader.setMuted(false);
        check(!AudioBusPlan.of(rg, "l1").includes("l1"), "a grouped lane has no stem of its own");

        // ── 4. StemPlan with groups ──────────────────────────────────────────────────────
        List<StemPlan.Lane> lanes = Arrays.asList(
                new StemPlan.Lane("l1", "Voice", true), new StemPlan.Lane("l2", "Music", true),
                new StemPlan.Lane("l3", "Fx", true), new StemPlan.Lane("l4", "Off", false));
        List<StemPlan.Group> sg = Arrays.asList(new StemPlan.Group("g1", "Band", false),
                new StemPlan.Group("g2", "Muted", true), new StemPlan.Group("g3", "Empty", false));
        Map<String, String> routes = new HashMap<>();
        routes.put("l1", "g1");
        routes.put("l2", "g1");
        routes.put("l4", "g3");   // only an unheard lane
        List<String> keys = new ArrayList<>();
        for (StemPlan.Stem s : StemPlan.create("T", true, lanes, "Film", sg, routes)) keys.add(s.key);
        check(keys.equals(Arrays.asList(StemPlan.FILM, "l3", StemPlan.groupKey("g1"))),
                "stems: film, ungrouped lanes, then one stem per heard group, got " + keys);
        routes.put(StemPlan.FILM, "g1");
        List<String> k2 = new ArrayList<>();
        for (StemPlan.Stem s : StemPlan.create("T", true, lanes, "Film", sg, routes)) k2.add(s.key);
        check(k2.equals(Arrays.asList("l3", StemPlan.groupKey("g1"))), "a grouped film has no film stem, got " + k2);
        routes.put("l3", "g2");
        List<String> k3 = new ArrayList<>();
        for (StemPlan.Stem s : StemPlan.create("T", true, lanes, "Film", sg, routes)) k3.add(s.key);
        check(!k3.contains(StemPlan.groupKey("g2")) && !k3.contains("l3"), "a muted group's stem is left out");
        List<StemPlan.Stem> named = StemPlan.create("T", false, lanes, "Film", sg, routes);
        check(named.get(named.size() - 1).fileName.equals("T - Band"), "a group stem is named after the group");
        List<String> k4 = new ArrayList<>();
        for (StemPlan.Stem s : StemPlan.create("T", true, lanes, "Film", null, null)) k4.add(s.key);
        List<String> k5 = new ArrayList<>();
        for (StemPlan.Stem s : StemPlan.create("T", true, lanes, "Film")) k5.add(s.key);
        check(k4.equals(k5), "no groups: the same stems as before");
        check(StemPlan.takesLane(StemPlan.groupKey("g1"), "l1", "g1") && !StemPlan.takesLane("l1", "l1", "g1")
                        && StemPlan.takesLane("l3", "l3", null) && StemPlan.takesLane(null, "l1", "g1"),
                "takesLane, group-aware");
        check(StemPlan.takesFilm(StemPlan.groupKey("g1"), "g1") && !StemPlan.takesFilm(StemPlan.FILM, "g1")
                        && StemPlan.takesFilm(StemPlan.FILM, null),
                "takesFilm, group-aware");
        check(StemPlan.groupIdOf(StemPlan.groupKey("g7")).equals("g7") && StemPlan.groupIdOf("l1") == null,
                "group stem keys parse back");

        // ── 5. Chain order: voice clean-up, then cards, then volume, on every path ─────────
        AudioClip voiced = new AudioClip((android.net.Uri) null, 6000);
        voiced.setVoiceFxEnabled(true);
        voiced.getOrCreateAudioFx().add(AudioFxTypes.REVERB);
        List<AudioProcessor> lc = AudioFxChainFactory.buildLaneChain(voiced, SR, SR, false, true);
        int iV = indexOf(lc, FxChain.class), iC = indexOf(lc, AudioFxCardChain.class),
                iVol = indexOf(lc, VolumeAudioProcessor.class);
        check(iV >= 0 && iV < iC && iC < iVol, "export lane: voice, cards, volume (" + iV + "," + iC + "," + iVol + ")");
        List<AudioProcessor> pc = AudioFxChainFactory.buildPreviewLaneChain(voiced, SR, SR, false, true);
        iV = indexOf(pc, FxChain.class);
        iC = indexOf(pc, AudioFxCardChain.class);
        iVol = indexOf(pc, VolumeAudioProcessor.class);
        check(iV >= 0 && iV < iC && iC < iVol, "preview lane: voice, cards, volume (" + iV + "," + iC + "," + iVol + ")");
        // A clip with voice clean-up and NO cards: the gate now runs before volume.
        AudioClip voiceOnly = new AudioClip((android.net.Uri) null, 6000);
        voiceOnly.setVoiceFxEnabled(true);
        List<AudioProcessor> vo = AudioFxChainFactory.buildLaneChain(voiceOnly, SR, SR, false, true);
        check(indexOf(vo, FxChain.class) >= 0 && indexOf(vo, FxChain.class) < indexOf(vo, VolumeAudioProcessor.class),
                "export lane, voice and no cards: clean-up before volume and fades");

        // The factory's pre-volume step (reflection, so this file also runs against code without it).
        boolean preOk = false;
        try {
            Method m = AudioFxChainFactory.class.getMethod("addPreVolumeTo", List.class,
                    com.fadcam.ui.faditor.model.AudioParams.class, boolean.class, boolean.class, int.class);
            Clip vc = new Clip((android.net.Uri) null, 1000L);
            vc.setVoiceFxEnabled(true);
            vc.getOrCreateAudioFx().add(AudioFxTypes.ECHO);
            List<AudioProcessor> out = new ArrayList<>();
            m.invoke(null, out, vc, false, true, SR);
            preOk = out.size() == 2 && out.get(0) instanceof FxChain && out.get(1) instanceof AudioFxCardChain;
        } catch (NoSuchMethodException e) {
            preOk = false;
        }
        check(preOk, "spine/master/loop/transition/PiP step: voice, then cards (addPreVolumeTo)");
        boolean sinkOk = false;
        try {
            Method m = AudioFxChainFactory.class.getMethod("previewSinkChain", AudioProcessor.class,
                    AudioFxCardChain.class);
            FxChain v = FxChain.createVoiceChain(SR);
            AudioFxCardChain cards = new AudioFxCardChain(null);
            AudioProcessor[] arr = (AudioProcessor[]) m.invoke(null, v, cards);
            AudioProcessor[] noVoice = (AudioProcessor[]) m.invoke(null, null, cards);
            sinkOk = arr.length == 2 && arr[0] == v && arr[1] == cards && noVoice.length == 1;
        } catch (NoSuchMethodException e) {
            sinkOk = false;
        }
        check(sinkOk, "preview sinks: voice, then cards (previewSinkChain)");

        // Every export path, in the source: no voice chain after volume, the pre-volume step before it.
        check(!em.contains("AudioFxChainFactory.addTo("), "export: no path adds the voice chain on its own (after volume)");
        check(!em.contains("AudioFxChainFactory.addCardsTo("), "export: no path adds cards without the voice step");
        // The clip-piece helper every spine piece shares (E5), run for real: voice, cards, volume, group gain.
        Clip piece = new Clip((android.net.Uri) null, 10_000L);
        piece.setVoiceFxEnabled(true);
        piece.getOrCreateAudioFx().add(AudioFxTypes.ECHO);
        piece.setVolumeLevel(0.5f);
        List<AudioProcessor> pp = new ArrayList<>();
        com.fadcam.ui.faditor.export.ClipPieceSound.addTo(pp, piece, 0L, false, SR, 0.25f);
        check(pp.size() == 4 && pp.get(0) instanceof FxChain && pp.get(1) instanceof AudioFxCardChain
                        && pp.get(2) instanceof VolumeAudioProcessor && pp.get(3) instanceof VolumeAudioProcessor,
                "ClipPieceSound: voice, cards, volume, then the group gain (" + pp.size() + ")");
        List<AudioProcessor> pp1 = new ArrayList<>();
        com.fadcam.ui.faditor.export.ClipPieceSound.addTo(pp1, piece, 0L, false, SR);
        check(pp1.size() == 3, "ClipPieceSound without a group adds no gain step");
        String spine = region(em, "private EditedMediaItem buildClipItem(");
        check(spine.contains("ClipPieceSound.addTo(") && spine.contains("filmBusGain())"),
                "export spine: the shared piece helper, with the film's group gain");
        String master = region(em, "private EditedMediaItem masterAudioItem(");
        check(master.contains("ClipPieceSound.addTo(") && master.contains("filmBusGain())"),
                "export master items (audio-only file and stems): the shared piece helper + group gain");
        String loop = region(em, "private EditedMediaItem buildLoopExtensionItem(");
        check(before(loop, "AudioFxChainFactory.addPreVolumeTo(", "vp.setVolume(vol)"),
                "export loop repeats: voice + cards before volume");
        int ti = em.indexOf("Audio: mirror the outgoing clip's mute/volume.");
        String trans = ti < 0 ? "" : em.substring(ti, Math.min(em.length(), ti + 2500));
        check(trans.contains("ClipPieceSound.addTo(") && trans.contains("filmBusGain())"),
                "export transition tail: the shared piece helper + group gain");
        String pip = region(em, "private List<EditedMediaItemSequence> buildOverlayAudioSequences(");
        check(before(pip, "AudioFxChainFactory.addPreVolumeTo(", "processors.add(vp)"),
                "export PiP: voice + cards before volume");
        String mpe = read(SRC + "compositor/MasterPlaybackEngine.java");
        check(mpe.contains("AudioFxChainFactory.previewSinkChain("), "preview spine sink: voice, then cards");
        String acr = read(SRC + "compositor/AudioCardRenderersFactory.java");
        check(acr.contains("previewSinkChain(voice, cards") && acr.contains("isVoiceFxEnabled()"),   // AUD-1b: then the pan step
                "preview PiP sink: the clip's voice clean-up, then cards");

        // ── 6. Wiring: preview hears group volume/mute; export pre-mixes; registered ─────
        String lpc = read(SRC + "compositor/LayerPreviewController.java");
        check(region(lpc, "public static float effectivePreviewVolume(").contains("getAudioGroups().gainFor("),
                "preview lanes: group volume and mute");
        check(region(lpc, "public static float effectiveMasterVolume(@NonNull Timeline timeline,\r\n").contains("gainFor(")
                        || region(lpc, "public static float effectiveMasterVolume(@NonNull Timeline timeline,\n").contains("gainFor("),
                "preview film: group volume and mute");
        check(em.contains("needsGroupSubmixes(project, null)") && em.contains("renderGroupSubmixes(project, () -> exportAudioOnly("),
                "export and audio-only export render group sub-mixes first");
        check(em.contains("buildAudioOnlyComposition(project, StemPlan.groupKey(group.id), fileLenMs)"),
                "the sub-mix pass is the group's stem composition");
        check(AudioBusPlan.stemGroups(rg).size() == 2 && rg.routes().get("l1").equals(room.id),
                "stems planning gets the groups and routes");
        check(read(SRC + "FaditorEditorActivity.java").contains("StemLanes.plan(") && read(SRC + "export/StemLanes.java").contains("AudioBusPlan.stemGroups(tl.getAudioGroups())"),
                "stem jobs are planned with the project's groups");
        String all = read("tools/jvm-harness/run-studio-all.sh");
        Matcher mm = Pattern.compile("STUDIO_SUITES=\"[^\"]*\"").matcher(all);
        check(mm.find() && mm.group().matches("(?s).*\\baudiobuses\\b.*"), "registered in the first STUDIO_SUITES list");

        System.out.println(fails == 0 ? ("ALL GREEN (" + total + "/" + total + ")")
                : (fails + " FAILED of " + total));
        if (fails != 0) System.exit(1);
    }
}
