import com.fadcam.ui.faditor.tools.sound.SoundEffectCatalog;
import com.fadcam.ui.faditor.tools.sound.SoundEffectCatalog.Entry;
import com.fadcam.ui.faditor.tools.sound.SoundEffectCatalog.Family;
import com.fadcam.ui.faditor.tools.sound.SoundEffectCatalog.Kind;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/**
 * AUD-1 sound drawer (owner's picks A1 B1 C1 D3 E1 F1 G1): the picker's families and entries, the
 * empty-state rule, one clean-up at a time, and the sound clip drawer's tabs read from source.
 */
public class SoundDrawerTest {
    static int fails = 0, total = 0;
    static void check(boolean c, String n) {
        total++;
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (!c) fails++;
    }

    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    /** The text of one method, from its signature to the next method at the same indent. */
    static String method(String src, String signature) {
        int s = src.indexOf(signature);
        if (s < 0) return "";
        int e = src.indexOf("\n    private ", s + signature.length());
        int e2 = src.indexOf("\n    public ", s + signature.length());
        if (e < 0 || (e2 > 0 && e2 < e)) e = e2;
        return e < 0 ? src.substring(s) : src.substring(s, e);
    }

    public static void main(String[] args) throws Exception {
        // C1: the owner's four families, then VOX-1's older clean-ups last
        Family[] fam = Family.values();
        check(fam.length == 6 && fam[0] == Family.CLEAN_UP && fam[1] == Family.TONE
                && fam[2] == Family.SPACE && fam[3] == Family.CHARACTER && fam[4] == Family.MAKE && fam[5] == Family.OLDER,
                "picker families: Clean up, Tone, Space, Character, Make a sound, Older clean-ups");
        // VOX-1: named by the problem they fix, Do it all first
        List<Entry> clean = SoundEffectCatalog.family(Family.CLEAN_UP);
        String[] want = {"voice_all", "voice_noise", "voice_wind", "voice_echo", "voice_room", "voice_mic", "normalize", "voice_cleanup", "step_back"};
        boolean order = clean.size() == want.length;
        for (int i = 0; order && i < want.length; i++) order = clean.get(i).key.equals(want[i]);
        check(order, "Clean up: Do it all, Remove background noise, Windy outside, Remove room echo, Cut hum & room ring, Good mic, Even out loudness, Live voice polish, Step back for a voice");
        boolean bakes = true;
        for (int i = 0; i < 7; i++) bakes &= clean.get(i).kind == Kind.BAKE;
        check(bakes && clean.get(7).kind == Kind.VOICE, "the seven clean-ups are bake cards (B1), the live polish is the voice card");
        List<Entry> older = SoundEffectCatalog.family(Family.OLDER);
        check(older.size() == 3 && older.get(0).key.equals("studio_voice") && older.get(1).key.equals("reduce_noise")
                && older.get(2).key.equals("fix_audio") && older.get(0).ref.equals(SoundEffectCatalog.STUDIO_VOICE)
                && older.get(2).ref.equals(SoundEffectCatalog.CHAIN_FIX),
                "the older Studio Voice, Reduce noise and Fix audio stay selectable, same keys and chains");
        List<Entry> space = SoundEffectCatalog.family(Family.SPACE);
        check(space.size() == 2 && space.get(0).ref.equals("reverb") && space.get(1).ref.equals("echo")
                && space.get(0).available() && space.get(1).available(), "Space: Reverb and Echo, both live and available");
        boolean characterComing = true;
        for (Entry e : SoundEffectCatalog.family(Family.CHARACTER)) characterComing &= !e.available() && e.kind == Kind.COMING;
        check(characterComing && SoundEffectCatalog.family(Family.CHARACTER).size() == 4,
                "Character: Pitch, Telephone, Megaphone, Voice changer all marked coming, never a dead control");
        check(SoundEffectCatalog.forCardType("echo") != null && SoundEffectCatalog.forCardType("echo").key.equals("echo")
                && SoundEffectCatalog.forCardType("nope") == null, "a card type finds its picker entry");
        boolean unique = true;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Entry e : SoundEffectCatalog.all()) unique &= seen.add(e.key);
        check(unique, "entry keys are unique");

        // the owner's empty-state rule
        check(SoundEffectCatalog.showPickerOnly(false, false, 0), "a clip with nothing on it shows the picker straight away");
        check(!SoundEffectCatalog.showPickerOnly(false, false, 1) && !SoundEffectCatalog.showPickerOnly(true, false, 0)
                && !SoundEffectCatalog.showPickerOnly(false, true, 0), "anything added turns it into the card stack");
        check(SoundEffectCatalog.canStartCleanUp(false, false) && !SoundEffectCatalog.canStartCleanUp(true, false)
                && !SoundEffectCatalog.canStartCleanUp(false, true), "one clean-up at a time, and not while one is being made");

        // STU-w6small: a film without a sound is offered no cleaning; the two families left out hold nothing else for a film
        boolean onlyCleaning = true, noneElsewhere = true;
        for (Entry e : SoundEffectCatalog.all()) {
            boolean leftOut = e.family == Family.CLEAN_UP || e.family == Family.OLDER;
            if (leftOut && !e.key.equals("step_back")) onlyCleaning &= SoundEffectCatalog.cleans(e);   // step back: sound clips alone
            if (!leftOut) noneElsewhere &= !SoundEffectCatalog.cleans(e);
        }
        check(onlyCleaning && noneElsewhere, "what a film without a sound is not offered is the cleaning, all of it and nothing else");

        // the catalogue's chain ids are the clean-up renderer's own
        String cache = read("app/src/main/java/com/fadcam/ui/faditor/audio/BakedAudioCache.java");
        check(cache.contains("CHAIN_DENOISE = \"" + SoundEffectCatalog.CHAIN_DENOISE + "\"")
                        && cache.contains("CHAIN_FIX = \"" + SoundEffectCatalog.CHAIN_FIX + "\"")
                        && cache.contains("CHAIN_LOUDNORM = \"" + SoundEffectCatalog.CHAIN_LOUDNORM + "\""),
                "clean-up chain ids match BakedAudioCache");
        String voice = read("app/src/main/java/com/fadcam/ui/faditor/audio/VoiceCleanChains.java");
        check(voice.contains("ALL = \"" + SoundEffectCatalog.VOICE_ALL + "\"") && voice.contains("NOISE = \"" + SoundEffectCatalog.VOICE_NOISE + "\"")
                        && voice.contains("ROOM = \"" + SoundEffectCatalog.VOICE_ROOM + "\"") && voice.contains("ECHO = \"" + SoundEffectCatalog.VOICE_ECHO + "\"") && voice.contains("MIC = \"" + SoundEffectCatalog.VOICE_MIC + "\""),
                "voice clean-up chain ids match VoiceCleanChains");
        // VOX-1 clarity: every available entry has words, a hover label and a hold-for-details explainer
        String tabSrc = read("app/src/main/java/com/fadcam/ui/faditor/tools/sound/SoundEffectsTab.java");
        boolean explained = true;
        for (Entry e : SoundEffectCatalog.all()) {
            if (!e.available() || e.kind == Kind.LIVE) continue;
            boolean has = tabSrc.contains("case \"" + e.key + "\": return new int[]{");
            if (!has) System.out.println("  no explainer for " + e.key);
            explained &= has;
        }
        check(explained, "every clean-up button has an explainer (what, when, can't fix, what it runs)");
        check(tabSrc.contains("setOnLongClickListener(v -> { explain(ctx, e.key); return true; })"),
                "holding a clean-up button opens its explainer");
        String picker = tabSrc.substring(tabSrc.indexOf("private static View picker("), tabSrc.indexOf("private static void pick("));
        check(picker.contains("new ChipFlow(") && !picker.contains("HorizontalScrollView"),
                "picker rows wrap: no clean-up button hides past the drawer's edge (emulator 12-17 hid two)");
        String types = read("app/src/main/java/com/fadcam/ui/faditor/audio/fx/AudioFxTypes.java");
        check(types.contains("ECHO = \"echo\"") && types.contains("REVERB = \"reverb\""), "live card ids match AudioFxTypes");

        // A1 / F1: the sound clip drawer's tabs, read from source
        String fea = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        String drawer = method(fea, "private void showAudioDrawer(@NonNull AudioClip ac)");
        check(!drawer.isEmpty(), "found showAudioDrawer");
        check(!drawer.contains("createAvSyncView(ctx)"), "A/V Sync is no longer a tab on the sound clip drawer (F1)");
        check(!drawer.contains("AudioDrawerTabs.cleanTab("), "no separate Clean tab: clean-ups are cards (B1)");
        check(drawer.contains("SoundEffectsTab.build(ctx, ac, host)"), "the Effects tab is the card stack");
        check(drawer.contains("R.string.aud1_tab_sound") && drawer.contains("withFooter(this::soundLateLink)"),
                "Sound tab, and Move carries the \"Sound late on this phone?\" link");
        int tabsAdded = drawer.split("tabs\\.add\\(", -1).length - 1;
        // STU-8v: Move is always added now (the merged Move tab; a locked clip's buttons say it is locked), so the
        // locked-only fourth add (the link alone) is gone.
        check(tabsAdded == 3, "Sound, Effects, and Move: " + tabsAdded + " adds, 3 shown");
        String settings = read("app/src/main/java/com/fadcam/ui/faditor/FaditorSettingsBottomSheet.java");
        check(settings.contains("showAvSyncSheet()"), "Studio settings opens A/V Sync");

        // G1 + B1 safety: Hear dry never records undo; clean-up Off keeps the processed file
        String dry = method(fea, "private void soundHearDry(");
        check(!dry.isEmpty() && !dry.contains("recordAction") && !dry.contains("scheduleAutoSave"),
                "Hear dry records no undo step and asks for no save");
        String tab = read("app/src/main/java/com/fadcam/ui/faditor/tools/sound/SoundEffectsTab.java");
        // AUD-1c: Off lives in CleanUpTarget, one per kind of clip (a sound clip's source swap, a video clip's copy)
        String target = read("app/src/main/java/com/fadcam/ui/faditor/tools/sound/CleanUpTarget.java");
        check(target.contains("c.setParkedBakeFile(baked)") && target.contains("c.setParkedCleanSound(c.getCleanSoundFile())")
                        && !target.contains(".delete()") && method(tab, "private static void setCleanUpOn(").contains("t.setOn("),
                "clean-up Off parks the processed file, never deletes it (sound clips and video clips)");
        check(!tab.contains("getIdentifier("), "words are looked up by id, not by name (resource shrinking keeps them)");

        // E1: channel choice and keyed pan (the arithmetic preview and export share)
        short[] st = {100, -200, 300, -400};
        short[] s1 = st.clone(); com.fadcam.ui.faditor.model.PanShape.remapFront(s1, 4, 2, com.fadcam.ui.faditor.model.PanShape.LEFT);
        check(s1[0] == 100 && s1[1] == 100 && s1[2] == 300 && s1[3] == 300, "Left only: the left channel on both sides");
        short[] s2 = st.clone(); com.fadcam.ui.faditor.model.PanShape.remapFront(s2, 4, 2, com.fadcam.ui.faditor.model.PanShape.RIGHT);
        check(s2[0] == -200 && s2[1] == -200, "Right only: the right channel on both sides");
        short[] s3 = st.clone(); com.fadcam.ui.faditor.model.PanShape.remapFront(s3, 4, 2, com.fadcam.ui.faditor.model.PanShape.MONO);
        check(s3[0] == -50 && s3[1] == -50 && s3[2] == -50 && s3[3] == -50, "Mono: left and right averaged");
        short[] s4 = st.clone(); com.fadcam.ui.faditor.model.PanShape.remapFront(s4, 4, 2, com.fadcam.ui.faditor.model.PanShape.SWAP);
        check(s4[0] == -200 && s4[1] == 100, "Swap: left and right swapped");
        short[] s5 = st.clone(); com.fadcam.ui.faditor.model.PanShape.remapFront(s5, 4, 2, com.fadcam.ui.faditor.model.PanShape.BOTH);
        check(java.util.Arrays.equals(s5, st), "Both: untouched");
        short[] six = {1, 2, 3, 4, 5, 6}; com.fadcam.ui.faditor.model.PanShape.remapFront(six, 6, 6, com.fadcam.ui.faditor.model.PanShape.SWAP);
        check(six[0] == 2 && six[1] == 1 && six[2] == 3 && six[5] == 6, "5.1: only the front pair is touched");
        short[] mono = {7, 8}; com.fadcam.ui.faditor.model.PanShape.remapFront(mono, 2, 1, com.fadcam.ui.faditor.model.PanShape.SWAP);
        check(mono[0] == 7 && mono[1] == 8, "a mono sound is left alone");
        long[] kt = {1000, 3000}; float[] kv = {-1f, 1f};
        check(com.fadcam.ui.faditor.model.PanShape.panAt(kt, kv, 2000, 0f) == 0f
                && com.fadcam.ui.faditor.model.PanShape.panAt(kt, kv, 0, 0.5f) == -1f
                && com.fadcam.ui.faditor.model.PanShape.panAt(kt, kv, 9000, 0f) == 1f
                && com.fadcam.ui.faditor.model.PanShape.panAt(null, null, 5, 0.25f) == 0.25f,
                "pan keys: straight between keys, held outside, flat without keys");
        float[] g = new float[2]; com.fadcam.ui.faditor.model.PanShape.gainsInto(g, 2, 0f);
        check(Math.abs(g[0] - 1f) < 1e-5 && Math.abs(g[1] - 1f) < 1e-5, "centre pan is a true no-op");
        check(com.fadcam.ui.faditor.model.PanShape.clampMode(9) == 0, "an unknown channel choice reads as Both");
        String vap = read("app/src/main/java/com/fadcam/ui/faditor/export/VolumeAudioProcessor.java");
        check(vap.contains("PanShape.remapFront(samples") && vap.contains("PanShape.panAt(pt, pv"),
                "the volume processor applies the channel choice and the pan keys");
        String fac = read("app/src/main/java/com/fadcam/ui/faditor/audio/fx/AudioFxChainFactory.java");
        int shapes = 0;
        for (int at = fac.indexOf("applyPanShape(vp, clip)"); at >= 0; at = fac.indexOf("applyPanShape(vp, clip)", at + 1)) shapes++;
        check(shapes == 2,
                "sound lanes get them when built and when refreshed live");

        // W1-P020: the GROUP section on the Sound tab (sound clips by lane, video and PiP as the film)
        java.io.File gsf = new java.io.File("app/src/main/java/com/fadcam/ui/faditor/tools/sound/SoundGroupSection.java");
        String gs = gsf.exists() ? read(gsf.getPath()) : "";
        check(gs.contains("gs.route(source, null)") && gs.contains("gs.route(source, id)")
                && gs.contains("gs.add(name)") && gs.contains("gs.remove(gid)"),
                "groups: send to none / a group / a new group, and remove a group");
        check(gs.contains("g.setMuted(checked)") && gs.contains("g.setVolume(p / 100f)"),
                "groups: volume and mute");
        check(gs.contains("SoundEffectsTab.liveCard(ctx, ref, cards") && gs.contains("p020_group_export_only"),
                "groups: effect cards are the Effects tab's cards, and say they play in the export");
        check(gs.contains("host.groups().copyFrom(after)") && gs.contains("host.groups().copyFrom(before)"),
                "groups: every change is one undo step over the whole group set");
        String fea2 = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        check(fea2.contains("AudioGroups.laneSource(ac.getLayerId()))))") && fea2.contains("AudioGroups.FILM));"),
                "groups: the sound clip's Sound tab routes its lane; a video clip's routes the film");
        check(fea2.contains("private void applySoundGroupGainsLive()") && fea2.contains(".effectivePreviewVolume(tl, tl.getAudioClips().get(i))"),
                "groups: volume and mute are heard at once");

        // AUD-1b: a video clip's / PiP's Sound tab offers pan; preview and export play it (behaviour: ClipPanTest)
        check(fea2.contains("AudioDrawerTabs.levelTab(ctx, synth, host, true)") && fea2.contains("clip.setChannelMode(synth.getChannelMode());"),
                "video sound: the Sound tab offers pan and channel chips, written back to the clip");
        check(fea2.contains("() -> { readAgain(); undo.run(); afterUndoStep(); }") && !fea2.contains("clip.setVolumeLevel(bv)"),
                "video sound: undo runs the tab's own before-state, not a snapshot taken after the edit");
        String em = read("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java");
        check(em.contains("vp.setPanShape(c);") && em.contains("vp.setChannelMode(clip.getChannelMode());"),
                "video sound: the PiP export and the repeat export pan");
        String mpe = read("app/src/main/java/com/fadcam/ui/faditor/compositor/MasterPlaybackEngine.java");
        String acr = read("app/src/main/java/com/fadcam/ui/faditor/compositor/AudioCardRenderersFactory.java");
        check(mpe.contains("cards, spinePan.processor(),") && acr.contains("previewSinkChain(voice, cards, pan.processor(),")
                && fea2.contains("playerManager.refreshAudioPan();   // AUD-1b"),
                "video sound: the film and PiP preview players pan, following the playhead");

        System.out.println("SoundDrawerTest: " + (total - fails) + " passed, " + fails + " failed");
        if (fails != 0) System.exit(1);
    }
}
