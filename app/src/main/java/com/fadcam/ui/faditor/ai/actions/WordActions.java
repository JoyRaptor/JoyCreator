package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Type;
import com.fadcam.ui.faditor.ai.actions.SaidWords.Said;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.Bleep;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.fadcam.ui.faditor.sound.StretchCards;
import com.fadcam.ui.faditor.sound.StretchEdit;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.PeopleNames;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptIO;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.ui.faditor.transcript.WordCuts;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** R-ST3: the sound close-up and the word panel by talking: a stretch quiet, bleeped or cleaned; words struck, who says them, versions. */
final class WordActions {
    private static final String FAMILY = "transcript";
    private static final List<String> WHAT = Arrays.asList("QUIET", "BLEEP", "CLEAN");
    /** Shorter than this and a stretch can't be heard. */
    private static final long SHORTEST_MS = 10;

    private WordActions() { }

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(where(ActionSpec.of("treat_stretch", "Quiet, bleep or clean a stretch")
                .help("One stretch of a sound, by the words said in it or by from and to: QUIET (nothing is heard there), BLEEP (a beep over it,"
                        + " for a swear word or a name) or CLEAN (background noise off just there; takes a while). Nothing moves and the"
                        + " recording stays. remove=true takes it off. For a whole sound: mute it, or fix_audio.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › tap a sound › Close-up")
                .choice("what", true, "What happens to it", WHAT))
                .flag("remove", false, "true: take it off that stretch")
                .build(), WordActions::treat);
        r.add(where(ActionSpec.of("strike_words", "Strike out words, or bring them back")
                .help("Struck words are skipped when the film plays and is exported; the recording stays, and restore=true brings them back."
                        + " For all ums at once: cut_all_fillers. To correct a word: correct_transcript.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › Transcript"))
                .flag("restore", false, "true: bring struck words back")
                .build(), WordActions::strike);
        r.add(where(ActionSpec.of("set_speaker", "Say who is speaking")
                .help("Puts a person's name on words or a stretch; its paragraph is parted where someone else takes over. To rename a person"
                        + " everywhere give was and name only.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › Transcript › Speaker")
                .text("name", true, "The person's name, or \"nobody\" to take it off")
                .text("was", false, "The name to change, everywhere it is"))
                .build(), WordActions::speaker);
        r.add(where(ActionSpec.of("style_words", "Make single words bold, or part a paragraph")
                .help("bold shows in the captions. breakAfter begins a new paragraph after the last of these words (a new caption too).")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › Transcript › hold a word"))
                .flag("bold", false, "true: bold, false: plain")
                .flag("breakAfter", false, "true: a new paragraph after them, false: join them again")
                .build(), WordActions::style);
        r.add(ActionSpec.of("transcript_version", "Use, rename or delete a version of a transcript")
                .help("A clip can have several transcripts (one per engine, imported ones). Without version it lists them. With version and"
                        + " nothing else, that one is used from now on, on screen too. Deleting one takes its caption tracks along.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › Transcript › the versions along the top")
                .id("on", "any", false, SaidWords.ON)
                .text("version", false, "Its name or its number in the list")
                .text("name", false, "Its new name")
                .flag("delete", false, "true: delete this version; only when they asked for that")
                .build(), WordActions::version);
        r.add(ActionSpec.of("add_transcript", "Bring in a transcript with times")
                .help("Subtitles or a transcript the person pasted, as a new version: SRT, WebVTT, or lines that begin with [mm:ss]. Send their"
                        + " text exactly as it is. The times are the recording's own.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › Transcript › hold a version › Import timestamped text")
                .id("on", "any", true, "The clip or sound it belongs to: its name or id")
                .text("text", true, "The whole text")
                .text("name", false, "What to call this version")
                .build(), WordActions::add);
    }

    private static ActionSpec.Builder where(ActionSpec.Builder b) {
        return b.id("on", "any", false, SaidWords.ON)
                .text("words", false, "The words, as they are said")
                .param("which", Type.INT, false, "When they are said more than once: 1 is the first time")
                .flag("each", false, "true: every time they are said")
                .param("from", Type.TIME_MS, false, "Instead of words, or to look only there: from this moment of the film")
                .param("to", Type.TIME_MS, false, "To this moment of the film");
    }

    private static String named(@NonNull List<FxThing> l) { return l.get(0).name; }

    // ── a stretch ──

    private static ActionResult treat(StudioCtx ctx, Args a) throws ActionError {
        String what = a.choice("what", WHAT);
        boolean off = Boolean.TRUE.equals(a.bool("remove"));
        List<long[]> film = new ArrayList<>();   // from and to on the film
        List<FxThing> pieces;
        String told;
        if (a.has("words")) {
            SaidWords said = SaidWords.of(ctx, a.str("on"));
            List<List<Said>> runs = said.find(a, null);
            pieces = said.pieces;
            told = SaidWords.told(runs);
            for (List<Said> r : runs) film.add(new long[]{r.get(0).from, r.get(r.size() - 1).to});
        } else {
            Long from = a.whole("from"), to = a.whole("to");
            if (from == null || to == null) throw new ActionError("Which stretch? Give words, or from and to.");
            if (to - from < SHORTEST_MS) throw new ActionError("A stretch begins before it ends.");
            if (!a.has("on")) throw new ActionError("Which sound? Say it in on.");
            pieces = SaidWords.talk(ctx, a.str("on"));
            told = StudioCtx.clock(from) + " to " + StudioCtx.clock(to);
            film.add(new long[]{from, to});
        }
        List<String> ids = new ArrayList<>();
        int met = 0;
        for (FxThing t : pieces) {
            if (t.params() == null) throw new ActionError(SaidWords.up(t.words()) + " has no sound of its own.");
            for (long[] f : film) {
                long[] s = stretch(t, f[0], f[1]);
                if (s == null) continue;
                met++;
                if (t.o instanceof AudioClip ? onSound(ctx, (AudioClip) t.o, what, off, s) : onFilm(t, what, off, s)) if (!ids.contains(t.id)) ids.add(t.id);
            }
        }
        if (met == 0) throw new ActionError(SaidWords.up(pieces.get(0).words()) + " isn't heard at " + told + ".");
        String now = "QUIET".equals(what) ? "quiet" : "BLEEP".equals(what) ? "bleeped" : "cleaned";
        if (ids.isEmpty()) return ActionResult.unchanged(off ? "That stretch isn't " + now + "." : "That stretch is " + now + " already.");
        HisLog.words(off ? "sound change" : "QUIET".equals(what) ? "quiet stretch" : "BLEEP".equals(what) ? "bleep" : "cleaned stretch", named(pieces), ids.get(0));
        return ActionResult.changed(off ? SaidWords.up(told) + " is as it was recorded again." : SaidWords.up(told) + " is " + now + " now.", ids);
    }

    /** What of the film's {@code from} to {@code to} this piece plays, in its recording's time; null when none. */
    private static long[] stretch(FxThing t, long from, long to) {
        AudioParams p = t.params();
        long in = p.getInPointMs(), a, b;
        if (t.o instanceof AudioClip) {
            a = ((AudioClip) t.o).timelineToSourceMs(from);
            b = ((AudioClip) t.o).timelineToSourceMs(to);
        } else {
            a = in + PreviewClock.mediaSpan((Clip) t.o, from - t.startMs);
            b = in + PreviewClock.mediaSpan((Clip) t.o, to - t.startMs);
        }
        a = Math.max(a, in);
        b = Math.min(b, p.getOutPointMs());
        return b - a < SHORTEST_MS ? null : new long[]{a, b};
    }

    private static boolean onSound(StudioCtx ctx, AudioClip c, String what, boolean off, long[] s) throws ActionError {
        String kind = "QUIET".equals(what) ? StretchCards.QUIET : "BLEEP".equals(what) ? StretchCards.BLEEP : StretchCards.CLEAN;
        if (off) {
            AudioFxStack was = c.getAudioFx();
            int before = was == null ? 0 : was.size();
            if (was == null || !touched(c, kind, s)) return false;
            StretchEdit.take(was, kind, s[0], s[1]);
            return before > 0;
        }
        if (StretchEdit.on(c.getAudioFx(), kind, s[0], s[1])) return false;
        String file = null;
        if (StretchCards.CLEAN.equals(kind)) {
            if (c.isBakedSource()) throw new ActionError("That sound is cleaned already, all of it.");
            file = ctx.ears.cleanStretch(ctx.projectDir(), c.getSourceUri(), s[0], s[1]).file.getPath();
        }
        StretchEdit.put(c.getOrCreateAudioFx(), kind, s[0], s[1], file);
        return true;
    }

    private static boolean touched(AudioClip c, String kind, long[] s) {
        for (com.fadcam.ui.faditor.audio.fx.AudioFxCard k : c.getAudioFx().cards()) {
            if (kind.equals(StretchEdit.kind(k)) && k.stretchTo() > s[0] && k.stretchFrom() < s[1]) return true;
        }
        return false;
    }

    /** The film's own sound has the word drawer's bleep only; the close-up is for sounds of their own. */
    private static boolean onFilm(FxThing t, String what, boolean off, long[] s) throws ActionError {
        if (!"BLEEP".equals(what)) {
            throw new ActionError("On the film's own sound only a bleep can be put on a stretch. To make one quiet or clean, take the sound off the"
                    + " clip first (hold the clip › Detach sound), then ask again for the new sound.");
        }
        Clip c = (Clip) t.o;
        long from = PreviewClock.editorSpan(c, s[0] - c.getInPointMs()), to = PreviewClock.editorSpan(c, s[1] - c.getInPointMs());
        if (Bleep.at(c.getAudioFx(), (from + to) / 2) != off) return false;
        Bleep.toggle(c.getOrCreateAudioFx(), from, to);
        return true;
    }

    // ── words ──

    private static ActionResult strike(StudioCtx ctx, Args a) throws ActionError {
        boolean back = Boolean.TRUE.equals(a.bool("restore"));
        SaidWords said = SaidWords.of(ctx, a.str("on"));
        List<List<Said>> runs = said.find(a, back);
        List<Said> l = SaidWords.flat(runs);
        for (Said s : l) s.word().struck = !back;
        for (FxThing p : said.pieces) cut(p, l);
        List<String> heard = new ArrayList<>();
        for (Said s : l) if (!back && !gone(s)) heard.add(s.word().text);
        HisLog.words("transcript change", named(said.pieces), said.pieces.get(0).id);
        return ActionResult.changed(back ? "Brought back " + SaidWords.told(runs) + "." : "Struck out " + SaidWords.told(runs)
                + (heard.size() == l.size() ? ", but it is still heard: it lies over the edge of the clip, and only whole words are cut."
                : ": skipped when it plays, still in the recording."
                + (heard.isEmpty() ? "" : " Still heard, because it lies over the edge of the clip: “" + String.join(" ", heard) + "”.")), SaidWords.ids(l));
    }

    /** What is struck now is out of this piece and what came back is in, as by hand. */
    private static void cut(FxThing p, List<Said> touched) {
        Clip c = p.o instanceof Clip ? (Clip) p.o : null;
        AudioClip a = p.o instanceof AudioClip ? (AudioClip) p.o : null;
        if (c == null && a == null) return;
        Transcript t = c != null ? c.getTranscript() : a.getTranscript();
        boolean its = false;
        for (Said s : touched) its |= s.t == t;
        if (!its) return;
        if (c != null) c.setRemovedSpans(WordCuts.of(t, c.getInPointMs(), c.getOutPointMs(), c.getRemovedSpans()));
        else a.setRemovedSpans(WordCuts.of(t, a.getInPointMs(), a.getOutPointMs(), a.getRemovedSpans()));
    }

    /** Whether this word is cut out of the piece that says it. */
    private static boolean gone(Said s) {
        long mid = (s.word().startMs + s.word().endMs) / 2;
        List<long[]> cuts = s.in.o instanceof Clip ? ((Clip) s.in.o).getRemovedSpans() : ((AudioClip) s.in.o).getRemovedSpans();
        for (long[] c : cuts) if (mid >= c[0] && mid < c[1]) return true;
        return false;
    }

    private static ActionResult style(StudioCtx ctx, Args a) throws ActionError {
        Boolean bold = a.bool("bold"), part = a.bool("breakAfter");
        if (bold == null && part == null) throw new ActionError("Bold or a new paragraph?");
        SaidWords said = SaidWords.of(ctx, a.str("on"));
        List<List<Said>> runs = said.find(a, false);
        int n = 0;
        for (List<Said> r : runs) {
            if (bold != null) for (Said s : r) if (s.word().bold != bold) { s.word().bold = bold; n++; }
            Said last = r.get(r.size() - 1);
            if (part != null && last.word().forceLineBreakAfter != part) { PeopleNames.toggleBreak(last.t, last.index); n++; }
        }
        if (n == 0) return ActionResult.unchanged("They are like that already.");
        HisLog.words("transcript change", named(said.pieces), said.pieces.get(0).id);
        List<String> now = new ArrayList<>();
        if (bold != null) now.add(bold ? "bold" : "plain");
        if (part != null) now.add(part ? "followed by a new paragraph" : "in one paragraph with what follows");
        return ActionResult.changed(SaidWords.up(SaidWords.told(runs)) + " is " + String.join(" and ", now) + " now.", SaidWords.ids(SaidWords.flat(runs)));
    }

    // ── who ──

    private static ActionResult speaker(StudioCtx ctx, Args a) throws ActionError {
        String name = a.str("name").trim(), was = a.str("was");
        if ("nobody".equalsIgnoreCase(name) || "none".equalsIgnoreCase(name)) name = null;
        SaidWords said = SaidWords.of(ctx, a.str("on"));
        List<Transcript> each = new ArrayList<>();
        for (Said s : said.all) if (!holds(each, s.t)) each.add(s.t);
        String told;
        int n = 0;
        if (was != null) {
            for (Transcript t : each) {
                String[] who = PeopleNames.each(t);
                for (int i = 0; i < who.length; i++) {
                    if (who[i] == null || !who[i].equalsIgnoreCase(was.trim())) continue;
                    int to = i;
                    while (to + 1 < who.length && who[i].equals(who[to + 1])) to++;
                    PeopleNames.name(t, i, to, name);
                    n += to - i + 1;
                    i = to;
                }
            }
            if (n == 0) throw new ActionError("Nobody here is called “" + was.trim() + "”. The names are: " + names(each) + ".");
            told = "“" + was.trim() + "”";
        } else {
            List<List<Said>> runs = said.find(a, null);
            for (List<Said> r : runs) {
                int from = r.get(0).index, to = r.get(r.size() - 1).index;
                for (Transcript t : each) {   // a name in one piece of a recording is a name in all of them
                    if (t.words.size() != r.get(0).t.words.size() && t != r.get(0).t) continue;
                    String[] who = PeopleNames.each(t);
                    boolean same = true;
                    for (int i = from; i <= to; i++) same &= name == null ? who[i] == null : name.equals(who[i]);
                    if (same) continue;
                    PeopleNames.name(t, from, to, name);
                    n++;
                }
            }
            told = SaidWords.told(runs);
        }
        if (n == 0) return ActionResult.unchanged(name == null ? "Nobody's name is on that." : "That is " + name + " already.");
        HisLog.words("speaker change", named(said.pieces), said.pieces.get(0).id);
        return ActionResult.changed(name == null ? "Took the name off " + told + "." : was != null ? told + " is called " + name + " now." : told + " is said by " + name + " now.",
                Collections.singletonList(said.pieces.get(0).id)).withDetail("Names: " + names(each) + ".");
    }

    private static boolean holds(List<Transcript> l, Transcript t) {
        for (Transcript x : l) if (x == t) return true;
        return false;
    }

    private static String names(List<Transcript> each) {
        List<String> out = new ArrayList<>();
        for (Transcript t : each) for (String s : PeopleNames.in(t)) if (!out.contains(s)) out.add(s);
        return out.isEmpty() ? "none yet" : String.join(", ", out);
    }

    // ── versions ──

    private static ActionResult version(StudioCtx ctx, Args a) throws ActionError {
        List<FxThing> talk = SaidWords.talk(ctx, a.str("on"));
        List<NamedTranscript> all = SaidWords.versions(talk.get(0));
        if (all.isEmpty()) throw new ActionError(SaidWords.up(talk.get(0).words()) + " has no transcript yet.");
        String ref = a.str("version"), name = a.str("name");
        boolean delete = Boolean.TRUE.equals(a.bool("delete"));
        if (ref == null) {
            if (name != null || delete) throw new ActionError("Which version? They are: " + listed(talk.get(0)) + ".");
            return ActionResult.unchanged("The transcripts of " + talk.get(0).words() + ": " + listed(talk.get(0)) + ".");
        }
        NamedTranscript v = pick(talk.get(0), ref);
        String was = v.label;
        List<String> ids = new ArrayList<>();
        for (FxThing t : talk) {
            int at = indexOf(t, v, was);
            if (at < 0) continue;
            NamedTranscript own = SaidWords.versions(t).get(at);
            boolean did;
            if (delete) {
                if (t.o instanceof AudioClip) ((AudioClip) t.o).removeTranscript(at); else ((Clip) t.o).removeTranscript(at);
                did = true;
            } else if (name != null) {
                did = !name.trim().equals(own.label) || own == v && !name.trim().equals(was);
                own.label = name.trim();
            } else {
                did = use(t, at);
            }
            if (did) ids.add(t.id);
        }
        if (ids.isEmpty()) return ActionResult.unchanged(name != null ? "It has that name already." : "“" + was + "” is the one in use already.");
        HisLog.words(delete ? "transcript delete" : name != null ? "new name" : "transcript change", delete || name != null ? was : named(talk), talk.get(0).id);
        return ActionResult.changed(delete ? "Deleted the transcript “" + was + "”." + (SaidWords.versions(talk.get(0)).isEmpty() ? "" : " Left: " + listed(talk.get(0)) + ".")
                : name != null ? "The transcript “" + was + "” is called “" + name.trim() + "” now." : "“" + was + "” is the transcript in use now.", ids);
    }

    /** As the version chips do it: the panel follows, and the captions when there is one track. */
    private static boolean use(FxThing t, int at) {
        String id = SaidWords.versions(t).get(at).id;
        boolean did;
        if (t.o instanceof AudioClip) {
            AudioClip c = (AudioClip) t.o;
            did = c.getActiveTranscriptIndex() != at || c.getCaptionBindings().size() == 1 && !id.equals(c.getCaptionBindings().get(0).transcriptId);
            c.setActiveTranscriptIndex(at);
            if (c.getCaptionBindings().size() == 1) c.getCaptionBindings().get(0).transcriptId = id;
        } else {
            Clip c = (Clip) t.o;
            did = c.getActiveTranscriptIndex() != at || c.getCaptionBindings().size() == 1 && !id.equals(c.getCaptionBindings().get(0).transcriptId);
            c.setActiveTranscriptIndex(at);
            if (c.getCaptionBindings().size() == 1) c.getCaptionBindings().get(0).transcriptId = id;
        }
        return did;
    }

    private static int indexOf(FxThing t, NamedTranscript v, String label) {
        List<NamedTranscript> l = SaidWords.versions(t);
        for (int i = 0; i < l.size(); i++) if (l.get(i) == v || l.get(i).id.equals(v.id)) return i;
        for (int i = 0; i < l.size(); i++) if (l.get(i).label.equals(label)) return i;
        return -1;
    }

    /** A version of this thing by its name, its number or its id. */
    @NonNull
    static NamedTranscript pick(@NonNull FxThing t, @NonNull String ref) throws ActionError {
        List<NamedTranscript> l = SaidWords.versions(t);
        for (NamedTranscript v : l) if (v.id.equals(ref.trim())) return v;
        NamedTranscript one = null;
        for (NamedTranscript v : l) {
            if (!v.label.trim().equalsIgnoreCase(ref.trim())) continue;
            if (one != null) throw new ActionError("Two versions are called “" + ref.trim() + "”. Say its number: " + listed(t) + ".");
            one = v;
        }
        if (one != null) return one;
        if (ref.trim().matches("\\d{1,3}")) {
            int n = Integer.parseInt(ref.trim());
            if (n >= 1 && n <= l.size()) return l.get(n - 1);
        }
        throw new ActionError("There is no version “" + ref.trim() + "”. They are: " + listed(t) + ".");
    }

    /** "1 Whisper (212 words, in use), 2 Imported (40 words)". */
    @NonNull
    static String listed(@NonNull FxThing t) {
        List<NamedTranscript> l = SaidWords.versions(t);
        Transcript now = SaidWords.words(t);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            int n = l.get(i).transcript.words.size();
            b.append(i > 0 ? ", " : "").append(i + 1).append(' ').append(l.get(i).label).append(" (").append(n).append(n == 1 ? " word" : " words")
                    .append(l.get(i).transcript == now ? ", in use)" : ")");
        }
        return b.length() == 0 ? "none" : b.toString();
    }

    private static ActionResult add(StudioCtx ctx, Args a) throws ActionError {
        List<FxThing> talk = SaidWords.talk(ctx, a.str("on"));
        Transcript t = TranscriptIO.parse(a.str("text"));
        if (t == null || t.isEmpty()) {
            throw new ActionError("There are no times in that text. It needs SRT or WebVTT times, or lines that begin with [mm:ss].");
        }
        AudioParams p = (AudioParams) talk.get(0).o;
        TranscriptWord first = t.words.get(0);
        long end = p.getOutPointMs();
        for (FxThing x : talk) end = Math.max(end, ((AudioParams) x.o).getOutPointMs());
        if (first.startMs >= end) throw new ActionError("Those times begin at " + StudioCtx.clock(first.startMs) + ", after the end of " + talk.get(0).words() + ".");
        String base = a.has("name") ? a.str("name").trim() : "Imported", label = base;
        for (int n = 2; taken(talk.get(0), label); n++) label = base + " " + n;
        String id = UUID.randomUUID().toString();
        List<String> ids = new ArrayList<>();
        for (FxThing x : talk) {
            NamedTranscript v = new NamedTranscript(id, label, "import", talk.size() == 1 ? t : t.copy());
            if (x.o instanceof AudioClip) ((AudioClip) x.o).addTranscript(v); else ((Clip) x.o).addTranscript(v);
            ids.add(x.id);
        }
        HisLog.words("transcript", label, talk.get(0).id);
        return ActionResult.changed("Brought in “" + label + "”, " + t.words.size() + " words. It is the transcript in use now; to show it as captions, use set_caption_track.", ids);
    }

    private static boolean taken(FxThing t, String label) {
        for (NamedTranscript v : SaidWords.versions(t)) if (v.label.equalsIgnoreCase(label)) return true;
        return false;
    }
}
