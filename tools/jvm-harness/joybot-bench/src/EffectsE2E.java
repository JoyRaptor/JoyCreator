import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.actions.EarsDoor;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.ToolRouter;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.ai.joybot.his.UndoWords;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.BookmarkStore;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.tools.sound.KeyClockDoor;
import com.google.gson.JsonObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * R-ST1 and R-ST2: Joybot's hands on the Studio's effect cards and sound tools, by the door the chat uses. After every one: the
 * film really is as asked, his Undo says what it takes back, and one press puts everything as it was.
 * Run:  bash tools/jvm-harness/run-joybot-bench.sh --effects
 */
public final class EffectsE2E {
    static void check(String what, boolean ok, String detail) { TroubleE2E.check(what, ok, detail); }
    static Timeline tl(String pid) { return TroubleE2E.st.load(pid).getTimeline(); }
    static AudioClip sound(String pid, String id) {
        for (AudioClip a : tl(pid).getAudioClips()) if (a.getId().equals(id)) return a;
        return null;
    }
    static Clip clip(String pid, String id) {
        for (Clip c : tl(pid).getClips()) if (c.getId().equals(id)) return c;
        return null;
    }
    static TextOverlayItem words(String pid, String id) {
        for (TextOverlayItem t : tl(pid).getTextOverlays()) if (t.getId().equals(id)) return t;
        return null;
    }

    interface Change { void on(FaditorProject p) throws Exception; }

    /** The person's own hands on the film. */
    static void person(String pid, Change c) throws Exception {
        FaditorProject p = TroubleE2E.st.load(pid);
        c.on(p);
        if (!TroubleE2E.st.save(p)) throw new IllegalStateException("not saved");
    }

    static TroubleE2E.Told ask(String pid, String words, String tool, String args) throws Exception {
        return TroubleE2E.run(pid, words, TroubleE2E.call(tool, args), TroubleE2E.text("There you go."), TroubleE2E.text("There you go."));
    }

    /** His Undo when the person has worked on since: it takes back his change alone. */
    static boolean hisUndo(String pid) { return HuntE2E.undo(pid); }

    static String diff(TroubleE2E.Told t) {
        String a = t.before, b = TroubleE2E.json(t.pid);
        int i = 0;
        while (i < Math.min(a.length(), b.length()) && a.charAt(i) == b.charAt(i)) i++;
        return " was " + a.substring(Math.max(0, i - 80), Math.min(a.length(), i + 120)) + " is " + b.substring(Math.max(0, i - 80), Math.min(b.length(), i + 120));
    }

    /** What the tool itself answered. */
    static String answer(TroubleE2E.Told t) { return String.valueOf(t.service.seen.get(t.service.seen.size() - 1).body); }

    static String undoWords(String pid) {
        List<HisLog.Entry> all = HisLog.read(TroubleE2E.ctx, pid);
        return all.isEmpty() ? "" : UndoWords.full(all.get(all.size() - 1).parts);
    }

    /** It is as asked, his Undo has this name, and one press puts everything back. */
    static void did(String what, TroubleE2E.Told t, boolean asAsked, String undo) throws Exception {
        check(what, asAsked, answer(t).substring(Math.max(0, answer(t).length() - 500)));
        check(what + ": " + undo, undoWords(t.pid).equals(undo), undoWords(t.pid));
        check(what + ": one Undo takes it back", t.undone(), "steps " + AIChatState.stepCount(t.pid));
    }

    static void refused(String what, TroubleE2E.Told t, String... says) {
        String a = answer(t);
        boolean all = true;
        for (String s : says) all &= a.contains(s);
        check(what + ": nothing changes", !t.changed() && AIChatState.stepCount(t.pid) == 0, "");
        check(what + ": he is told why", all, a.substring(Math.max(0, a.length() - 700)));
    }

    // ── R-ST1 ──
    static void pictures() throws Exception {
        String p = TroubleE2E.project();
        TroubleE2E.Told t = ask(p, "blur the beach clip", "add_effect", "{\"item\":\"c-beach\",\"effect\":\"blur\",\"numbers\":\"radius=20\"}");
        FxStack s = clip(p, "c-beach").getFx();
        did("a blur on a clip", t, s != null && s.size() == 1 && s.cards().get(0).effectId.equals("gaussian_blur")
                && s.cards().get(0).getScalar(s.cards().get(0).def().param("radius")) == 20f, "Undo Joybot's gaussian blur effect" + on(p, "c-beach"));

        p = two();
        t = ask(p, "skip the vignette", "change_effect", "{\"item\":\"c-beach\",\"effect\":\"vignette\",\"on\":false}");
        s = clip(p, "c-beach").getFx();
        did("skip a card", t, s.size() == 2 && !s.cards().get(1).enabled && s.cards().get(0).enabled, "Undo Joybot's vignette change" + on(p, "c-beach"));
        p = two();
        t = ask(p, "vignette first", "change_effect", "{\"item\":\"c-beach\",\"effect\":\"2\",\"place\":1}");
        s = clip(p, "c-beach").getFx();
        did("another order", t, s.cards().get(0).effectId.equals("vignette") && s.cards().get(1).effectId.equals("pixelate"), "Undo Joybot's vignette change" + on(p, "c-beach"));
        p = two();
        t = ask(p, "vignette at half strength, screen", "change_effect", "{\"item\":\"c-beach\",\"effect\":\"vignette\",\"strength\":0.5,\"blend\":\"SCREEN\"}");
        s = clip(p, "c-beach").getFx();
        did("strength and blend", t, s.cards().get(1).opacity == 0.5f && s.cards().get(1).blendMode.equals("SCREEN"), "Undo Joybot's vignette change" + on(p, "c-beach"));
        p = two();
        t = ask(p, "take the pixelate off", "remove_effect", "{\"item\":\"c-beach\",\"effect\":\"pixelate\"}");
        s = clip(p, "c-beach").getFx();
        did("take one off", t, s.size() == 1 && s.cards().get(0).effectId.equals("vignette"), "Undo Joybot's removed pixelate" + from(p, "c-beach"));
        p = two();
        t = ask(p, "take all effects off", "remove_effect", "{\"item\":\"c-beach\",\"effect\":\"all\"}");
        s = clip(p, "c-beach").getFx();
        did("take them all off", t, s == null || s.isEmpty(), "Undo Joybot's removed effects" + from(p, "c-beach"));

        // keys: from sharp to blurred over two seconds
        p = TroubleE2E.project();
        t = TroubleE2E.run(p, "blur the beach slowly between 1 and 3 seconds", TroubleE2E.call("add_effect", "{\"item\":\"c-beach\",\"effect\":\"gaussian blur\"}"),
                TroubleE2E.call("change_effect", "{\"item\":\"c-beach\",\"effect\":\"gaussian blur\",\"numbers\":\"radius=0\",\"at\":1000}"),
                TroubleE2E.call("change_effect", "{\"item\":\"c-beach\",\"effect\":\"gaussian blur\",\"numbers\":\"radius=30\",\"at\":3000}"), TroubleE2E.text("Done."), TroubleE2E.text("Done."));
        s = clip(p, "c-beach").getFx();
        String track = s.cards().get(0).track(s.cards().get(0).def().param("radius"));
        check("keys: sharp at 1 s, blurred at 3 s, half way between", s.keys != null && s.keys.valueAt(track, 1000L, -1) == 0 && s.keys.valueAt(track, 3000L, -1) == 30
                && Math.abs(s.keys.valueAt(track, 2000L, -1) - 15) < 1, answer(t));
        check("keys: all of it one Undo", t.undone(), "steps " + AIChatState.stepCount(p) + diff(t));
        p = keyed();
        t = ask(p, "make the blur 10", "change_effect", "{\"item\":\"c-beach\",\"effect\":\"gaussian blur\",\"numbers\":\"radius=10\"}");
        refused("one value for a setting that moves", t, "moves with keys", "clearKeys");
        p = keyed();
        t = ask(p, "make the blur 10 all through", "change_effect", "{\"item\":\"c-beach\",\"effect\":\"gaussian blur\",\"numbers\":\"radius=10\",\"clearKeys\":true}");
        s = clip(p, "c-beach").getFx();
        did("keys taken away", t, (s.keys == null || !s.keys.hasProperty(track)) && s.cards().get(0).getScalar(s.cards().get(0).def().param("radius")) == 10f,
                "Undo Joybot's gaussian blur change" + on(p, "c-beach"));

        p = TroubleE2E.project();
        refused("a blur on a title", ask(p, "blur the title", "add_effect", "{\"item\":\"t-title\",\"effect\":\"gaussian blur\"}"), "can't go on", "adjustment layer");
        t = ask(p, "invert the title", "add_effect", "{\"item\":\"t-title\",\"effect\":\"invert\"}");
        did("an effect on a title", t, words(p, "t-title").getFx() != null && words(p, "t-title").getFx().size() == 1, "Undo Joybot's invert effect on “Title”");
        p = TroubleE2E.project();
        refused("a number that is too big", ask(p, "blur it", "add_effect", "{\"item\":\"c-beach\",\"effect\":\"blur\",\"numbers\":\"radius=99999\"}"), "doesn't fit");
        refused("a setting it hasn't got", ask(p, "blur it", "add_effect", "{\"item\":\"c-beach\",\"effect\":\"blur\",\"numbers\":\"wobble=3\"}"), "no setting", "radius");
        refused("an effect there isn't", ask(p, "sparkle it", "add_effect", "{\"item\":\"c-beach\",\"effect\":\"unicorns\"}"), "no effect called");
        refused("a card that isn't there", ask(p, "skip the glow", "change_effect", "{\"item\":\"c-beach\",\"effect\":\"glow\",\"on\":false}"), "no effects on");
        String full = TroubleE2E.project();
        person(full, x -> { for (int i = 0; i < 12; i++) x.getTimeline().getClip(0).getOrCreateFx().add("invert"); });
        refused("a thirteenth card", ask(full, "add a vignette", "add_effect", "{\"item\":\"c-beach\",\"effect\":\"vignette\"}"), "as many as it can have");
        p = two();
        t = ask(p, "which effects are on the beach?", "list_effects", "{\"item\":\"c-beach\"}");
        check("he reads the cards back", !t.changed() && answer(t).contains("1. Pixelate") && answer(t).contains("2. Vignette"), answer(t));
    }

    static void sounds() throws Exception {
        String p = TroubleE2E.project();
        TroubleE2E.Told t = ask(p, "put an echo on the music", "add_effect", "{\"item\":\"music\",\"effect\":\"echo\",\"numbers\":\"delay=400, mix=0.5\"}");
        AudioFxStack s = sound(p, "a-music").getAudioFx();
        did("an echo on a sound", t, s != null && s.size() == 1 && s.get(0).id.equals("echo") && s.get(0).get("delayMs") == 400 && s.get(0).get("mix") == 0.5f,
                "Undo Joybot's echo effect on “music.mp3”");
        p = TroubleE2E.project();
        t = ask(p, "more bass", "add_effect", "{\"item\":\"music\",\"effect\":\"equaliser\",\"numbers\":\"bass=6, highCutHz=9000\"}");
        s = sound(p, "a-music").getAudioFx();
        did("bass on the equaliser", t, s.get(0).get("g0") == 6 && s.get(0).get("f7") == 9000 && s.get(0).get("o7") == 1, "Undo Joybot's equaliser effect on “music.mp3”");
        p = TroubleE2E.project();
        t = ask(p, "a beep over the music", "add_effect", "{\"item\":\"music\",\"effect\":\"tone\",\"numbers\":\"wave=pink noise, level=0.2\"}");
        s = sound(p, "a-music").getAudioFx();
        did("a noise", t, s.get(0).id.equals("tone") && s.get(0).get("wave") == 5 && s.get(0).get("level") == 0.2f, "Undo Joybot's tone effect on “music.mp3”");
        p = TroubleE2E.project();
        t = ask(p, "reverb on the city clip", "add_effect", "{\"item\":\"c-city\",\"effect\":\"reverb\"}");
        s = clip(p, "c-city").getAudioFx();
        check("reverb on a film clip's sound", s != null && s.get(0).id.equals("reverb") && t.undone(), answer(t));
        // the city clip begins at 10 s: its sound's keys count from there
        p = TroubleE2E.project();
        t = TroubleE2E.run(p, "let the echo grow", TroubleE2E.call("add_effect", "{\"item\":\"c-city\",\"effect\":\"echo\"}"),
                TroubleE2E.call("change_effect", "{\"item\":\"c-city\",\"effect\":\"echo\",\"numbers\":\"mix=0\",\"at\":11000}"),
                TroubleE2E.call("change_effect", "{\"item\":\"c-city\",\"effect\":\"echo\",\"numbers\":\"mix=1\",\"at\":13000}"), TroubleE2E.text("Done."), TroubleE2E.text("Done."));
        long from = tl(p).getClipStartMs(1);
        s = clip(p, "c-city").getAudioFx();
        check("keys on a film clip's echo sit on that clip's own clock", s.get(0).keyTimes().equals(Arrays.asList(11000 - from, 13000 - from)) && s.get(0).getAt("mix", 13000 - from) == 1, s.get(0).keyTimes() + " from " + from);
        check("keys on a sound: one Undo", t.undone(), diff(t));
        // and by hand: the Effects tab sets a key at the playhead on the same clock, and goes back to it
        Timeline film = tl(p);
        long[] hand = KeyClockDoor.at(film, clip(p, "c-city"), 11000);
        check("by hand: a key set at 11 s on a clip that starts at " + from + " ms", hand[0] == 11000 - from && hand[1] == 11000, Arrays.toString(hand));
        hand = KeyClockDoor.at(film, sound(p, "a-music"), 21000);
        check("by hand: on a sound lane as before", hand[0] == 21000 - sound(p, "a-music").getOffsetMs() && hand[1] == 21000, Arrays.toString(hand));
        p = TroubleE2E.project();
        refused("a setting that can't move", TroubleE2E.run(p, "x", TroubleE2E.call("change_effect", "{\"item\":\"music\",\"effect\":\"echo\",\"numbers\":\"mix=1\",\"at\":1000}"),
                TroubleE2E.text("no"), TroubleE2E.text("no")), "no effects on");
        person(p, x -> x.getTimeline().getAudioClips().get(0).setLocked(true));
        refused("a locked sound", ask(p, "echo on the music", "add_effect", "{\"item\":\"music\",\"effect\":\"echo\"}"), "locked");
    }

    // ── R-ST2 ──
    static void clean() throws Exception {
        File made = new File(TroubleE2E.ctx.getFilesDir(), "clean.m4a");
        final String p = TroubleE2E.project();
        final int[] times = {0};
        final String[] asked = {""};
        hear(new Quiet() {
            @Override public File clean(String sound, String chain) throws Exception {
                times[0]++;
                asked[0] = sound + " " + chain;
                person(p, x -> x.getTimeline().getTextOverlays().get(0).setText("Written while he listened"));
                return made;
            }
        });
        TroubleE2E.Told t = ask(p, "fix the sound of the beach clip", "fix_audio", "{\"audioClipId\":\"c-beach\"}");
        check("clean-up of a film clip", made.getAbsolutePath().equals(clip(p, "c-beach").getCleanSoundFile()) && asked[0].endsWith("voice_all"), answer(t));
        check("clean-up: listened to once", times[0] == 1, times[0] + " times");
        check("clean-up: what the person wrote meanwhile is still there", TroubleE2E.json(p).contains("Written while he listened"), "");
        check("clean-up: its Undo has its name", undoWords(p).equals("Undo Joybot's sound clean-up" + of(p, "c-beach")), undoWords(p));
        check("clean-up: his Undo takes it off and leaves the person's words", hisUndo(p) && clip(p, "c-beach").getCleanSoundFile() == null
                && TroubleE2E.json(p).contains("Written while he listened"), "");
        hear(new Quiet() { @Override public File clean(String sound, String chain) { return new File(made.getParentFile(), chain); } });
        String q = TroubleE2E.project();
        t = ask(q, "the music is noisy", "fix_audio", "{\"audioClipId\":\"music\",\"what\":\"noise\"}");
        did("noise off a sound", t, sound(q, "a-music").isBakedSource() && sound(q, "a-music").getBakedFromFile().endsWith("voice_noise") && sound(q, "a-music").getBakeKind() != null,
                "Undo Joybot's noise clean-up of “music.mp3”");
        t = TroubleE2E.run(q, "clean it, then the echo too, then not", TroubleE2E.call("fix_audio", "{\"audioClipId\":\"music\",\"what\":\"noise\"}"),
                TroubleE2E.call("fix_audio", "{\"audioClipId\":\"music\",\"what\":\"echo\"}"), TroubleE2E.call("change_effect", "{\"item\":\"music\",\"effect\":\"clean-up\",\"on\":false}"),
                TroubleE2E.text("Done."), TroubleE2E.text("Done."));
        AudioClip m = sound(q, "a-music");
        check("a second clean-up is made from the original, and skipping keeps it", m.getSourceUri().toString().endsWith("music.mp3") && !m.isBakedSource()
                && String.valueOf(m.getParkedBakeFile()).endsWith("voice_echo"), m.getSourceUri() + " " + m.getParkedBakeFile());
        hear(new Quiet() { @Override public File clean(String sound, String chain) throws Exception { throw new java.io.FileNotFoundException("/data/x: open failed: ENOENT"); } });
        q = TroubleE2E.project();
        refused("a file that isn't there any more", ask(q, "fix the music", "fix_audio", "{\"audioClipId\":\"music\"}"), "isn't there any more");
        check("and no path is shown", !answer(ask(q, "fix the music", "fix_audio", "{\"audioClipId\":\"music\"}")).contains("ENOENT"), "");
    }

    static void quietParts() throws Exception {
        hear(new Quiet() {
            @Override public List<long[]> notQuiet(String sound, long from, long to) { return Arrays.asList(new long[]{0, 5000}, new long[]{8000, 20000}); }
        });
        String p = TroubleE2E.project();
        TroubleE2E.Told t = ask(p, "cut the silences out of the music", "remove_silence", "{\"clipId\":\"a-music\"}");
        List<AudioClip> left = tl(p).getAudioClips();
        did("quiet stretches of a sound", t, left.size() == 2 && left.get(0).getEndOnTimelineMs() == 5000 && left.get(1).getOffsetMs() == 5000 && left.get(1).getInPointMs() == 8000
                && left.get(1).getEndOnTimelineMs() == 17000, "Undo Joybot's cut");
        check("quiet stretches: in a film the layers stay, and he doesn't say they moved", !answer(t).contains("moved along"), "");
        p = TroubleE2E.project();   // sound alone: as in the Studio, what comes after closes up with it
        person(p, x -> {
            Timeline y = x.getTimeline();
            while (y.getClipCount() > 0) y.removeClip(0);
            y.getTextOverlays().get(1).setTimeRange(10000, 20000);
        });
        t = ask(p, "cut the silences out of the music", "remove_silence", "{\"clipId\":\"a-music\"}");
        check("quiet stretches: sound alone, the words after it move along and he says so", words(p, "t-draft").getStartMs() == 7000 && answer(t).contains("moved along"),
                words(p, "t-draft").getStartMs() + " " + answer(t).substring(Math.max(0, answer(t).length() - 300)));
        for (boolean locked : new boolean[]{false, true}) {   // a picture-in-picture that talks across the gap, as with the Silence tool
            hear(new Quiet() {
                @Override public List<long[]> notQuiet(String sound, long from, long to) { return Arrays.asList(new long[]{0, 5000}, new long[]{8000, 20000}); }
            });
            p = TroubleE2E.project();
            person(p, x -> {
                Timeline y = x.getTimeline();
                while (y.getClipCount() > 0) y.removeClip(0);
                com.fadcam.ui.faditor.model.Clip cam = new com.fadcam.ui.faditor.model.Clip(y.getAudioClips().get(0).getSourceUri(), 20000);
                cam.setLayerId("cam");
                cam.setOverlayStartMs(0);
                cam.setOverlayAudioEnabled(true);
                cam.setLockedObject(locked);
                for (com.fadcam.ui.faditor.model.Clip c : new ArrayList<>(y.getOverlayClips())) y.removeOverlayClip(c);
                y.addOverlayClip(cam);
            });
            t = ask(p, "cut the silences out of the music", "remove_silence", "{\"clipId\":\"a-music\"}");
            List<com.fadcam.ui.faditor.model.Clip> cams = tl(p).getOverlayClips();
            if (locked) check("quiet stretches: a locked picture that talks is not cut, and neither is the sound", cams.size() == 1 && tl(p).getAudioClips().size() == 1 && answer(t).contains("locked"), answer(t));
            else did("quiet stretches: a picture that talks is cut with the sound", t, tl(p).getAudioClips().size() == 2 && cams.size() == 2 && cams.get(1).getOverlayStartMs() == 5000
                    && cams.get(1).getInPointMs() == 8000, "Undo Joybot's cut");
        }
        hear(new Quiet());
        p = TroubleE2E.project();
        refused("no quiet stretch", ask(p, "cut the silences out of the music", "remove_silence", "{\"clipId\":\"a-music\"}"), "no quiet stretches");
    }

    static void groupsAndChannels() throws Exception {
        String p = TroubleE2E.project();
        TroubleE2E.Told t = ask(p, "put the music in a group called Songs at half volume", "set_sound_group", "{\"sound\":\"music\",\"group\":\"Songs\",\"volume\":0.5}");
        Timeline tl = tl(p);
        did("a new group", t, tl.getAudioGroups().size() == 1 && tl.getAudioGroups().gainFor("audio") == 0.5f, "Undo Joybot's sound group “Songs”");
        p = TroubleE2E.project();
        person(p, x -> x.getTimeline().getAudioGroups().route("audio", x.getTimeline().getAudioGroups().add("Songs").id));
        t = ask(p, "mute the songs group", "set_sound_group", "{\"group\":\"songs\",\"muted\":true}");
        did("mute a group", t, tl(p).getAudioGroups().gainFor("audio") == 0f, "Undo Joybot's sound group change on “Songs”");
        t = ask(p, "take the music out of its group", "set_sound_group", "{\"sound\":\"music\",\"group\":\"none\"}");
        check("out of its group", tl(p).getAudioGroups().groupOf("audio") == null, answer(t));
        p = TroubleE2E.project();
        refused("a group that isn't there", ask(p, "mute the band", "set_sound_group", "{\"group\":\"Band\",\"muted\":true}"), "no sound groups");
        t = ask(p, "the beach clip has sound in one ear", "set_audio_mix", "{\"clip\":\"c-beach\",\"channels\":\"mono\"}");
        did("channels of a film clip", t, clip(p, "c-beach").getChannelMode() == 3, "Undo Joybot's channel change" + on(p, "c-beach"));
        p = TroubleE2E.project();
        t = ask(p, "music on the left", "set_audio_mix", "{\"clip\":\"music\",\"pan\":-100}");
        did("pan of a sound", t, sound(p, "a-music").getPan() == -1f, "Undo Joybot's pan change on “music.mp3”");
    }

    /** Another sound, 10 s of a 14 s recording: 2 s trimmed off each end. */
    static String withSecond(long at) throws Exception {
        String p = TroubleE2E.project();
        person(p, x -> {
            AudioClip b = new AudioClip("a-two", android.net.Uri.parse("file:///bench/media/two.mp3"), 14000);
            b.setLabel("two.mp3");
            b.setInPointMs(2000);
            b.setOutPointMs(12000);
            b.setOffsetMs(at);
            b.setLayerId("audio-two");
            x.getTimeline().addAudioClip(b, false);
        });
        return p;
    }

    static void crossfade() throws Exception {
        String p = withSecond(20000);   // right after the music, which has no recording left
        TroubleE2E.Told t = ask(p, "blend the music into two", "crossfade_sounds", "{\"first\":\"music\",\"second\":\"two\",\"lengthMs\":1500}");
        AudioClip a = sound(p, "a-music"), b = sound(p, "a-two");
        did("a cross-fade from trimmed-off recording", t, b.getOffsetMs() == 18500 && b.getInPointMs() == 500 && b.getEndOnTimelineMs() == 30000 && a.getFadeOutMs() == 1500 && b.getFadeInMs() == 1500,
                "Undo Joybot's cross-fade");
        p = withSecond(17000);
        t = ask(p, "blend the music into two", "crossfade_sounds", "{\"first\":\"two\",\"second\":\"music\"}");
        a = sound(p, "a-music");
        b = sound(p, "a-two");
        did("they overlap already: over all of it, whichever is named first", t, b.getOffsetMs() == 17000 && a.getFadeOutMs() == 3000 && b.getFadeInMs() == 3000, "Undo Joybot's cross-fade");
        p = withSecond(25000);
        refused("too far apart", ask(p, "blend the music into two", "crossfade_sounds", "{\"first\":\"music\",\"second\":\"two\"}"), "no more recording left");
    }

    static void beatsAndClap() throws Exception {
        hear(new Quiet() {
            @Override public int[] levels(String sound, long from, long to) {
                int[] l = new int[(int) ((to - from) / 10)];
                for (int i = 0; i < l.length; i++) l[i] = i % 50 < 4 ? 1000 - 200 * (i % 50) : 40;   // twice a second
                return l;
            }
        });
        String p = TroubleE2E.project();
        TroubleE2E.Told t = ask(p, "mark every fourth beat of the music", "mark_beats", "{\"sound\":\"music\",\"every\":4}");
        List<Long> marks = BookmarkStore.load(TroubleE2E.st.projectDir(p));
        boolean apart = marks.size() >= 8;
        for (int i = 1; i < marks.size(); i++) apart &= Math.abs(marks.get(i) - marks.get(i - 1) - 2000) <= 40;
        check("markers on every fourth beat", apart, marks + " " + answer(t));
        check("beats: he knows how fast it goes", answer(t).contains("120 beats a minute"), answer(t).substring(Math.max(0, answer(t).length() - 400)));
        check("beats: his Undo has its name", undoWords(p).equals("Undo Joybot's " + marks.size() + " markers"), undoWords(p));
        check("beats: one Undo takes them away", DirectRunner.undo(TroubleE2E.ctx, p) && BookmarkStore.load(TroubleE2E.st.projectDir(p)).isEmpty(), "");

        hear(new Quiet() {
            @Override public int[] levels(String sound, long from, long to) {
                int clap = sound.endsWith("two.mp3") ? 480 : 400;   // counted from the start of what plays
                int[] l = new int[(int) ((to - from) / 10)];
                for (int i = 0; i < l.length; i++) l[i] = i == clap ? 1000 : i == clap + 1 ? 600 : i == clap + 70 ? 700 : 5 + ((i - clap) * 7919 & 15);
                return l;
            }
        });
        p = withSecond(3000);
        t = ask(p, "line two up with the music by the clap", "align_sounds", "{\"stays\":\"music\",\"moves\":\"two\"}");
        refused("it would begin before the film", t, "before the film");
        p = withSecond(3000);
        person(p, x -> x.getTimeline().getAudioClips().get(0).setOffsetMs(2000));
        t = ask(p, "line two up with the music by the clap", "align_sounds", "{\"stays\":\"music\",\"moves\":\"two\"}");
        did("lined up by the clap: 2.0 + 4.0 is 1.2 + 4.8", t, sound(p, "a-two").getOffsetMs() == 1200, "Undo Joybot's lining up of “two.mp3”");
        hear(new Quiet() {
            @Override public int[] levels(String sound, long from, long to) {
                java.util.Random r = new java.util.Random(sound.hashCode());
                int[] l = new int[(int) ((to - from) / 10)];
                for (int i = 0; i < l.length; i++) l[i] = r.nextInt(1000);
                return l;
            }
        });
        p = withSecond(3000);
        refused("nothing in common", ask(p, "line them up", "align_sounds", "{\"stays\":\"music\",\"moves\":\"two\"}"), "couldn't find the same moment");
    }

    /** The words a person uses bring the tools along. */
    static void reached() {
        for (String s : new String[]{"put an echo on the music", "blur the background", "add a glow", "turn the vignette down", "give it a VHS look", "pixelate his face"}) {
            check("“" + s + "” brings the effect tools", ToolRouter.pick(s).contains("effects"), ToolRouter.pick(s) + "");
        }
        for (String s : new String[]{"mark the beats", "line up the two recordings", "it only plays in my left ear", "crossfade the songs", "get rid of the noise", "sync them by the clap"}) {
            check("“" + s + "” brings the sound tools", ToolRouter.pick(s).contains("audio"), ToolRouter.pick(s) + "");
        }
    }

    // ── Setting up ──
    /** Hears one long sound. */
    static class Quiet implements EarsDoor.Hears {
        @Override public int[] levels(String sound, long from, long to) { return new int[(int) ((to - from) / 10)]; }
        @Override public List<long[]> notQuiet(String sound, long from, long to) {
            List<long[]> l = new ArrayList<>();
            l.add(new long[]{from, to});
            return l;
        }
        @Override public File clean(String sound, String chain) throws Exception { throw new IllegalStateException("not asked for"); }
    }

    static void hear(EarsDoor.Hears h) { EarsDoor.put(h); }

    static String two() throws Exception {
        String p = TroubleE2E.project();
        person(p, x -> {
            x.getTimeline().getClip(0).getOrCreateFx().add("pixelate");
            x.getTimeline().getClip(0).getOrCreateFx().add("vignette");
        });
        return p;
    }

    static String keyed() throws Exception {
        String p = TroubleE2E.project();
        person(p, x -> {
            FxStack s = x.getTimeline().getClip(0).getOrCreateFx();
            s.add("gaussian_blur");
            s.keys = new com.fadcam.ui.faditor.keyframe.KeyframeSet();
            String tr = s.cards().get(0).track(s.cards().get(0).def().param("radius"));
            s.keys.getOrCreate(tr).put(0, 0, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
            s.keys.getOrCreate(tr).put(2000, 30, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
        });
        return p;
    }

    static String name(String p, String id) {
        Clip c = clip(p, id);
        String n = c.getLabel() != null && !c.getLabel().trim().isEmpty() ? c.getLabel() : c.getDisplayName() != null && !c.getDisplayName().trim().isEmpty() ? c.getDisplayName() : c.getSourceUri().getLastPathSegment();
        return " “" + n + "”";
    }
    static String on(String p, String id) { return " on" + name(p, id); }
    static String from(String p, String id) { return " from" + name(p, id); }
    static String of(String p, String id) { return " of" + name(p, id); }

    public static void main(String[] a) throws Exception {
        File dir = new File("tools/jvm-harness/out-joybot-runs/effects");
        TroubleE2E.wipe(dir);
        TroubleE2E.ctx = new android.content.Context(new File(dir, "files"), new File(System.getProperty("bench.assets")));
        TroubleE2E.st = new ProjectStorage(TroubleE2E.ctx);
        TroubleE2E.fixture = JoybotBench.read(new File(JoybotBench.HOME, "fixtures/studio-basic.project.json"));
        reached();
        pictures();
        sounds();
        clean();
        quietParts();
        groupsAndChannels();
        crossfade();
        beatsAndClap();
        for (String f : TroubleE2E.failed) System.out.println("FAILED: " + f);
        System.out.println("\n" + TroubleE2E.pass + " passed, " + TroubleE2E.fail + " failed");
        System.exit(TroubleE2E.fail == 0 ? 0 : 1);
    }
}
