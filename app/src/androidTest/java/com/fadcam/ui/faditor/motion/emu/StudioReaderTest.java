package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.clip;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.sound;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.links.ObjectLinks;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SpaceLink;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.pick.Together;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * ACC-1a: Studio's timeline read and worked by a screen reader. Everything here goes through what the phone hands a
 * reader (the tree of named things and their actions), never through a finger or the editor's own code.
 *
 * <p>The film is three pictures of 3 s, the second called beach. ONE is kept together with the voice, TWO, THREE and
 * FOUR stand alone in the same lane as ONE, THREE and FOUR end to end; HAT follows TWO in a lane of its own.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioReaderTest {
    private FaditorEditorActivity a;
    private FaditorProject p;
    private EditorTimelineView t;
    private int shots;
    private final List<String> wrong = new ArrayList<>();
    private final List<String> said = new CopyOnWriteArrayList<>();

    private static UiAutomation ui() { return MotionEmu.ins().getUiAutomation(); }

    @Before public void listen() {
        AccessibilityServiceInfo i = ui().getServiceInfo();
        i.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;       // else the timeline cannot be found by its id
        ui().setServiceInfo(i);
        ui().setOnAccessibilityEventListener(e -> {
            if (e.getEventType() == AccessibilityEvent.TYPE_ANNOUNCEMENT) said.add(String.valueOf(e.getText()));
        });
    }

    @After public void stopListening() { ui().setOnAccessibilityEventListener(null); }

    @Test public void readAndWorked() throws Exception {
        project();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            started(sc);
            onMain(() -> t.setBookmarks(Arrays.asList(1000L, 5000L)));
            reads();
            playhead();
            picks();
            keyframes();
            movesAndSplits();
            shot("end");
        }
        assertTrue("" + wrong, wrong.isEmpty());
    }

    /** ACC-1g, 1i, 1j: an item's ends, the transition at a cut, and a layer's eye, lock and sound. */
    @Test public void trimsTransitionsAndSwitches() throws Exception {
        project();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            started(sc);
            words();
            trims();
            transitions();
            switches();
            shot("end");
        }
        assertTrue("" + wrong, wrong.isEmpty());
    }

    /** Three hundred clips: all of them are there to be reached, the last one too, and the headings to skip by. */
    @Test public void longFilm() throws Exception {
        p = new FaditorProject("TEST-reader-long");
        for (int i = 0; i < 300; i++) p.getTimeline().addClip(picture("" + i % 3, 0xFF000000 | (i % 3 + 1) * 0x2A4C6E, 1000));
        title(p.getTimeline(), "END", "L1", 295_000, 299_000);
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            started(sc);
            long from = System.nanoTime();
            List<String> all = words();
            MotionEmu.log("INFO  300 clips read in " + (System.nanoTime() - from) / 1_000_000 + " ms");
            check("the last clip is there", has(all, "Film clip 300 of 300"), "" + all.size());
            check("so is the title at the far end", has(all, "END"), "" + all.size());
            check("a heading for the film and one for the layer", headings().size() >= 2, "" + headings());
            readerOn();                         // Android gives a reader's focus only while a reader is on
            AccessibilityNodeInfo last = thing("Film clip 300 of 300");
            check("the reader can come to the last clip", last != null && last.isVisibleToUser()
                    && last.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS), "" + last);
            Thread.sleep(1500);
            shot("long-film-last-clip");
            android.graphics.Rect r = new android.graphics.Rect();
            AccessibilityNodeInfo now = thing("Film clip 300 of 300");
            if (now != null) now.getBoundsInScreen(r);
            check("and it slides into view", r.width() > 20, "" + r);
        }
        assertTrue("" + wrong, wrong.isEmpty());
    }

    private void started(ActivityScenario<FaditorEditorActivity> sc) throws Exception {
        a = activity(sc);
        Thread.sleep(5000);
        t = (EditorTimelineView) field(a, "editorTimeline");
    }

    // ── the walk ─────────────────────────────────────────────────────────────────────────────────────────────────

    private void reads() throws Exception {
        List<String> all = words();
        for (String s : all) MotionEmu.log("SAYS  " + s);
        check("the playhead comes first, then the film", all.size() > 1 && all.get(0).startsWith("Playhead")
                && all.get(1).equals("Film, 3 clips"), "" + all);
        check("a clip by its name, time and length",
                all.contains("Film clip 2 of 3, beach. Starts at 3 seconds, 3 seconds long"), "" + all);
        check("clips in order", at(all, "Film clip 1 of 3") < at(all, "Film clip 2 of 3")
                && at(all, "Film clip 2 of 3") < at(all, "Film clip 3 of 3"), "" + all);
        check("a layer by its kind and number of items", has(all, "of 2, title, 4 items"), "" + all);
        check("its items in order of time", at(all, "ONE") > at(all, "Film clip 3 of 3") && at(all, "ONE") < at(all, "TWO")
                && at(all, "TWO") < at(all, "THREE"), "" + all);
        check("who it is kept together with", has(all, "ONE. Starts at 0.5 seconds, 1.5 seconds long. Together with 1 other"), "" + all);
        check("what it follows", has(all, "HAT") && all.get(at(all, "HAT")).endsWith("Follows TWO"), "" + all);
        check("the sound after the layers", at(all, "Sound 1 of 1, 1 item") > at(all, "THREE") && has(all, "voice"), "" + all);
        check("headings to skip by", headings().size() == 4, "" + headings());
        for (AccessibilityNodeInfo n : things()) {
            if (!n.isVisibleToUser()) check("in sight of the reader: " + n.getContentDescription(), false, "hidden");
        }
    }

    private void playhead() throws Exception {
        seek(0);
        ask("Playhead", "Next cut");
        check("next cut goes to the second clip", playheadMs() == 3000, "" + playheadMs());
        check("and says the time", said("3 seconds"), "" + said);
        ask("Playhead", "Next bookmark");
        check("next bookmark", playheadMs() == 5000, "" + playheadMs());
        ask("Playhead", "Previous bookmark");
        check("previous bookmark", playheadMs() == 1000, "" + playheadMs());
        said.clear();
        ask("Playhead", "Previous cut");
        ask("Playhead", "Previous cut");
        check("no cut before the first is said", said("No more that way"), "" + said);
        AccessibilityNodeInfo n = thing("Playhead");
        if (n != null) n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        Thread.sleep(900);
        check("a swipe up is one second", playheadMs() == 1000, "" + playheadMs());
    }

    private void picks() throws Exception {
        int steps = undos();
        press("TWO");
        check("picking a title", selected("TWO"), "" + said);
        check("is said", said("Picked"), "" + said);
        shot("title-picked");
        press("Film clip 2 of 3");
        check("then a clip, and only the clip", selected("Film clip 2 of 3") && !selected("TWO"), "");
        press("ONE");
        check("one of a group picks the group", selected("ONE") && selected("voice") && said("Together with 1 other. Picked"), "" + said);
        shot("group-picked");
        check("picking changes nothing", undos() == steps, "" + (undos() - steps));
    }

    /** ACC-1h: a title's, a sound's and a film clip's keyframes, heard, come to and changed. */
    private void keyframes() throws Exception {
        onMain(() -> {
            t.picked().setPicking(false);                          // the group picked before; else a press adds or takes away
            com.fadcam.ui.faditor.keyframe.KeyframeSet k = title("THREE").getKeyframes();
            com.fadcam.ui.faditor.keyframe.Easing e = com.fadcam.ui.faditor.keyframe.Easing.LINEAR;
            k.getOrCreate("x").put(0, .2f, e);
            k.getOrCreate("x").put(600, .8f, e);
            k.getOrCreate("scale").put(600, 1.5f, e);
            clip(a, "voice").setVolumeKeyframes(Arrays.asList(new AudioClip.VolumeKeyframe(0, 1f), new AudioClip.VolumeKeyframe(1000, .5f)));
            Clip beach = timeline(a).getClip(1);
            beach.setOpacityKeyframes(Arrays.asList(new Clip.OpacityKeyframe(0, 0f), new Clip.OpacityKeyframe(1000, 1f)));
            beach.getOrCreateSpineTransform().getOrCreate("rotation").put(2000, 20f, e);
            t.invalidate();
        });
        Thread.sleep(1200);                                        // the reader is told of a change a moment after it
        String start = keys();
        int steps = undos();
        check("a thing says how many keyframes it has", has(words(), "THREE. Starts at 4 seconds, 1 second long. 2 keyframes"), "" + words());
        check("only a picked thing's are stops of their own", !has(words(), "Keyframe 1 of 2, position"), "" + words());
        press("THREE");
        List<String> all = words();
        for (String s : all) if (s.contains("eyframe")) MotionEmu.log("SAYS  " + s);
        check("then each comes right after it, by what it holds and when",
                at(all, "Keyframe 1 of 2, position. At 4 seconds") == at(all, "THREE") + 1
                && at(all, "Keyframe 2 of 2, position and size. At 4.6 seconds") == at(all, "THREE") + 2, "" + all);
        shot("title-keyframes");
        press("Keyframe 2 of 2");
        check("a press goes to it", playheadMs() == 4600 && said("4.6 seconds"), playheadMs() + " " + said);

        said.clear();
        ask("Keyframe 2 of 2", "Earlier");
        check("a step earlier is a tenth of a second, for all it holds", keys().contains("THREE x0,500 scale500"), keys());
        check("and its time is said", said("Moved to 4.5 seconds"), "" + said);
        one("moving a title's keyframe", start, steps, this::keys);

        said.clear();
        ask("Keyframe 1 of 2", "Earlier");
        check("the first cannot leave its title", said("No room to go earlier") && undos() == steps && keys().equals(start), said + " " + keys());

        seek(4300);
        ask("Keyframe 2 of 2", "Bring to the playhead");
        check("brought to the playhead", keys().contains("THREE x0,300 scale300"), keys());
        one("bringing it there", start, steps, this::keys);

        said.clear();
        ask("Keyframe 2 of 2", "Delete");
        check("deleted, and said", keys().contains("THREE x0 ") && said("Deleted"), keys() + said);
        one("deleting a title's keyframe", start, steps, this::keys);

        press("Film clip 2 of 3");
        check("a film clip's too", has(words(), "Keyframe 1 of 3, opacity. At 3 seconds") && has(words(), "Keyframe 3 of 3, rotation. At 5 seconds"), "" + words());
        ask("Keyframe 2 of 3", "Later");
        check("moved with the clip's own clock", keys().contains("film 0,1100 rotation2000"), keys());
        one("moving a clip's keyframe", start, steps, this::keys);
        ask("Keyframe 3 of 3", "Delete");
        check("its turn is gone", keys().contains("film 0,1000 ;"), keys());
        one("deleting a clip's keyframe", start, steps, this::keys);
        shot("clip-keyframes");

        press("voice");
        said.clear();
        check("a sound's volume is heard", has(words(), "Keyframe 2 of 2, volume. At 1.5 seconds. Volume 50 percent"), "" + words());
        ask("Keyframe 2 of 2", "Louder");
        check("louder by a tenth", keys().contains("voice 0=100,1000=60") && said("Volume 60 percent"), keys() + said);
        one("a louder keyframe", start, steps, this::keys);
        ask("Keyframe 2 of 2", "Later");
        check("a sound's keyframe moves", keys().contains("voice 0=100,1100=50"), keys());
        one("moving a sound's keyframe", start, steps, this::keys);

        onMain(() -> {                                              // as it was, for what follows
            for (String n : new String[]{"x", "scale"}) title("THREE").getKeyframes().removeProperty(n);
            clip(a, "voice").setVolumeKeyframes(new ArrayList<>());
            timeline(a).getClip(1).setOpacityKeyframes(new ArrayList<>());
            timeline(a).getClip(1).setSpineTransform(null);
            t.invalidate();
        });
    }

    private TextOverlayItem title(String text) {
        for (TextOverlayItem o : timeline(a).getTextOverlays()) if (text.equals(o.getText())) return o;
        throw new AssertionError("no " + text);
    }

    /** Every keyframe there is, as kept in the project. */
    private String keys() {
        StringBuilder b = new StringBuilder();
        onMain(() -> {
            b.append("THREE ");
            tracks(b, title("THREE").getKeyframes());
            b.append("; film ");
            List<String> at = new ArrayList<>();
            for (Clip.OpacityKeyframe k : timeline(a).getClip(1).getOpacityKeyframes()) at.add("" + k.timeMs);
            b.append(String.join(",", at)).append(' ');
            tracks(b, timeline(a).getClip(1).getSpineTransform());
            b.append("; voice ");
            at.clear();
            for (AudioClip.VolumeKeyframe k : clip(a, "voice").getVolumeKeyframes()) at.add(k.timeMs + "=" + Math.round(k.volume * 100));
            b.append(String.join(",", at));
        });
        return b.toString();
    }

    private static void tracks(StringBuilder b, com.fadcam.ui.faditor.keyframe.KeyframeSet set) {
        if (set == null) return;
        for (com.fadcam.ui.faditor.keyframe.KeyframeTrack k : set.tracks()) {
            List<String> at = new ArrayList<>();
            for (com.fadcam.ui.faditor.keyframe.Keyframe f : k.keyframes) at.add("" + f.timeMs);
            if (!at.isEmpty()) b.append(k.property).append(String.join(",", at)).append(' ');
        }
    }

    private void movesAndSplits() throws Exception {
        String start = state();
        int steps = undos();

        ask("TWO", "Later");
        check("a step later is half a second", titleStart("TWO") == 3000, "" + titleStart("TWO"));
        check("and the new time is said", said("Moved to 3 seconds"), "" + said);
        one("moving a title", start, steps);

        said.clear();
        ask("FOUR", "Earlier");
        check("a neighbour stops it", titleStart("FOUR") == 5000 && said("No room to go earlier"), titleStart("FOUR") + " " + said);
        check("and that is no step", undos() == steps, "" + (undos() - steps));

        long voice = clip(a, "voice").getOffsetMs();
        said.clear();
        ask("ONE", "Later");
        check("a group moves as one", titleStart("ONE") == 1000 && clip(a, "voice").getOffsetMs() == voice + 500,
                titleStart("ONE") + " " + clip(a, "voice").getOffsetMs());
        check("who goes with it is said first", said("Together with 1 other. Moved to 1 second"), "" + said);
        one("moving a group", start, steps);

        said.clear();
        ask("Film clip 1 of 3", "Later");
        check("a clip changes places with the next", has(words(), "Film clip 1 of 3, beach"), "" + words());
        check("and its new place is said", said("Moved to place 2 of 3, at 3 seconds"), "" + said);
        one("moving a clip", start, steps);

        said.clear();
        ask("Film clip 3 of 3", "Later");
        check("the last clip has nowhere to go", said("No room to go later") && undos() == steps, "" + said);

        seek(2900);
        check("split is offered only under the playhead", offers("TWO", "Split at the playhead")
                && !offers("THREE", "Split at the playhead"), "" + labels(thing("TWO")));
        said.clear();
        ask("TWO", "Split at the playhead");
        check("a title splits in two", titles("TWO") == 2 && said("Split in two"), titles("TWO") + " " + said);
        one("splitting a title", start, steps);

        seek(4000);
        said.clear();
        ask("Film clip 2 of 3", "Split at the playhead");
        check("a clip splits in two", has(words(), "Film clip 4 of 4") && said("Split in two"), "" + said);
        one("splitting a clip", start, steps);

        said.clear();
        ask("THREE", "Delete");
        agree();
        check("a title is deleted", titles("THREE") == 0 && said("Deleted"), titles("THREE") + " " + said);
        one("deleting a title", start, steps);

        said.clear();
        ask("ONE", "Delete");
        shot("delete-question");
        check("who goes with it is said before anything goes", said("Together with 1 other") && titles("ONE") == 1, "" + said);
        agree();
        check("a group is deleted", titles("ONE") == 0 && timeline(a).getAudioClips().isEmpty(), state());
        one("deleting a group", start, steps);
    }

    private void trims() throws Exception {
        String start = state();
        int steps = undos();

        said.clear();
        ask("TWO", "Start later");
        check("a title's start later, down to the shortest it can be", state().contains("TWO=2900-3400"), state());
        check("and its new time is said", said("Starts at 2.9 seconds, 0.5 seconds long"), "" + said);
        one("trimming a title's start", start, steps);

        said.clear();
        ask("TWO", "End later");
        check("a title's end a step later", state().contains("TWO=2500-3900"), state());
        one("trimming a title's end", start, steps);

        said.clear();
        ask("THREE", "End later");
        check("a neighbour stops the end", state().equals(start) && said("It cannot go further that way"), state() + said);
        check("and that is no step", undos() == steps, "" + (undos() - steps));

        said.clear();
        ask("ONE", "Start later");
        check("one of a group is trimmed alone", state().contains("ONE=1000-2000") && state().contains("voice=500"), state());
        one("trimming one of a group", start, steps);

        said.clear();
        ask("voice", "Start later");
        check("a sound's start a step later", state().contains("voice=1000"), state());
        check("the sound got shorter, not moved", said("Starts at 1 second, 1.5 seconds long"), "" + said);
        one("trimming a sound's start", start, steps);
        ask("voice", "End earlier");
        check("a sound's end a step earlier", has(words(), "voice. Starts at 0.5 seconds, 1.5 seconds long"), "" + words());
        one("trimming a sound's end", start, steps);
        said.clear();
        ask("voice", "End later");
        check("no more sound than its file has", state().equals(start) && said("It cannot go further that way"), state() + said);

        said.clear();
        ask("Film clip 2 of 3", "End earlier");
        check("a clip's end a step earlier", has(words(), "beach. Starts at 3 seconds, 2.5 seconds long"), "" + words());
        check("and said", said("Starts at 3 seconds, 2.5 seconds long"), "" + said);
        shot("clip-trimmed");
        one("trimming a clip", start, steps);
        ask("Film clip 2 of 3", "End later");
        check("a clip's end a step later", has(words(), "beach. Starts at 3 seconds, 3.5 seconds long"), "" + words());
        one("making a clip longer", start, steps);

        ask("HAT", "Lock");
        said.clear();
        ask("HAT", "Start later");
        shot("locked-question");
        check("a locked title asks first", state().equals(start) && !said("Starts at"), state() + said);
        agree();
        check("and then it is trimmed", state().contains("HAT=2900-3400"), state());
        back(start, steps);
    }

    private void transitions() throws Exception {
        int steps = undos();
        check("no transition is told where there is none", !has(words(), "Transition"), "" + words());
        check("none can be added after the last clip", !offers("Film clip 3 of 3", "Add a transition after it"), "");
        said.clear();
        ask("Film clip 1 of 3", "Add a transition after it");
        String told = "Transition, cross dissolve, 0.6 seconds long, between film clips 1 and 2";
        check("a transition is added and told", has(words(), told) && said(told), words() + " " + said);
        List<String> all = words();
        check("it is read between its two clips", at(all, "Film clip 1 of 3") < at(all, told) && at(all, told) < at(all, "Film clip 2 of 3"), "" + all);
        check("one step", undos() == steps + 1, "" + (undos() - steps));
        check("a second is not offered there", !offers("Film clip 1 of 3", "Add a transition after it"), "");
        shot("transition-added");

        said.clear();
        ask("Transition", "Longer");
        check("longer by a tenth", has(words(), "cross dissolve, 0.7 seconds") && said("0.7 seconds"), words() + " " + said);
        check("one more step", undos() == steps + 2, "" + (undos() - steps));
        ask("Transition", "Shorter");
        ask("Transition", "Shorter");
        check("and shorter", has(words(), "cross dissolve, 0.5 seconds"), "" + words());

        said.clear();
        ask("Transition", "Change the kind");
        shot("which-kind");
        choose("Fade to black");
        check("another kind, and told", has(words(), "Transition, fade out to black, 0.5 seconds") && said("fade out to black"), words() + " " + said);
        check("the kind is one step", undos() == steps + 5, "" + (undos() - steps));

        press("Transition");
        check("it can be picked", selected("Transition") && said("Picked"), "" + said);
        shot("transition-picked");
        said.clear();
        ask("Transition", "Delete");
        check("it is deleted, the clips stay", !has(words(), "Transition") && said("Deleted") && has(words(), "Film clip 3 of 3"), words() + " " + said);
        undo();
        check("Undo brings it back", has(words(), "Transition, fade out to black, 0.5 seconds"), "" + words());
        while (undos() > steps) undo();
        check("and Undo takes it all away", !has(words(), "Transition"), "" + words());
    }

    private void switches() throws Exception {
        int steps = undos();
        seek(2700);
        said.clear();
        ask("HAT", "Hide");
        check("a title is hidden, and said", has(words(), "HAT") && words().get(at(words(), "HAT")).contains("Hidden") && said("Hidden"), words() + " " + said);
        check("its layer says so too", has(words(), "title, 1 item. Hidden"), "" + words());
        shot("title-hidden");
        check("one step", undos() == steps + 1, "" + (undos() - steps));
        undo();
        check("Undo shows it", !has(words(), "Hidden"), "" + words());

        said.clear();
        ask("Layer " + layerOf("4 items") + " of 2", "Hide");
        check("a whole layer is hidden", count("Hidden") == 5 && said("Hidden"), count("Hidden") + " " + words());
        check("in one step", undos() == steps + 1, "" + (undos() - steps));
        shot("layer-hidden");
        ask("Layer " + layerOf("4 items") + " of 2", "Show");
        check("and shown", count("Hidden") == 0 && said("Shown"), "" + words());
        undo();
        undo();

        ask("Layer " + layerOf("4 items") + " of 2", "Lock");
        check("a whole layer is locked", count("Locked") == 5 && said("Locked"), count("Locked") + " " + words());
        undo();
        check("Undo unlocks it", count("Locked") == 0, "" + words());

        check("a layer with no sound cannot be muted", !offers("Layer 1 of 2", "Mute"), "");
        ask("Sound 1 of 1", "Mute");
        check("a sound lane is muted", has(words(), "Sound 1 of 1, 1 item. Muted") && said("Muted"), words() + " " + said);
        shot("sound-muted");
        check("one step", undos() == steps + 1, "" + (undos() - steps));
        ask("Sound 1 of 1", "Sound on");
        check("and heard again", count("Muted") == 0 && said("Sound on"), "" + words());
        undo();
        undo();
        check("a sound cannot be hidden", !offers("voice", "Hide") && offers("voice", "Lock"), "" + labels(thing("voice")));
    }

    /** The number of the layer that says this. */
    private int layerOf(String part) {
        for (String w : words()) if (w.startsWith("Layer ") && w.contains(part)) return w.charAt(6) - '0';
        return 0;
    }

    private int count(String part) {
        int n = 0;
        for (String w : words()) if (w.contains(part)) n++;
        return n;
    }

    private void undo() throws Exception {
        onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
        Thread.sleep(1500);
    }

    private void back(String start, int steps) throws Exception {
        for (int i = 0; i < 5 && undos() > steps; i++) undo();
        check("Undo takes it back", start.equals(state()), state() + " was " + start);
    }

    /** A row of the app's own list, pressed as a reader presses it. */
    private void choose(String row) throws Exception {
        AccessibilityNodeInfo root = ui().getRootInActiveWindow();
        List<AccessibilityNodeInfo> found = root == null ? new ArrayList<>() : root.findAccessibilityNodeInfosByText(row);
        AccessibilityNodeInfo n = found.isEmpty() ? null : found.get(0);
        while (n != null && !n.isClickable()) n = n.getParent();
        check("there is a row " + row, n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK), "" + found.size());
        Thread.sleep(2000);
    }

    // ── as a reader ──────────────────────────────────────────────────────────────────────────────────────────────

    /** Everything the timeline offers, in the order it is read. */
    private List<AccessibilityNodeInfo> things() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        AccessibilityNodeInfo n = timelineNode();
        if (n == null) return out;
        for (int i = 0; i < n.getChildCount(); i++) if (n.getChild(i) != null) out.add(n.getChild(i));
        return out;
    }

    /** The timeline as the reader finds it: by walking the window from its top, as a reader does. */
    private AccessibilityNodeInfo timelineNode() {
        AccessibilityNodeInfo root = ui().getRootInActiveWindow();
        java.util.ArrayDeque<AccessibilityNodeInfo> todo = new java.util.ArrayDeque<>();
        if (root != null) todo.add(root);
        StringBuilder met = new StringBuilder();
        while (!todo.isEmpty()) {
            AccessibilityNodeInfo n = todo.poll();
            String id = String.valueOf(n.getViewIdResourceName());
            if (id.endsWith("/editor_timeline_view")) return n;
            if (met.length() < 3000) met.append(id.substring(id.indexOf('/') + 1)).append('(').append(n.getChildCount()).append(") ");
            for (int i = 0; i < n.getChildCount(); i++) if (n.getChild(i) != null) todo.add(n.getChild(i));
        }
        if (!lost) MotionEmu.log("INFO  no timeline in " + (root == null ? "no window" : root.getPackageName()) + ": " + met);
        lost = true;
        return null;
    }
    private boolean lost;

    private List<String> words() {
        List<String> out = new ArrayList<>();
        for (AccessibilityNodeInfo n : things()) out.add(String.valueOf(n.getContentDescription()));
        return out;
    }

    private List<String> headings() {
        List<String> out = new ArrayList<>();
        for (AccessibilityNodeInfo n : things()) if (n.isHeading()) out.add(String.valueOf(n.getContentDescription()));
        return out;
    }

    private AccessibilityNodeInfo thing(String starts) {
        for (AccessibilityNodeInfo n : things()) if (String.valueOf(n.getContentDescription()).startsWith(starts)) return n;
        return null;
    }

    private static int at(List<String> all, String part) {
        for (int i = 0; i < all.size(); i++) if (all.get(i).contains(part)) return i;
        return -1;
    }

    private static boolean has(List<String> all, String part) { return at(all, part) >= 0; }

    private boolean said(String what) {
        for (String s : said) if (s.contains(what)) return true;
        return false;
    }

    private boolean selected(String starts) {
        AccessibilityNodeInfo n = thing(starts);
        return n != null && n.isSelected();
    }

    private static List<String> labels(AccessibilityNodeInfo n) {
        List<String> out = new ArrayList<>();
        if (n != null) for (AccessibilityNodeInfo.AccessibilityAction x : n.getActionList()) out.add(String.valueOf(x.getLabel()));
        return out;
    }

    private boolean offers(String starts, String label) { return labels(thing(starts)).contains(label); }

    private void press(String starts) throws Exception {
        said.clear();
        AccessibilityNodeInfo n = thing(starts);
        check("there is a " + starts + " to press", n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK), "" + words());
        Thread.sleep(1200);
    }

    private void ask(String starts, String label) throws Exception {
        AccessibilityNodeInfo n = thing(starts);
        if (n != null) {
            for (AccessibilityNodeInfo.AccessibilityAction x : n.getActionList()) {
                if (!label.contentEquals(String.valueOf(x.getLabel()))) continue;
                n.performAction(x.getId());
                Thread.sleep(1500);
                return;
            }
        }
        check(starts + " offers " + label, false, "" + labels(n));
    }

    private void readerOn() throws Exception {
        android.accessibilityservice.AccessibilityServiceInfo me = ui().getServiceInfo();
        me.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE;
        ui().setServiceInfo(me);
        android.view.accessibility.AccessibilityManager m = a.getSystemService(android.view.accessibility.AccessibilityManager.class);
        for (int i = 0; i < 20 && !m.isTouchExplorationEnabled(); i++) Thread.sleep(250);
        MotionEmu.log("INFO  reader on: " + m.isTouchExplorationEnabled());
    }

    /** The app's own question, if there is one: the button that goes ahead ("Remove", "Delete"). */
    private void agree() throws Exception {
        AccessibilityNodeInfo root = ui().getRootInActiveWindow();
        if (root == null || timelineNode() != null) return;
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId("android:id/button1")) {
            n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        Thread.sleep(1800);
    }

    // ── what is so ───────────────────────────────────────────────────────────────────────────────────────────────

    private void one(String what, String start, int steps) throws Exception { one(what, start, steps, this::state); }

    private void one(String what, String start, int steps, java.util.function.Supplier<String> now) throws Exception {
        check(what + " is one step", undos() == steps + 1, (undos() - steps) + " steps");
        for (int i = 0; i < 4 && undos() > steps; i++) {
            onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
            Thread.sleep(1500);
        }
        check("Undo takes back " + what, start.equals(now.get()), now.get() + " was " + start);
    }

    private int undos() { return ((UndoManager) field(a, "undoManager")).getUndoCount(); }

    private String state() {
        StringBuilder b = new StringBuilder();
        List<String> rest = new ArrayList<>();                  // the film's order counts, a list's does not
        onMain(() -> {
            Timeline tl = timeline(a);
            for (Clip c : tl.getClips()) b.append(com.fadcam.ui.faditor.model.SpineTail.isAutoBlank(c) ? "tail "
                    : c.getId().substring(0, 4) + ":" + c.getInPointMs() + "-" + c.getOutPointMs() + " ");
            for (TextOverlayItem o : tl.getTextOverlays()) rest.add(o.getText() + "=" + o.getStartMs() + "-" + o.getEndMs());
            for (AudioClip c : tl.getAudioClips()) rest.add(c.getLabel() + "=" + c.getOffsetMs());
        });
        java.util.Collections.sort(rest);
        return b + String.join(" ", rest);
    }

    private long titleStart(String text) {
        for (TextOverlayItem o : timeline(a).getTextOverlays()) if (text.equals(o.getText())) return o.getStartMs();
        return -1;
    }

    private int titles(String text) {
        int n = 0;
        for (TextOverlayItem o : timeline(a).getTextOverlays()) if (text.equals(o.getText())) n++;
        return n;
    }

    private long playheadMs() { return t.getPlayheadPositionMs(); }

    private void seek(long ms) throws Exception {
        onMain(() -> t.seekToTimelineMs(ms));
        Thread.sleep(1200);
    }

    private void check(String what, boolean ok, String got) {
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + what + (ok ? "" : " [" + got + "]"));
        if (!ok) wrong.add(what + " [" + got + "]");
    }

    private void shot(String what) throws Exception {
        StudioSoundOnlyTest.shot(p, String.format(java.util.Locale.US, "%02d-%s", ++shots, what));
    }

    // ── the project ──────────────────────────────────────────────────────────────────────────────────────────────

    private void project() throws Exception {
        p = new FaditorProject("TEST-reader");
        Timeline tl = p.getTimeline();
        tl.addClip(picture("a", 0xFFC82828, 3000));
        Clip beach = picture("b", 0xFF28963C, 3000);
        beach.setName("beach");
        tl.addClip(beach);
        tl.addClip(picture("c", 0xFF2846C8, 3000));
        TextOverlayItem one = title(tl, "ONE", "L1", 500, 2000);
        TextOverlayItem two = title(tl, "TWO", "L1", 2500, 3400);
        title(tl, "THREE", "L1", 4000, 5000);
        title(tl, "FOUR", "L1", 5000, 6000);
        TextOverlayItem hat = title(tl, "HAT", "L2", 2500, 3400);
        SpaceLink link = SpaceLink.capture(two, 2500, 9f / 16f);
        hat.setSpaceLink(link);
        AudioClip v = sound("voice", "v", 500, 2000, false);
        v.setFreeOfFilm(true);
        tl.addAudioClip(v, false);
        Together.join(tl, Arrays.asList(one.getId(), v.getId()));
    }

    private static Clip picture(String name, int colour, long ms) throws Exception {
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_reader_" + name + ".png");
        Bitmap b = Bitmap.createBitmap(180, 320, Bitmap.Config.ARGB_8888);
        b.eraseColor(colour);
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Clip c = new Clip(Uri.fromFile(f), 3_600_000);
        c.setImageClip(true);
        c.setInPointMs(0);
        c.setOutPointMs(ms);
        return c;
    }

    private static TextOverlayItem title(Timeline tl, String text, String lane, long from, long to) {
        TextOverlayItem o = new TextOverlayItem(text, 0xFFFFFFFF, 0.5f, 0.4f, 0.09f, 0f);
        o.setTimeRange(from, to);
        o.setLayerId(lane);
        tl.addTextOverlay(o);
        return o;
    }
}
