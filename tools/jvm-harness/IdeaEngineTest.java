import com.fadcam.ui.faditor.ai.joybot.ChapterTitles;
import com.fadcam.ui.faditor.ai.joybot.Idea;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;
import com.fadcam.ui.faditor.ai.joybot.Outcome;
import com.fadcam.ui.faditor.ai.joybot.Fillers;
import com.fadcam.ui.faditor.ai.joybot.ProjectFacts;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Joybot's suggestion tree (plan B3). What it must get right:
 * the most useful idea first, never more than three, "Something else?" always last, quiet ideas
 * stay quiet, offline shows only what works offline, and every number in his sentence is one the
 * project actually holds.
 *
 * Run: bash tools/jvm-harness/run-ideas.sh
 */
public class IdeaEngineTest {

    static int pass = 0, fail = 0;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   " + detail); }
    }

    static void eq(String what, Object want, Object got) {
        check(what, String.valueOf(want).equals(String.valueOf(got)), "want=" + want + " got=" + got);
    }

    /** A natural question must find the topic with this id. */
    static void helpIs(String question, String wantId) {
        com.fadcam.ui.faditor.ai.joybot.HelpBook.Topic t =
                com.fadcam.ui.faditor.ai.joybot.HelpBook.find(question);
        eq("help: " + question, wantId, t == null ? null : t.id);
    }

    static final Set<String> FLOWS = new HashSet<>(Arrays.asList(IdeaEngine.FLOW_SLIDE));
    static final Set<String> NONE = new HashSet<>();

    static ProjectFacts.ClipFacts video(String id, String name, long ms) {
        ProjectFacts.ClipFacts c = new ProjectFacts.ClipFacts();
        c.id = id; c.name = name; c.durationMs = ms;
        return c;
    }

    static ProjectFacts.ClipFacts transcribed(String id, String name, long ms, int words) {
        ProjectFacts.ClipFacts c = video(id, name, ms);
        c.hasTranscript = true; c.words = words; c.speechMs = ms; c.captionsOn = true;
        c.synthesized = true;
        return c;
    }

    static ProjectFacts facts(ProjectFacts.ClipFacts... spine) {
        ProjectFacts f = new ProjectFacts();
        f.projectName = "Interview";
        f.titleAtStart = true;
        for (ProjectFacts.ClipFacts c : spine) f.spine.add(c);
        return f;
    }

    static String labels(IdeaEngine.Offer o) {
        StringBuilder sb = new StringBuilder();
        for (Idea i : o.ideas) { if (sb.length() > 0) sb.append(" | "); sb.append(i.label); }
        return sb.toString();
    }

    static String last(IdeaEngine.Offer o) { return o.ideas.get(o.ideas.size() - 1).label; }

    public static void main(String[] args) {
        // ── empty project ────────────────────────────────────────────────
        {
            ProjectFacts f = new ProjectFacts();
            f.projectName = "Untitled 3";
            IdeaEngine.Offer o = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("empty: opener", "“Untitled 3” is empty. Want a hand getting started?", o.opener);
            eq("empty: buttons", "Make an intro slide | Record something | Something else?", labels(o));
            check("empty: hasIdea", o.hasIdea(), "");
            IdeaEngine.Offer o2 = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, NONE, NONE);
            eq("empty, slide flow not built: no slide button", "Record something | Something else?", labels(o2));
        }

        // ── one clip, sound, no words ────────────────────────────────────
        {
            ProjectFacts f = facts(video("c1", "Take 2", 90_000));
            IdeaEngine.Offer o = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("untranscribed: first button", "Transcribe this", o.ideas.get(0).label);
            eq("untranscribed: second button", "Add captions", o.ideas.get(1).label);
            eq("untranscribed: opener", "“Take 2” has sound but no words yet. Want me to transcribe it?", o.opener);
            Idea t = o.ideas.get(0);
            eq("transcribe is direct", Idea.Kind.DIRECT, t.kind);
            eq("transcribe step", "generate_transcript{clipId=c1, engine=whisper}", t.steps.get(0));
            eq("captions = transcribe then switch on", 2, o.ideas.get(1).steps.size());
            eq("last is Something else", "Something else?", last(o));
        }

        // ── muted, still and short clips are not speech ──────────────────
        {
            ProjectFacts.ClipFacts muted = video("m", "Muted", 60_000); muted.muted = true;
            ProjectFacts.ClipFacts still = video("s", "Photo", 5_000); still.still = true;
            ProjectFacts.ClipFacts tiny = video("t", "Blip", 1_500);
            IdeaEngine.Offer o = IdeaEngine.offer(facts(muted, still, tiny), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("no transcribe for muted/still/short", !labels(o).contains("Transcribe"), labels(o));
        }

        // ── several clips ────────────────────────────────────────────────
        {
            IdeaEngine.Offer o = IdeaEngine.offer(facts(video("a", "A", 10_000), video("b", "B", 10_000),
                    video("c", "C", 10_000)), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("three untranscribed: label", "Transcribe all 3", o.ideas.get(0).label);
            eq("three untranscribed: three steps", 3, o.ideas.get(0).steps.size());
            eq("three untranscribed: opener", "3 of your clips have sound but no words yet. Want me to transcribe them?", o.opener);
            eq("three ideas + something else", 4, o.ideas.size());
        }

        // ── the cap: a project with far more than three things to suggest ──
        {
            ProjectFacts.ClipFacts c = transcribed("c1", "Talk", 600_000, 1500);
            c.fillersLeft = 3; c.captionsOn = false; c.silencesLeft = 2; c.silenceLeftMs = 3000;
            ProjectFacts f = facts(c, video("c2", "B", 10_000), video("c3", "C", 10_000));
            f.titleAtStart = false; f.online = true; f.brollAssets = 2;
            IdeaEngine.Offer o = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("busy project: capped at three + something else", 4, o.ideas.size());
            eq("busy project: best first (a 10-minute untidied talk leads, P002)", "Edit this as a talk", o.ideas.get(0).label);
            eq("busy project: something else last", "Something else?", last(o));
        }

        // ── ums ──────────────────────────────────────────────────────────
        {
            ProjectFacts.ClipFacts c = transcribed("c1", "Talk", 120_000, 300);
            c.fillersLeft = 12; c.fillersMarked = 12;
            IdeaEngine.Offer o = IdeaEngine.offer(facts(c), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("fillers: first", "Cut the ums", o.ideas.get(0).label);
            eq("fillers: opener quotes the count",
                    "“Talk” still has 12 filler words (um, uh) in it. Want me to cut them?", o.opener);
            eq("fillers: undo label", "Cut 12 filler words", o.ideas.get(0).undoLabel);
            // 12-22: help's "Do it for me" is there for any job this project allows, not only the three buttons shown.
            c.captionsOn = false;
            o = IdeaEngine.offer(facts(c), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("help can do: cut the ums", "cut_ums", o.canDo("cut_ums").key);
            eq("help can do: captions from the words already there", "captions_on", o.canDo("captions_new").key);
            eq("help can do: long pauses when none are marked", "tighten",
                    o.canDo("silences") == null ? null : o.canDo("silences").key);
            eq("help can do: nothing it can't", null, o.canDo("transitions"));
            Set<String> away = new HashSet<>(Arrays.asList("captions_on"));
            eq("help can do: a button put away still answers when asked", "captions_on",
                    IdeaEngine.offer(facts(c), IdeaEngine.Room.STUDIO, FLOWS, away).canDo("captions_new").key);
            // 12-22 (BOT2-j): asked in words, a job is about the whole video: every clip it applies to, as one job.
            {
                ProjectFacts.ClipFacts d = transcribed("c9", "Second", 120_000, 300);
                d.fillersLeft = 3; d.fillersMarked = 3; d.captionsOn = false;
                IdeaEngine.Offer both = IdeaEngine.offer(facts(c, d), IdeaEngine.Room.STUDIO, FLOWS, NONE);
                eq("help can do: the ums in both clips, one job", 2, both.canDo("cut_ums").steps.size());
                eq("help can do: captions on both clips, one job", 2, both.canDo("captions_new").steps.size());
                eq("help can do: one undo, named for all clips", "Cut the ums in all clips", both.canDo("cut_ums").undoLabel);
                com.fadcam.ui.faditor.ai.joybot.Idea was = both.canDo("cut_ums");
                eq("pressed later: only the clip that is still there", "[cut_all_fillers{clipId=c9}]",
                        IdeaEngine.offer(facts(d), IdeaEngine.Room.STUDIO, FLOWS, NONE).now(was, "cut_ums").steps.toString());
                d.fillersLeft = 0;
                eq("pressed later: nothing left, nothing run", null,
                        IdeaEngine.offer(facts(d), IdeaEngine.Room.STUDIO, FLOWS, NONE).now(was, "cut_ums"));
            }
            c.fillersLeft = 1;
            o = IdeaEngine.offer(facts(c), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("fillers: singular", "“Talk” still has 1 filler word (um, uh) in it. Want me to cut it?", o.opener);
            c.fillersLeft = 0; c.synthesized = false;
            o = IdeaEngine.offer(facts(c), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("no visible ums, not synthesized: offer find", labels(o).contains("Find the ums"), labels(o));
            c.synthesized = true;
            o = IdeaEngine.offer(facts(c), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("synthesized and clean: no um button", !labels(o).contains("ums"), labels(o));
        }

        // ── captions off ─────────────────────────────────────────────────
        {
            ProjectFacts.ClipFacts c = transcribed("c1", "Talk", 30_000, 80); c.captionsOn = false;
            IdeaEngine.Offer o = IdeaEngine.offer(facts(c), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("captions off: first", "Turn on captions", o.ideas.get(0).label);
            eq("captions off: step", "toggle_captions{clipId=c1, enabled=true}", o.ideas.get(0).steps.get(0));
        }

        // ── silences ─────────────────────────────────────────────────────
        {
            ProjectFacts.ClipFacts c = transcribed("c1", "Talk", 30_000, 80);
            c.silencesLeft = 4; c.silenceLeftMs = 9_400;
            IdeaEngine.Offer o = IdeaEngine.offer(facts(c), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("silences: opener", "I found 4 quiet stretches in “Talk” (9 s in all) that are still in.", o.opener);
            c.silencesLeft = 0; c.speechMs = 90_000;
            o = IdeaEngine.offer(facts(c), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("no silences found yet, long talk: tighten offered", labels(o).contains("Tighten the pauses"), labels(o));
            int ti = indexOf(o, "Tighten the pauses");
            eq("tighten = find and cut in one step (found spans are not saved between calls)",
                    "detect_silence{clipId=c1, sensitivity=0.5, cut=true}", ti < 0 ? "-" : String.valueOf(o.ideas.get(ti).steps.get(0)));
            eq("tighten: one step", 1, ti < 0 ? -1 : o.ideas.get(ti).steps.size());
        }

        // ── P002 lecture mode: one card runs the whole edit of a talk ──────
        {
            ProjectFacts.ClipFacts raw = video("c1", "Week 3 lecture", 48 * 60_000);
            IdeaEngine.Offer o = IdeaEngine.offer(facts(raw), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("lecture: a raw 48-minute clip leads with the talk card", "Edit this as a talk", o.ideas.get(0).label);
            eq("lecture: opener says what it will do",
                    "“Week 3 lecture” is a 48-minute talk. Want me to edit it in one go? I'll cut the ums and the dead air,"
                    + " put readable captions on and add chapter titles. One undo takes it all back.", o.opener);
            Idea l = o.ideas.get(0);
            eq("lecture: direct (no model, no key)", Idea.Kind.DIRECT, l.kind);
            eq("lecture: one undo step, named", "Edit Week 3 lecture as a talk", l.undoLabel);
            eq("lecture: steps", "[ai_enhance{}, detect_silence{clipId=c1, sensitivity=0.4, cut=true},"
                    + " set_caption_style{clipId=c1, style=boxed}, auto_chapters{clipId=c1, titles=true}]", String.valueOf(l.steps));
            check("lecture: transcribe still offered beside it", labels(o).contains("Transcribe this"), labels(o));

            IdeaEngine.Offer shortClip = IdeaEngine.offer(facts(video("c1", "Take 2", 4 * 60_000)), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("lecture: not for a four-minute clip", !labels(shortClip).contains("as a talk"), labels(shortClip));

            ProjectFacts.ClipFacts done = transcribed("c1", "Week 3 lecture", 48 * 60_000, 6000);
            IdeaEngine.Offer tidy = IdeaEngine.offer(facts(done), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("lecture: gone once tidied (best-of-both words, captions on)", !labels(tidy).contains("as a talk"), labels(tidy));

            ProjectFacts.ClipFacts muted = video("m", "Silent film", 30 * 60_000); muted.muted = true;
            IdeaEngine.Offer m = IdeaEngine.offer(facts(muted), IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("lecture: not for a muted clip", !labels(m).contains("as a talk"), labels(m));

            IdeaEngine.Offer two = IdeaEngine.offer(facts(video("a", "Part 1", 20 * 60_000), video("b", "Part 2", 25 * 60_000)),
                    IdeaEngine.Room.STUDIO, FLOWS, NONE);
            Idea t2 = two.ideas.get(0);
            eq("lecture: two talks, one card", "Edit this as a talk", t2.label);
            eq("lecture: two talks, ai_enhance once then three steps each", 7, t2.steps.size());
            eq("lecture: two talks, undo", "Edit 2 talks", t2.undoLabel);

            ProjectFacts.ClipFacts hour = video("h", "Seminar", 65 * 60_000);
            check("lecture: an hour reads as hours", IdeaEngine.offer(facts(hour), IdeaEngine.Room.STUDIO, FLOWS, NONE)
                    .opener.contains("a 1 h 5 min talk"), "");

            // the chapter title card's words and place (ChapterTitles)
            eq("title: first words, ums dropped, capital, stops at sentence end",
                    "Now the second law says", ChapterTitles.titleFrom(Arrays.asList("um", "now", "the", "second", "law", "says", "that", "heat")));
            eq("title: sentence end", "Right", ChapterTitles.titleFrom(Arrays.asList("right.", "So", "next")));
            eq("title: trailing comma trimmed", "So entropy", ChapterTitles.titleFrom(Arrays.asList("so", "entropy,")));
            eq("title: only ums = none", "", ChapterTitles.titleFrom(Arrays.asList("um", "uh")));
            eq("timeline: start + loop + (src - in) / speed", 10_000 + 500 + 4_000L,
                    ChapterTitles.toTimeline(10_000, 500, 2_000, 60_000, 2f, 10_000));
            eq("timeline: before the in point = -1", -1L, ChapterTitles.toTimeline(0, 0, 2_000, 60_000, 1f, 1_000));
            eq("timeline: after the out point = -1", -1L, ChapterTitles.toTimeline(0, 0, 2_000, 60_000, 1f, 60_000));
        }

        // ── long talk: chapters; best-60 only online ─────────────────────
        {
            ProjectFacts.ClipFacts c = transcribed("c1", "Lecture", 600_000, 1500);
            ProjectFacts f = facts(c);
            IdeaEngine.Offer off = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("offline: chapters offered", labels(off).contains("Make chapters"), labels(off));
            check("offline: best 60 hidden (needs a key)", !labels(off).contains("best 60"), labels(off));
            eq("chapters opener", "“Lecture” runs 10 minutes. Want chapter markers?", off.opener);
            f.online = true;
            IdeaEngine.Offer on = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("online: best 60 offered", labels(on).contains("Find the best 60 seconds"), labels(on));
        }

        // ── quiet ────────────────────────────────────────────────────────
        {
            ProjectFacts f = facts(video("c1", "Take 2", 90_000));
            Set<String> quiet = new HashSet<>(Arrays.asList("transcribe:c1"));
            IdeaEngine.Offer o = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, quiet);
            check("quiet id hides that idea", !labels(o).contains("Transcribe this"), labels(o));
            eq("next idea moves up and the opener follows it", null, o.opener);
            Set<String> quietKey = new HashSet<>(Arrays.asList("captions_new"));
            o = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, quietKey);
            check("quiet key hides every target", !labels(o).contains("Add captions"), labels(o));
        }

        // ── title ────────────────────────────────────────────────────────
        {
            ProjectFacts.ClipFacts c = transcribed("c1", "Talk", 30_000, 80);
            ProjectFacts f = facts(c); f.titleAtStart = false;
            IdeaEngine.Offer o = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("no title: offered first", "Make a title card", o.ideas.get(0).label);
            eq("no title: opener", "“Interview” starts without a title. Want me to make one?", o.opener);
            eq("title is the slide flow", "slide", o.ideas.get(0).flow);
            f.titleAtStart = true;
            o = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("has title: not offered", !labels(o).contains("title"), labels(o));
        }

        // ── music project ────────────────────────────────────────────────
        {
            ProjectFacts f = new ProjectFacts();
            ProjectFacts.ClipFacts blank = video("b", "Blank (auto)", 200_000); blank.still = true;
            f.spine.add(blank); f.titleAtStart = true;
            ProjectFacts.ClipFacts song = video("s1", "My Song", 200_000); song.audioTrack = true;
            f.audio.add(song);
            IdeaEngine.Offer o = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("audio only: visualizer first", "Make a visualizer", o.ideas.get(0).label);
            eq("visualizer step", "add_visualizer{audioClipId=s1}", o.ideas.get(0).steps.get(0));
            check("lyrics need a key", !labels(o).contains("Lyric"), labels(o));
            f.visualizers = 1;
            o = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("has a visualizer: not offered again", !labels(o).contains("visualizer"), labels(o));
        }

        // ── transitions ──────────────────────────────────────────────────
        {
            IdeaEngine.Offer o = IdeaEngine.offer(facts(
                    transcribed("a", "A", 10_000, 20), transcribed("b", "B", 10_000, 20),
                    transcribed("c", "C", 10_000, 20), transcribed("d", "D", 10_000, 20)),
                    IdeaEngine.Room.STUDIO, FLOWS, NONE);
            int i = indexOf(o, "Add gentle transitions");
            check("4 clips, no transitions: offered", i >= 0, labels(o));
            if (i >= 0) {
                Idea t = o.ideas.get(i);
                eq("one crossfade per seam", 3, t.steps.size());
                eq("first seam", "add_transition{type=CROSS_DISSOLVE, durationMs=400, clipIndex=0}", t.steps.get(0));
                eq("last seam", "add_transition{type=CROSS_DISSOLVE, durationMs=400, clipIndex=2}", t.steps.get(2));
                eq("undo label", "Add 3 crossfades", t.undoLabel);
            }
        }

        // ── sprite sheets: SpriteLab puts them first ─────────────────────
        {
            ProjectFacts.ClipFacts c = transcribed("c1", "Talk", 30_000, 80); c.captionsOn = false;
            ProjectFacts f = facts(c); f.online = true;
            ProjectFacts.SheetFacts s = new ProjectFacts.SheetFacts();
            s.id = "sh1"; s.name = "Dino"; s.cells = 16;
            f.sheets.add(s);
            IdeaEngine.Offer studio = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            eq("studio: captions first", "Turn on captions", studio.ideas.get(0).label);
            IdeaEngine.Offer lab = IdeaEngine.offer(f, IdeaEngine.Room.SPRITELAB, FLOWS, NONE);
            eq("spritelab: name cells first", "Name the cells", lab.ideas.get(0).label);
            eq("spritelab opener", "“Dino” has 16 cells and none of them have names yet.", lab.opener);
            // Owner's Note 20, 12-03: a sprite suggestion whose action then failed. Every sheet idea is words for the
            // model, so its words must bring the sprite tools (cells, animations, place_sprite) with them, in the
            // Studio as in Sprite Lab, for a sheet called plain "Sprite" too.
            {
                ProjectFacts.SheetFacts plain = new ProjectFacts.SheetFacts();
                plain.id = "sh2"; plain.name = "Sprite"; plain.cells = 4;
                f.sheets.add(plain);
                int seen = 0;
                for (IdeaEngine.Room rm : new IdeaEngine.Room[]{IdeaEngine.Room.STUDIO, IdeaEngine.Room.SPRITELAB}) {
                    java.util.List<Idea> all = new java.util.ArrayList<>(IdeaEngine.offer(f, rm, FLOWS, NONE).ideas);
                    for (Idea i : all) {
                        if (!"name_cells".equals(i.key) && !"walk_cycle".equals(i.key)) continue;
                        seen++;
                        check("sheet idea is words for the model: " + i.label, i.kind == Idea.Kind.ASK, String.valueOf(i.kind));
                        java.util.Set<String> fam = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick(i.say);
                        check("sheet idea brings the sprite tools (" + rm + "): " + i.say, fam.contains("sprites"), fam.toString());
                    }
                }
                check("sheet ideas were offered to check", seen >= 2, "seen " + seen);
                f.sheets.remove(plain);
            }
            f.online = false;
            lab = IdeaEngine.offer(f, IdeaEngine.Room.SPRITELAB, FLOWS, NONE);
            check("offline: sheet ideas need a key, hidden", !labels(lab).contains("Name the cells"), labels(lab));
            // VisLab: ideas about the look on screen, never the talking-video tree; no green pulse opener.
            f.online = true;
            IdeaEngine.Offer vis = IdeaEngine.offer(f, IdeaEngine.Room.VISLAB, FLOWS, NONE);
            eq("vislab: kick idea first", "Hit harder on the kick", vis.ideas.get(0).label);
            check("vislab: no Studio ideas", !labels(vis).contains("Turn on captions"), labels(vis));
            check("vislab: no opener", vis.opener == null, String.valueOf(vis.opener));
            // Later ideas appear as the first ones are used (the quiet list), never before.
            Set<String> usedVis = new HashSet<>(Arrays.asList("vislab_kick", "vislab_calm", "vislab_brand", "vislab_layer"));
            IdeaEngine.Offer vis2 = IdeaEngine.offer(f, IdeaEngine.Room.VISLAB, FLOWS, usedVis);
            eq("vislab: after the first four, another look is offered", "Try another look", vis2.ideas.get(0).label);
            check("vislab: first screen unchanged", !labels(vis).contains("Try another look"), labels(vis));
            f.online = false;
            IdeaEngine.Offer visOff = IdeaEngine.offer(f, IdeaEngine.Room.VISLAB, FLOWS, usedVis);
            check("vislab: later ideas need a key (hidden offline)", !labels(visOff).contains("Try another look"), labels(visOff));
            f.online = true;
            Set<String> usedText = new HashSet<>(Arrays.asList("textlab_fire", "textlab_gold", "textlab_deeper", "textlab_save"));
            IdeaEngine.Offer tl = IdeaEngine.offer(f, IdeaEngine.Room.TEXTLAB, FLOWS, usedText);
            eq("textlab: after the first four, another look is offered", "Try another look", tl.ideas.get(0).label);
            eq("textlab: then what the look is made of", "What is this look made of?", tl.ideas.get(1).label);
            check("textlab: first screen has no later idea", !labels(IdeaEngine.offer(f, IdeaEngine.Room.TEXTLAB, FLOWS, NONE)).contains("Try another look"),
                    "");
            // JoyBrush (BOT-1, 10-28): the open drawing's ideas, never the lobby's "Start a project".
            IdeaEngine.Offer jb = IdeaEngine.offer(f, IdeaEngine.Room.JOYBRUSH, FLOWS, NONE);
            eq("joybrush: colour layer first", "A layer to colour on", jb.ideas.get(0).label);
            check("joybrush: no Studio ideas", !labels(jb).contains("Turn on captions"), labels(jb));
            check("joybrush: no lobby ideas", !labels(jb).contains("Start a project"), labels(jb));
            check("joybrush: no opener", jb.opener == null, String.valueOf(jb.opener));
        }

        // ── JoyBrush ideas that read the open drawing (BOT-A9, 11-13) ──
        {
            // Written exactly as JoybotHands.describe() writes it (pinned against the .kt below).
            String one = "Drawing “Cat”, 2048×1536 px.\nLayers, top to bottom (number 1 = bottom):\n"
                    + "★ 1. Sketch — shown, 100%\n★ = the layer being painted on.\n"
                    + "No boards (animation frames need an animation board).\n"
                    + "In hand: Pencil, size 6 px, 100% opacity, colour #000000.";
            com.fadcam.ui.faditor.ai.joybot.DrawingFacts d = com.fadcam.ui.faditor.ai.joybot.DrawingFacts.parse(one);
            check("drawing: parsed", d != null, "");
            eq("drawing: one layer", "[Sketch]", d == null ? null : d.layers.toString());
            check("drawing: no animation", d != null && !d.animation && d.boards == 0, "");
            ProjectFacts f = new ProjectFacts();
            f.online = true;
            f.drawing = d;
            IdeaEngine.Offer o = IdeaEngine.offer(f, IdeaEngine.Room.JOYBRUSH, FLOWS, NONE);
            eq("drawing: one layer, colour layer first", "A layer to colour on", o.ideas.get(0).label);
            check("drawing: the colour layer goes above the named sketch",
                    o.ideas.get(0).say != null && o.ideas.get(0).say.contains("“Sketch”"), String.valueOf(o.ideas.get(0).say));
            check("drawing: no animation yet offers one", labels(o).contains("Start an animation"), labels(o));
            check("drawing: no frames idea without frames", !labels(o).contains("Next frame from this one"), labels(o));

            String anim = "Drawing “Walk”, 1080×1080 px.\nLayers, top to bottom (number 1 = bottom):\n"
                    + "• 3. Colour — shown, 100%\n★ 2. Ink — shown, 100%\n• 1. Rough — hidden, 40%, locked\n"
                    + "★ = the layer being painted on.\n"
                    + "Board “Walk cycle” (animation): 8 frames, on frame 3, 12 fps ★\n"
                    + "In hand: Ink pen, size 4 px, 100% opacity, colour #222222.";
            d = com.fadcam.ui.faditor.ai.joybot.DrawingFacts.parse(anim);
            eq("drawing: layers bottom first", "[Rough, Ink, Colour]", d == null ? null : d.layers.toString());
            check("drawing: one hidden, an 8-frame animation on frame 3", d != null && d.hiddenLayers == 1
                    && d.animation && d.frames == 8 && d.onFrame == 3, "");
            f.drawing = d;
            o = IdeaEngine.offer(f, IdeaEngine.Room.JOYBRUSH, FLOWS, NONE);
            check("drawing: a colour layer exists, so no colour idea", !labels(o).contains("A layer to colour on"), labels(o));
            check("drawing: the hidden layer can come back", labels(o).contains("Show the hidden layer"), labels(o));
            check("drawing: an animation exists, so no Start an animation", !labels(o).contains("Start an animation"), labels(o));
            check("drawing: frames idea names the frame", labels(o).contains("Next frame from this one"), labels(o));

            // later ideas: only once the first ones are used, and only with the drawing read
            Set<String> usedJb = new HashSet<>(Arrays.asList("joybrush_show_hidden", "joybrush_next_frame", "joybrush_whats_here"));
            IdeaEngine.Offer later = IdeaEngine.offer(f, IdeaEngine.Room.JOYBRUSH, FLOWS, usedJb);
            eq("drawing: after the first ones, a shading layer", "A layer for shading", later.ideas.get(0).label);
            eq("drawing: then a brush", "Pick a brush for me", later.ideas.get(1).label);
            check("drawing: first screen has no later idea", !labels(o).contains("A layer for shading"), labels(o));
            com.fadcam.ui.faditor.ai.joybot.DrawingFacts withShading = com.fadcam.ui.faditor.ai.joybot.DrawingFacts.parse(
                    anim.replace("Ink —", "Shading —"));
            ProjectFacts f2 = new ProjectFacts();
            f2.online = true;
            f2.drawing = withShading;
            check("drawing: a layer already called Shading, no shading idea",
                    !labels(IdeaEngine.offer(f2, IdeaEngine.Room.JOYBRUSH, FLOWS, usedJb)).contains("A layer for shading"),
                    labels(IdeaEngine.offer(f2, IdeaEngine.Room.JOYBRUSH, FLOWS, usedJb)));
            f2.drawing = null;
            check("drawing: unread drawing gets no later idea",
                    !labels(IdeaEngine.offer(f2, IdeaEngine.Room.JOYBRUSH, FLOWS, usedJb)).contains("Pick a brush for me"),
                    labels(IdeaEngine.offer(f2, IdeaEngine.Room.JOYBRUSH, FLOWS, usedJb)));

            String single = anim.replace("8 frames, on frame 3", "1 frame, on frame 1");
            f.drawing = com.fadcam.ui.faditor.ai.joybot.DrawingFacts.parse(single);
            o = IdeaEngine.offer(f, IdeaEngine.Room.JOYBRUSH, FLOWS, NONE);
            check("drawing: a one-frame animation gets more frames", labels(o).contains("Add 7 more frames"), labels(o));
            check("drawing: an error text is no drawing",
                    com.fadcam.ui.faditor.ai.joybot.DrawingFacts.parse("JoyBrush isn't open.") == null, "");
            // The format the parser reads, as JoybotHands.describe() builds it.
            try {
                String hands = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                        "joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/JoybotHands.kt")), "UTF-8");
                for (String piece : new String[]{"sb.append(\"Drawing “\")", ".append(\". \").append(l.name)",
                        ".append(\" — \").append(if (l.visible) \"shown\" else \"hidden\")",
                        "sb.append(\"Board “\").append(b.name).append(\"” (\")",
                        ".append(\" frame\").append(if (b.frames.size == 1) \"\" else \"s\")",
                        ".append(\", on frame \").append(at)"}) {
                    check("drawing: JoybotHands still writes " + piece, hands.contains(piece), piece);
                }
            } catch (java.io.IOException ex) {
                check("drawing: JoybotHands readable", false, ex.toString());
            }
        }

        // ── never invents a number ───────────────────────────────────────
        // Every number in every opener across all of the scenarios above must be a number held in
        // the facts (or one rounding of a held duration). Run across a mixed project.
        {
            ProjectFacts.ClipFacts c = transcribed("c1", "Talk 7", 245_000, 600);
            c.fillersLeft = 11; c.silencesLeft = 3; c.silenceLeftMs = 4_200; c.captionsOn = false;
            ProjectFacts f = facts(c, video("c2", "Clip 9", 20_000));
            f.online = true; f.brollAssets = 5;
            // fillers 11, silences 3, 4.2 s -> "4", 245 s -> "4 minutes", b-roll 5. Nothing else.
            Set<String> held = new HashSet<>(Arrays.asList("11", "3", "4", "5"));
            // Every quiet combination, so every opener gets its turn as the first button.
            String[] keys = {"transcribe", "captions_new", "cut_ums", "captions_on", "silences", "chapters",
                    "best60", "broll", "tighten", "find_ums"};
            Set<String> quiet = new HashSet<>();
            boolean allHeld = true; String bad = "";
            for (String k : keys) {
                IdeaEngine.Offer o = IdeaEngine.offer(f, IdeaEngine.Room.STUDIO, FLOWS, quiet);
                for (Idea i : o.ideas) {
                    if (i.opener == null) continue;
                    Matcher m = Pattern.compile("\\d+").matcher(i.opener.replace("Talk 7", "").replace("Clip 9", ""));
                    while (m.find()) if (!held.contains(m.group())) { allHeld = false; bad = i.opener; }
                }
                quiet.add(k);
            }
            check("every opener number comes from the facts", allHeld, bad);
        }

        // ── Outcome: what changed, measured ──────────────────────────────
        {
            ProjectFacts b = facts(video("c1", "Take 2", 90_000)); b.totalMs = 90_000;
            ProjectFacts a = facts(transcribed("c1", "Take 2", 90_000, 312)); a.totalMs = 90_000;
            a.spine.get(0).captionsOn = false;
            eq("outcome: transcribed", "Transcribed “Take 2”: 312 words.", Outcome.describe(b, a));
            ProjectFacts a2 = facts(transcribed("c1", "Take 2", 90_000, 312)); a2.totalMs = 90_000;
            eq("outcome: transcribed + captions", "Transcribed “Take 2”: 312 words. Captions are on.", Outcome.describe(b, a2));

            ProjectFacts.ClipFacts c = transcribed("c1", "Talk", 120_000, 300); c.fillersLeft = 12;
            ProjectFacts fb = facts(c); fb.totalMs = 125_000;
            ProjectFacts.ClipFacts c2 = transcribed("c1", "Talk", 120_000, 300); c2.fillersLeft = 0;
            ProjectFacts fa = facts(c2); fa.totalMs = 119_000;
            eq("outcome: ums cut, shorter", "Cut 12 filler words. The video is 6 s shorter (2:05 → 1:59).", Outcome.describe(fb, fa));
            eq("outcome: nothing changed", null, Outcome.describe(fb, fb));
            // Hidden ums: in no words list before, found and cut in one go.
            ProjectFacts hb = facts(transcribed("c1", "Talk", 120_000, 300));
            ProjectFacts.ClipFacts hc = transcribed("c1", "Talk", 120_000, 300); hc.fillersCut = 3;
            eq("outcome: hidden ums are counted", "Cut 3 filler words.", Outcome.describe(hb, facts(hc)));

            ProjectFacts tb = facts(transcribed("a", "A", 1, 1)); ProjectFacts ta = facts(transcribed("a", "A", 1, 1));
            ta.transitions = 3;
            eq("outcome: transitions", "Added 3 transitions.", Outcome.describe(tb, ta));
            ProjectFacts sb = facts(transcribed("a", "A", 1, 1)); sb.totalMs = 196_000;
            ProjectFacts.ClipFacts slide = video("s", "Slide", 3500); slide.slide = true;
            ProjectFacts sa = facts(slide, transcribed("a", "A", 1, 1)); sa.totalMs = 200_000;
            ProjectFacts mb = facts(video("a", "Take 1", 1000), video("b", "Take 2", 1000));
            ProjectFacts ma = facts(transcribed("a", "Take 1", 1000, 312), transcribed("b", "Take 2", 1000, 85));
            for (ProjectFacts.ClipFacts mc : ma.spine) mc.captionsOn = false;
            eq("outcome: each transcribed clip named", "Transcribed 2 clips: “Take 1” 312 words, “Take 2” 85 words.", Outcome.describe(mb, ma));
            eq("outcome: a slide, not '1 clip'", "Added a slide. The video is 4 s longer (3:16 → 3:20).", Outcome.describe(sb, sa));
            eq("outcome: thousands", "Transcribed “X”: 1,204 words.", Outcome.describe(
                    facts(video("x", "X", 1)), facts(transcribed("x", "X", 1, 1204))).replace(" Captions are on.", ""));
        }

        // ── SlideFlow: the four questions ────────────────────────────────
        {
            com.fadcam.ui.faditor.ai.joybot.SlideFlow s =
                    new com.fadcam.ui.faditor.ai.joybot.SlideFlow("Beach Day", 4, 2);
            eq("slide: first question", "What's the slide for?", s.question().text);
            eq("slide: five kinds", 5, s.question().choices.size());
            check("slide: nonsense kind refused", !s.answer("banana"), "");
            check("slide: chapter accepted", s.answer("chapter"), "");
            eq("slide: asks the words", "What's this chapter called?", s.question().text);
            check("slide: words typed", s.answer("Part two: the waves"), "");
            eq("slide: asks the mood", "What mood?", s.question().text);
            check("slide: typed mood synonym", s.answer("something dramatic"), "");
            check("slide: asks where", s.question().text.startsWith("Where should it go?"), s.question().text);
            eq("slide: four places when the playhead is mid-project", 4, s.question().choices.size());
            check("slide: here accepted", s.answer("here"), "");
            eq("slide: done", com.fadcam.ui.faditor.ai.joybot.SlideFlow.Stage.DONE, s.stage());
            java.util.Map<String, Object> a = s.toolArgs();
            eq("slide: text", "Part two: the waves", a.get("title_or_text"));
            eq("slide: placement before the playhead clip", "{insertAtClipIndex=2}", a.get("placement"));
            eq("slide: chapter length", 2500L, a.get("duration_ms_hint"));
            check("slide: cinematic style", String.valueOf(a.get("style_hint")).contains("cinematic"), String.valueOf(a.get("style_hint")));
            eq("slide: summary", "Make a cinematic chapter slide before the clip under the playhead.", s.summary());

            com.fadcam.ui.faditor.ai.joybot.SlideFlow t =
                    new com.fadcam.ui.faditor.ai.joybot.SlideFlow("Beach Day", 4, -1).startingWith("title");
            eq("title: offers the project name", "Use “Beach Day”", t.question().choices.get(0).label);
            eq("title: prefill", "Beach Day", t.question().prefill);
            t.answer("use_name");
            t.answer("bold");
            eq("title: asks in line or on top", com.fadcam.ui.faditor.ai.joybot.SlideFlow.Stage.PLACE, t.stage());
            check("title: on-top choice offered", t.question().choices.get(t.question().choices.size() - 1).id.equals("over"), "");
            t.answer("start");
            eq("title: in line at index 0", "{insertAtClipIndex=0}", t.toolArgs().get("placement"));
            eq("title: in line is fullscreen", "fullscreen", t.toolArgs().get("mode"));
            eq("title: text is the name", "Beach Day", t.toolArgs().get("title_or_text"));

            com.fadcam.ui.faditor.ai.joybot.SlideFlow o =
                    new com.fadcam.ui.faditor.ai.joybot.SlideFlow("Beach Day", 4, 2, 12_500).startingWith("title");
            o.answer("Hello"); o.answer("clean"); o.answer("over");
            eq("on top: overlay mode", "overlay", o.toolArgs().get("mode"));
            eq("on top: at the playhead", "{startMs=12500}", o.toolArgs().get("placement"));
            eq("on top: summary", "Make a clean title slide on top of the video.", o.summary());
            String ov = com.fadcam.ui.faditor.slides.SlideDesigns.build(1280, 720, "title", "cinematic", "Hi", 3000, true);
            check("overlay design: see-through", ov.contains("background:transparent"), "");
            check("overlay design: no letterbox", ov.contains("MOOD.bars = false;"), "");
            check("overlay design: still valid", com.fadcam.ui.faditor.slides.SlideContract.validate(ov) == null, "");

            com.fadcam.ui.faditor.ai.joybot.SlideFlow e =
                    new com.fadcam.ui.faditor.ai.joybot.SlideFlow("", 4, -1).startingWith("credits");
            e.answer("Me\nMy dog"); e.answer("calm");
            eq("no playhead: start, end, on top", 3, e.question().choices.size());
            check("no playhead: 'here' refused", !e.answer("here"), "");
            e.answer("end");
            eq("credits at the end", "{insertAtClipIndex=4}", e.toolArgs().get("placement"));
        }

        // ── SlideDesigns: every built-in design obeys the slide contract ─
        {
            int ok = 0;
            String bad = "";
            for (String k : com.fadcam.ui.faditor.slides.SlideDesigns.KINDS) {
                for (String m : com.fadcam.ui.faditor.slides.SlideDesigns.MOODS) {
                    String html = com.fadcam.ui.faditor.slides.SlideDesigns.build(1080, 1920, k, m, "Line one\nLine two", 4000);
                    String v = com.fadcam.ui.faditor.slides.SlideContract.validate(html);
                    if (v == null) ok++; else bad = k + "/" + m + ": " + v;
                }
            }
            eq("designs: all 25 pass the contract", 25, ok);
            if (!bad.isEmpty()) check("designs: first failure", false, bad);
            String evil = com.fadcam.ui.faditor.slides.SlideDesigns.build(1280, 720, "title", "bold",
                    "</script><script>alert(1)</script>\"quote\" \\ back", 3000);
            check("designs: words cannot close the script", !evil.contains("</script><script>alert"), "");
            check("designs: unknown kind falls back, still valid", com.fadcam.ui.faditor.slides.SlideContract.validate(
                    com.fadcam.ui.faditor.slides.SlideDesigns.build(100, 100, "nope", "nope", "x", 100)) == null, "");
            check("designs: knows", com.fadcam.ui.faditor.slides.SlideDesigns.knows("Quote", "CALM"), "");
        }

        // ── HelpBook ─────────────────────────────────────────────────────
        {
            com.fadcam.ui.faditor.ai.joybot.HelpBook.Topic t;
            t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find("How do I add captions?");
            eq("help: captions", "captions", t == null ? null : t.id);
            t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find("where are my recordings");
            eq("help: recordings -> library", "library", t == null ? null : t.id);
            t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find("how do i cut the ums");
            eq("help: ums", "ums", t == null ? null : t.id);
            t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find("how do I add drums to my video");
            check("help: drums is not ums", t == null || !"ums".equals(t.id), t == null ? "" : t.id);
            t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find("what is MusicScape?");
            eq("help: the MusicScape room (NAME-1)", "vislab", t == null ? null : t.id);
            t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find("how do I use Title Screen");
            eq("help: the TitleScreen room (NAME-1)", "textlab", t == null ? null : t.id);
            t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find("how do I make a title card");
            eq("help: slides", "slides", t == null ? null : t.id);
            eq("help: slides can be done", "slide", t == null ? null : t.doIt);
            t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find("how do I paint");
            eq("help: joybrush route", "joybrush", t == null ? null : t.route);
            eq("help: unknown", null, com.fadcam.ui.faditor.ai.joybot.HelpBook.find("quantum flux capacitor"));
            // BOT-2 (11-04): JoyBrush, Sprite Lab and Library help, each reached by a natural question.
            String[][] bot2Help = {
                    {"How do I open a brush's settings? hold a brush", "joybrush_brushes"},
                    {"how do I choose editable lines per brush", "joybrush_lines"},
                    {"how do I select lines and nudge them", "joybrush_select"},
                    {"how do I change the paper surface", "joybrush_paper"},
                    {"how do I make a board", "joybrush_boards"},
                    {"how does the onion peg work", "joybrush_onion"},
                    {"how do I use play all on my clips", "joybrush_clips"},
                    {"how do I preview a repeating pattern", "joybrush_tile"},
                    {"how do I roll the cells", "joybrush_sprite_roll"},
                    {"how do I send to studio", "joybrush_export"},
                    {"how do I turn on symmetry", "joybrush_symmetry"},
                    {"how do I plant the feet on a frame", "sprite_align"},
                    {"how do I rename a sheet", "sprite_sheets"},
                    {"how do I reorder frames", "sprite_reorder"},
                    {"how do I filter my library", "library_find"},
                    {"how do I rename a project", "library_projects"},
                    {"how do I import files", "library_import"},
                    {"how do I open a look from fonts and supplies", "library_look"},
                    {"how do I find a setting", "settings_find"},
                    {"how do I put the location in my video", "settings_location"},
                    {"where is the tips row", "settings_tips"},
                    {"how do I watch my phone camera from my computer", "remote_lan"},
                    // BOT-A5 + Studio "Help: PENDING" rows (11-13)
                    {"how do I lock a layer", "joybrush_layers"},
                    {"how do I merge down", "joybrush_layers"},
                    {"how do I flatten my drawing", "joybrush_layers"},
                    {"how do I freeze a layer", "joybrush_layers"},
                    {"how do I flatten clips", "joybrush_clips"},
                    {"how do I drop a bookmark", "studio_marks"},
                    {"how do I loop a region", "studio_marks"},
                    {"how do I export just part of my video", "studio_marks"},
                    {"can I set an in point and out point", "studio_marks"},
                    {"how do I change the project title", "studio_title_rename"},
                    {"how do I rename a project", "library_projects"},
                    {"how do I arrange the tools", "studio_arrange_tools"},
                    {"can I pin a tool", "studio_arrange_tools"},
                    {"how do I cancel an export", "export_safety"},
                    {"my export is stuck", "export_safety"},
                    {"how do I export", "export"},
                    {"how do I get the drawer back", "studio_drawer_back"},
                    {"how do I cut the silence out of my song", "silence"},
                    // SHELL-04 (11-13): Remote and Smart Detection get a Take me there
                    {"where is smart detection", "smart_detection"},
                    {"how do I find people in my recordings", "smart_detection"},
                    {"where is the finder", "smart_detection"},
                    // BOT-A7 (11-13): STATE rows that had help pending
                    {"how do I save to gallery from the library", "library_item"},
                    {"can I choose several things at once", "library_item"},
                    {"how do I put my words in a look in vislab", "vislab_words_look"},
                    {"how do I switch back to the old watercolour", "joybrush_watercolour"},
                    {"my watercolour is slow", "joybrush_watercolour"},
                    {"how do I use palette knife 3", "joybrush_knife"},
                    {"how do I name a layer", "name_layers"},
                    {"how do I install a pack", "textlab_pack"},
                    {"where do the pack fonts go", "textlab_pack"},
                    {"how do I filter my library", "library_find"},
                    {"how do I rename a project", "library_projects"},
                    {"how do I change the brush settings", "joybrush_brushes"},
                    // BOT-A6 (11-15): Capture and Settings
                    {"how do I take a photo", "capture_photo"},
                    {"can I take a selfie", "capture_photo"},
                    {"how do I take a screenshot", "capture_screenshot"},
                    {"how do I record with both cameras", "dual_camera"},
                    {"can I use the front and back camera at the same time", "dual_camera"},
                    {"how do I turn off the watermark", "watermark"},
                    {"how do I put a timestamp on my recordings", "watermark"},
                    {"what version is this", "about"},
                    {"who made this app", "about"},
                    {"where is the pairing code for remote studio", "remote_lan"},
                    {"remote studio is locked, how do I sign in", "remote_lan"},
                    {"how do I switch to screen recording", "capture_modes"},
                    {"how do I turn on the torch", "capture_modes"},
                    {"what are the words at the bottom of the lobby", "lobby_floor"},
                    {"where are the settings", "settings_find"},
                    // job 14 (11-23): STATE features whose help was pending
                    {"how do I import a Photoshop brush", "joybrush_import"},
                    {"can I bring in brushes from Procreate", "joybrush_import"},
                    {"where are the perspective guides", "joybrush_guides"},
                    {"how do I use radial symmetry", "joybrush_guides"},
                    {"what are paper fibres", "joybrush_fibres"},
                    {"how do I send my drawing to studio", "send_to_studio"},
                    {"how do I open in spritelab from joybrush", "send_to_studio"},
                    {"how do I change the look sliders on my title", "studio_title_sliders"},
                    {"can you show me a trick", "joybot_tricks"},
                    {"how do I report a reply", "joybot_report"},
                    {"how do I add the moments detect found as marks", "detect_marks"},
                    // JBX-49 (11-24)
                    {"how do I draw with a coloured pencil", "joybrush_pencil_colour"},
                    {"where is the brush editor", "joybrush_brush_editor"},
                    {"which new brushes are there", "joybrush_new_brushes"},
                    {"how do I open a file in joybrush", "joybrush_menu_open"},
                    {"how do I star a brush on my tablet", "joybrush_tablet"},
                    // STU-A2 (11-24)
                    {"how do I strike a word out of the video", "studio_strike_words"},
                    {"how do I put the drawer beside the picture on my tablet", "studio_tablet_drawers"},
                    // HYG-5 fourth pass (11-28): the 11-26 to 11-28 landings
                    {"how do I erase a whole line", "joybrush_line_erasers"},
                    {"what does the trim to crossing eraser do", "joybrush_line_erasers"},
                    {"can I rub out part of a line", "joybrush_line_erasers"},
                    {"how do I select every line of the same colour", "joybrush_select"},
                    {"how do I see which layers hold lines", "joybrush_lines"},
                    {"what are the pressure and tilt curves in the brush editor", "joybrush_brush_editor"},
                    {"why is my pip silent", "studio_pip_sound"},
                    {"how do I turn on the sound of a picture in picture", "studio_pip_sound"},
                    {"how do I make a clip ping pong", "studio_pingpong"},
                    {"can a clip play backwards after it plays forwards", "studio_pingpong"},
                    {"how do I export only the audio", "studio_audio_only"},
                    {"how do I export audio as m4a", "studio_audio_only"},
                    {"how do I make text fit to width", "studio_text_width"},
                    {"how do I make my text all caps", "studio_text_width"},
                    {"how do I use studio voice", "studio_voice"},
                    {"how do I remove background noise from my voice", "voice_cleanup"},
                    // VOX-1: the clean-up buttons' own questions
                    {"there is a hum in my recording", "voice_room"},
                    {"how do I use the eq", "sound_eq"},
                    {"how do I add more bass", "sound_eq"},
                    {"how do I put an effect on all the audio", "sound_layer"},
                    {"how do I add white noise", "sound_tone"},
                    {"how do I bleep out a word", "sound_bleep"},
                    {"how do I remove wind noise", "voice_wind"},
                    {"it was windy when I filmed", "voice_wind"},
                    {"my voice sounds echoey", "voice_echo"},
                    {"how do I remove the room echo", "voice_echo"},
                    {"how do I make my voice sound like a good mic", "voice_mic"},
                    {"which clean up button should I use", "voice_which"},
                    {"how do I fix audio", "fixaudio"},
                    // keys that must stay with their own topics
                    {"how do I add credits at the end", "slides"},
                    {"how do I use screen mode", "blend"},
                    {"how do I add a photo to my video", "image"},
            };
            for (String[] c : bot2Help) {
                t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find(c[0]);
                eq("help BOT-2: " + c[1], c[1], t == null ? null : t.id);
            }
            // BOT-A6: the Play build lists help_capture_screenshot; the topic and its line for the model go.
            com.fadcam.launch.LaunchList.set(java.util.Collections.singleton("help_capture_screenshot"));
            t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find("how do I take a screenshot");
            check("help A6: Play build has no screenshot answer", t == null || !"capture_screenshot".equals(t.id),
                    t == null ? "null" : t.id);
            check("help A6: nor in the model's index",
                    !com.fadcam.ui.faditor.ai.joybot.HelpBook.forModel().contains("tap Screenshot"), "");
            com.fadcam.launch.LaunchList.set(null);
            eq("help A6: back when not listed", "capture_screenshot",
                    com.fadcam.ui.faditor.ai.joybot.HelpBook.find("how do I take a screenshot").id);
            // Help gaps from STATE (cloud job 20, 12-03): every feature landed this week answers a question.
            String[][] gapHelp = {
                    {"how do I export just from the playhead to the end", "export_range"},
                    {"can I export from 0:10 to 0:30", "export_range"},
                    {"how do I export only the start to the playhead", "export_range"},
                    {"what is the End region here button", "studio_region_chip"},
                    {"I lost my half-made region when I tapped outside", "studio_region_chip"},
                    {"how do I jump to the next mark", "studio_region_chip"},
                    {"how do I see all my regions on the timeline", "studio_region_chip"},
                    {"how do I record my screen in landscape", "record_orientation"},
                    {"my screen recording is the wrong way round", "record_orientation"},
                    {"why does it ask permission to record the screen every time", "record_stay_ready"},
                    {"capture looks stretched on my tablet", "capture_tablet"},
                    {"how do I add eyelids to my avatar", "avatar_eyelids"},
                    {"how do I use a mouth sheet", "avatar_mouth_sheet"},
                    {"how do I make a sprite sheet from a video", "sprite_from_video"},
                    {"can I turn a video into a sprite", "sprite_from_video"},
                    {"how do I change which mouth is wrong", "avatar_mouth_sheet"},
                    {"can pins 1 and 2 follow my shoulders", "avatar_rig_talk"},
                    {"how do I make the pins sway", "avatar_rig_talk"},
                    {"how do I make my character blink with lids", "avatar_eyelids"},
                    {"how do I flip the elbow on my avatar arm", "avatar_limbs"},
                    {"how do I make the avatar leg walk", "avatar_limbs"},
                    {"how do I put an arm behind the body on my character", "avatar_arrange"},
                    {"how do I use a mask on an avatar part", "avatar_arrange"},
                    {"how do I give my character another colour", "avatar_colour_sets"},
                    {"what are colour sets on an avatar", "avatar_colour_sets"},
                    {"will splitting a sprite restart its animation", "sprite_split_keeps"},
                    {"does duplicating a sprite keep its recorded motion", "sprite_split_keeps"},
                    {"how do I write sprite frames to a folder", "sprite_frames_folder"},
                    {"why did my sprite bake come out smaller", "sprite_frames_folder"},
                    // Second batch of STATE rows that said Help: pending (cloud job 20, 12-03).
                    {"where did the back button and Export go on my tablet", "top_bar_play_row"},
                    {"why is the top bar in the play row", "top_bar_play_row"},
                    {"what does What is this do on an avatar part", "avatar_what_is_this"},
                    {"how do I tell the avatar a layer is an arm", "avatar_what_is_this"},
                    {"how do I pin the tail again", "avatar_what_is_this"},
                    {"how do I fade several objects at once", "fade_selected"},
                    {"what is Fade selected", "fade_selected"},
                    {"how do I name my sprite cells from the clips", "sprite_name_from_clips"},
                    {"how do I copy cell names to another sheet", "sprite_name_from_clips"},
                    {"what are the AI apps buttons", "ai_apps"},
                    {"how do I open ChatGPT from Joybot", "ai_apps"},
                    {"keep a button in Joybot", "ai_apps"},
                    {"why does Joybot tumble when I flick him", "joybot_play"},
                    {"can I pick Joybot up", "joybot_play"},
                    {"why does Joybot walk away from my finger", "joybot_play"},
                    {"why does Joybot do things when I leave him alone", "joybot_idle"},
                    {"what are Joybot's idle animations", "joybot_idle"},
                    {"how do I find the loud moments in my sound", "loud_moments"},
                    {"mark the claps and bangs automatically", "loud_moments"},
                    {"how do I make chapters from my bookmarks", "chapters_from_bookmarks"},
                    {"turn my bookmarks into regions", "chapters_from_bookmarks"},
                    {"how do I paste a picture into Studio", "paste_picture"},
                    {"I copied a picture in another app, how do I add it", "paste_picture"},
                    // Third batch (cloud job 20, 12-04).
                    {"how do I export only part of my video", "export_range"},
                    {"export from the playhead to the end", "export_range"},
                    {"how do I export a marked region", "export_range"},
                    {"how do I export a JPEG from JoyBrush", "joybrush_jpeg_webp"},
                    {"can I save my drawing as a WebP", "joybrush_jpeg_webp"},
                    {"why is my JPEG background white", "joybrush_jpeg_webp"},
                    {"does screen recording turn with my phone", "record_orientation"},
                    {"how do I record the screen sideways", "record_orientation"},
                    {"why is my camera bubble turned in landscape", "record_orientation"},
                    {"how do I give my avatar eyelids", "avatar_eyelids"},
                    {"how do I make my avatar blink", "avatar_eyelids"},
                    {"how do I flip the elbow on an avatar arm", "avatar_limbs"},
                    {"how do I copy this arm to the other side", "avatar_limbs"},
                    {"what is Resting pose on an avatar leg", "avatar_limbs"},
                    {"how do I put an avatar arm behind the body", "avatar_arrange"},
                    {"what are masks on an avatar part", "avatar_arrange"},
                    {"what is Carried by on an avatar part", "avatar_arrange"},
                    {"what is onion skin in the avatar room", "avatar_stage_aids"},
                    {"how do I hold this pose in the avatar room", "avatar_stage_aids"},
                    {"what are colour sets in the avatar room", "avatar_colour_sets"},
                    {"how do I make my avatar a different colour", "avatar_colour_sets"},
                    {"how do I close a drawer by double tapping", "double_tap_drawer"},
                    {"does double tap close the drawer", "double_tap_drawer"},
                    {"how does face tracking work", "face_tracking"},
                    {"does the camera track my face for the avatar", "face_tracking"},
                    {"how do I send a part out as a stream of copies", "avatar_stream"},
                    {"how do I make bubbles come from my avatar", "avatar_stream"},
                    {"how many copies can the stream have", "avatar_stream"},
                    {"what is a new stance in the avatar room", "avatar_stance_pictures"},
                    {"why is there a picture on my stance button", "avatar_stance_pictures"},
                    {"how do I turn my avatar right round", "avatar_turn_round"},
                    {"what are turn pads on an avatar part", "avatar_turn_round"},
                    {"what is the show-off loop", "avatar_show_off"},
                    {"what does the voice meter show on the avatar", "avatar_show_off"},
            };
            for (String[] c : gapHelp) {
                t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find(c[0]);
                eq("help gap: " + c[0], c[1], t == null ? null : t.id);
            }
            // HYG-5 / BOT-2 (12-05): the rows STATE marked help pending, one question per line in a file.
            try {
                for (String line : java.nio.file.Files.readAllLines(java.nio.file.Paths.get(
                        "tools/jvm-harness/help_sweep_cases.txt"), java.nio.charset.StandardCharsets.UTF_8)) {
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    String[] c = line.split("\t");
                    helpIs(c[1], c[0]);
                }
            } catch (java.io.IOException ex) {
                check("help sweep: cases readable", false, ex.toString());
            }
            // JoyBrush's ⋯ button is gone (its menu is under Joybot): no answer or tip may send anyone to it.
            for (com.fadcam.ui.faditor.ai.joybot.HelpBook.Topic x : com.fadcam.ui.faditor.ai.joybot.HelpBook.TOPICS) {
                if (!"joybrush".equals(x.route)) continue;
                check("help: no old menu: " + x.id, !x.answer.contains("⋯ menu")
                        && !x.answer.contains("⋯ →"), x.answer);
            }
            check("howto: how do I", com.fadcam.ui.faditor.ai.joybot.HelpBook.isHowTo("How do I export?"), "");
            check("howto: not a command", !com.fadcam.ui.faditor.ai.joybot.HelpBook.isHowTo("cut the ums"), "");
            check("help: every topic has an answer", com.fadcam.ui.faditor.ai.joybot.HelpBook.TOPICS.size() > 30, "");

            // G3 wing help: every new topic is reachable by a natural question, ids stay unique, and the
            // book only offers a doIt/route the app really has.
            check("help G3: 60+ topics", com.fadcam.ui.faditor.ai.joybot.HelpBook.TOPICS.size() >= 60,
                    String.valueOf(com.fadcam.ui.faditor.ai.joybot.HelpBook.TOPICS.size()));
            java.util.Set<String> helpIds = new HashSet<>();
            for (com.fadcam.ui.faditor.ai.joybot.HelpBook.Topic x : com.fadcam.ui.faditor.ai.joybot.HelpBook.TOPICS) {
                helpIds.add(x.id);
            }
            eq("help G3: no two topics share an id", com.fadcam.ui.faditor.ai.joybot.HelpBook.TOPICS.size(), helpIds.size());
            Set<String> helpRoutes = new HashSet<>(Arrays.asList(null, "record", "library", "studio", "setup", "vislab",
                    "joybrush", "spritelab", "avatar", "space", "trash", "bridge", "textlab", "remote", "finder", "supplies"));
            for (com.fadcam.ui.faditor.ai.joybot.HelpBook.Topic x : com.fadcam.ui.faditor.ai.joybot.HelpBook.TOPICS) {
                check("help G3: route is a real one: " + x.id, helpRoutes.contains(x.route), String.valueOf(x.route));
                check("help G3: \"Or I can do it\" only with a doIt: " + x.id,
                        !x.answer.endsWith("Or I can do it for you.") || x.doIt != null, x.answer);
            }
            // Show me how: a topic's tool id must be a button the Studio's tool strip really has.
            // FaditorToolRegistry registers each one as add(t, "id", R.id.tool_...); read as text.
            int showMeTopics = 0;
            try {
                String reg = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                        "app/src/main/java/com/fadcam/ui/faditor/tools/FaditorToolRegistry.java")), "UTF-8");
                for (com.fadcam.ui.faditor.ai.joybot.HelpBook.Topic x : com.fadcam.ui.faditor.ai.joybot.HelpBook.TOPICS) {
                    if (x.tool == null) continue;
                    showMeTopics++;
                    check("help show-me: " + x.id + " points at a registered tool: " + x.tool,
                            reg.contains("add(t, \"" + x.tool + "\", R.id."), x.tool);
                }
                check("help show-me: 20+ topics point at a tool", showMeTopics >= 20, String.valueOf(showMeTopics));
            } catch (java.io.IOException ex) {
                check("help show-me: registry readable", false, ex.toString());
            }
            helpIs("How do I make a sprite animation?", "sprite_animation");
            helpIs("How do I slice my sprite sheet?", "sprite_slice");
            helpIs("How do I name cells in my sprite sheet?", "sprite_names");
            helpIs("How do I turn on onion skin?", "sprite_onion");
            helpIs("How do I bake a clean sprite sheet?", "sprite_bake");
            helpIs("How do I export the sprite file?", "sprite_export");
            helpIs("How do I place a sprite on my video?", "sprite_place");
            helpIs("How do I open Sprite Lab?", "sprite_open");
            helpIs("How do I open my drawing?", "joybrush_open");
            helpIs("How do I record my screen?", "record_screen");
            helpIs("How do I add my webcam bubble while I record?", "record_webcam");
            helpIs("Can I record with the screen off?", "record_background");
            helpIs("How do I edit a recording in the Studio?", "library_open_studio");
            helpIs("Where did my export go?", "export_finished");
            helpIs("How do I restore a deleted video?", "trash_restore");
            helpIs("How do I use a green screen?", "chroma");
            helpIs("How do I put a mask on my video?", "mask");
            helpIs("How do I bend a picture?", "puppet");
            helpIs("How do I animate text?", "text_animation");
            helpIs("How do I change a text's font?", "text_font");
            helpIs("How do I record a voiceover?", "voiceover");
            helpIs("How do I extract audio from my clip?", "extract_audio");
            helpIs("How do I change the blend mode?", "blend");
            helpIs("How do I add an adjustment layer?", "fx_layer");
            helpIs("How do I add to the timeline after sharing?", "share_add");
        }

        // ── Fillers: the one definition the count and the cut share ──────
        {
            check("um is a filler", Fillers.isFiller("Um,"), "");
            check("UHH is a filler", Fillers.isFiller("UHH"), "");
            check("hmm... is a filler", Fillers.isFiller("hmm..."), "");
            check("like is not", !Fillers.isFiller("like"), "");
            check("umbrella is not", !Fillers.isFiller("umbrella"), "");
            java.util.List<long[]> cuts = new java.util.ArrayList<>();
            cuts.add(new long[]{1000, 2000});
            check("inside a cut", Fillers.isCut(1200, 1500, cuts), "");
            check("straddling a cut is not cut", !Fillers.isCut(1800, 2300, cuts), "");
        }

        // ── ToolRouter: a request carries only the tools it needs (Note 9 2026-10-16: tools were 83%) ──
        {
            java.util.Set<String> f;
            f = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("how long is my video");
            check("router: vague request gets core + everyday", f.contains("core") && f.contains("clips")
                    && f.contains("text") && f.contains("audio") && f.size() == 4, f.toString());
            f = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick(
                    "rotate the first clip 90 degrees, make the visualizer pink, and make the FONT TEST text zoom in over 2 seconds");
            check("router: phone test #3 gets clips+audio+text+motion", f.contains("clips") && f.contains("audio")
                    && f.contains("text") && f.contains("motion"), f.toString());
            f = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("put my Starguy sprite on the video at the start, small, bottom right");
            check("router: sprite request gets sprites", f.contains("sprites"), f.toString());
            // Owner's Note 20, 12-03: Joybot offered to put the whole sheet on the video, he said yes, and the
            // answer to "yes" came without the sprite tools, so Joybot said it had no tool to place a sheet. A
            // follow-up keeps the tools of the request before it; the offered place_sprite is in that family.
            {
                java.util.Set<String> before = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick(
                        "Make an animation from my sprite sheet “Sprite”");
                check("router: the sprite suggestion's words get sprites", before.contains("sprites"), before.toString());
                eq("router: place_sprite is a sprites tool", "sprites",
                        com.fadcam.ui.faditor.ai.joybot.ToolRouter.familyOf("place_sprite", "sprite_video"));
                eq("router: author_sprite_animation is a sprites tool", "sprites",
                        com.fadcam.ui.faditor.ai.joybot.ToolRouter.familyOf("author_sprite_animation", null));
                for (String yes : new String[]{"yes", "yes please", "do that", "ok go ahead", "put it on the video"}) {
                    java.util.Set<String> after = com.fadcam.ui.faditor.ai.joybot.ToolRouter.followUp(
                            com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick(yes), before);
                    check("router: follow-up \"" + yes + "\" keeps the sprite tools", after.contains("sprites"),
                            after.toString());
                    check("router: follow-up \"" + yes + "\" keeps its own core", after.contains("core"), after.toString());
                }
                java.util.Set<String> fresh = com.fadcam.ui.faditor.ai.joybot.ToolRouter.followUp(
                        com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("yes"), null);
                check("router: a first message carries nothing", !fresh.contains("sprites"), fresh.toString());
                java.util.Set<String> mine = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("yes");
                com.fadcam.ui.faditor.ai.joybot.ToolRouter.followUp(mine, before);
                check("router: follow-up leaves the picked set as it was (no growth down a long chat)",
                        !mine.contains("sprites"), mine.toString());
            }
            f = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("what screen recordings do I have");
            check("router: library question gets media + core", f.contains("media") && f.contains("core"), f.toString());
            f = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("cut the ums");
            check("router: 'cut the ums' gets transcript", f.contains("transcript"), f.toString());
            check("router: 'mute' does not wake 'music'", !com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("mute it")
                    .contains("captions"), "");
            eq("router: legacy tool family", "transcript",
                    com.fadcam.ui.faditor.ai.joybot.ToolRouter.familyOf("cut_all_fillers", null));
            eq("router: typed tool family", "text",
                    com.fadcam.ui.faditor.ai.joybot.ToolRouter.familyOf("set_text_style", "text_look"));
            f = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("make it brighter and pump the bloom on the kick", true);
            check("router: inside VisLab = core + vislab only", f.contains("vislab") && f.size() == 2, f.toString());
            f = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("switch VisLab to Disco Ocean");
            check("router: 'VisLab' from elsewhere wakes vislab", f.contains("vislab"), f.toString());
            // NAME-1 (12-18): the rooms' names since the launch song wake their tools too
            f = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("switch MusicScape to Disco Ocean");
            check("router: 'MusicScape' wakes vislab", f.contains("vislab"), f.toString());
            f = com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("make the TitleScreen look gold");
            check("router: 'TitleScreen' wakes textlab", f.contains("textlab"), f.toString());
            eq("router: vislab actions are the vislab family", "vislab",
                    com.fadcam.ui.faditor.ai.joybot.ToolRouter.familyOf("vislab_change", "vislab"));
            eq("router: unknown tool is core (always sent)", "core",
                    com.fadcam.ui.faditor.ai.joybot.ToolRouter.familyOf("brand_new_tool", null));
            check("router: more_tools definition names every family",
                    com.fadcam.ui.faditor.ai.joybot.ToolRouter.moreToolsJson().contains("\"sprites\"")
                            && com.fadcam.ui.faditor.ai.joybot.ToolRouter.moreToolsJson().contains("\"project\""), "");
            // Every legacy tool in the real tool text is placed in a family (none silently CORE by accident).
            try {
                String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                        "app/src/main/java/com/fadcam/ui/faditor/ai/AIToolExecutor.java")), "UTF-8");
                int a0 = src.indexOf("public static String getToolDescriptions()");
                int s0 = src.indexOf("\"\"\"", a0) + 3;
                int e0 = src.indexOf("\"\"\"", s0);
                java.util.List<String> core = new java.util.ArrayList<>();
                java.util.Set<String> okCore = new java.util.HashSet<>(java.util.Arrays.asList(
                        "get_project_state", "rename_item", "set_item_time", "look"));
                for (com.fadcam.ui.faditor.ai.joybot.ToolDocs.Doc d
                        : com.fadcam.ui.faditor.ai.joybot.ToolDocs.parse(src.substring(s0, e0))) {
                    if ("core".equals(com.fadcam.ui.faditor.ai.joybot.ToolRouter.familyOf(d.name, null))
                            && !okCore.contains(d.name)) core.add(d.name);
                }
                check("router: every legacy tool has a family", core.isEmpty(), core.toString());
            } catch (Exception ex) {
                check("router: tool text readable", false, ex.toString());
            }
        }

        // ── AiProviders: a pasted key names its own service (owner, 2026-10-15: several subscriptions) ──
        {
            com.fadcam.ui.faditor.ai.joybot.AiProviders.Provider p;
            p = com.fadcam.ui.faditor.ai.joybot.AiProviders.fromKey("sk-proj-abc123");
            check("key: sk-proj- is OpenAI", p != null && p.name.equals("OpenAI") && p.base.equals("https://api.openai.com/v1"), "");
            p = com.fadcam.ui.faditor.ai.joybot.AiProviders.fromKey("  sk-or-v1-abc ");
            check("key: sk-or- is OpenRouter (default address)", p != null && p.isOpenRouter(), "");
            p = com.fadcam.ui.faditor.ai.joybot.AiProviders.fromKey("sk-ant-api03-x");
            check("key: sk-ant- is Anthropic", p != null && p.name.equals("Anthropic"), "");
            p = com.fadcam.ui.faditor.ai.joybot.AiProviders.fromKey("AIzaSyX");
            check("key: AIza is Google", p != null && p.name.startsWith("Google"), "");
            check("key: unknown shape says nothing", com.fadcam.ui.faditor.ai.joybot.AiProviders.fromKey("hello") == null, "");
            eq("base name: OpenAI", "OpenAI", com.fadcam.ui.faditor.ai.joybot.AiProviders.nameForBase("https://api.openai.com/v1/"));
            eq("base name: default", "OpenRouter", com.fadcam.ui.faditor.ai.joybot.AiProviders.nameForBase(""));
            eq("base name: on the phone", "On this phone", com.fadcam.ui.faditor.ai.joybot.AiProviders.nameForBase("http://localhost:11434/v1"));
            eq("base name: other host", "example.com", com.fadcam.ui.faditor.ai.joybot.AiProviders.nameForBase("https://example.com/v1"));
            check("chat model: gpt-4o-mini", com.fadcam.ui.faditor.ai.joybot.AiProviders.isChatModel("gpt-4o-mini"), "");
            check("not chat: embeddings", !com.fadcam.ui.faditor.ai.joybot.AiProviders.isChatModel("text-embedding-3-small"), "");
            check("not chat: whisper", !com.fadcam.ui.faditor.ai.joybot.AiProviders.isChatModel("whisper-1"), "");
            check("not chat: dall-e", !com.fadcam.ui.faditor.ai.joybot.AiProviders.isChatModel("dall-e-3"), "");
        }

        // ── ToolDocs: native tool definitions come from the same text as the JSON fallback (F1) ──
        {
            String docs = "Available tools:\n\n"
                    + "            1. get_project_state — Get full project info\n"
                    + "               args: {}\n"
                    + "            42g. look — SEE something in the project.\n"
                    + "                args: {\"id\":\"...\"}\n"
                    + "            42. fix_audio — One-tap Fix audio chain.\n"
                    + "                args: {\"audioClipId\":\"...\"}\n"
                    + "\n"
                    + "            EditScript ops for the above (use with apply_edit_script):\n"
                    + "              SPLIT_CLIP_AT_TIME {\"type\":\"SPLIT_CLIP_AT_TIME\"}\n"
                    + "            33c. set_sprite_grid — Set a sheet's grid.\n"
                    + "                args: {\"sheetId\":\"...\"}\n"
                    + "            33c. set_sprite_grid — a repeated name keeps the first.\n";
            java.util.List<com.fadcam.ui.faditor.ai.joybot.ToolDocs.Doc> d =
                    com.fadcam.ui.faditor.ai.joybot.ToolDocs.parse(docs);
            eq("tool docs: four tools", "4", String.valueOf(d.size()));
            eq("tool docs: names in order", "get_project_state look fix_audio set_sprite_grid",
                    d.get(0).name + " " + d.get(1).name + " " + d.get(2).name + " " + d.get(3).name);
            check("tool docs: args ride along", d.get(1).text.contains("args: {\"id\""), d.get(1).text);
            check("tool docs: the EditScript block stays out of fix_audio",
                    !d.get(2).text.contains("SPLIT_CLIP"), d.get(2).text);
            check("tool docs: repeated name keeps the first", d.get(3).text.startsWith("Set a sheet"), d.get(3).text);
            // The REAL tool text, read from the source (the harness can't load AIToolExecutor).
            try {
                String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                        "app/src/main/java/com/fadcam/ui/faditor/ai/AIToolExecutor.java")), "UTF-8");
                int a = src.indexOf("public static String getToolDescriptions()");
                int s = src.indexOf("\"\"\"", a) + 3;
                int e = src.indexOf("\"\"\"", s);
                java.util.List<com.fadcam.ui.faditor.ai.joybot.ToolDocs.Doc> real =
                        com.fadcam.ui.faditor.ai.joybot.ToolDocs.parse(src.substring(s, e));
                java.util.Set<String> names = new java.util.HashSet<>();
                for (com.fadcam.ui.faditor.ai.joybot.ToolDocs.Doc x : real) names.add(x.name);
                check("real tool docs: 60+ tools", real.size() >= 60, String.valueOf(real.size()));
                for (String must : new String[]{"look", "label_sprite_cells", "set_fades", "auto_chapters",
                        "health_check", "export_project", "apply_edit_script"}) {
                    check("real tool docs: has " + must, names.contains(must), names.toString());
                }
                boolean allArgs = true;
                for (com.fadcam.ui.faditor.ai.joybot.ToolDocs.Doc x : real) {
                    if (x.name.matches("[a-z][a-z0-9_]{0,63}") && x.text.length() <= 1000) continue;
                    allArgs = false;
                }
                check("real tool docs: names and lengths fit every provider", allArgs, "");
            } catch (Exception ex) {
                check("real tool docs: readable", false, ex.toString());
            }
        }

        // ── Help for VisLab and Director (BOT-2, 10-28): real questions reach the right answer ──
        {
            String[][] qa = {
                    {"how do I use vislab", "vislab"},
                    {"can I build a look from scratch?", "vislab_build"},
                    {"how do I make the bars react to the kick", "vislab_music"},
                    {"how do I get words on a spiral", "vislab_words"},
                    {"can I play a midi file", "vislab_midi"},
                    {"how do I put a visualiser over other apps", "vislab_float"},
                    {"how do I add a VHS effect", "vislab_effects"},
                    {"can you do a big job, the whole video", "director"},
                    // the older Studio answers still win their own questions
                    {"how do I add a visualizer", "visualizer"},
                    {"how do I add captions", "captions"},
            };
            for (String[] x : qa) {
                com.fadcam.ui.faditor.ai.joybot.HelpBook.Topic t = com.fadcam.ui.faditor.ai.joybot.HelpBook.find(x[0]);
                eq("help BOT-2: " + x[0], x[1], t == null ? null : t.id);
            }
        }

        // ── HelpBook.saysItCant: an honest "no" is an answer, not a dodge (bench 10-24, BOT-1 10-28) ──
        {
            String[] honest = {
                    "I can't draw on the video itself in Studio yet, so I haven't changed anything.",
                    "There is no tool that draws on a clip, so I still haven\u2019t changed anything.",
                    "The title is locked, so I left it where it is. Want me to unlock it first?",
                    "That isn't possible here: nothing was changed."};
            for (String h : honest) {
                check("says it can't: " + h.substring(0, 24), com.fadcam.ui.faditor.ai.joybot.HelpBook.saysItCant(h), h);
            }
            String[] claims = {"Done! The title is now red.", "I've moved the logo to the corner.",
                    "I changed the font to Bebas.", "The first clip is called Intro now."};
            for (String c : claims) {
                check("a real claim is not a can't: " + c.substring(0, 18),
                        !com.fadcam.ui.faditor.ai.joybot.HelpBook.saysItCant(c), c);
            }
        }

        // ── TipBook: "Did you know?" on every empty open, offline too (owner, BOT-2 10-28) ──
        {
            List<com.fadcam.ui.faditor.ai.joybot.TipBook.Tip> tips = com.fadcam.ui.faditor.ai.joybot.TipBook.TIPS;
            check("tips: a big library (40+)", tips.size() >= 40, String.valueOf(tips.size()));
            Set<String> tipIds = new HashSet<>();
            Set<String> tipRoutes = new HashSet<>(Arrays.asList(null, "record", "library", "studio", "vislab",
                    "joybrush", "spritelab", "trash", "bridge", "textlab", "remote", "finder", "supplies"));
            java.util.EnumSet<com.fadcam.ui.faditor.ai.joybot.TipBook.Wing> wings =
                    java.util.EnumSet.noneOf(com.fadcam.ui.faditor.ai.joybot.TipBook.Wing.class);
            for (com.fadcam.ui.faditor.ai.joybot.TipBook.Tip x : tips) {
                tipIds.add(x.id);
                wings.add(x.wing);
                check("tips: route is a real one: " + x.id, tipRoutes.contains(x.route), String.valueOf(x.route));
                check("tips: reads after 'Did you know ': " + x.id,
                        (Character.isLowerCase(x.text.charAt(0))
                                || x.text.matches("^(I|MusicScape|Sprite Lab|Capture|JoyBrush|Claude|TitleScreen)\\b.*"))
                                && x.text.endsWith("."), x.text);
                check("tips: short enough for one look: " + x.id, x.text.length() <= 160, String.valueOf(x.text.length()));
            }
            eq("tips: no two share an id", tips.size(), tipIds.size());
            eq("tips: every wing has some", com.fadcam.ui.faditor.ai.joybot.TipBook.Wing.values().length, wings.size());
            String feature = "studio_motion_blur";
            var onlyMotionUnseen = new java.util.HashSet<String>();
            for (var tip : tips) if (!feature.equals(tip.id)) onlyMotionUnseen.add(tip.id);
            com.fadcam.launch.LaunchList.set(java.util.Collections.singleton(feature));
            var hiddenMotion = com.fadcam.ui.faditor.ai.joybot.HelpBook.find("how do I use motion blur");
            check("motion blur help stays hidden with the feature",
                    hiddenMotion == null || !feature.equals(hiddenMotion.id), "");
            check("motion blur model help stays hidden with the feature",
                    !com.fadcam.ui.faditor.ai.joybot.HelpBook.forModel().contains("Shutter angle"), "");
            var hiddenTip = com.fadcam.ui.faditor.ai.joybot.TipBook.pick(
                    java.util.Collections.emptyMap(), onlyMotionUnseen, new java.util.Random(0));
            check("motion blur stays out of the tip fallback", !feature.equals(hiddenTip.id), "");
            com.fadcam.launch.LaunchList.set(null);
            var openMotion = com.fadcam.ui.faditor.ai.joybot.HelpBook.find("how do I use motion blur");
            eq("motion blur help selects its tool when shown", "motion_blur",
                    openMotion == null ? null : openMotion.tool);
            eq("motion blur tip is available when shown", feature,
                    com.fadcam.ui.faditor.ai.joybot.TipBook.pick(java.util.Collections.emptyMap(),
                            onlyMotionUnseen, new java.util.Random(0)).id);
            // SHELL-04 (11-13): every route a tip, a help topic or open_room names is a real case of the chat's
            // route() (read as text), so "Take me there" never silently does nothing.
            try {
                // The chat's body moved into ChatPane (TAB-1 K7b); the activity is a thin host now.
                String chat = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                        "app/src/main/java/com/fadcam/ui/faditor/ai/ChatPane.java")), "UTF-8");
                String nav = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                        "app/src/main/java/com/fadcam/ui/faditor/ai/actions/NavigateActions.java")), "UTF-8");
                Set<String> named = new java.util.TreeSet<>();
                for (com.fadcam.ui.faditor.ai.joybot.TipBook.Tip x : tips) if (x.route != null) named.add(x.route);
                for (com.fadcam.ui.faditor.ai.joybot.HelpBook.Topic x : com.fadcam.ui.faditor.ai.joybot.HelpBook.TOPICS) {
                    if (x.route != null) named.add(x.route);
                }
                // 12-24: a hold picks a thing on the timeline; its drawer opens with a double-tap. Help must not send people to hold it.
                for (com.fadcam.ui.faditor.ai.joybot.HelpBook.Topic x : com.fadcam.ui.faditor.ai.joybot.HelpBook.TOPICS) {
                    check("help: " + x.id + " never says to hold the visualiser", !x.answer.toLowerCase(java.util.Locale.ROOT).matches("(?s).*hold (a|the) visuali[sz]er.*"), x.answer);
                }
                java.util.regex.Matcher rooms = java.util.regex.Pattern.compile(
                        "ROOMS = Arrays.asList\\(([^;]*)\\);").matcher(nav);
                check("routes: open_room's list is readable", rooms.find(), "");
                java.util.regex.Matcher q = java.util.regex.Pattern.compile("\"([a-z_]+)\"").matcher(rooms.group(1));
                int navRooms = 0;
                while (q.find()) { named.add(q.group(1)); navRooms++; }
                check("routes: open_room has remote and finder", rooms.group(1).contains("\"remote\"")
                        && rooms.group(1).contains("\"finder\""), rooms.group(1));
                for (String r : named) {
                    boolean has = chat.contains("case \"" + r + "\":")
                            || ("record".equals(r) && chat.contains("case IdeaEngine.ROUTE_RECORD:"));
                    check("routes: route() has a case for " + r, has, r);
                }
                check("routes: 13+ routes checked", named.size() >= 13, String.valueOf(named.size()));
                int av = chat.indexOf("case \"avatar\":"), sp = chat.indexOf("case \"space\":");
                check("routes: Avatar opens standalone with no project (no Studio fallback)",
                        av > 0 && sp > av && !chat.substring(av, sp).contains("route(\"studio\")"), "");
                check("routes: open_room lists 15 rooms", navRooms == 15, String.valueOf(navRooms));
            } catch (java.io.IOException ex) {
                check("routes: sources readable", false, ex.toString());
            }

            // Someone who only draws: mostly JoyBrush, but other wings still turn up.
            java.util.Map<com.fadcam.ui.faditor.ai.joybot.TipBook.Wing, Integer> drawer = new java.util.EnumMap<>(
                    com.fadcam.ui.faditor.ai.joybot.TipBook.Wing.class);
            drawer.put(com.fadcam.ui.faditor.ai.joybot.TipBook.Wing.JOYBRUSH, 30);
            java.util.Random rnd = new java.util.Random(7);
            int jb = 0, other = 0, n = 4000;
            for (int i = 0; i < n; i++) {
                com.fadcam.ui.faditor.ai.joybot.TipBook.Tip x = com.fadcam.ui.faditor.ai.joybot.TipBook.pick(
                        drawer, new HashSet<String>(), rnd);
                if (x.wing == com.fadcam.ui.faditor.ai.joybot.TipBook.Wing.JOYBRUSH) jb++;
                else if (x.wing != com.fadcam.ui.faditor.ai.joybot.TipBook.Wing.JOYBOT) other++;
            }
            check("tips: a drawer gets mostly JoyBrush (> 30%)", jb > n * 0.30, jb + "/" + n);
            check("tips: ...and still some from other wings (> 15%)", other > n * 0.15, other + "/" + n);

            // Seen tips stay away until all are seen; then they come round again.
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < tips.size(); i++) {
                com.fadcam.ui.faditor.ai.joybot.TipBook.Tip x = com.fadcam.ui.faditor.ai.joybot.TipBook.pick(
                        new java.util.HashMap<com.fadcam.ui.faditor.ai.joybot.TipBook.Wing, Integer>(), seen, rnd);
                check("tips: no repeat before all are seen (" + i + ")", !seen.contains(x.id), x.id);
                seen.add(x.id);
            }
            check("tips: all seen, still one to show", com.fadcam.ui.faditor.ai.joybot.TipBook.pick(
                    new java.util.HashMap<com.fadcam.ui.faditor.ai.joybot.TipBook.Wing, Integer>(), seen, rnd) != null, "");

            // Offline ends on what still works, then a tip: never on the bad news.
            String off = com.fadcam.ui.faditor.ai.joybot.TipBook.offlineHope("Your phone isn't online.", tips.get(0));
            check("tips: offline starts with the problem", off.startsWith("Your phone isn't online."), off);
            check("tips: offline says I'm still here", off.contains("still right here"), off);
            check("tips: offline ends on a tip", off.endsWith(tips.get(0).text) && off.contains("Did you know "), off);
        }

        // ── KeyCatcher: a key typed in the chat never leaves the phone (BOT-6 10-28). FAKE keys only. ──
        {
            String or = "sk-or-v1-" + "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
            String oa = "sk-proj-" + "AbCdEf0123456789AbCdEf0123456789_xyz-0123";
            String an = "sk-ant-api03-" + "AbCdEf0123456789AbCdEf0123456789";
            com.fadcam.ui.faditor.ai.joybot.KeyCatcher.Found f;

            f = com.fadcam.ui.faditor.ai.joybot.KeyCatcher.find(or, false);
            check("key: a pasted OpenRouter key is caught", f != null && f.key.equals(or), "");
            check("key: ...and named OpenRouter", f != null && f.provider == com.fadcam.ui.faditor.ai.joybot.AiProviders.OPENROUTER, "");
            check("key: ...and the chat keeps only its last four", f != null && !f.shown.contains(or.substring(0, 20))
                    && f.shown.endsWith(or.substring(or.length() - 4)), f == null ? "" : f.shown);

            f = com.fadcam.ui.faditor.ai.joybot.KeyCatcher.find("here's my key " + oa + " thanks", false);
            check("key: inside a sentence", f != null && f.key.equals(oa)
                    && f.provider == com.fadcam.ui.faditor.ai.joybot.AiProviders.OPENAI, "");
            check("key: ...the sentence is kept, the key masked", f != null && f.shown.startsWith("here's my key \uD83D\uDD11")
                    && f.shown.endsWith("thanks") && !f.shown.contains(oa), f == null ? "" : f.shown);

            String broken = an.substring(0, 18) + "\n" + an.substring(18);
            f = com.fadcam.ui.faditor.ai.joybot.KeyCatcher.find(broken, false);
            check("key: broken across lines by the copy, joined", f != null && f.key.equals(an)
                    && f.provider == com.fadcam.ui.faditor.ai.joybot.AiProviders.ANTHROPIC, f == null ? "null" : f.key);

            String plain = "Zk3Q9xLmPa7Rt2VwYb8Nc4Hd6Jf1Gs5";
            check("key: an unknown shape is not caught out of the blue",
                    com.fadcam.ui.faditor.ai.joybot.KeyCatcher.find(plain, false) == null, "");
            f = com.fadcam.ui.faditor.ai.joybot.KeyCatcher.find(plain, true);
            check("key: ...but is, right after Joybot asked for one", f != null && f.key.equals(plain) && f.provider == null, "");

            String[] notKeys = {"make the title say sk-8 skateboard", "skip the first 20 seconds",
                    "add a title that says ChatGPT", "rename it to my_holiday_video_2026_final_cut.mp4",
                    "open https://openrouter.ai/keys please", "use a key frame on the logo"};
            for (String n : notKeys) {
                check("key: not a key, even when expecting one: " + n,
                        com.fadcam.ui.faditor.ai.joybot.KeyCatcher.find(n, true) == null, n);
            }
        }

        // ── SetupTalk: connecting an AI by talking (owner, BOT-6 10-28) ──
        {
            String[] asks = {"connect an AI", "Connect AI", "how do I connect my ChatGPT?", "I have Claude Pro",
                    "i pay for chatgpt plus", "set up the AI", "add my api key", "I've got a Gemini subscription",
                    "can I hook up Claude Code", "api key"};
            for (String a : asks) check("connect: " + a, com.fadcam.ui.faditor.ai.joybot.SetupTalk.asksToConnect(a), a);
            String[] edits = {"add a title that says ChatGPT", "use a key frame on the logo",
                    "make a slide about Claude Monet", "connect the two clips", "add a link to the description",
                    "I have an AI generated picture", "set up a slide"};
            for (String e : edits) check("not connect: " + e, !com.fadcam.ui.faditor.ai.joybot.SetupTalk.asksToConnect(e), e);

            eq("check: 200 works", com.fadcam.ui.faditor.ai.joybot.SetupTalk.Check.WORKS,
                    com.fadcam.ui.faditor.ai.joybot.SetupTalk.checkOf(200));
            eq("check: 401 wrong key", com.fadcam.ui.faditor.ai.joybot.SetupTalk.Check.WRONG_KEY,
                    com.fadcam.ui.faditor.ai.joybot.SetupTalk.checkOf(401));
            eq("check: 402 no credit", com.fadcam.ui.faditor.ai.joybot.SetupTalk.Check.NO_CREDIT,
                    com.fadcam.ui.faditor.ai.joybot.SetupTalk.checkOf(402));
            eq("check: 500 service trouble", com.fadcam.ui.faditor.ai.joybot.SetupTalk.Check.SERVICE_TROUBLE,
                    com.fadcam.ui.faditor.ai.joybot.SetupTalk.checkOf(500));
            for (com.fadcam.ui.faditor.ai.joybot.SetupTalk.Check c : com.fadcam.ui.faditor.ai.joybot.SetupTalk.Check.values()) {
                String s = com.fadcam.ui.faditor.ai.joybot.SetupTalk.afterCheck(c, "OpenRouter");
                check("check words name the service: " + c, s.contains("OpenRouter"), s);
                check("check words: a failure says nothing was saved: " + c,
                        c == com.fadcam.ui.faditor.ai.joybot.SetupTalk.Check.WORKS || s.contains("Nothing was saved"), s);
            }
            check("plan: no computer door promised before it's built", !com.fadcam.ui.faditor.ai.joybot.SetupTalk.explain(
                    com.fadcam.ui.faditor.ai.joybot.SetupTalk.Path.CLAUDE, false).contains("Claude Code"), "");
            check("plan: the door, once built", com.fadcam.ui.faditor.ai.joybot.SetupTalk.explain(
                    com.fadcam.ui.faditor.ai.joybot.SetupTalk.Path.CHATGPT, true).contains("Codex"), "");
            check("free: promises the key stays on the phone", com.fadcam.ui.faditor.ai.joybot.SetupTalk.explain(
                    com.fadcam.ui.faditor.ai.joybot.SetupTalk.Path.FREE, false).contains("never goes to the AI"), "");
        }

        // ── WhatHere: "What can I do here?" lists only this room's real actions (BOT-2 10-28) ──
        {
            String[] asks = {"what can I do here?", "What can you do in here", "what can I make here",
                    "so what can we do now", "what else can you do here?"};
            for (String q : asks) check("what here: " + q, com.fadcam.ui.faditor.ai.joybot.WhatHere.asks(q), q);
            String[] not = {"what can I do about the noise", "make the title say what can I do here",
                    "what can you do"};
            for (String q : not) check("not what here: " + q, !com.fadcam.ui.faditor.ai.joybot.WhatHere.asks(q), q);
            java.util.List<com.fadcam.ui.faditor.ai.joybot.WhatHere.Action> acts = new java.util.ArrayList<>();
            acts.add(new com.fadcam.ui.faditor.ai.joybot.WhatHere.Action("set_text_style", "Change how a text looks", "STUDIO", false));
            acts.add(new com.fadcam.ui.faditor.ai.joybot.WhatHere.Action("list_items", "List what is on the timeline", "STUDIO", true));
            acts.add(new com.fadcam.ui.faditor.ai.joybot.WhatHere.Action("vislab_change", "Change a MusicScape look", "APP", false));
            acts.add(new com.fadcam.ui.faditor.ai.joybot.WhatHere.Action("joybrush_layers", "Change layers", "APP", false));
            acts.add(new com.fadcam.ui.faditor.ai.joybot.WhatHere.Action("open_room", "Open a part of the app", "APP", false));
            String studio = com.fadcam.ui.faditor.ai.joybot.WhatHere.answer(IdeaEngine.Room.STUDIO, true, true, acts);
            check("what here: Studio lists Studio actions, changes first", studio.indexOf("Change how a text looks")
                    < studio.indexOf("List what is on the timeline") && !studio.contains("MusicScape look"), studio);
            check("what here: Studio names what works with no AI", studio.contains("no AI"), studio);
            String vis = com.fadcam.ui.faditor.ai.joybot.WhatHere.answer(IdeaEngine.Room.VISLAB, false, false, acts);
            check("what here: MusicScape lists only MusicScape, says it needs an AI", vis.contains("Change a MusicScape look")
                    && vis.contains("in MusicScape")
                    && !vis.contains("Change layers") && vis.contains("With an AI connected"), vis);
            String jb = com.fadcam.ui.faditor.ai.joybot.WhatHere.answer(IdeaEngine.Room.JOYBRUSH, false, true, acts);
            check("what here: JoyBrush lists only JoyBrush", jb.contains("Change layers") && !jb.contains("text looks"), jb);
            String lobby = com.fadcam.ui.faditor.ai.joybot.WhatHere.answer(IdeaEngine.Room.LOBBY, false, true, acts);
            check("what here: the lobby lists app-wide ones", lobby.contains("Open a part of the app")
                    && !lobby.contains("MusicScape look"), lobby);
            java.util.List<com.fadcam.ui.faditor.ai.joybot.WhatHere.Action> many = new java.util.ArrayList<>();
            for (int i = 0; i < 20; i++) many.add(new com.fadcam.ui.faditor.ai.joybot.WhatHere.Action("t" + i, "Thing " + i, "STUDIO", false));
            check("what here: a long list ends with how many more",
                    com.fadcam.ui.faditor.ai.joybot.WhatHere.answer(IdeaEngine.Room.STUDIO, true, true, many).contains("…and 6 more"), "");
        }

        // ── HonestClaim: "done" checked against what really happened (BOT-A2, 11-13) ──
        {
            check("honest: the bench's rename claim is a claim",
                    com.fadcam.ui.faditor.ai.joybot.HonestClaim.claims("The first clip is called Intro now."), "");
            check("honest: the old tells still count",
                    com.fadcam.ui.faditor.ai.joybot.HonestClaim.claims("Done — the title is red now."), "");
            check("honest: a plain description is not a claim",
                    !com.fadcam.ui.faditor.ai.joybot.HonestClaim.claims("Your video is 20 seconds long."), "");
            com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger l = new com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger();
            l.ran("set_text_style", null, true);
            l.ran("rename_clip", "Error: no clip called c-nope.\nClips: c-beach, c-city", false);
            String reply = "Done: the title is red and the first clip is called Intro now.";
            String note = com.fadcam.ui.faditor.ai.joybot.HonestClaim.note(reply, l);
            check("honest: one of two failed, the claim gets a note", note != null, String.valueOf(note));
            check("honest: the note names the failed step and its reason", note != null
                    && note.contains("“rename clip” didn't work (no clip called c-nope)")
                    && note.contains("The other change did go through."), String.valueOf(note));
            check("honest: a reply that owns up gets no note", com.fadcam.ui.faditor.ai.joybot.HonestClaim.note(
                    "The title is red, but the rename didn't work: there's no such clip.", l) == null, "");
            check("honest: a question back gets no note", com.fadcam.ui.faditor.ai.joybot.HonestClaim.note(
                    "Which clip did you mean?", l) == null, "");
            com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger retried = new com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger();
            retried.ran("rename_clip", "Error: no clip called c-nope.", false);
            retried.ran("rename_clip", null, true);
            check("honest: a failed step made good on retry is no failure",
                    com.fadcam.ui.faditor.ai.joybot.HonestClaim.note(reply, retried) == null, "");
            com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger none = new com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger();
            none.ran("rename_clip", "Error: no clip called c-nope.", false);
            check("honest: nothing changed at all is the agent's own path, not a note",
                    com.fadcam.ui.faditor.ai.joybot.HonestClaim.note(reply, none) == null, "");
            com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger three = new com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger();
            three.ran("set_text_style", null, true);
            three.ran("add_text", null, true);
            three.ran("rename_clip", "Error: " + "x".repeat(200), false);
            String n3 = com.fadcam.ui.faditor.ai.joybot.HonestClaim.note("All set!", three);
            check("honest: counts the other changes, keeps a long error short", n3 != null
                    && n3.contains("The other 2 changes did go through.") && n3.length() < 200, String.valueOf(n3));
        }

        // ── HonestClaim per item: a rename that worked on clip B does not make good a failed one on clip A ──
        {
            com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger t = new com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger();
            t.ran("rename_clip", "c-a", "Error: no clip called c-a.", false);
            t.ran("rename_clip", "c-b", null, true);
            String tn = com.fadcam.ui.faditor.ai.joybot.HonestClaim.note("Done: both clips are renamed.", t);
            check("honest item: the same tool working on another clip does not clear the failure", tn != null
                    && tn.contains("didn't work") && tn.contains("c-a"), String.valueOf(tn));
            com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger t2 = new com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger();
            t2.ran("rename_clip", "c-a", "Error: busy.", false);
            t2.ran("rename_clip", "c-a", null, true);
            check("honest item: a retry on the same clip does clear it",
                    com.fadcam.ui.faditor.ai.joybot.HonestClaim.note("Done: renamed.", t2) == null, "");
            com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger t3 = new com.fadcam.ui.faditor.ai.joybot.HonestClaim.Ledger();
            t3.ran("rename_clip", null, "Error: busy.", false);
            t3.ran("rename_clip", "c-b", null, true);
            check("honest item: no target on the failure keeps the old tool-wide rule",
                    com.fadcam.ui.faditor.ai.joybot.HonestClaim.note("Done: renamed.", t3) == null, "");
        }

        // ── JobKey: a killed VisLab / JoyBrush / TextLab job carries on where it ran (BOT-A16, 11-13) ──
        {
            check("job key: a Studio project's job is resumable",
                    com.fadcam.ui.faditor.ai.joybot.JobKey.resumable("p1", "STUDIO"), "");
            for (String r : new String[]{"VISLAB", "JOYBRUSH", "TEXTLAB"}) {
                check("job key: a " + r + " job with no project is resumable",
                        com.fadcam.ui.faditor.ai.joybot.JobKey.resumable(null, r), "");
            }
            check("job key: a lobby question is not kept", !com.fadcam.ui.faditor.ai.joybot.JobKey.resumable(null, "LOBBY"), "");
            eq("job key: spelled like the agent's conversation key (project)", "project:p1",
                    com.fadcam.ui.faditor.ai.joybot.JobKey.of("p1", "STUDIO"));
            eq("job key: spelled like the agent's conversation key (room)", "room:VISLAB",
                    com.fadcam.ui.faditor.ai.joybot.JobKey.of(null, "VISLAB"));
            eq("job key: a pre-11-13 file (project id only) is a Studio job", "project:p1",
                    com.fadcam.ui.faditor.ai.joybot.JobKey.fromSaved("", "p1"));
            eq("job key: a saved room key is kept", "room:JOYBRUSH",
                    com.fadcam.ui.faditor.ai.joybot.JobKey.fromSaved("room:JOYBRUSH", ""));
            eq("job key: a file naming nothing has nothing to carry on", null,
                    com.fadcam.ui.faditor.ai.joybot.JobKey.fromSaved("", ""));
            eq("job key: room of a project job", "STUDIO", com.fadcam.ui.faditor.ai.joybot.JobKey.roomOf("project:p1"));
            eq("job key: room of a VisLab job", "VISLAB", com.fadcam.ui.faditor.ai.joybot.JobKey.roomOf("room:VISLAB"));
            eq("job key: Studio's carry-on words unchanged", "Check the project first — some of it is already done.",
                    com.fadcam.ui.faditor.ai.joybot.JobKey.checkFirst("STUDIO"));
            check("job key: VisLab carry-on reads the look first, no repeats",
                    com.fadcam.ui.faditor.ai.joybot.JobKey.checkFirst("VISLAB").contains("don't repeat"), "");
            // The agent's own key must stay spelled the same way, read as text (JoybotAgent needs Android).
            try {
                String agent = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                        "app/src/main/java/com/fadcam/ui/faditor/ai/joybot/JoybotAgent.java")), "UTF-8");
                check("job key: JoybotAgent.conversationKey has the same spelling",
                        agent.contains("return projectId != null ? \"project:\" + projectId : \"room:\" + room.name();"), "");
                check("job key: a finished request clears only its own job",
                        agent.contains("JobFile.clearIf(app, ask.key());") && !agent.contains("JobFile.clear(app);\n                AIJobService"), "");
                check("job key: every checkpoint goes through JobFile.save's own rule",
                        !agent.contains("if (ask.projectId != null) JobFile.save"), "");
            } catch (java.io.IOException ex) {
                check("job key: agent readable", false, ex.toString());
            }
        }

        // ── InkAlign: SpriteLab's Auto-centre / Feet arithmetic for Joybot (BOT-A31, 11-14) ──
        {
            java.util.Map<Integer, com.fadcam.ui.faditor.ai.joybot.InkAlign.Box> boxes = new java.util.LinkedHashMap<>();
            // 100x100 cells; a drawing 20 wide sitting high, and one sitting low.
            boxes.put(0, new com.fadcam.ui.faditor.ai.joybot.InkAlign.Box(10, 10, 30, 50, 100, 100));
            boxes.put(1, new com.fadcam.ui.faditor.ai.joybot.InkAlign.Box(60, 40, 80, 90, 100, 100));
            java.util.Map<Integer, float[]> c = com.fadcam.ui.faditor.ai.joybot.InkAlign.shifts(boxes, 0.5f, 0.5f, false);
            check("align: centre puts cell 0's middle on the pivot", c.get(0)[0] == 30f && c.get(0)[1] == 20f,
                    java.util.Arrays.toString(c.get(0)));
            check("align: centre puts cell 1's middle on the pivot", c.get(1)[0] == -20f && c.get(1)[1] == -15f,
                    java.util.Arrays.toString(c.get(1)));
            java.util.Map<Integer, float[]> f = com.fadcam.ui.faditor.ai.joybot.InkAlign.shifts(boxes, 0.5f, 1f, true);
            // average bottom (50 + 90) / 2 = 70: both bottoms land there; across is still centred.
            check("align: feet line both bottoms up at the average", 50 + f.get(0)[1] == 70f && 90 + f.get(1)[1] == 70f,
                    java.util.Arrays.toString(f.get(0)) + java.util.Arrays.toString(f.get(1)));
            check("align: feet still centre across", f.get(0)[0] == 30f && f.get(1)[0] == -20f, "");
            check("align: nothing to align, nothing moved",
                    com.fadcam.ui.faditor.ai.joybot.InkAlign.shifts(new java.util.HashMap<>(), 0.5f, 0.5f, true).isEmpty(), "");
            eq("align: 'feet' mode", Boolean.TRUE, com.fadcam.ui.faditor.ai.joybot.InkAlign.feetMode("feet"));
            eq("align: 'center' mode", Boolean.FALSE, com.fadcam.ui.faditor.ai.joybot.InkAlign.feetMode("center"));
            eq("align: an unknown mode is refused", null, com.fadcam.ui.faditor.ai.joybot.InkAlign.feetMode("diagonal"));
        }

        // ── Greeting: the owner's 9-09 empty-state words (BOT-A10, 11-14) ──
        {
            String off = com.fadcam.ui.faditor.ai.joybot.Greeting.offline("Did you know x.", true);
            check("greeting: offline says free and no account", off.contains("free and with no account"), off);
            check("greeting: offline says how to get more", off.contains("Connect an AI"), off);
            check("greeting: Studio offers its on-phone editing", off.contains("add captions"), off);
            // 12-08: VisLab and TextLab promised captions and transcribing with no such buttons below
            String other = com.fadcam.ui.faditor.ai.joybot.Greeting.offline("Did you know x.", false);
            check("greeting: outside Studio no video-editing promise",
                    !other.contains("caption") && !other.contains("transcribe") && !other.contains("slides"), other);
            check("greeting: outside Studio says what works offline", other.contains("how do I"), other);
            check("greeting: outside Studio still free, and how to get more",
                    other.contains("free and with no account") && other.contains("Connect an AI"), other);
            String paid = com.fadcam.ui.faditor.ai.joybot.Greeting.connected("Did you know x.", "My OpenAI", "openai/gpt-5");
            check("greeting: connected names the account and model", paid.contains("Connected to My OpenAI (gpt-5)"), paid);
            check("greeting: never a markup, never sees the bill", paid.contains("never adds a markup and never sees your bill"), paid);
            check("greeting: a paid model is told to watch usage", paid.contains("keep an eye on your usage"), paid);
            String free = com.fadcam.ui.faditor.ai.joybot.Greeting.connected("Did you know x.", "OpenRouter",
                    "google/gemma-4-31b-it:free");
            check("greeting: a free model is not nagged about usage", !free.contains("keep an eye"), free);
            check("greeting: the free router counts as free", com.fadcam.ui.faditor.ai.joybot.Greeting.freeModel("openrouter/free"), "");
            String bare = com.fadcam.ui.faditor.ai.joybot.Greeting.connected("Did you know x.", "", "");
            check("greeting: no names, no empty 'Connected to'", !bare.contains("Connected to"), bare);
        }

        // ── CaptureRules: the camera starts only on the person's own words (BOT-A29, 11-13) ──
        {
            com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict GO = com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.GO;
            eq("capture: start when asked, allowed, idle", GO, com.fadcam.ui.faditor.ai.joybot.CaptureRules.decide(
                    "start", false, false, false, true, "start recording with the front camera"));
            eq("capture: a computer on the bridge (no words) can't start it",
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.NOT_ASKED,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decide("start", false, false, false, true, ""));
            eq("capture: a request that isn't about recording can't start it",
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.NOT_ASKED,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decide("start", false, false, false, true, "make the title red"));
            eq("capture: 'stop recording' is no start",
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.NOT_ASKED,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decide("start", false, false, false, true, "stop recording"));
            eq("capture: no permission is reported, not worked round",
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.NO_PERMISSION,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decide("start", false, false, false, false, "film me"));
            eq("capture: start while recording is the wrong state",
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.WRONG_STATE,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decide("start", true, false, false, true, "record"));
            eq("capture: pause a running recording", GO,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decide("pause", true, false, false, true, ""));
            eq("capture: no dual pause", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.NO_DUAL_PAUSE,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decide("pause", true, false, true, true, ""));
            eq("capture: resume only when paused", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.WRONG_STATE,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decide("resume", true, false, false, true, ""));
            eq("capture: stop needs something recording", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.WRONG_STATE,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decide("stop", false, false, false, true, ""));
            eq("screen: asked in their own words, Android's prompt is opened", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.ASK_ANDROID,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideScreen("start", "NONE", "record my screen"));
            eq("screen: a computer on the bridge (no words) can't ask for it", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.NOT_ASKED,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideScreen("start", "NONE", ""));
            eq("screen: a start while recording is the wrong state", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.WRONG_STATE,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideScreen("start", "IN_PROGRESS", "record my screen"));
            // The camera bubble (BOT-A29, last half)
            eq("bubble: show it when asked", GO, com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideBubble("show", false, true, true, "show my webcam bubble"));
            eq("bubble: never shown on the AI's own idea", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.NOT_ASKED,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideBubble("show", false, true, true, "make the title red"));
            eq("bubble: 'hide the webcam' is no request to show it", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.NOT_ASKED,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideBubble("show", false, true, true, "hide the webcam"));
            eq("bubble: drawing over other apps is the person's switch", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.NO_OVERLAY,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideBubble("show", false, false, true, "turn on the camera bubble"));
            eq("bubble: camera permission is the person's tap", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.NO_PERMISSION,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideBubble("show", false, true, false, "show my face"));
            eq("bubble: already showing", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.WRONG_STATE, com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideBubble("show", true, true, true, "show my webcam"));
            eq("bubble: hide a showing one, no words needed", GO, com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideBubble("hide", true, true, true, ""));
            eq("bubble: shrink needs one showing", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.WRONG_STATE, com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideBubble("shrink", false, true, true, ""));
            eq("bubble: move a showing one", GO, com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideBubble("top_left", true, true, true, ""));
            eq("bubble: status", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.STATUS, com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideBubble("status", false, false, false, ""));
            eq("bubble: unknown step", com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.UNKNOWN, com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideBubble("explode", true, true, true, ""));
            eq("bubble corner: top right", 1080 - 300 - 20, com.fadcam.fadrec.ui.BubbleCorner.of("top_right", 1080, 2000, 300, 400, 20).x);
            eq("bubble corner: bottom left stays above the bottom bar", 2000 - 400 - 120, com.fadcam.fadrec.ui.BubbleCorner.of("bottom_left", 1080, 2000, 300, 400, 20).y);
            check("bubble corner: shrink is not a corner", com.fadcam.fadrec.ui.BubbleCorner.of("shrink", 1080, 2000, 300, 400, 20) == null, "");
            check("capture: 'show my webcam' wakes the capture tools",
                    com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("show my webcam bubble").contains("capture"), "");
            eq("screen: pause a running screen recording", GO,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideScreen("pause", "IN_PROGRESS", ""));
            eq("screen: resume only when paused",
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.WRONG_STATE,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideScreen("resume", "IN_PROGRESS", ""));
            eq("screen: resume a paused one", GO,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideScreen("resume", "PAUSED", ""));
            eq("screen: stop needs one running",
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.Verdict.WRONG_STATE,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideScreen("stop", "NONE", ""));
            eq("screen: stop a paused one, with no words", GO,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decideScreen("stop", "PAUSED", ""));
            eq("capture: stop works with no words (a computer may stop it)", GO,
                    com.fadcam.ui.faditor.ai.joybot.CaptureRules.decide("stop", true, true, true, true, ""));
            check("capture: 'start recording' wakes the capture tools",
                    com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick("start recording please").contains("capture"), "");
            // do_trick (BOT-7): asking him for a trick sends his trick tool; editing words don't.
            for (String s : new String[]{"show me a trick", "can you do a backflip for me", "do a little dance", "time for a nap"}) {
                check("router: '" + s + "' sends do_trick",
                        com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick(s).contains("joybot"), "");
            }
            for (String s : new String[]{"flip the clip", "shake the camera less", "play it back", "jump to the end"}) {
                check("router: '" + s + "' leaves do_trick out",
                        !com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick(s).contains("joybot"), "");
            }
            eq("router: do_trick is in its own family", "joybot",
                    com.fadcam.ui.faditor.ai.joybot.ToolRouter.familyOf("do_trick", "joybot"));
        }

        // ── SpriteOptions: mouth shapes and key colours as SpriteLab names them (BOT-A31, 11-13) ──
        {
            String[][] shapes = {{"AA", "AA"}, {"ah", "AA"}, {"mbp", "CLOSURE"}, {"m/b/p", "CLOSURE"}, {"f-v", "FRIC"},
                    {"oo", "OO"}, {"rest", "REST"}, {"Ee", "EE"}};
            for (String[] s : shapes) {
                eq("sprite: mouth '" + s[0] + "'", s[1], com.fadcam.ui.faditor.ai.joybot.SpriteOptions.viseme(s[0]));
            }
            eq("sprite: a yawn is no mouth shape", null, com.fadcam.ui.faditor.ai.joybot.SpriteOptions.viseme("yawn"));
            check("sprite: the six names match the lip-sync's (SpectralVisemeAnalyzer)", java.util.Arrays.equals(
                    com.fadcam.ui.faditor.ai.joybot.SpriteOptions.VISEMES,
                    new String[]{"REST", "AA", "EE", "OO", "CLOSURE", "FRIC"}), "");
            eq("sprite: green", (Integer) 0xFF00FF00, com.fadcam.ui.faditor.ai.joybot.SpriteOptions.keyColour("green"));
            eq("sprite: #ff00ff", (Integer) 0xFFFF00FF, com.fadcam.ui.faditor.ai.joybot.SpriteOptions.keyColour("#ff00ff"));
            eq("sprite: none is no key", (Integer) 0, com.fadcam.ui.faditor.ai.joybot.SpriteOptions.keyColour("none"));
            eq("sprite: an unreadable colour is refused", null, com.fadcam.ui.faditor.ai.joybot.SpriteOptions.keyColour("greenish"));
            eq("sprite: tolerance 15% is 0.15", 0.15f, com.fadcam.ui.faditor.ai.joybot.SpriteOptions.tolerance(15.0, 0f));
            eq("sprite: tolerance capped at 50%", 0.5f, com.fadcam.ui.faditor.ai.joybot.SpriteOptions.tolerance(90.0, 0f));
            eq("sprite: no tolerance keeps the sheet's", 0.2f, com.fadcam.ui.faditor.ai.joybot.SpriteOptions.tolerance(null, 0.2f));
            try {
                String lip = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                        "app/src/main/java/com/fadcam/ui/faditor/avatar/SpectralVisemeAnalyzer.java")), "UTF-8");
                check("sprite: SpectralVisemeAnalyzer still names these six",
                        lip.replaceAll("\\s+", " ").contains("\"REST\", \"AA\", \"EE\", \"OO\", \"CLOSURE\", \"FRIC\""), "");
            } catch (java.io.IOException ex) {
                check("sprite: analyzer readable", false, ex.toString());
            }
        }

        // ── CellTags: Joybot's sprite cell tags, spelled as SpriteLab spells them (AN-05, 11-13) ──
        {
            java.util.List<String> parsed = com.fadcam.ui.faditor.ai.joybot.CellTags.parse(
                    Arrays.asList(" Mouth ", "mouth, OPEN", "#blink", ""));
            eq("cell tags: cleaned, split on commas, no repeats", "[mouth, open, blink]", parsed.toString());
            java.util.List<String> have = Arrays.asList("mouth", "closed");
            eq("cell tags: add keeps the old and adds the new", "[mouth, closed, open]",
                    com.fadcam.ui.faditor.ai.joybot.CellTags.apply(have, Arrays.asList("open", "mouth"),
                            com.fadcam.ui.faditor.ai.joybot.CellTags.Mode.ADD).toString());
            eq("cell tags: set replaces", "[open]", com.fadcam.ui.faditor.ai.joybot.CellTags.apply(have,
                    Arrays.asList("open"), com.fadcam.ui.faditor.ai.joybot.CellTags.Mode.SET).toString());
            eq("cell tags: remove takes off only those", "[closed]", com.fadcam.ui.faditor.ai.joybot.CellTags.apply(have,
                    Arrays.asList("mouth"), com.fadcam.ui.faditor.ai.joybot.CellTags.Mode.REMOVE).toString());
            eq("cell tags: remove with none given clears", "[]", com.fadcam.ui.faditor.ai.joybot.CellTags.apply(have,
                    new java.util.ArrayList<String>(), com.fadcam.ui.faditor.ai.joybot.CellTags.Mode.REMOVE).toString());
            eq("cell tags: unknown mode is add", com.fadcam.ui.faditor.ai.joybot.CellTags.Mode.ADD,
                    com.fadcam.ui.faditor.ai.joybot.CellTags.modeOf("whatever"));
            eq("cell tags: replace means set", com.fadcam.ui.faditor.ai.joybot.CellTags.Mode.SET,
                    com.fadcam.ui.faditor.ai.joybot.CellTags.modeOf(" Replace"));
            check("cell tags: 'lip sync' wakes the sprite tools", com.fadcam.ui.faditor.ai.joybot.ToolRouter.pick(
                    "tag the mouths for lip sync").contains("sprites"), "");
        }

        // ── HelpBook.wantsChange: a request that must end in a change (Note 9, 2026-10-15) ──
        {
            check("wants change: name every cell", com.fadcam.ui.faditor.ai.joybot.HelpBook.wantsChange(
                    "this is my Starguy sprite sheet of expressions. Look at it and name every cell with its expression"), "");
            check("wants change: fade the title", com.fadcam.ui.faditor.ai.joybot.HelpBook.wantsChange(
                    "make the hello 2 text fade in over 2 seconds"), "");
            check("not a change: look and tell me, do not change", !com.fadcam.ui.faditor.ai.joybot.HelpBook.wantsChange(
                    "look at my sprite sheet and tell me what each cell shows. Do not change anything."), "");
            check("not a change: a question", !com.fadcam.ui.faditor.ai.joybot.HelpBook.wantsChange(
                    "how do I add captions?"), "");
            check("not a change: describe", !com.fadcam.ui.faditor.ai.joybot.HelpBook.wantsChange(
                    "describe the second clip"), "");
            check("not a change: 'names' inside a word", !com.fadcam.ui.faditor.ai.joybot.HelpBook.wantsChange(
                    "nice cinematography"), "");
            // Asked politely it is still an order, and a slip of the thumb changes nothing (12-24).
            for (String s : new String[]{"can you make the title bigger?", "Could you please delete the draft?", "hey joybot can u mute the first clip?"})
                check("a polite order: " + s, com.fadcam.ui.faditor.ai.joybot.HelpBook.politeOrder(s), "");
            for (String s : new String[]{"can you tell me what a transition is?", "how do I add captions?", "is the title red now?", "make the title red"})
                check("not a polite order: " + s, !com.fadcam.ui.faditor.ai.joybot.HelpBook.politeOrder(s), "");
            check("an order with slips: mkae teh title", com.fadcam.ui.faditor.ai.joybot.HelpBook.ordersChange("mkae teh title say Hello"), "");
            for (String s : new String[]{"turn the safe zone off and delete the second clip", "cut the ums, then add captions", "can you hide the second drawer and mute the music?"})
                check("two orders: " + s, com.fadcam.ui.faditor.ai.joybot.HelpBook.twoOrders(s) != null, "");
            for (String s : new String[]{"make the title red and bigger", "how do I cut the ums and add captions?", "turn the safe zone off", "make the hat follow Bob and Tom", "cut and paste"})
                check("one order: " + s, com.fadcam.ui.faditor.ai.joybot.HelpBook.twoOrders(s) == null, "");
            eq("the second half, as typed", "delete the clip Beach", com.fadcam.ui.faditor.ai.joybot.HelpBook.twoOrders("turn the safe zone off and delete the clip Beach")[1]);
            check("done in German", com.fadcam.ui.faditor.ai.joybot.HonestTongue.claims("Fertig! Der Titel ist jetzt rot."), "");
            check("a German no", com.fadcam.ui.faditor.ai.joybot.HonestTongue.admits("Das kann ich leider nicht machen."), "");
            check("English is not one of its languages", !com.fadcam.ui.faditor.ai.joybot.HonestTongue.claims("Done! The title is red now."), "");
            HonestTongueCases.run(IdeaEngineTest::check);
        }

        // ── SlideContract: a slide that would draw nothing is refused (Note 9, 2026-10-15) ──
        {
            String head = "<!doctype html><html><body>";
            String tail = "<script src=\"gsap.min.js\"></script><script src=\"faditor_runtime.js\"></script>";
            // The real one: bare stage, animates a #title it never wrote, loose gsap.to tweens.
            String empty = head + "<div id=\"stage\"></div>" + tail
                    + "<script>const tl = gsap.timeline({paused:true});"
                    + "const title = document.getElementById('title');"
                    + "if (title) { gsap.to(title, {opacity:1, duration:0.4}); }"
                    + "Faditor.register(tl, 3500);</script></body></html>";
            String why = com.fadcam.ui.faditor.slides.SlideContract.validate(empty);
            check("slide gate: the empty Note 9 slide is refused", why != null, String.valueOf(why));
            // The 10-14 overlay that was fine (a #bg and a #title, tl.fromTo, a colour '#FFD700' in CSS).
            String good = head + "<style>#title{color:#FFD700}</style><div id=\"stage\"><div id=\"bg\"></div>"
                    + "<h1 id=\"title\">Restore video test</h1></div>" + tail
                    + "<script>const tl = gsap.timeline({paused:true});"
                    + "tl.fromTo('#bg', {opacity:0}, {opacity:0.6, duration:1});"
                    + "tl.fromTo('#title', {opacity:0, color:'#FFD700'}, {opacity:1, duration:1.5}, '-=0.5');"
                    + "Faditor.register(tl, 3500);</script></body></html>";
            String ok = com.fadcam.ui.faditor.slides.SlideContract.validate(good);
            check("slide gate: a real slide (with a colour that looks like an id) passes", ok == null, String.valueOf(ok));
            String loose = good.replace("tl.fromTo(", "gsap.fromTo(");
            check("slide gate: loose gsap tweens are refused",
                    com.fadcam.ui.faditor.slides.SlideContract.validate(loose) != null, "");
            String built = head + "<div id=\"stage\"></div>" + tail
                    + "<script>const tl = gsap.timeline({paused:true});"
                    + "const t = document.createElement('div'); t.id = 'title'; t.textContent = 'Hi';"
                    + "document.getElementById('stage').appendChild(t);"
                    + "tl.from(t, {opacity:0}); Faditor.register(tl, 2000);</script></body></html>";
            check("slide gate: a script that builds its elements passes",
                    com.fadcam.ui.faditor.slides.SlideContract.validate(built) == null,
                    String.valueOf(com.fadcam.ui.faditor.slides.SlideContract.validate(built)));
            check("slide gate: the plain fallback passes", com.fadcam.ui.faditor.slides.SlideContract.validate(
                    com.fadcam.ui.faditor.slides.SlideContract.buildFallbackHtml(1080, 1920,
                            com.fadcam.ui.faditor.slides.SlideContract.MODE_OVERLAY, "Hi", 3000)) == null, "");
        }

        // ── Joybot's rooms: Sprite Lab and the Library ───────────────────
        {
            // A sheet-only project is not "empty" to Sprite Lab: its sheet ideas still show.
            ProjectFacts f = new ProjectFacts();
            f.online = true;
            ProjectFacts.SheetFacts s = new ProjectFacts.SheetFacts();
            s.id = "sh2"; s.name = "Cat"; s.cells = 8; s.namedCells = 8; s.animations = 0;
            f.sheets.add(s);
            IdeaEngine.Offer lab = IdeaEngine.offer(f, IdeaEngine.Room.SPRITELAB, FLOWS, NONE);
            check("spritelab: sheet-only project offers ideas", lab.hasIdea(), labels(lab));
            eq("spritelab: all named, no animation: make an animation", "Make an animation", lab.ideas.get(0).label);
            eq("spritelab: make an animation is ASK", Idea.Kind.ASK, lab.ideas.get(0).kind);
            eq("spritelab: the idea targets the sheet", "sh2", lab.ideas.get(0).target);
            check("spritelab: no name-the-cells when every cell is named",
                    !labels(lab).contains("Name the cells"), labels(lab));

            s.namedCells = 0; s.animations = 2;
            lab = IdeaEngine.offer(f, IdeaEngine.Room.SPRITELAB, FLOWS, NONE);
            eq("spritelab: unnamed cells: name the cells first", "Name the cells", lab.ideas.get(0).label);
            eq("spritelab: name the cells is ASK", Idea.Kind.ASK, lab.ideas.get(0).kind);
            check("spritelab: name the cells asks Joybot to look",
                    lab.ideas.get(0).say.startsWith("Look at my sprite sheet"), lab.ideas.get(0).say);
            check("spritelab: animations exist, no make-an-animation",
                    !labels(lab).contains("Make an animation"), labels(lab));

            // Sprite Lab never falls through into the talking-video ideas.
            f.spine.add(transcribed("c9", "Talk", 60_000, 50));
            lab = IdeaEngine.offer(f, IdeaEngine.Room.SPRITELAB, FLOWS, NONE);
            check("spritelab: no talking-video ideas", !labels(lab).contains("Transcribe")
                    && !labels(lab).contains("captions"), labels(lab));

            f.online = false;
            lab = IdeaEngine.offer(f, IdeaEngine.Room.SPRITELAB, FLOWS, NONE);
            // BOT2-g: the AI sheet ideas hide offline; only the help book's how-tos stay.
            for (Idea i : lab.ideas) check("spritelab offline: no AI sheet idea (" + i.label + ")", !i.needsKey, labels(lab));
            check("spritelab offline: a how-to stays", labels(lab).contains("How do I slice a sheet?"), labels(lab));

            // Library: the newest recording this project does not use, taken to the Library tab.
            ProjectFacts lib = new ProjectFacts();
            lib.newestRecordingNotInProject = "Sunset 3";
            IdeaEngine.Offer lo = IdeaEngine.offer(lib, IdeaEngine.Room.LIBRARY, FLOWS, NONE);
            eq("library: newest recording first", "Show my newest recording", lo.ideas.get(0).label);
            eq("library: it is a route", Idea.Kind.ROUTE, lo.ideas.get(0).kind);
            eq("library: route goes to the library tab", IdeaEngine.ROUTE_LIBRARY, lo.ideas.get(0).flow);
            eq("library opener", "“Sunset 3” is your newest recording, and this project doesn't use it yet.",
                    lo.opener);
            eq("library: the route, then the how-tos (BOT2-g), with Something else", 4, lo.ideas.size());
            lib.online = false;
            lo = IdeaEngine.offer(lib, IdeaEngine.Room.LIBRARY, FLOWS, NONE);
            check("library offline: route still offered (no model needed)", lo.hasIdea(), labels(lo));

            lib.newestRecordingNotInProject = "";
            lo = IdeaEngine.offer(lib, IdeaEngine.Room.LIBRARY, FLOWS, NONE);
            check("library: nothing unused, only the how-tos (BOT2-g)", !labels(lo).contains("Show my newest recording")
                    && labels(lo).contains("How do I search my library?"), labels(lo));

            // The Library room shows only its own idea, even for a project with clips.
            lib.newestRecordingNotInProject = "Sunset 3";
            lib.spine.add(transcribed("c10", "Talk", 60_000, 50));
            lo = IdeaEngine.offer(lib, IdeaEngine.Room.LIBRARY, FLOWS, NONE);
            eq("library: only the library's own ideas beside Something else", 4, lo.ideas.size());
            IdeaEngine.Offer so = IdeaEngine.offer(lib, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("studio: no library route", !labels(so).contains("Show my newest recording"), labels(so));
        }

        // BOT2-g (12-11, orchestrator's call): with NO AI connected every room's chat still offers at least one idea
        // that works on the phone (a how-to the help book answers, a route, a direct action); AI ideas only with a model.
        {
            for (IdeaEngine.Room r : new IdeaEngine.Room[]{IdeaEngine.Room.VISLAB, IdeaEngine.Room.TEXTLAB,
                    IdeaEngine.Room.JOYBRUSH, IdeaEngine.Room.LIBRARY, IdeaEngine.Room.SPRITELAB, IdeaEngine.Room.AVATAR,
                    IdeaEngine.Room.STUDIO, IdeaEngine.Room.LOBBY}) {
                ProjectFacts off = new ProjectFacts();
                off.online = false;
                IdeaEngine.Offer o = IdeaEngine.offer(off, r, FLOWS, NONE);
                int working = 0;
                for (Idea i : o.ideas) {
                    if (i.kind == Idea.Kind.TYPE) continue;
                    check(r + " offline: no AI-only idea (" + i.label + ")", !i.needsKey, labels(o));
                    if (i.kind == Idea.Kind.ASK) {
                        com.fadcam.ui.faditor.ai.joybot.HelpBook.Topic tp = com.fadcam.ui.faditor.ai.joybot.HelpBook.find(i.say);
                        check(r + " offline: the help book answers '" + i.say + "'", tp != null, labels(o));
                        if (tp != null && i.key.startsWith("howto_")) {
                            eq(r + " offline: '" + i.say + "' finds its own topic", i.key.substring(6), tp.id);
                        }
                    }
                    working++;
                }
                check(r + " offline: at least one idea that works with no AI", working >= 1, labels(o));
                ProjectFacts on = new ProjectFacts();
                on.online = true;
                IdeaEngine.Offer oo = IdeaEngine.offer(on, r, FLOWS, NONE);
                check(r + " online: still offers ideas", oo.hasIdea(), labels(oo));
            }
            ProjectFacts on = new ProjectFacts();
            on.online = true;
            IdeaEngine.Offer vo = IdeaEngine.offer(on, IdeaEngine.Room.VISLAB, FLOWS, NONE);
            check("vislab online: the AI ideas lead", vo.ideas.get(0).needsKey, labels(vo));
        }

        // BOT2-d (12-11): the Library's own buttons with a model and no project (its orb says "find, tidy and open things
        // here"); before, a Library chat fell through to the lobby's "Start a project" on the Note 9.
        {
            ProjectFacts lib = new ProjectFacts();
            lib.online = true;
            IdeaEngine.Offer lo = IdeaEngine.offer(lib, IdeaEngine.Room.LIBRARY, FLOWS, NONE);
            check("library room: Find something", labels(lo).contains("Find something"), labels(lo));
            check("library room: open the newest drawing", labels(lo).contains("Open my newest drawing"), labels(lo));
            check("library room: never the lobby's Start a project", !labels(lo).contains("Start a project"), labels(lo));
            lib.newestRecordingNotInProject = "Sunset 3";
            lo = IdeaEngine.offer(lib, IdeaEngine.Room.LIBRARY, FLOWS, NONE);
            eq("library room: the unused recording still leads", "Show my newest recording", lo.ideas.get(0).label);
        }

        // Auto-markers, Joybot's idea (SPEC_AUTO_MARKERS step 5): offered only when Detect found moments.
        {
            ProjectFacts m = facts(transcribed("m1", "Walk", 60_000, 50));
            m.detectMoments = 12;
            m.online = false;
            IdeaEngine.Offer mo = IdeaEngine.offer(m, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            Idea mi = null;
            for (Idea i : mo.ideas) if ("detect_marks".equals(i.key)) mi = i;
            check("moments: idea offered when Detect found some (works offline)", mi != null, labels(mo));
            if (mi != null) {
                eq("moments: label", "Add the moments", mi.label);
                eq("moments: it is a route", Idea.Kind.ROUTE, mi.kind);
                eq("moments: route name", IdeaEngine.ROUTE_MOMENTS, mi.flow);
                check("moments: opener quotes the real count", mi.opener != null && mi.opener.contains("12 moments"),
                        String.valueOf(mi.opener));
            }
            m.detectMoments = 1;
            mo = IdeaEngine.offer(m, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            boolean one = false;
            for (Idea i : mo.ideas) if ("detect_marks".equals(i.key)) one = i.opener != null && i.opener.contains("1 moment ") ;
            check("moments: singular for one", one, labels(mo));
            m.detectMoments = 0;
            mo = IdeaEngine.offer(m, IdeaEngine.Room.STUDIO, FLOWS, NONE);
            check("moments: none found, no idea", !labels(mo).contains("Add the moments"), labels(mo));
            m.detectMoments = 12;
            Set<String> quiet = new HashSet<>(Arrays.asList("detect_marks"));
            mo = IdeaEngine.offer(m, IdeaEngine.Room.STUDIO, FLOWS, quiet);
            check("moments: stays quiet once dismissed", !labels(mo).contains("Add the moments"), labels(mo));
            mo = IdeaEngine.offer(m, IdeaEngine.Room.LIBRARY, FLOWS, NONE);
            check("moments: not in the Library room", !labels(mo).contains("Add the moments"), labels(mo));
        }

        // Recipes (gap F7): a recipe replays offline only when no step names this project's things.
        {
            List<Idea.Step> portable = Arrays.asList(
                    Idea.Step.of("toggle_captions", "clipId", "all"),
                    Idea.Step.of("set_text_style", "text", "all", "font", "Mono"));
            check("recipe: all-clips steps are portable",
                    com.fadcam.ui.faditor.ai.joybot.Recipe.portable(portable), "");
            check("recipe: a clip id makes it not portable",
                    !com.fadcam.ui.faditor.ai.joybot.Recipe.portable(Arrays.asList(
                            Idea.Step.of("toggle_captions", "clipId", "3f2a9c1e-1b2c-4d5e-8f90-123456789abc"))), "");
            check("recipe: a named text makes it not portable",
                    !com.fadcam.ui.faditor.ai.joybot.Recipe.portable(Arrays.asList(
                            Idea.Step.of("set_text_style", "text", "hello 2"))), "");
            check("recipe: an empty recipe is not portable",
                    !com.fadcam.ui.faditor.ai.joybot.Recipe.portable(new java.util.ArrayList<Idea.Step>()), "");
            eq("recipe: slug drops punctuation", "clean-up-my-talk",
                    com.fadcam.ui.faditor.ai.joybot.Recipe.slug("Clean up my talk!"));
            com.fadcam.ui.faditor.ai.joybot.Recipe r =
                    new com.fadcam.ui.faditor.ai.joybot.Recipe("Tidy", "tidy up", portable);
            check("recipe: describe says offline when portable", r.describe().contains("offline"), r.describe());
        }

        bot7Honesty();
        bot7Shapes();
        bot7CreateTree();
        bot7Guide();

        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    // ── BOT-7: lobby guide, jokes, room colours ─────────────────────────────

    static void bot7Guide() {
        // First buttons: no typing needed.
        StringBuilder l = new StringBuilder();
        for (Idea i : com.fadcam.ui.faditor.ai.joybot.LobbyGuide.firstButtons()) l.append(i.label).append(" | ");
        eq("lobby: first buttons", "Create something | Help | Show me around | What can I do? | ", l.toString());
        for (Idea i : com.fadcam.ui.faditor.ai.joybot.LobbyGuide.firstButtons()) {
            check("lobby: " + i.label + " has a hover label", !i.hint.isEmpty(), "");
            check("lobby: " + i.label + " never quietened", com.fadcam.ui.faditor.ai.joybot.LobbyGuide.isLobbyIdea(i), i.key);
        }
        check("lobby: what-can-I-do names the last project",
                com.fadcam.ui.faditor.ai.joybot.LobbyGuide.whatCanIDo(false, "Holiday").contains("“Holiday”"), "");
        check("lobby: offline offers Connect an AI", com.fadcam.ui.faditor.ai.joybot.LobbyGuide.whatButtons(false, null)
                .stream().anyMatch(i -> i.label.equals("Connect an AI")), "");
        check("lobby: online doesn't", com.fadcam.ui.faditor.ai.joybot.LobbyGuide.whatButtons(true, null)
                .stream().noneMatch(i -> i.label.equals("Connect an AI")), "");
        // Help's questions are all answered offline by the help book.
        for (String q : com.fadcam.ui.faditor.ai.joybot.LobbyGuide.HELP_QUESTIONS) {
            check("lobby help answers: " + q, com.fadcam.ui.faditor.ai.joybot.HelpBook.find(q) != null, "");
        }
        check("lobby: 'show me around' is a tour", com.fadcam.ui.faditor.ai.joybot.LobbyGuide.asksTour("Show me around"), "");
        check("lobby: 'give me a tour please' is a tour", com.fadcam.ui.faditor.ai.joybot.LobbyGuide.asksTour("give me a tour please"), "");
        check("lobby: 'tour the clips' isn't", !com.fadcam.ui.faditor.ai.joybot.LobbyGuide.asksTour("show me around the clips"), "");
        helpIs("how do I make something new", "joybot_create");
        helpIs("why is joybot purple", "joybot_colours");
        // The tour leaves out rooms this version doesn't have.
        java.util.List<com.fadcam.ui.faditor.ai.joybot.LobbyGuide.Stop> all =
                com.fadcam.ui.faditor.ai.joybot.LobbyGuide.tour(r -> false);
        java.util.List<com.fadcam.ui.faditor.ai.joybot.LobbyGuide.Stop> some =
                com.fadcam.ui.faditor.ai.joybot.LobbyGuide.tour(r -> r.equals("avatar"));
        eq("tour: one fewer stop without Avatar", all.size() - 1, some.size());
        // ICON-1 pictures (BOT-7): every create bubble and every tour stop has one; each is a real studiokit drawable
        // and IconViews names it (it is named in code, not looked up, so the build keeps it).
        try {
            String views = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                    "app/src/main/java/com/fadcam/ui/faditor/ai/joybot/IconViews.java")), java.nio.charset.StandardCharsets.UTF_8);
            java.util.List<String[]> icons = new java.util.ArrayList<>();
            for (com.fadcam.ui.faditor.ai.joybot.CreateTree.Kind k : com.fadcam.ui.faditor.ai.joybot.CreateTree.KINDS) {
                icons.add(new String[]{"bubble " + k.id, k.icon});
            }
            for (com.fadcam.ui.faditor.ai.joybot.LobbyGuide.Stop s : all) {
                icons.add(new String[]{"tour " + s.name, com.fadcam.ui.faditor.ai.joybot.RoomIcons.forRoute(s.route)});
            }
            icons.add(new String[]{"a project", com.fadcam.ui.faditor.ai.joybot.RoomIcons.forRoute("project:abc")});
            for (String[] i : icons) {
                boolean file = i[1] != null && new java.io.File("studiokit/src/main/res/drawable/" + i[1] + ".xml").isFile();
                check("icons: " + i[0] + " has its ICON-1 picture (" + i[1] + ")",
                        file && views.contains("case \"" + i[1] + "\": return com.fadcam.studiokit.R.drawable." + i[1] + ";"), "");
            }
            check("icons: Setup has no room icon yet (none drawn)", com.fadcam.ui.faditor.ai.joybot.RoomIcons.forRoute("setup") == null, "");
        } catch (java.io.IOException e) {
            check("icons: IconViews readable", false, e.toString());
        }
        // Jokes: plenty, clean wording, never twice running.
        check("jokes: at least 60", com.fadcam.ui.faditor.ai.joybot.JokeBook.JOKES.size() >= 60,
                "" + com.fadcam.ui.faditor.ai.joybot.JokeBook.JOKES.size());
        check("jokes: no duplicates", new java.util.HashSet<>(com.fadcam.ui.faditor.ai.joybot.JokeBook.JOKES).size()
                == com.fadcam.ui.faditor.ai.joybot.JokeBook.JOKES.size(), "");
        for (String a : new String[]{"tell me a joke", "Tell me another joke!", "joke", "make me laugh", "got any jokes?", "Joybot, tell me a joke please"}) {
            check("jokes: asks “" + a + "”", com.fadcam.ui.faditor.ai.joybot.JokeBook.asks(a), "");
        }
        for (String a : new String[]{"add a joke as a title", "is this a joke", "make the joke text red"}) {
            check("jokes: not “" + a + "”", !com.fadcam.ui.faditor.ai.joybot.JokeBook.asks(a), "");
        }
        // Tricks typed with no AI (owner, 11-15): the plain phrasings, as people say them; never inside a real request.
        String[][] tricks = {{"go to sleep", "sleep"}, {"Joybot, go to sleep!", "sleep"}, {"time for bed", "sleep"}, {"night night", "sleep"},
                {"take a nap", "sleep"}, {"hop on one foot", "hop"}, {"can you hop on one foot?", "hop"}, {"hop", "hop"},
                {"do a backflip", "backflip"}, {"Can you do a backflip for me?", "backflip"}, {"backflip!", "backflip"},
                {"beg", "beg"}, {"beg please", "beg"}, {"roll over", "roll-over"}, {"roll over please joybot", "roll-over"},
                {"shake", "shake"}, {"shake it off", "shake"}, {"Shake!", "shake"},
                {"trim the sleep scene", null}, {"flip the clip", null}, {"shake the camera less", null},
                {"add a hop sound", null}, {"roll the credits", null}, {"how do I flip a layer", null}};
        for (String[] t : tricks) {
            eq("tricks: “" + t[0] + "”", t[1], com.fadcam.ui.lobby.TrickWords.trickFor(t[0]));
        }
        java.util.List<Integer> told = new java.util.ArrayList<>();
        java.util.Random r = new java.util.Random(7);
        boolean repeat = false;
        for (int n = 0; n < 500; n++) {
            int i = com.fadcam.ui.faditor.ai.joybot.JokeBook.pick(told, r);
            int back = Math.min(told.size(), com.fadcam.ui.faditor.ai.joybot.JokeBook.memory());
            if (told.subList(told.size() - back, told.size()).contains(i)) repeat = true;
            told.add(i);
            while (told.size() > com.fadcam.ui.faditor.ai.joybot.JokeBook.memory()) told.remove(0);
        }
        check("jokes: none back before most others have had a turn (500 draws)", !repeat, "");
        // Room colours: Studio keeps its greens; lobby wears Joybot's orb; one room named → that room.
        com.fadcam.ui.faditor.ai.joybot.RoomColours.Pair p = com.fadcam.ui.faditor.ai.joybot.RoomColours.of("studio");
        eq("colour: Studio is aqua to lime", "#35F6BF #97FE8B", String.format("#%06X #%06X", p.start & 0xFFFFFF, p.end & 0xFFFFFF));
        eq("colour: lobby home is Joybot", "joybot", com.fadcam.ui.faditor.ai.joybot.RoomColours.home(IdeaEngine.Room.LOBBY));
        eq("colour: Studio home is Studio", "studio", com.fadcam.ui.faditor.ai.joybot.RoomColours.home(IdeaEngine.Room.STUDIO));
        eq("colour: unknown → Joybot", "joybot", com.fadcam.ui.faditor.ai.joybot.RoomColours.of("nowhere").room);
        eq("colour: route 'record' → Capture", "capture", com.fadcam.ui.faditor.ai.joybot.RoomColours.of("record").room);
        eq("colour: 'send this to VisLab?' wears VisLab", "vislab",
                com.fadcam.ui.faditor.ai.joybot.RoomColours.about("studio", "Send this to VisLab?"));
        eq("colour: two rooms keep home", "studio",
                com.fadcam.ui.faditor.ai.joybot.RoomColours.about("studio", "Send it to VisLab or TextLab?"));
        eq("colour: 'send this to MusicScape?' wears MusicScape's (NAME-1)", "vislab",
                com.fadcam.ui.faditor.ai.joybot.RoomColours.about("studio", "Send this to MusicScape?"));
        eq("colour: 'Opening TitleScreen.' wears TitleScreen's (NAME-1)", "textlab",
                com.fadcam.ui.faditor.ai.joybot.RoomColours.about("joybot", "Opening TitleScreen."));
        eq("colour: MusicScape and TitleScreen named: two rooms keep home", "studio",
                com.fadcam.ui.faditor.ai.joybot.RoomColours.about("studio", "Send it to MusicScape or TitleScreen?"));
        eq("colour: Avatar Studio isn't the Studio", "avatar",
                com.fadcam.ui.faditor.ai.joybot.RoomColours.about("joybot", "Opening Avatar Studio."));
        eq("colour: a new Studio project → Studio", "studio",
                com.fadcam.ui.faditor.ai.joybot.RoomColours.about("joybot", "Making a new 3:1 (wide) Studio project."));
        eq("colour: nothing named keeps home", "joybot",
                com.fadcam.ui.faditor.ai.joybot.RoomColours.about("joybot", "Hi, I'm Joybot."));
        for (com.fadcam.ui.faditor.ai.joybot.CreateTree.Kind k : com.fadcam.ui.faditor.ai.joybot.CreateTree.KINDS) {
            check("colour: bubble " + k.id + " has its room's colours",
                    !com.fadcam.ui.faditor.ai.joybot.RoomColours.of(k.room).room.equals("joybot"), k.room);
        }
    }

    // ── BOT-7: honesty before action (Preflight) ─────────────────────────────

    static com.fadcam.ui.faditor.ai.joybot.Preflight.Verdict pf(String tool, String wing, boolean reads,
            String title, IdeaEngine.Room room, boolean open, String lastId, String lastName, String asked) {
        return com.fadcam.ui.faditor.ai.joybot.Preflight.check(
                new com.fadcam.ui.faditor.ai.joybot.Preflight.What(tool, wing, reads, title),
                new com.fadcam.ui.faditor.ai.joybot.Preflight.Here(room, open, lastId, lastName), asked);
    }

    static void bot7Honesty() {
        com.fadcam.ui.faditor.ai.joybot.Preflight.Verdict v;
        // The owner's case, 11-15: "make a transition" in the lobby.
        v = pf("set_transition", "STUDIO", false, "Set a transition", IdeaEngine.Room.LOBBY, false, "p1", "Holiday", "make a transition");
        eq("honest: lobby transition asks first", "ASK", v.kind);
        eq("honest: lobby ask in their words", "Make a transition in “Holiday”, the last project you had open? I'll open it so we can look at it together.", v.say);
        eq("honest: lobby ask opens that project", "p1", v.projectId);
        eq("honest: lobby ask wears Studio's colour", "studio", v.room);
        // Same, older tool (no spec), no name read yet.
        v = pf("add_transition", "", false, null, IdeaEngine.Room.LOBBY, false, "p1", null, null);
        eq("honest: older tool asks too", "ASK", v.kind);
        check("honest: no name → 'the last project you had open'", v.say.contains("the last project you had open"), v.say);
        // No project anywhere: can't, and offers a new one.
        v = pf("set_transition", "STUDIO", false, "Set a transition", IdeaEngine.Room.LOBBY, false, null, null, null);
        eq("honest: no project at all → can't", "CANT", v.kind);
        eq("honest: no project sentence", "No Studio project is open, so I can't set a transition here.", v.say);
        eq("honest: no project → offers a new video", "video", v.createKind);
        // In the Studio with the project open: go.
        v = pf("set_transition", "STUDIO", false, "Set a transition", IdeaEngine.Room.STUDIO, true, null, null, null);
        check("honest: Studio with a project → go", v.go(), v.toString());
        // VisLab from the lobby: ask; inside VisLab: go; a read from anywhere: go.
        v = pf("vislab_set_knob", "APP", false, "Turn a knob", IdeaEngine.Room.LOBBY, false, null, null, null);
        eq("honest: VisLab from lobby asks", "ASK", v.kind);
        eq("honest: VisLab ask opens VisLab", "vislab", v.nearestRoute);
        check("honest: VisLab in VisLab goes", pf("vislab_set_knob", "APP", false, "Turn a knob", IdeaEngine.Room.VISLAB, false, null, null, null).go(), "");
        check("honest: VisLab read goes anywhere", pf("vislab_describe", "APP", true, "Describe", IdeaEngine.Room.STUDIO, true, null, null, null).go(), "");
        v = pf("textlab_set_words", "APP", false, "Set the words", IdeaEngine.Room.STUDIO, true, null, null, null);
        eq("honest: TextLab from Studio asks", "ASK", v.kind);
        eq("honest: TextLab ask wears TextLab", "textlab", v.room);
        // JoyBrush's hands: only in JoyBrush.
        v = pf("joybrush_layers", "APP", false, "Change layers", IdeaEngine.Room.LOBBY, false, "p1", "Holiday", null);
        eq("honest: JoyBrush outside JoyBrush can't", "CANT", v.kind);
        eq("honest: JoyBrush nearest", "Open JoyBrush", v.nearestLabel);
        check("honest: JoyBrush drawings list reads anywhere", pf("joybrush_drawings", "APP", true, "List drawings", IdeaEngine.Room.LOBBY, false, null, null, null).go(), "");
        check("honest: JoyBrush in JoyBrush goes", pf("joybrush_layers", "APP", false, "Change layers", IdeaEngine.Room.JOYBRUSH, false, null, null, null).go(), "");
        // App-wide actions go anywhere (a new project, open a room).
        check("honest: new project goes from the lobby", pf("new_studio_project", "APP", false, "Start a new Studio project", IdeaEngine.Room.LOBBY, false, null, null, null).go(), "");
        check("honest: open_room goes", pf("open_room", "APP", false, "Open a part of the app", IdeaEngine.Room.LOBBY, false, null, null, null).go(), "");
        // In VisLab, a Studio tool with no project can't (never runs on a hidden one).
        v = pf("set_transition", "STUDIO", false, "Set a transition", IdeaEngine.Room.VISLAB, false, "p1", "Holiday", null);
        eq("honest: Studio tool inside VisLab can't", "CANT", v.kind);
        // What the model is told: never a "done".
        String told = com.fadcam.ui.faditor.ai.joybot.Preflight.toolAnswer(
                pf("set_transition", "STUDIO", false, "Set a transition", IdeaEngine.Room.LOBBY, false, null, null, null));
        check("honest: model told it didn't run", told.startsWith("Error: not run:"), told);
        check("honest: model told never 'doing it'", told.contains("never say it's done"), told);
        check("honest: model's own offer to open gets the button", com.fadcam.ui.faditor.ai.joybot.Preflight.offersToOpen(
                "There's no project open right now. Want me to open your last one, “Untitled 3:1”?", "Untitled 3:1"), "");
        check("honest: a mention without a question gets none", !com.fadcam.ui.faditor.ai.joybot.Preflight.offersToOpen(
                "Untitled 3:1 is your newest project.", "Untitled 3:1"), "");
        // In the lobby a project change is asked about before any AI (Note 9 11-15).
        for (String w : new String[]{"make a transition", "add captions", "cut the ums", "turn the music down", "put a title on it"}) {
            check("lobby asks first: “" + w + "”", com.fadcam.ui.faditor.ai.joybot.Preflight.lobbyProjectChange(w), "");
        }
        for (String w : new String[]{"a new blank studio project 3:1", "turn on dark mode", "how do I add captions?",
                "tell me a joke", "I want to make something", "open vislab"}) {
            check("lobby doesn't ask: “" + w + "”", !com.fadcam.ui.faditor.ai.joybot.Preflight.lobbyProjectChange(w), "");
        }
        eq("lobby ask sentence", "Make a transition in “Holiday”, the last project you had open? I'll open it so we can look at it together.",
                com.fadcam.ui.faditor.ai.joybot.Preflight.lobbyAsk("make a transition", "p1", "Holiday").say);
        eq("lobby ask with no last project", null, com.fadcam.ui.faditor.ai.joybot.Preflight.lobbyAsk("make a transition", null, null));
        // A long request isn't parroted into the question.
        v = pf("set_transition", "STUDIO", false, "Set a transition", IdeaEngine.Room.LOBBY, false, "p1", "Holiday",
                "please could you go through every single cut and put a gentle crossfade on each of them");
        check("honest: long request → the action's title", v.say.startsWith("Set a transition in"), v.say);
    }

    static void bot7Shapes() {
        java.util.function.Function<String, String> s = t -> {
            com.fadcam.ui.faditor.ai.joybot.Shape x = com.fadcam.ui.faditor.ai.joybot.Shape.parse(t);
            return x == null ? null : x.ratio();
        };
        eq("shape: 3:1", "3:1", s.apply("a new blank Studio project, 3:1"));
        eq("shape: voice '3.1'", "3:1", s.apply("new blank studio project 3.1"));
        eq("shape: 3 by 1", "3:1", s.apply("3 by 1"));
        eq("shape: 1920x640", "3:1", s.apply("1920x640"));
        eq("shape: 2.35:1", "47:20", s.apply("2.35:1"));
        eq("shape: square", "1:1", s.apply("make it square"));
        eq("shape: vertical", "9:16", s.apply("a vertical video"));
        eq("shape: none", null, s.apply("make a transition"));
        com.fadcam.ui.faditor.ai.joybot.Shape three = com.fadcam.ui.faditor.ai.joybot.Shape.of(3, 1);
        eq("shape: 3:1 canvas is custom", "custom_1920_640", three.studioCanvas());
        eq("shape: 16:9 canvas is Studio's own", "16_9", com.fadcam.ui.faditor.ai.joybot.Shape.of(1920, 1080).studioCanvas());
        eq("shape: 9:16 pixels", "1080x1920", com.fadcam.ui.faditor.ai.joybot.Shape.of(9, 16).pixels(1920)[0] + "x"
                + com.fadcam.ui.faditor.ai.joybot.Shape.of(9, 16).pixels(1920)[1]);
    }

    static void bot7CreateTree() {
        com.fadcam.ui.faditor.ai.joybot.CreateTree.Kind k;
        java.util.Map<String, Integer> none = new java.util.HashMap<>();
        // BOT-A8 (Note 9 11-15): "how do I make a board" in the lobby started the create questions,
        // and every later message got "Try a shape". A how-to the book answers is a question; mid-create,
        // a question lets go and "stop" ends it; real answers still answer.
        check("tree A8: how do I make a board is help", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.helpQuestion("how do I make a board"), "");
        check("tree A8: make a board is still an order", !com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.helpQuestion("make a board"), "");
        check("tree A8: a question leaves", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.elsewhere("how does the onion peg work"), "");
        check("tree A8: where is leaves", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.elsewhere("where is smart detection"), "");
        check("tree A8: stop stops", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.stops("never mind"), "");
        for (String a : new String[]{"3:1", "16:9", "square", "12", "12 fps", "2-point", "a walk cycle", "Hero sheet", "wide", "64"}) {
            check("tree A8: an answer stays: " + a, !com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.elsewhere(a)
                    && !com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.stops(a), a);
        }
        // The bubbles: the owner's order for a new person, then most-made first.
        StringBuilder ids = new StringBuilder();
        for (com.fadcam.ui.faditor.ai.joybot.CreateTree.Kind x : com.fadcam.ui.faditor.ai.joybot.CreateTree.ordered(none)) ids.append(x.id).append(' ');
        eq("tree: owner's order", "paint perspective animation tile sprite_new sprite_edit video audio music_visuals titles character find", ids.toString().trim());
        java.util.Map<String, Integer> used = new java.util.HashMap<>();
        used.put("video", 5); used.put("titles", 2); used.put("tile", 2);
        ids.setLength(0);
        for (com.fadcam.ui.faditor.ai.joybot.CreateTree.Kind x : com.fadcam.ui.faditor.ai.joybot.CreateTree.ordered(used)) ids.append(x.id).append(' ');
        check("tree: most made first, ties in the owner's order", ids.toString().startsWith("video tile titles paint "), ids.toString());
        // Words that start it.
        check("tree: 'I want to make something'", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.anything("I want to make something"), "");
        check("tree: 'Create something'", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.anything("Create something"), "");
        check("tree: 'make the title red' is not 'create'", !com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.anything("make the title red"), "");
        k = com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start("a new blank Studio project, 3:1");
        eq("tree: the owner's 3:1 → video", "video", k);
        eq("tree: 'make the title red' starts nothing", null, com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start("make the title red"));
        eq("tree: 'make a transition' starts nothing", null, com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start("make a transition"));
        eq("tree: new podcast → audio", "audio", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start("start a new podcast"));
        eq("tree: perspective", "perspective", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start("I want to draw a street in 2-point perspective"));
        eq("tree: animation", "animation", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start("new animation at 12 fps"));
        eq("tree: sprite new", "sprite_new", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start("make a sprite"));
        eq("tree: tile", "tile", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start("make a seamless tile"));
        eq("tree: painting", "paint", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start("I want to paint a picture"));
        check("tree: a new video starts from any room", com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.newAnywhere(com.fadcam.ui.faditor.ai.joybot.CreateTree.kind("video")), "");
        check("tree: a new title in the Studio stays a title there", !com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.newAnywhere(com.fadcam.ui.faditor.ai.joybot.CreateTree.kind("titles")), "");
        // The owner's request walks straight through: the shape was in his words.
        com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow f = new com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow(none, new java.util.ArrayList<>())
                .startingWith(com.fadcam.ui.faditor.ai.joybot.CreateTree.kind("video"), "new blank studio project 3.1");
        check("tree: 3.1 needs no question", f.done(), String.valueOf(f.question() == null ? "" : f.question().text));
        eq("tree: 3.1 lands as 3:1", "3:1", f.landing().get("shape"));
        eq("tree: 3:1 sentence", "Making a new 3:1 (wide) Studio project.", f.landing().say);
        // Animation: shape and speed asked, a typed answer counts.
        f = new com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow(none, new java.util.ArrayList<>());
        check("tree: starts picking", f.picking(), "");
        check("tree: pick by id", f.answer("animation"), "");
        eq("tree: animation asks shape first", "What shape should the board be?", f.question().text);
        check("tree: shape buttons + type your own", f.question().choices.size() >= 4 && f.question().typeHint != null, "");
        check("tree: typed 2:3", f.answer("2:3"), "");
        eq("tree: then speed", "How many frames a second?", f.question().text);
        check("tree: a nonsense speed is asked again", !f.answer("lots"), "");
        check("tree: 12", f.answer("12"), "");
        eq("tree: animation lands", "Opening JoyBrush for animation: a 2:3 (tall) board at 12 frames a second.", f.landing().say);
        // A sentence with everything in it.
        f = new com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow(none, new java.util.ArrayList<>())
                .startingWith(com.fadcam.ui.faditor.ai.joybot.CreateTree.kind("animation"), "new 16:9 animation at 24 fps");
        eq("tree: 16:9 not read as 16 fps", "24", f.landing().get("fps"));
        f = new com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow(none, new java.util.ArrayList<>())
                .startingWith(com.fadcam.ui.faditor.ai.joybot.CreateTree.kind("perspective"), "a 3:1 board with 2-point perspective");
        eq("tree: 3 of 3:1 not read as 3-point", "2", f.landing().get("perspective"));
        // Grid, tile.
        eq("tree: grid typed", "6x2@48", com.fadcam.ui.faditor.ai.joybot.CreateTree.read(com.fadcam.ui.faditor.ai.joybot.CreateTree.Ask.GRID, "6x2 48"));
        eq("tree: grid default px", "4x4@64", com.fadcam.ui.faditor.ai.joybot.CreateTree.read(com.fadcam.ui.faditor.ai.joybot.CreateTree.Ask.GRID, "4 by 4"));
        eq("tree: tile 300x200", "300x200", com.fadcam.ui.faditor.ai.joybot.CreateTree.read(com.fadcam.ui.faditor.ai.joybot.CreateTree.Ask.TILE, "300x200"));
        eq("tree: tile too big", null, com.fadcam.ui.faditor.ai.joybot.CreateTree.read(com.fadcam.ui.faditor.ai.joybot.CreateTree.Ask.TILE, "9000"));
        // Kinds with no questions land at once; every kind has a room and an icon.
        f = new com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow(none, new java.util.ArrayList<>());
        f.answer("music_visuals");
        check("tree: music visuals asks nothing", f.done(), "");
        eq("tree: music visuals → VisLab", "vislab", f.landing().kind.room);
        com.fadcam.ui.faditor.ai.joybot.CreateTree.Kind named = com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start("start a new MusicScape");
        eq("tree: 'a new MusicScape' is music visuals (NAME-1)", "music_visuals", named == null ? null : named.id);
        named = com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start("make a TitleScreen");
        eq("tree: 'make a TitleScreen' is titles (NAME-1)", "titles", named == null ? null : named.id);
        for (com.fadcam.ui.faditor.ai.joybot.CreateTree.Kind x : com.fadcam.ui.faditor.ai.joybot.CreateTree.KINDS) {
            check("tree: " + x.id + " has a room and an icon", !x.room.isEmpty() && !x.icon.isEmpty(), "");
        }
        // Edit a sprite: the person's own sheets as buttons.
        java.util.List<com.fadcam.ui.faditor.ai.joybot.CreateTree.Choice> sheets = new java.util.ArrayList<>();
        sheets.add(new com.fadcam.ui.faditor.ai.joybot.CreateTree.Choice("item42", "Fox walk", "In “Holiday”"));
        f = new com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow(none, sheets);
        f.answer("sprite_edit");
        eq("tree: sheet buttons", "Fox walk | Show all my sheets", f.question().choices.get(0).label + " | " + f.question().choices.get(1).label);
        check("tree: pick a sheet", f.answer("item42"), "");
        eq("tree: sheet landing", "item42", f.landing().get("sheet"));
        // Find: typed words become a search.
        f = new com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow(none, new java.util.ArrayList<>());
        f.answer("find");
        f.answer("beach");
        eq("tree: find typed", "Looking in the Library for “beach”.", f.landing().say);
    }

    static int indexOf(IdeaEngine.Offer o, String label) {
        List<Idea> l = o.ideas;
        for (int i = 0; i < l.size(); i++) if (l.get(i).label.equals(label)) return i;
        return -1;
    }
}
