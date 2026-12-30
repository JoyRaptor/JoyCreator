package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Joybot's "what would help next?" — a local decision tree over {@link ProjectFacts}.
 *
 * <p>Owner, 2026-10-14: buttons should come up as automatic suggestions about the next likely
 * step. A long transcription → cut the ums; nothing transcribed → transcribe this. This is that,
 * built locally rather than as a model call, which keeps it instant, free and honest: every
 * sentence below quotes only numbers that are in the facts.</p>
 *
 * <h3>Rules</h3>
 * <ul>
 *   <li>At most {@link #MAX_IDEAS} ideas, most useful first; the first is Joybot's best guess and
 *       is the one his "I noticed…" sentence is about.</li>
 *   <li>{@link #SOMETHING_ELSE} is always last and only focuses the text box.</li>
 *   <li>A quiet idea (dismissed, or ignored twice) is never offered for that project again.</li>
 *   <li>Without a key or a custom service, ideas that need a model are not offered at all: an
 *       offline Joybot shows what works offline, not a row of buttons that each say "add a key".</li>
 * </ul>
 */
public final class IdeaEngine {

    private IdeaEngine() {}

    public static final int MAX_IDEAS = 3;

    /** Where Joybot was opened; the same project can call for different help in different rooms. */
    /** Where Joybot was opened from. VISLAB: the visualiser room (VisLab lane, 10-17); its ideas are about the look on screen. */
    public enum Room { LOBBY, STUDIO, SPRITELAB, AVATAR, LIBRARY, JOYBRUSH, VISLAB, TEXTLAB, PLAYER, STORYBOARD, PORTAL }

    /** Guided flows that are actually built; an idea for an unbuilt flow is never shown. */
    public static final String FLOW_SLIDE = "slide";
    public static final String FLOW_PICTURE = "picture";
    public static final String ROUTE_RECORD = "record";
    public static final String ROUTE_LIBRARY = "library";
    /** Studio: offer the moments Detect found as timeline marks (the editor opens its own tick-list sheet). */
    public static final String ROUTE_MOMENTS = "studio_moments";

    /** Ideas Joybot offers and the sentence he opens with. */
    public static final class Offer {
        /** Joybot's opener, or null when he has nothing specific to say. */
        @Nullable public final String opener;
        /** Up to {@link #MAX_IDEAS} ideas, then {@link #SOMETHING_ELSE}. */
        @NonNull public final List<Idea> ideas;

        /** Everything that could be done here now, best first: the buttons show only the first few of these. */
        @NonNull private final List<Idea> possible;

        Offer(@Nullable String opener, @NonNull List<Idea> ideas, @NonNull List<Idea> possible) {
            this.opener = opener;
            this.ideas = Collections.unmodifiableList(ideas);
            this.possible = possible;
        }

        /**
         * The idea that does a help answer's job ({@code HelpBook.Topic.doIt}) in this project as it is now, whether or
         * not it is one of the buttons shown (it was asked for, so a button put away earlier counts too), or null.
         * A button is about one clip; "how do I cut the ums" is about the video, so every clip it applies to is done, as
         * one job with one undo.
         */
        @Nullable public Idea canDo(@NonNull String key) {
            String other = "captions_new".equals(key) ? "captions_on"    // the words are already written down
                    : "cut_ums".equals(key) ? "find_ums" : "silences".equals(key) ? "tighten" : key;
            List<Idea> mine = new ArrayList<>();
            for (Idea i : possible) if (i.key.equals(key)) mine.add(i);
            // Finding hidden ums listens to everything twice (minutes): only when there are none to see.
            if (mine.isEmpty() || (!other.equals(key) && !"cut_ums".equals(key))) {
                for (Idea i : possible) if (!other.equals(key) && i.key.equals(other)) mine.add(i);
            }
            return mine.isEmpty() ? null : mine.size() == 1 || mine.get(0).kind != Idea.Kind.DIRECT ? mine.get(0) : together(mine);
        }

        /**
         * {@code was}, as it should run in this project as it is NOW, or null when there is nothing left for it to do: the
         * project may have changed since it was offered (a clip deleted, the job already done). {@code job}: the help
         * answer's job it came from, or null for a button about one clip.
         */
        @Nullable public Idea now(@NonNull Idea was, @Nullable String job) {
            if (job != null) return canDo(job);
            for (Idea i : possible) if (i.quietId().equals(was.quietId())) return i;
            return null;
        }

        /** The same job on several clips, as one: each clip's steps in turn, a step they share only once. */
        @NonNull private static Idea together(@NonNull List<Idea> each) {
            Idea first = each.get(0);
            String what;
            switch (first.key) {
                case "captions_new": case "captions_on": what = "Add captions to all my clips"; break;
                case "cut_ums": what = "Cut the ums in all my clips"; break;
                case "find_ums": what = "Find and cut the ums in all my clips"; break;
                case "silences": case "tighten": what = "Remove the silences in all my clips"; break;
                default: what = first.say; break;
            }
            Idea.Builder b = Idea.of(first.key, first.kind, first.label).say(what).hint(first.hint)
                    .undo(what.replace("all my clips", "all clips")).priority(first.priority);
            Set<String> seen = new LinkedHashSet<>();
            for (Idea i : each) for (Idea.Step s : i.steps) if (seen.add(s.toString())) b.step(s);
            return b.build();
        }

        /** True when there is a real suggestion (not just "Something else?"). */
        public boolean hasIdea() {
            return !ideas.isEmpty() && ideas.get(0).kind != Idea.Kind.TYPE;
        }

        /** The suggestion the pulse is about, or null. */
        @Nullable
        public Idea best() {
            return hasIdea() ? ideas.get(0) : null;
        }
    }

    /** Jobs worked out from the project itself: read it again just before running one ({@link Offer#now}). */
    public static boolean isProjectJob(@NonNull String key) { return nothingLeft(key) != null; }

    /** What Joybot says when a job he offered has nothing left to do by the time it is pressed; null for other ideas. */
    @Nullable
    public static String nothingLeft(@NonNull String key) {
        switch (key) {
            case "transcribe": return "Nothing left to transcribe: every clip with sound has its words, or is gone.";
            case "captions_new": case "captions_on": return "Nothing left to caption: captions are already on, or the clip is gone.";
            case "cut_ums": case "find_ums": return "No ums left to cut: they're already out, or the clip is gone.";
            case "silences": case "tighten": return "No silences left to cut here.";
            case "transitions": return "There's nothing left to blend: your clips already have transitions, or there are too few of them now.";
            case "visualizer": return "Your sound already has a visualizer, or it's gone from the project.";
            case "lecture": case "chapters": case "broll": return "The project has changed, so there's nothing left for me to do there.";
            default: return null;
        }
    }

    public static final Idea SOMETHING_ELSE = Idea.of("type", Idea.Kind.TYPE, "Something else?")
            .hint("Type or say what you'd like instead").build();

    /**
     * @param flows the guided flows this build ships ({@link #FLOW_SLIDE}, …)
     * @param quiet {@link Idea#quietId()}s and bare keys that must stay quiet
     */
    @NonNull
    public static Offer offer(@NonNull ProjectFacts f, @NonNull Room room,
                              @NonNull Set<String> flows, @NonNull Set<String> quiet) {
        List<Idea> all = new ArrayList<>();
        collect(f, room, flows, all);

        List<Idea> kept = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        // Stable sort: equal priorities keep the order the rules produced them in.
        List<Idea> sorted = new ArrayList<>(all);
        sorted.sort((a, b) -> Integer.compare(b.priority, a.priority));
        for (Idea i : sorted) {
            if (i.needsKey && !f.online) continue;
            if (quiet.contains(i.quietId()) || quiet.contains(i.key)) continue;
            if (!seen.add(i.quietId())) continue;
            // Two clips with ums gave two "Cut the ums" buttons nobody could tell apart: the next clip has its turn after.
            if (!seen.add("label " + i.label)) continue;
            kept.add(i);
            // The player's buttons are its old menu (REB-REC, 12-10): every one shows, in a scrolling row.
            if (kept.size() == (room == Room.PLAYER ? PlayerIdeas.MAX : room == Room.STORYBOARD ? StoryBoardIdeas.MAX : MAX_IDEAS)) break;
        }
        String opener = null;
        for (Idea i : kept) {
            if (i.opener != null) { opener = i.opener; break; }
        }
        // The opener must be about the FIRST button, or the sentence and the green button disagree.
        if (!kept.isEmpty() && kept.get(0).opener == null) opener = null;
        kept.add(SOMETHING_ELSE);
        List<Idea> possible = new ArrayList<>();
        for (Idea i : sorted) if (!i.needsKey || f.online) possible.add(i);
        return new Offer(opener, kept, possible);
    }

    // ── the tree ────────────────────────────────────────────────────────────

    private static void collect(ProjectFacts f, Room room, Set<String> flows, List<Idea> out) {
        // Sprite Lab and the Library each have their own job; they never fall through to the
        // talking-video tree, and a sheet-only project is not "empty" to Sprite Lab.
        if (room == Room.SPRITELAB) {
            sheets(f, room, out);
            HowTos.add(room, out);
            return;
        }
        if (room == Room.LIBRARY) {
            library(f, out);
            HowTos.add(room, out);
            return;
        }
        if (room == Room.PLAYER) {
            PlayerIdeas.add(out);
            return;
        }
        if (room == Room.STORYBOARD) {   // FLD-d2: the board's old ⋮, as buttons
            StoryBoardIdeas.add(out);
            return;
        }
        if (room == Room.PORTAL) return;   // what its page can set is a card in the chat (RoomCard)
        if (room == Room.VISLAB) {
            vislab(out);
            HowTos.add(room, out);
            return;
        }
        if (room == Room.TEXTLAB) {
            textlab(out);
            HowTos.add(room, out);
            return;
        }
        if (room == Room.JOYBRUSH) {
            joybrush(f.drawing, out);
            HowTos.add(room, out);
            return;
        }
        if (f.isEmpty()) {
            emptyProject(f, flows, out);
            return;
        }
        speech(f, out);
        moments(f, out);
        title(f, flows, out);
        music(f, out);
        transitions(f, out);
        broll(f, out);
        sheets(f, room, out);
    }

    private static void emptyProject(ProjectFacts f, Set<String> flows, List<Idea> out) {
        String name = f.projectName.isEmpty() ? "This project" : q(f.projectName);
        String opener = name + " is empty. Want a hand getting started?";
        if (flows.contains(FLOW_SLIDE)) {
            out.add(Idea.of("intro_slide", Idea.Kind.FLOW, "Make an intro slide")
                    .flow(FLOW_SLIDE).say("Help me make an intro slide")
                    .opener(opener)
                    .hint("Answer three quick questions and I'll build an animated title card")
                    .priority(60).build());
        }
        if (flows.contains(FLOW_PICTURE)) {
            out.add(Idea.of("picture", Idea.Kind.FLOW, "Make a picture")
                    .flow(FLOW_PICTURE).say("Help me make a picture")
                    .opener(opener)
                    .hint("Design, generate, or bring in a picture from another app")
                    .priority(55).build());
        }
        out.add(Idea.of("record", Idea.Kind.ROUTE, "Record something")
                .flow(ROUTE_RECORD).say("I want to record something")
                .opener(opener)
                .hint("Go to Capture to film your screen or your camera")
                .priority(50).build());
    }

    /** A talk counts from five minutes of speech (or of a clip with sound, before it has words). */
    static final long TALK_MS = 5 * 60_000;

    /**
     * P002 LECTURE MODE: one card runs the whole edit of a recorded talk or lesson, as one undo step. Find and cut
     * the ums (both speech engines compared), cut the dead air, put readable boxed captions on, and add chapter
     * titles where the topic changes. Offered while a long talk on the spine is not yet tidied (no best-of-both
     * transcript, or captions off).
     */
    private static void lecture(ProjectFacts f, List<Idea> out) {
        List<ProjectFacts.ClipFacts> talks = new ArrayList<>();
        for (ProjectFacts.ClipFacts c : f.spine) {
            if (!c.speechCandidate()) continue;
            long len = c.hasTranscript ? c.speechMs : c.durationMs;
            if (len >= TALK_MS && !(c.synthesized && c.captionsOn)) talks.add(c);
        }
        if (talks.isEmpty()) return;
        ProjectFacts.ClipFacts first = talks.get(0);
        boolean many = talks.size() > 1;
        long len = first.hasTranscript ? first.speechMs : first.durationMs;
        String size = len < 3_600_000 ? (len / 60_000) + "-minute" : minutes(len);   // "a 48-minute talk", "a 1 h 5 min talk"
        Idea.Builder b = Idea.of("lecture", Idea.Kind.DIRECT, "Edit this as a talk")
                .target(many ? "" : first.id)
                .say(many ? "Edit my talks" : "Edit " + q(first.name) + " as a talk")
                .opener((many ? talks.size() + " of your clips are talks" : q(first.name) + " is a " + size + " talk")
                        + ". Want me to edit " + (many ? "them" : "it") + " in one go? I'll cut the ums and the dead air,"
                        + " put readable captions on and add chapter titles. One undo takes it all back.")
                .hint("Cut ums and long pauses, captions on, chapter titles: the whole edit of a talk or lesson")
                .undo(many ? "Edit " + talks.size() + " talks" : "Edit " + first.name + " as a talk")
                .step(Idea.Step.of("ai_enhance"))
                .priority(101);
        for (ProjectFacts.ClipFacts c : talks) {
            b.step(Idea.Step.of("detect_silence", "clipId", c.id, "sensitivity", 0.4, "cut", true));
            b.step(Idea.Step.of("set_caption_style", "clipId", c.id, "style", "boxed"));
            b.step(Idea.Step.of("auto_chapters", "clipId", c.id, "titles", true));
        }
        out.add(b.build());
    }

    /** Transcribe → captions → ums → silences → chapters: the talking-video ladder. */
    private static void speech(ProjectFacts f, List<Idea> out) {
        lecture(f, out);
        // Rung 1: sound with no words yet. Only the spine: the transcribe tool reads spine clips.
        List<ProjectFacts.ClipFacts> untranscribed = new ArrayList<>();
        for (ProjectFacts.ClipFacts c : f.spine) {
            if (c.speechCandidate() && !c.hasTranscript) untranscribed.add(c);
        }
        if (!untranscribed.isEmpty()) {
            ProjectFacts.ClipFacts first = untranscribed.get(0);
            boolean many = untranscribed.size() > 1;
            String opener = many
                    ? untranscribed.size() + " of your clips have sound but no words yet. Want me to transcribe them?"
                    : q(first.name) + " has sound but no words yet. Want me to transcribe it?";
            Idea.Builder t = Idea.of("transcribe", Idea.Kind.DIRECT,
                            many ? "Transcribe all " + untranscribed.size() : "Transcribe this")
                    .target(many ? "" : first.id)
                    .say(many ? "Transcribe my clips" : "Transcribe " + q(first.name))
                    .opener(opener)
                    .hint("Turn the speech into words, on the phone, no internet needed")
                    .undo(many ? "Transcribe " + untranscribed.size() + " clips" : "Transcribe " + first.name)
                    .priority(100);
            Idea.Builder c = Idea.of("captions_new", Idea.Kind.DIRECT, "Add captions")
                    .target(many ? "" : first.id)
                    .say(many ? "Add captions to my clips" : "Add captions to " + q(first.name))
                    .hint("Transcribe, then show the words on screen as captions")
                    .undo("Add captions")
                    .priority(99);
            for (ProjectFacts.ClipFacts u : untranscribed) {
                t.step(Idea.Step.of("generate_transcript", "clipId", u.id, "engine", "whisper"));
                c.step(Idea.Step.of("generate_transcript", "clipId", u.id, "engine", "whisper"));
                c.step(Idea.Step.of("toggle_captions", "clipId", u.id, "enabled", true));
            }
            out.add(t.build());
            out.add(c.build());
        }

        for (ProjectFacts.ClipFacts c : f.spine) {
            if (!c.hasTranscript || c.still || c.slide) continue;
            String n = q(c.name);

            // Rung 2: ums that are still in. A count of words we can SEE.
            if (c.fillersLeft > 0) {
                out.add(Idea.of("cut_ums", Idea.Kind.DIRECT, "Cut the ums")
                        .target(c.id).say("Cut the ums in " + n)
                        .opener(n + " still has " + c.fillersLeft + " filler word"
                                + (c.fillersLeft == 1 ? "" : "s") + " (um, uh) in it. Want me to cut "
                                + (c.fillersLeft == 1 ? "it" : "them") + "?")
                        .hint("Cut every um and uh out of the video; each cut can be tapped back")
                        .undo("Cut " + c.fillersLeft + " filler word" + (c.fillersLeft == 1 ? "" : "s"))
                        .step(Idea.Step.of("cut_all_fillers", "clipId", c.id))
                        .priority(90).build());
            } else if (!c.synthesized && c.words >= 40) {
                // Speech engines quietly drop ums. The two-engine pass is how they are found.
                out.add(Idea.of("find_ums", Idea.Kind.DIRECT, "Find the ums")
                        .target(c.id).say("Find and cut the ums in " + n)
                        .hint("Listen twice, compare, and cut the hidden ums. The first time, it downloads a second speech model (about 57 MB)")
                        .undo("Find and cut the ums")
                        .step(Idea.Step.of("ai_enhance"))
                        .priority(52).build());
            }

            // Rung 3: words but no captions.
            if (!c.captionsOn && c.words > 0) {
                out.add(Idea.of("captions_on", Idea.Kind.DIRECT, "Turn on captions")
                        .target(c.id).say("Turn on captions for " + n)
                        .opener(n + " has a transcript, but captions are off.")
                        .hint("Show the transcript on screen as captions")
                        .undo("Turn on captions")
                        .step(Idea.Step.of("toggle_captions", "clipId", c.id, "enabled", true))
                        .priority(80).build());
            }

            // Rung 4: quiet stretches already found and not cut.
            if (c.silencesLeft > 0) {
                out.add(Idea.of("silences", Idea.Kind.DIRECT, "Remove silences")
                        .target(c.id).say("Remove the silences in " + n)
                        .opener("I found " + c.silencesLeft + " quiet stretch"
                                + (c.silencesLeft == 1 ? "" : "es") + " in " + n + " ("
                                + seconds(c.silenceLeftMs) + " in all) that "
                                + (c.silencesLeft == 1 ? "is" : "are") + " still in.")
                        .hint("Cut the quiet stretches; each cut can be tapped back")
                        .undo("Remove " + c.silencesLeft + " silence" + (c.silencesLeft == 1 ? "" : "s"))
                        .step(Idea.Step.of("remove_silence", "clipId", c.id))
                        .priority(75).build());
            } else if (c.speechMs >= 60_000) {
                out.add(Idea.of("tighten", Idea.Kind.DIRECT, "Tighten the pauses")
                        .target(c.id).say("Tighten the pauses in " + n)
                        .hint("Find the long quiet gaps and cut them")
                        .undo("Tighten the pauses")
                        // found and cut in one call: what detect_silence finds is not saved with the project, so a
                        // separate remove_silence afterwards found nothing (P002 inventory, 12-09)
                        .step(Idea.Step.of("detect_silence", "clipId", c.id, "sensitivity", 0.5, "cut", true))
                        .priority(48).build());
            }

            // Rung 5: long talks.
            if (c.speechMs >= 180_000) {
                out.add(Idea.of("chapters", Idea.Kind.DIRECT, "Make chapters")
                        .target(c.id).say("Make chapters for " + n)
                        .opener(n + " runs " + minutes(c.speechMs) + ". Want chapter markers?")
                        .hint("Find where the topics change, from the pauses and sentences")
                        .step(Idea.Step.of("auto_chapters", "clipId", c.id))
                        .priority(55).build());
                out.add(Idea.of("best60", Idea.Kind.ASK, "Find the best 60 seconds")
                        .target(c.id)
                        .say("Find the best 60 seconds of " + n + " for a short social clip")
                        .hint("I read the transcript and propose a 60-second cut for you to approve")
                        .needsKey().priority(54).build());
            }
        }
    }

    /** Detect found moments in a recording on the spine: offer them as marks (the editor's own sheet lets the person tick). */
    private static void moments(ProjectFacts f, List<Idea> out) {
        if (f.detectMoments <= 0) return;
        String n = f.detectMoments + (f.detectMoments == 1 ? " moment " : " moments ");
        out.add(Idea.of("detect_marks", Idea.Kind.ROUTE, "Add the moments")
                .flow(ROUTE_MOMENTS).say("Add the moments Detect found as marks")
                .opener("Detect found " + n + "in your recording. Want them as marks on the timeline?")
                .hint("Open the list of moments Detect found; tick the ones you want as marks")
                .priority(58).build());
    }

    private static void title(ProjectFacts f, Set<String> flows, List<Idea> out) {
        if (f.titleAtStart || !flows.contains(FLOW_SLIDE) || f.spine.isEmpty()) return;
        String name = f.projectName.isEmpty() ? "Your video" : q(f.projectName);
        out.add(Idea.of("title", Idea.Kind.FLOW, "Make a title card")
                .flow(FLOW_SLIDE).say("Help me make a title card")
                .opener(name + " starts without a title. Want me to make one?")
                .hint("Answer three quick questions and I'll build an animated title")
                .priority(65).build());
    }

    private static void music(ProjectFacts f, List<Idea> out) {
        if (!f.audioOnly() || f.visualizers > 0) return;
        ProjectFacts.ClipFacts song = f.audio.get(0);
        out.add(Idea.of("visualizer", Idea.Kind.DIRECT, "Make a visualizer")
                .target(song.id).say("Add a visualizer for " + q(song.name))
                .opener(q(song.name) + " has nothing moving on screen yet. Want a visualizer?")
                .hint("Add bars that dance to the sound, over the whole track")
                .undo("Add a visualizer")
                .step(Idea.Step.of("add_visualizer", "audioClipId", song.id))
                .priority(70).build());
        out.add(Idea.of("lyrics", Idea.Kind.ASK, "Lyric captions")
                .target(song.id)
                .say("I'll paste the lyrics for " + q(song.name) + " — line them up with the song as captions")
                .hint("Paste the words and I'll time them to the music")
                .needsKey().priority(60).build());
    }

    private static void transitions(ProjectFacts f, List<Idea> out) {
        int n = f.spine.size();
        if (n < 3 || f.transitions > 0 || f.videoClipCount() < 2) return;
        Idea.Builder b = Idea.of("transitions", Idea.Kind.DIRECT, "Add gentle transitions")
                .say("Add gentle transitions between my clips")
                .opener("Your " + n + " clips cut straight from one to the next. Want soft crossfades?")
                .hint("Put a short crossfade on every cut between clips")
                .undo("Add " + (n - 1) + " crossfades")
                .priority(45);
        for (int seam = 0; seam < n - 1; seam++) {
            b.step(Idea.Step.of("add_transition", "type", "CROSS_DISSOLVE",
                    "durationMs", 400, "clipIndex", seam));
        }
        out.add(b.build());
    }

    private static void broll(ProjectFacts f, List<Idea> out) {
        if (f.brollAssets == 0 || f.overlayClips > 0) return;
        ProjectFacts.ClipFacts talk = null;
        for (ProjectFacts.ClipFacts c : f.spine) if (c.hasTranscript && !c.still) { talk = c; break; }
        if (talk == null) return;
        out.add(Idea.of("broll", Idea.Kind.DIRECT, "Suggest b-roll spots")
                .target(talk.id).say("Suggest b-roll for " + q(talk.name))
                .opener("You have " + f.brollAssets + " b-roll file" + (f.brollAssets == 1 ? "" : "s")
                        + " waiting and none placed yet.")
                .hint("I read what you say and pick matching b-roll; you approve each one")
                .step(Idea.Step.of("suggest_broll_placements", "clipId", talk.id))
                .needsKey().priority(40).build());
    }

    private static void sheets(ProjectFacts f, Room room, List<Idea> out) {
        int boost = room == Room.SPRITELAB ? 60 : 0;
        for (ProjectFacts.SheetFacts s : f.sheets) {
            if (s.sequence || s.cells < 2) continue;
            String n = q(s.name);
            if (s.namedCells == 0) {
                out.add(Idea.of("name_cells", Idea.Kind.ASK, "Name the cells")
                        .target(s.id).say("Look at my sprite sheet " + n + " and name its cells")
                        .opener(n + " has " + s.cells + " cells and none of them have names yet.")
                        .hint("I look at each cell and name it (idle, walk 1, jump…) so you can ask for animations by name")
                        .needsKey().priority(35 + boost).build());
            }
            if (s.animations == 0) {
                out.add(Idea.of("walk_cycle", Idea.Kind.ASK, "Make an animation")
                        .target(s.id).say("Make an animation from my sprite sheet " + n)
                        .hint("I pick the frames that belong together and loop them")
                        .needsKey().priority(33 + boost).build());
            }
        }
    }

    /** The Library: the newest recording this project does not use yet, shown on the Library tab. */
    private static void library(ProjectFacts f, List<Idea> out) {
        // BOT2-d (12-11): the Library's own buttons (its orb promises "find, tidy and open things here"); each asks for
        // what list_library / open_library_item really do, so they need a model. Before this, a Library chat with no
        // project fell through to the lobby's "Start a project" (Note 9 queue joybot-rooms-look-note9).
        out.add(Idea.of("library_find", Idea.Kind.ASK, "Find something")
                .say("Help me find something in my Library")
                .hint("Tell me what it is or roughly what it's called").needsKey().priority(40).build());
        out.add(Idea.of("library_newest_drawing", Idea.Kind.ASK, "Open my newest drawing")
                .say("Open my newest drawing")
                .hint("In JoyBrush, where you left it").needsKey().priority(38).build());
        out.add(Idea.of("library_newest_sheet", Idea.Kind.ASK, "Open my newest sprite sheet")
                .say("Open my newest sprite sheet")
                .hint("In Sprite Lab").needsKey().priority(36).build());
        out.add(Idea.of("library_what", Idea.Kind.ASK, "What have I made lately?")
                .say("Tell me what I've made lately, newest first")
                .hint("Projects, drawings, sprite sheets, recordings and more").needsKey().priority(34).build());
        if (f.newestRecordingNotInProject.isEmpty()) return;
        out.add(Idea.of("newest_recording", Idea.Kind.ROUTE, "Show my newest recording")
                .flow(ROUTE_LIBRARY).say("Show me my newest recording")
                .opener(q(f.newestRecordingNotInProject)
                        + " is your newest recording, and this project doesn't use it yet.")
                .hint("Go to the Library to find it and open it in the Studio")
                .priority(60).build());
    }

    /** VisLab: the look on screen is the subject; every idea is a request the model carries out. */
    /** TextLab: the look on screen is the subject; only what the textlab tools really do. */
    private static void textlab(List<Idea> out) {
        out.add(Idea.of("textlab_fire", Idea.Kind.ASK, "Set it on fire")
                .say("Add fire to this look")
                .hint("The Fire piece, tuned to suit the letters").needsKey().priority(40).build());
        out.add(Idea.of("textlab_gold", Idea.Kind.ASK, "Make it gold")
                .say("Make this look's metal gold and keep the rest")
                .hint("Warmer metal, the same shape and light").needsKey().priority(38).build());
        out.add(Idea.of("textlab_deeper", Idea.Kind.ASK, "Deeper letters")
                .say("Push the letters back further so they read as solid blocks")
                .hint("More depth and a stronger bevel").needsKey().priority(36).build());
        out.add(Idea.of("textlab_save", Idea.Kind.ASK, "Keep it as mine")
                .say("Save this as a new look of mine")
                .hint("Into Supplies, Looks, with its moving picture").needsKey().priority(34).build());
        // Later ideas (11-24): they show once the first four have been used or hidden, and each asks for something the
        // textlab tools really do (textlab_looks / textlab_pick_look / textlab_describe).
        out.add(Idea.of("textlab_other_look", Idea.Kind.ASK, "Try another look")
                .say("Show me a few looks that would suit these words and pick the best one")
                .hint("I'll look through the looks and switch to one").needsKey().priority(32).build());
        out.add(Idea.of("textlab_describe", Idea.Kind.ASK, "What is this look made of?")
                .say("Describe this look in plain words")
                .hint("Its pieces and what each one does").needsKey().priority(30).build());
    }

    private static void vislab(List<Idea> out) {
        out.add(Idea.of("vislab_kick", Idea.Kind.ASK, "Hit harder on the kick")
                .say("Make this look hit harder on the kick")
                .hint("Link more of the look to the kick drum").needsKey().priority(40).build());
        out.add(Idea.of("vislab_calm", Idea.Kind.ASK, "A calmer version")
                .say("Make a calmer version of this look and keep the original")
                .hint("A new look: slower, softer, fewer flashes").needsKey().priority(38).build());
        out.add(Idea.of("vislab_brand", Idea.Kind.ASK, "Use my colours")
                .say("Put MusicScape in my brand colours")
                .hint("Every look in your five colours").needsKey().priority(36).build());
        out.add(Idea.of("vislab_layer", Idea.Kind.ASK, "Add something on top")
                .say("Add a layer to this look that suits it")
                .hint("Lasers, particles, a tunnel… I'll pick one that fits").needsKey().priority(34).build());
        // Later ideas (11-24): shown once the first four have been used or hidden; each is a request the vislab tools carry out.
        out.add(Idea.of("vislab_other_look", Idea.Kind.ASK, "Try another look")
                .say("Pick a different look that suits this music")
                .hint("I'll look through the looks and switch to one").needsKey().priority(32).build());
        out.add(Idea.of("vislab_keep", Idea.Kind.ASK, "Keep it as mine")
                .say("Save this look as a new look of mine")
                .hint("A copy in your looks, with this name and colours").needsKey().priority(30).build());
        out.add(Idea.of("vislab_float", Idea.Kind.ASK, "Float it over my music app")
                .say("Float this look over my other apps while I play music")
                .hint("The floating visualiser; I'll say if a permission is needed").needsKey().priority(28).build());
    }

    /**
     * JoyBrush: the open drawing is the subject. Only what the joybrush tools really do (layers,
     * frames, reading the drawing); a lobby-style "Start a project" there was wrong (BOT-1, 10-28).
     */
    /**
     * JoyBrush's buttons. With the open drawing read ({@link DrawingFacts}, BOT-A9) they fit it: no
     * "layer to colour on" when one exists, "Start an animation" only without an animation board,
     * frames once there is one, and a way to bring back hidden layers. Unread: the four general ones.
     */
    private static void joybrush(@Nullable DrawingFacts d, List<Idea> out) {
        if (d == null || !d.hasColourLayer()) {
            String under = d != null && d.layers.size() == 1 ? q(d.layers.get(0)) : "my sketch";
            out.add(Idea.of("joybrush_colour_layer", Idea.Kind.ASK, "A layer to colour on")
                    .say("Add a layer called Colour above " + under + " and switch to it")
                    .hint(d != null && d.layers.size() == 1 ? "Your drawing has one layer: colour on its own never smudges the lines"
                            : "A new layer, so colour never smudges your lines")
                    .needsKey().priority(d != null && d.layers.size() == 1 ? 44 : 40).build());
        }
        if (d != null && d.hiddenLayers > 0) {
            out.add(Idea.of("joybrush_show_hidden", Idea.Kind.ASK,
                    d.hiddenLayers == 1 ? "Show the hidden layer" : "Show the " + d.hiddenLayers + " hidden layers")
                    .say(d.hiddenLayers == 1 ? "Show the hidden layer" : "Show every hidden layer")
                    .hint("Hidden layers aren't in the picture or the export").needsKey().priority(42).build());
        }
        if (d == null || !d.animation) {
            out.add(Idea.of("joybrush_animate", Idea.Kind.ASK, "Start an animation")
                    .say("Turn this drawing into an animation with 8 blank frames")
                    .hint("An animation board with frames to draw on").needsKey().priority(38).build());
        }
        if (d != null && d.animation && d.frames <= 1) {
            out.add(Idea.of("joybrush_more_frames", Idea.Kind.ASK, "Add 7 more frames")
                    .say("Add 7 blank frames after this one on the animation board")
                    .hint("Your animation has one frame: room for a short loop").needsKey().priority(39).build());
        }
        if (d == null || (d.animation && d.frames >= 2)) {
            out.add(Idea.of("joybrush_next_frame", Idea.Kind.ASK, "Next frame from this one")
                    .say("Add a copy of this frame after it and go to it")
                    .hint(d != null ? "Frame " + d.onFrame + " of " + d.frames + ": copy it, then change a little"
                            : "For small changes from frame to frame").needsKey().priority(36).build());
        }
        out.add(Idea.of("joybrush_whats_here", Idea.Kind.ASK, "What's in this drawing?")
                .say("Tell me what's in this drawing: its size, layers and frames")
                .hint("A quick read of the drawing; changes nothing").needsKey().priority(34).build());
        // Later ideas (11-24): shown once the first ones have been used or hidden. They need the drawing read, and each is
        // something the joybrush tools really do (layers, brush).
        if (d != null && d.hasColourLayer() && !hasLayerNamed(d, "shading")) {
            out.add(Idea.of("joybrush_shading_layer", Idea.Kind.ASK, "A layer for shading")
                    .say("Add a layer called Shading above the colour layer and switch to it")
                    .hint("Shadows and light on their own layer, so colour stays clean").needsKey().priority(33).build());
        }
        if (d != null) {
            out.add(Idea.of("joybrush_pick_brush", Idea.Kind.ASK, "Pick a brush for me")
                    .say("Pick a brush that suits sketching and switch to it")
                    .hint("I'll choose from your brushes and tell you which").needsKey().priority(31).build());
        }
    }

    private static boolean hasLayerNamed(DrawingFacts d, String name) {
        for (String l : d.layers) if (l != null && l.trim().equalsIgnoreCase(name)) return true;
        return false;
    }

    // ── words ───────────────────────────────────────────────────────────────

    /** A name in curly quotes, the way Joybot always refers to your things. */
    @NonNull
    static String q(@NonNull String name) {
        return "“" + name + "”";
    }

    /** "12 s" or "1 min 5 s": rounded for speech, never padded. */
    @NonNull
    static String seconds(long ms) {
        long s = Math.round(ms / 1000.0);
        if (s < 60) return s + " s";
        return (s / 60) + " min " + (s % 60) + " s";
    }

    /** "4 minutes", or "about 1 hour 5 minutes". Whole minutes, rounded down. */
    @NonNull
    static String minutes(long ms) {
        long m = ms / 60_000;
        if (m < 60) return m + (m == 1 ? " minute" : " minutes");
        return String.format(Locale.US, "%d h %d min", m / 60, m % 60);
    }
}
