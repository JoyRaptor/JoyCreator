import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.Bleep;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.sound.StretchCards;
import com.fadcam.ui.faditor.sound.StretchEdit;
import com.fadcam.ui.faditor.transcript.CaptionStyle;
import com.fadcam.ui.faditor.transcript.CaptionStyleStore;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.PeopleNames;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.List;

/** R-ST3 (words, who speaks, versions, a stretch of a sound) and R-ST4 (caption tracks, saved styles) through the real chat loop. */
final class WordsE2E {
    private WordsE2E() { }

    static void all() throws Exception {
        words();
        people();
        versions();
        stretches();
        tracks();
        looks();
    }

    private static Transcript talk() {
        Transcript t = new Transcript();
        Object[][] w = {{"Well,", 0, 500}, {"the", 500, 800}, {"old", 800, 1200}, {"house", 1200, 2000}, {"um", 2100, 2400}, {"the", 2500, 2700},
                {"damn", 3000, 3500}, {"dog.", 3600, 4000}, {"Yes", 6000, 6400}, {"indeed.", 6500, 7000}};
        for (Object[] x : w) t.words.add(new TranscriptWord((String) x[0], ((Integer) x[1]).longValue(), ((Integer) x[2]).longValue()));
        return t;
    }

    /** The beach is talked over, and so (from 5 s, at double speed) is a recording called "voice". */
    private static String spoken(boolean voice) throws Exception {
        String p = TroubleE2E.project();
        EffectsE2E.person(p, x -> {
            if (!voice) {
                x.getTimeline().getClip(0).addTranscript(new NamedTranscript("t-beach", "Whisper", "whisper", talk()));
                return;
            }
            AudioClip a = new AudioClip(android.net.Uri.parse("file:///bench/media/voice.wav"), 8000);
            a.setOffsetMs(5000);
            a.setLabel("voice");
            a.setSpeed(2f);
            a.addTranscript(new NamedTranscript("t-voice", "Whisper", "whisper", talk()));
            x.getTimeline().addAudioClip(a, false);
        });
        return p;
    }

    private static Clip beach(String p) { return EffectsE2E.clip(p, "c-beach"); }

    private static AudioClip voice(String p) {
        for (AudioClip a : EffectsE2E.tl(p).getAudioClips()) if ("voice".equals(a.getLabel())) return a;
        return null;
    }

    private static String struck(Transcript t) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.words.size(); i++) if (t.words.get(i).struck) b.append(i).append(' ');
        return b.toString().trim();
    }

    private static String bold(Transcript t) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.words.size(); i++) if (t.words.get(i).bold) b.append(i).append(' ');
        return b.toString().trim();
    }

    private static final String ON = " on “beach.mp4”";

    private static void words() throws Exception {
        String p = spoken(false);
        TroubleE2E.Told t = EffectsE2E.ask(p, "cut the words old house", "strike_words", "{\"words\":\"Old HOUSE\"}");
        EffectsE2E.did("words struck", t, struck(beach(p).getTranscript()).equals("2 3"), "Undo Joybot's transcript change" + ON);
        t = EffectsE2E.ask(p, "strike every the", "strike_words", "{\"on\":\"c-beach\",\"words\":\"the\",\"each\":true}");
        EffectsE2E.did("every one of them struck", t, struck(beach(p).getTranscript()).equals("1 5"), "Undo Joybot's transcript change" + ON);
        t = EffectsE2E.ask(p, "the second the", "strike_words", "{\"words\":\"the\",\"which\":2}");
        EffectsE2E.did("only the second struck", t, struck(beach(p).getTranscript()).equals("5"), "Undo Joybot's transcript change" + ON);
        t = EffectsE2E.ask(p, "strike what is said from 2 to 4 seconds", "strike_words", "{\"from\":2000,\"to\":4000}");
        EffectsE2E.did("a stretch struck", t, struck(beach(p).getTranscript()).equals("4 5 6 7"), "Undo Joybot's transcript change" + ON);
        EffectsE2E.refused("which the", EffectsE2E.ask(p, "strike the", "strike_words", "{\"words\":\"the\"}"), "2 times", "0:00, 0:02");
        EffectsE2E.refused("words nobody said", EffectsE2E.ask(p, "strike banana", "strike_words", "{\"words\":\"banana\"}"), "isn't said in");
        EffectsE2E.refused("nothing to bring back", EffectsE2E.ask(p, "bring old back", "strike_words", "{\"words\":\"old\",\"restore\":true}"), "isn't struck out in");
        EffectsE2E.person(p, x -> x.getTimeline().getClip(0).getTranscript().setStruckRange(2, 4, true));
        t = EffectsE2E.ask(p, "bring old house back", "strike_words", "{\"words\":\"old house\",\"restore\":true}");
        EffectsE2E.did("words brought back", t, struck(beach(p).getTranscript()).equals("4"), "Undo Joybot's transcript change" + ON);

        p = spoken(false);
        t = EffectsE2E.ask(p, "make old house bold in the captions", "style_words", "{\"words\":\"old house\",\"bold\":true}");
        EffectsE2E.did("bold words", t, bold(beach(p).getTranscript()).equals("2 3"), "Undo Joybot's transcript change" + ON);
        t = EffectsE2E.ask(p, "a new paragraph after house", "style_words", "{\"words\":\"house\",\"breakAfter\":true}");
        EffectsE2E.did("a new paragraph", t, beach(p).getTranscript().words.get(3).forceLineBreakAfter, "Undo Joybot's transcript change" + ON);
        EffectsE2E.refused("no transcript at all", EffectsE2E.ask(TroubleE2E.project(), "strike the um", "strike_words", "{\"words\":\"um\"}"), "generate_transcript");
    }

    private static void people() throws Exception {
        String p = spoken(false);
        TroubleE2E.Told t = EffectsE2E.ask(p, "from Yes on it is Ann speaking", "set_speaker", "{\"words\":\"yes indeed\",\"name\":\"Ann\"}");
        String[] who = PeopleNames.each(beach(p).getTranscript());
        EffectsE2E.did("who says it", t, "Ann".equals(who[8]) && "Ann".equals(who[9]) && who[7] == null, "Undo Joybot's speaker change" + ON);
        EffectsE2E.person(p, x -> {
            PeopleNames.name(x.getTimeline().getClip(0).getTranscript(), 0, 3, "Bob");
            PeopleNames.name(x.getTimeline().getClip(0).getTranscript(), 8, 9, "Bob");
        });
        t = EffectsE2E.ask(p, "Bob is called Robert", "set_speaker", "{\"was\":\"bob\",\"name\":\"Robert\"}");
        who = PeopleNames.each(beach(p).getTranscript());
        EffectsE2E.did("a person renamed everywhere", t, "Robert".equals(who[0]) && who[5] == null && "Robert".equals(who[9]), "Undo Joybot's speaker change" + ON);
        t = EffectsE2E.ask(p, "nobody says yes", "set_speaker", "{\"words\":\"yes\",\"name\":\"nobody\"}");
        who = PeopleNames.each(beach(p).getTranscript());
        EffectsE2E.did("a name off", t, who[8] == null && "Bob".equals(who[9]), "Undo Joybot's speaker change" + ON);
        EffectsE2E.refused("a person who isn't there", EffectsE2E.ask(p, "Carl is called Karl", "set_speaker", "{\"was\":\"Carl\",\"name\":\"Karl\"}"), "Bob");
    }

    private static void versions() throws Exception {
        String p = spoken(false);
        TroubleE2E.Told t = EffectsE2E.ask(p, "here is the right transcript", "add_transcript",
                "{\"on\":\"c-beach\",\"name\":\"From paper\",\"text\":\"1\\n00:00:01,000 --> 00:00:03,000\\nThe very old house\\n\\n2\\n00:00:04,000 --> 00:00:05,000\\nEnd\\n\"}");
        Clip c = beach(p);
        EffectsE2E.did("a pasted transcript", t, c.getTranscripts().size() == 2 && c.getTranscripts().get(1).label.equals("From paper") && c.getTranscript().words.size() == 5
                && c.getTranscript().words.get(4).startMs == 4000, "Undo Joybot's transcript “From paper”");
        EffectsE2E.refused("a text without times", EffectsE2E.ask(p, "use this", "add_transcript", "{\"on\":\"c-beach\",\"text\":\"just some words\"}"), "no times");
        EffectsE2E.person(p, x -> {
            Clip b = x.getTimeline().getClip(0);
            Transcript two = talk();
            two.words.remove(9);
            b.addTranscript(new NamedTranscript("t-two", "Vosk", "vosk", two));
            b.setCaptionBindings(java.util.Collections.singletonList(new Clip.CaptionBinding("t-two", "pop", true, 0.5f, 0.8f, 0.06f, "Track 1")));
        });
        t = EffectsE2E.ask(p, "which transcripts are there?", "transcript_version", "{\"on\":\"c-beach\"}");
        EffectsE2E.check("the versions are read out", !t.changed() && EffectsE2E.answer(t).contains("1 Whisper (10 words), 2 Vosk (9 words, in use)"), EffectsE2E.answer(t));
        t = EffectsE2E.ask(p, "use the whisper one", "transcript_version", "{\"on\":\"c-beach\",\"version\":\"whisper\"}");
        EffectsE2E.did("another version in use, on screen too", t, beach(p).getActiveTranscriptIndex() == 0 && beach(p).getCaptionBindings().get(0).transcriptId.equals("t-beach"),
                "Undo Joybot's transcript change" + ON);
        t = EffectsE2E.ask(p, "call the second one Rough", "transcript_version", "{\"on\":\"c-beach\",\"version\":\"2\",\"name\":\"Rough\"}");
        EffectsE2E.did("a version renamed", t, beach(p).getTranscripts().get(1).label.equals("Rough"), "Undo Joybot's new name for “Vosk”");
        t = EffectsE2E.ask(p, "delete the Vosk transcript", "transcript_version", "{\"on\":\"c-beach\",\"version\":\"Vosk\",\"delete\":true}");
        EffectsE2E.did("a version deleted, its captions too", t, beach(p).getTranscripts().size() == 1 && beach(p).getEnabledCaptionBindings().isEmpty(), "Undo Joybot's transcript delete of “Vosk”");
    }

    private static void stretches() throws Exception {
        String p = spoken(true), on = " on “voice”";
        TroubleE2E.Told t = EffectsE2E.ask(p, "bleep damn", "treat_stretch", "{\"words\":\"damn\",\"what\":\"BLEEP\"}");
        EffectsE2E.did("a word bleeped", t, stretch(voice(p), StretchCards.BLEEP, 3000, 3500), "Undo Joybot's bleep" + on);
        t = EffectsE2E.ask(p, "make 6 to 7 seconds of the voice quiet", "treat_stretch", "{\"on\":\"voice\",\"from\":6000,\"to\":7000,\"what\":\"QUIET\"}");
        EffectsE2E.did("a stretch quiet, at double speed", t, stretch(voice(p), StretchCards.QUIET, 2000, 4000), "Undo Joybot's quiet stretch" + on);
        EffectsE2E.person(p, x -> {
            for (AudioClip a : x.getTimeline().getAudioClips()) if ("voice".equals(a.getLabel())) StretchEdit.put(a.getOrCreateAudioFx(), StretchCards.QUIET, 2000, 4000, null);
        });
        t = EffectsE2E.ask(p, "I want to hear damn again", "treat_stretch", "{\"words\":\"damn\",\"what\":\"QUIET\",\"remove\":true}");
        EffectsE2E.did("off again, only there", t, stretch(voice(p), StretchCards.QUIET, 2000, 3000) && stretch(voice(p), StretchCards.QUIET, 3500, 4000)
                && !StretchEdit.on(voice(p).getAudioFx(), StretchCards.QUIET, 3000, 3500), "Undo Joybot's sound change" + on);
        t = EffectsE2E.ask(p, "quiet at 6.2", "treat_stretch", "{\"on\":\"voice\",\"from\":6100,\"to\":6400,\"what\":\"QUIET\"}");
        EffectsE2E.check("a stretch that is quiet already", !t.changed() && EffectsE2E.answer(t).contains("already"), EffectsE2E.answer(t));
        EffectsE2E.refused("a stretch where it isn't heard", EffectsE2E.ask(p, "quiet at 1", "treat_stretch", "{\"on\":\"voice\",\"from\":1000,\"to\":2000,\"what\":\"QUIET\"}"), "isn't heard at");

        p = spoken(false);
        t = EffectsE2E.ask(p, "bleep damn", "treat_stretch", "{\"words\":\"damn\",\"what\":\"BLEEP\"}");
        EffectsE2E.did("a word of the film bleeped", t, Bleep.at(beach(p).getAudioFx(), 3250) && !Bleep.at(beach(p).getAudioFx(), 2800) && !Bleep.at(beach(p).getAudioFx(), 3700),
                "Undo Joybot's bleep" + ON);
        EffectsE2E.refused("the film's own sound quiet", EffectsE2E.ask(p, "damn quiet", "treat_stretch", "{\"words\":\"damn\",\"what\":\"QUIET\"}"), "Detach sound");
    }

    private static boolean stretch(AudioClip a, String kind, long from, long to) {
        if (a.getAudioFx() != null) for (AudioFxCard c : a.getAudioFx().cards()) if (kind.equals(StretchEdit.kind(c)) && c.stretchFrom() == from && c.stretchTo() == to) return true;
        return false;
    }

    private static void tracks() throws Exception {
        String p = spoken(false);
        TroubleE2E.Told t = EffectsE2E.ask(p, "captions on the beach", "set_caption_track", "{\"on\":\"beach.mp4\",\"name\":\"English\"}");
        List<Clip.CaptionBinding> b = beach(p).getCaptionBindings();
        EffectsE2E.did("a caption track", t, b.size() == 1 && b.get(0).label.equals("English") && b.get(0).enabled && b.get(0).transcriptId.equals("t-beach"),
                "Undo Joybot's caption track “English”");
        EffectsE2E.person(p, x -> {
            Clip c = x.getTimeline().getClip(0);
            c.addTranscript(new NamedTranscript("t-nl", "Dutch", "import", talk()));
            c.setCaptionBindings(java.util.Collections.singletonList(new Clip.CaptionBinding("t-beach", "pop", true, 0.5f, 0.82f, 0.06f, "English")));
        });
        t = EffectsE2E.ask(p, "the Dutch ones above it", "set_caption_track", "{\"on\":\"c-beach\",\"transcript\":\"Dutch\",\"name\":\"Nederlands\"}");
        b = beach(p).getCaptionBindings();
        EffectsE2E.did("a second one above it", t, b.size() == 2 && b.get(1).transcriptId.equals("t-nl") && Math.abs(b.get(1).centerY - 0.70f) < 0.001f,
                "Undo Joybot's caption track “Nederlands”");
        t = EffectsE2E.ask(p, "hide the English", "set_caption_track", "{\"on\":\"c-beach\",\"track\":\"english\",\"visible\":false}");
        EffectsE2E.did("a track hidden", t, !beach(p).getCaptionBindings().get(0).enabled, "Undo Joybot's caption change" + ON);
        t = EffectsE2E.ask(p, "delete that caption track", "delete_caption_track", "{\"on\":\"c-beach\",\"track\":\"1\"}");
        EffectsE2E.did("a track deleted", t, beach(p).getEnabledCaptionBindings().isEmpty() && beach(p).getTranscripts().size() == 2, "Undo Joybot's caption track delete of “English”");
        EffectsE2E.refused("a track that isn't there", EffectsE2E.ask(p, "hide the French", "set_caption_track", "{\"on\":\"c-beach\",\"track\":\"French\",\"visible\":false}"), "English");
        EffectsE2E.refused("captions without words", EffectsE2E.ask(p, "captions on the city", "set_caption_track", "{\"on\":\"c-city\"}"), "no transcript yet");
    }

    private static void looks() throws Exception {
        String p = spoken(true);
        EffectsE2E.person(p, x -> {
            for (AudioClip a : x.getTimeline().getAudioClips()) {
                if ("voice".equals(a.getLabel())) a.setCaptionBindings(java.util.Collections.singletonList(new AudioClip.CaptionBinding("t-voice", "pop", true, 0.5f, 0.7f, 0.06f, "Track 1")));
            }
        });
        TroubleE2E.Told t = EffectsE2E.ask(p, "red words on the voice's captions, at the top", "set_caption_look", "{\"clip\":\"voice\",\"color\":\"#FF0000\",\"position\":\"TOP\"}");
        AudioClip.CaptionBinding b = voice(p).getCaptionBindings().get(0);
        EffectsE2E.did("the captions of a sound", t, CaptionStyle.byId(b.styleId).baseColor == 0xFFFF0000 && b.centerY < 0.2f, "Undo Joybot's caption change on “voice”");

        // His second change must come back to the first, not to a style that was changed in place.
        t = EffectsE2E.ask(p, "red", "set_caption_look", "{\"clip\":\"voice\",\"color\":\"#FF0000\"}");
        EffectsE2E.check("red captions", t.changed() && colour(p) == 0xFFFF0000, Integer.toHexString(colour(p)));
        t = EffectsE2E.ask(p, "no, blue", "set_caption_look", "{\"clip\":\"voice\",\"color\":\"#0000FF\"}");
        EffectsE2E.check("then blue", t.changed() && colour(p) == 0xFF0000FF, Integer.toHexString(colour(p)));
        boolean undone = EffectsE2E.hisUndo(p);
        EffectsE2E.check("his Undo brings the red back", undone && colour(p) == 0xFFFF0000, undone + " " + Integer.toHexString(colour(p)));

        t = EffectsE2E.ask(p, "keep this style as Alarm", "save_caption_style", "{\"on\":\"voice\",\"name\":\"Alarm\"}");
        CaptionStyle saved = null;
        for (CaptionStyle s : CaptionStyleStore.listed()) if (s.label.equals("Alarm")) saved = s;
        EffectsE2E.check("a style is saved and worn", saved != null && saved.baseColor == 0xFFFF0000 && voice(p).getCaptionBindings().get(0).styleId.equals(saved.id), EffectsE2E.answer(t));
        stays("a name that is taken", EffectsE2E.ask(p, "keep it as alarm", "save_caption_style", "{\"on\":\"voice\",\"name\":\"alarm\"}"), "already");
        stays("a style isn't deleted unasked", EffectsE2E.ask(p, "delete the style Alarm", "delete_caption_style", "{\"name\":\"Alarm\"}"), "can't be undone");
        stays("a built-in style stays", EffectsE2E.ask(p, "delete Pop", "delete_caption_style", "{\"name\":\"pop\",\"sure\":true}"), "isn't one they saved");
        EffectsE2E.ask(p, "yes, delete it", "delete_caption_style", "{\"name\":\"Alarm\",\"sure\":true}");
        boolean there = false;
        for (CaptionStyle s : CaptionStyleStore.listed()) there |= s.label.equals("Alarm");
        EffectsE2E.check("a saved style is deleted after a yes", !there, "");
    }

    /** Refused, in a talk that did something before. */
    private static void stays(String what, TroubleE2E.Told t, String says) {
        EffectsE2E.check(what, !t.changed() && EffectsE2E.answer(t).contains(says), EffectsE2E.answer(t));
    }

    private static int colour(String p) { return CaptionStyle.byId(voice(p).getCaptionBindings().get(0).styleId).baseColor; }
}
