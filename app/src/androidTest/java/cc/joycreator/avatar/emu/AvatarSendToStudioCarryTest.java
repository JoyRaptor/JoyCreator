package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.TakeVoiceFile;
import cc.joycreator.avatar.perform.Wav;

/**
 * Codex X6 slice 2 audit, C12 (tasks/audits/codex/Avatar_Studio_X6_Slice2_20261129.md): what Send to Studio carries, by the
 * real way in, with real taps (the sibling of {@link AvatarSendToStudioTest}, which proves the pass plays):
 * <ol>
 *   <li>the Joy Creator folder chosen, the room opens with Topps, a pass recorded (red dot, head pad, red dot) and a voice as long as
 *   the take put on it (a tone, as {@link AvatarTakeVoiceTest} does; the room keeps the take's voice in the character file);</li>
 *   <li>the export mark, Send to Studio, A new project: Studio gets the character item carrying the room's file (characterRef),
 *   its uid, its take and a take offset of 0; a base clip (Black, as long as the take) because the project had no picture; and
 *   the take's voice as one audio clip lined up with the item;</li>
 *   <li>one Undo takes the whole drop away (character, voice and base clip), Redo puts it back;</li>
 *   <li>Studio saves; the project read back from its file still has the item (ref, uid, take), the voice and the base clip;</li>
 *   <li>back in the room, Send to Studio again into that EXISTING project (by name): Studio opens it from its file with the first
 *   character kept, adds the second one and its voice and no new base clip; one Undo takes away the second drop only.</li>
 * </ol>
 * Each check logs a PASS or FAIL line. {@code -e fault novoice} leaves the voice off the take: the voice checks must fail.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSendToStudioCarryTest {
    private static final String VOICE_FILE = "character_voice_";

    @Test
    public void sendToStudioCarriesVoiceBaseClipAndRefsAndKeepsThem() throws Exception {
        Context app = Emu.ins().getTargetContext();
        File out = Emu.dir("send-carry");
        StringBuilder log = new StringBuilder("send to studio carries (C12), fault=" + Emu.fault() + "\n");
        List<String> failed = new ArrayList<>();
        ActivityScenario<AvatarRoomActivity> room = null;
        FaditorEditorActivity first = null, second = null;
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);

            room = ActivityScenario.launch(AvatarRoomActivity.class);
            Emu.sleep(4000);
            final AvatarRoomActivity[] ra = new AvatarRoomActivity[1];
            room.onActivity(x -> ra[0] = x);
            // a pass: red dot, the head pad pushed right and held, red dot
            Emu.tapText("Record a pass", 5000);
            Emu.sleep(600);
            float[] pad = Emu.centreOf("Drag to turn the head", 5000);
            assertNotNull("the room's head pad", pad);
            Emu.drag(pad[0], pad[1], pad[0] + pad[2] * 0.45f, pad[1] - pad[3] * 0.1f, 300, 2500);
            Emu.sleep(300);
            Emu.tapText("Record a pass", 5000);
            Emu.sleep(1000);
            Take t = ((Inputs) field(ra[0], "inputs")).recorder.take();
            assertTrue("a pass was recorded", t != null && t.n > 0);
            final double secs = t.seconds();
            if (!"novoice".equals(Emu.fault())) {                                // the planted fault: the take has no voice
                Emu.ins().runOnMainSync(() -> {
                    try {
                        float[] f = new float[(int) (secs * 24000)];
                        for (int i = 0; i < f.length; i++) f[i] = (float) (0.4 * Math.sin(2 * Math.PI * 330 * i / 24000.0));
                        CharacterDoc d = (CharacterDoc) field(ra[0], "character");
                        d.json.getJSONObject("take").put("voice", TakeVoiceFile.write(new Wav.Pcm(24000, f)));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
            }
            log.append("pass ").append(t.n).append(" frames, ").append(secs).append(" s\n");
            AvatarSendToStudioTest.shot(out, "1-room-after-pass", log);

            // ── into a new project ──
            Emu.tapText("Export: make a video", 5000);
            Emu.find("Send to Studio", 15000);
            Emu.sleep(500);
            Emu.tapText("Send to Studio", 5000);
            Emu.tapText("A new project", 10000);
            first = studio(null, 1, 40000);
            AvatarSendToStudioTest.shot(out, "2-studio-new-project", log);
            assertNotNull("Studio opened with the character in a new project", first);
            final FaditorEditorActivity ed = first;
            String roomRef = onMain(() -> { try { return (String) field(ra[0], "characterPath"); } catch (Exception e) { return null; } });
            String roomUid = onMain(() -> { try { return ((CharacterDoc) field(ra[0], "character")).json.optString("uid", ""); } catch (Exception e) { return ""; } });
            FaditorProject proj = project(ed);
            final String projectId = proj.getId(), projectName = proj.getName();
            List<SpriteOverlayItem> chars = characters(proj);
            SpriteOverlayItem item = chars.get(0);
            final String itemId = item.getId(), uid = item.getCharacterUid(), take = item.getCharacterTake();
            long len = item.getEndMs() - item.getStartMs();
            log.append("project ").append(projectName).append(" (").append(projectId).append("), item ").append(item.getName())
                .append(' ').append(item.getStartMs()).append('-').append(item.getEndMs()).append(" ms\n");

            check(failed, log, "one character", chars.size() == 1, "Studio has " + chars.size() + " character item(s)");
            check(failed, log, "characterRef", roomRef != null && roomRef.equals(item.getCharacterRef()),
                "the item carries the room's character file (" + item.getCharacterRef() + ", the room saved " + roomRef + ")");
            check(failed, log, "characterUid", uid != null && !uid.isEmpty() && (roomUid.isEmpty() || roomUid.equals(uid)),
                "the item carries the character's uid (" + uid + ", the file's " + (roomUid.isEmpty() ? "none" : roomUid) + ")");
            check(failed, log, "take", take != null && new JSONObject(take).toString().contains("turnX"),
                "the item carries the room's pass (a turnX lane)");
            check(failed, log, "take offset", item.getCharacterTakeOffsetMs() == 0,
                "the take starts with the item (characterTakeOffsetMs " + item.getCharacterTakeOffsetMs() + ")");
            final FaditorProject fp = proj;
            List<Clip> clips = onMain(() -> new ArrayList<>(fp.getTimeline().getClips()));   // a copy: the timeline's list is a live view
            Clip base = clips.isEmpty() ? null : clips.get(0);
            check(failed, log, "base clip", clips.size() == 1 && base != null && "Blank".equals(base.getDisplayName())
                    && Math.abs(base.getEffectiveDurationMs() - len) <= 100,
                "the empty project got one Black base clip as long as the take (" + clips.size() + " clip(s)"
                    + (base == null ? "" : ", " + base.getDisplayName() + ", " + base.getEffectiveDurationMs() + " ms against " + len) + ")");
            List<AudioClip> voices = voices(proj);
            AudioClip voice = voices.isEmpty() ? null : voices.get(0);
            File voiceFile = voice == null ? null : new File(String.valueOf(voice.getSourceUri().getPath()));
            check(failed, log, "voice carried", voices.size() == 1 && voice.getOffsetMs() == item.getStartMs()
                    && Math.abs(voice.getSourceDurationMs() - len) <= 100 && voiceFile.length() > 44,
                "the take's voice came as one audio clip lined up with the item (" + voices.size() + " voice clip(s)"
                    + (voice == null ? "" : ", at " + voice.getOffsetMs() + " ms, " + voice.getSourceDurationMs() + " ms long, file "
                        + voiceFile.length() + " bytes") + ")");

            // one Undo takes the whole drop away; Redo puts it back
            int steps = AvatarX6PopupTest.undoCount(ed);
            Emu.ins().runOnMainSync(() -> undo(ed));
            Emu.sleep(800);
            proj = project(ed);
            int cU = characters(proj).size(), vU = voices(proj).size(), kU = proj.getTimeline().getClipCount();
            check(failed, log, "one undo: character and voice", cU == 0 && vU == 0,
                "one Undo takes the character and its voice away (left: " + cU + " character(s), " + vU + " voice clip(s))");
            check(failed, log, "one undo: base clip", kU == 0 && AvatarX6PopupTest.undoCount(ed) == steps - 1,
                "the same Undo takes the base clip too, one step (left: " + kU + " clip(s); steps " + steps + " -> "
                    + AvatarX6PopupTest.undoCount(ed) + ")");
            Emu.ins().runOnMainSync(() -> redo(ed));
            Emu.sleep(800);
            proj = project(ed);
            check(failed, log, "redo", characters(proj).size() == 1 && voices(proj).size() == voices.size()
                    && proj.getTimeline().getClipCount() == clips.size(),
                "Redo puts the drop back (" + characters(proj).size() + " character(s), " + voices(proj).size() + " voice clip(s), "
                    + proj.getTimeline().getClipCount() + " clip(s))");

            // save, then the project read back from its file
            Emu.ins().runOnMainSync(() -> call(ed, "saveProjectNow", new Class<?>[] {boolean.class}, true));
            FaditorProject back = new ProjectStorage(app).load(projectId);
            SpriteOverlayItem kept = back == null ? null : byId(characters(back), itemId);
            check(failed, log, "saved: item", kept != null && String.valueOf(roomRef).equals(kept.getCharacterRef())
                    && String.valueOf(uid).equals(kept.getCharacterUid()) && String.valueOf(take).equals(kept.getCharacterTake())
                    && kept.getCharacterTakeOffsetMs() == 0,
                "the saved project read back has the item with its ref, uid, take and offset (" + (kept != null) + ")");
            check(failed, log, "saved: voice and base clip", back != null && voices(back).size() == voices.size()
                    && back.getTimeline().getClipCount() == clips.size(),
                "and its voice clip and base clip (" + (back == null ? "not read" : voices(back).size() + " voice clip(s), "
                    + back.getTimeline().getClipCount() + " clip(s)") + ")");

            // ── back to the room, into the EXISTING project ──
            Emu.ins().runOnMainSync(ed::finish);
            Emu.resumed(AvatarRoomActivity.class, 20000);
            Emu.sleep(1500);
            Emu.tapText("Export: make a video", 5000);
            Emu.find("Send to Studio", 15000);
            Emu.sleep(500);
            Emu.tapText("Send to Studio", 5000);
            Emu.find("A new project", 10000);
            AvatarSendToStudioTest.shot(out, "3-choose-project", log);
            Emu.tapText("=" + projectName, 10000);
            second = studio(first, 2, 40000);
            AvatarSendToStudioTest.shot(out, "4-studio-existing-project", log);
            assertNotNull("Studio opened the existing project with the second character " + failed + "\n" + log, second);
            final FaditorEditorActivity ed2 = second;
            proj = project(ed2);
            chars = characters(proj);
            SpriteOverlayItem again = null;
            for (SpriteOverlayItem c : chars) if (!c.getId().equals(itemId)) again = c;
            check(failed, log, "existing: same project", projectId.equals(proj.getId()),
                "Send to Studio opened the chosen project (" + proj.getId() + ")");
            check(failed, log, "existing: first kept", byId(chars, itemId) != null,
                "the first character came back with the project from its file");
            check(failed, log, "existing: dropped", chars.size() == 2 && again != null && String.valueOf(roomRef).equals(again.getCharacterRef())
                    && again.getCharacterTake() != null && again.getCharacterTakeOffsetMs() == 0,
                "the second character was dropped in, carrying the room's file and take (" + chars.size() + " character(s))");
            check(failed, log, "existing: no new base clip", proj.getTimeline().getClipCount() == clips.size(),
                "a project that has a picture gets no new base clip (" + proj.getTimeline().getClipCount() + " clip(s))");
            List<AudioClip> voices2 = voices(proj);
            boolean lined = false;
            if (again != null) for (AudioClip v : voices2) if (v.getOffsetMs() == again.getStartMs()) lined = true;
            check(failed, log, "existing: voice carried", voices2.size() == voices.size() + 1 && voices.size() == 1 && lined,
                "the second drop brought its own voice clip, lined up with it (" + voices2.size() + " voice clip(s))");
            Emu.ins().runOnMainSync(() -> undo(ed2));
            Emu.sleep(800);
            proj = project(ed2);
            List<SpriteOverlayItem> left = characters(proj);
            check(failed, log, "existing: one undo", left.size() == 1 && byId(left, itemId) != null && voices(proj).size() == voices.size()
                    && proj.getTimeline().getClipCount() == clips.size(),
                "one Undo takes the second drop away and only it (" + left.size() + " character(s), " + voices(proj).size()
                    + " voice clip(s), " + proj.getTimeline().getClipCount() + " clip(s))");
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (FileOutputStream f = new FileOutputStream(new File(out, "send-carry.txt"))) { f.write(log.toString().getBytes("UTF-8")); }
            if (second != null) {
                final Activity s = second;
                Emu.ins().runOnMainSync(s::finish);
            }
            Emu.closeSoon(room, 15000);
        }
        assertTrue("Send to Studio carries voice, base clip and refs, keeps them and undoes in one step: " + failed + "\n" + log,
            failed.isEmpty());
    }

    /** One plain-words line per check, PASS or FAIL. */
    private static void check(List<String> failed, StringBuilder log, String name, boolean ok, String said) {
        AvatarStudioGlExportTest.check(failed, log, name, ok, said);
    }

    /** The Studio screen on top (not {@code notThis}) once its project holds {@code chars} characters; null on timeout. */
    private static FaditorEditorActivity studio(FaditorEditorActivity notThis, int chars, long timeoutMs) {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            Emu.sleep(1000);
            Activity a = Emu.resumed();
            if (!(a instanceof FaditorEditorActivity) || a == notThis) continue;
            FaditorProject p = project((FaditorEditorActivity) a);
            if (p != null && characters(p).size() >= chars) return (FaditorEditorActivity) a;
        }
        return null;
    }

    private static List<SpriteOverlayItem> characters(FaditorProject p) {
        return onMain(() -> {
            List<SpriteOverlayItem> out = new ArrayList<>();
            for (SpriteOverlayItem i : p.getTimeline().getSpriteOverlays()) if (i.isCharacter()) out.add(i);
            return out;
        });
    }

    /** The audio clips made from a character's take voice (Studio writes them as character_voice_*.wav). */
    private static List<AudioClip> voices(FaditorProject p) {
        return onMain(() -> {
            List<AudioClip> out = new ArrayList<>();
            for (AudioClip a : p.getTimeline().getAudioClips()) {
                Uri u = a.getSourceUri();
                if (u != null && String.valueOf(u.getPath()).contains(VOICE_FILE)) out.add(a);
            }
            return out;
        });
    }

    private static SpriteOverlayItem byId(List<SpriteOverlayItem> items, String id) {
        for (SpriteOverlayItem i : items) if (i.getId().equals(id)) return i;
        return null;
    }

    private static FaditorProject project(FaditorEditorActivity a) {
        return onMain(() -> {
            try {
                Field f = FaditorEditorActivity.class.getDeclaredField("project");
                f.setAccessible(true);
                return (FaditorProject) f.get(a);
            } catch (Exception e) {
                throw new AssertionError("cannot read Studio's project", e);
            }
        });
    }

    private static Object undoManager(FaditorEditorActivity a) throws Exception {
        Field f = FaditorEditorActivity.class.getDeclaredField("undoManager");
        f.setAccessible(true);
        return f.get(a);
    }

    private static void undo(FaditorEditorActivity a) {
        try { Object um = undoManager(a); um.getClass().getMethod("undo").invoke(um); } catch (Exception e) { throw new AssertionError("cannot undo", e); }
    }

    private static void redo(FaditorEditorActivity a) {
        try { Object um = undoManager(a); um.getClass().getMethod("redo").invoke(um); } catch (Exception e) { throw new AssertionError("cannot redo", e); }
    }

    private static void call(Object o, String name, Class<?>[] types, Object... args) {
        try {
            Method m = o.getClass().getDeclaredMethod(name, types);
            m.setAccessible(true);
            m.invoke(o, args);
        } catch (Exception e) {
            throw new AssertionError(o.getClass().getSimpleName() + "." + name + " is gone; update this test", e);
        }
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private interface Get<V> { V get(); }

    private static <V> V onMain(Get<V> g) {
        Object[] r = new Object[1];
        Emu.ins().runOnMainSync(() -> r[0] = g.get());
        @SuppressWarnings("unchecked") V v = (V) r[0];
        return v;
    }
}
