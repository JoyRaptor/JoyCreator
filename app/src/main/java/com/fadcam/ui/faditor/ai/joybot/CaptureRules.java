package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * What Joybot may do with the camera recorder (audit BOT-A29), decided off the phone. The rules:
 * starting the camera takes the PERSON's own words asking to record (a model's guess or a
 * computer on the bridge never starts it); Android's camera and microphone permissions are the
 * person's tap, so a missing one is reported, not worked round; pause / resume / stop only make
 * sense in the matching state; dual recording can't pause from here. Pure Java, IdeaEngineTest.
 */
public final class CaptureRules {
    private CaptureRules() { }

    public enum Verdict {
        /** Do it. */ GO,
        /** Report the state only. */ STATUS,
        /** The person didn't ask to record in their own words. */ NOT_ASKED,
        /** Camera or microphone permission missing: only the person can allow it. */ NO_PERMISSION,
        /** Already recording (start) / not recording (pause, resume, stop). */ WRONG_STATE,
        /** Dual camera recording has no pause here. */ NO_DUAL_PAUSE,
        /** Not a known step. */ UNKNOWN,
        /** Open Android's own "Start now" prompt: the screen recording starts only on the person's tap. */
        ASK_ANDROID,
        /** Drawing over other apps isn't allowed yet: only the person can switch it on. */
        NO_OVERLAY
    }

    private static final Pattern ASKED_TO_RECORD = Pattern.compile(
            "(?i)\\b(record|recording|film|filming|start (the )?camera|roll (the )?camera|capture (a |some )?video)\\b");

    /** The person's own words ask for recording to start ("start recording", "film me"). */
    public static boolean askedToRecord(@Nullable String personSaid) {
        return personSaid != null && ASKED_TO_RECORD.matcher(personSaid).find()
                && !personSaid.toLowerCase(Locale.US).matches("(?s).*\\b(stop|pause|don't|do not|end)\\b.*record.*");
    }

    private static final String A_PHOTO = "(photo|photograph|picture|selfie|snapshot|shot|pic)s?\\b";
    private static final Pattern PHOTO = Pattern.compile("(?i)\\b(take|snap|shoot|grab|capture)\\s+(me\\s+|us\\s+)?((a|an|another|one|some|my|our)\\s+)?(\\w+\\s+){0,2}?" + A_PHOTO
                    + "(?!\\s+(off|away|out|down)\\b)|\\bselfie\\b|\\bsnap (me|us|this|it)\\b|^\\s*((a|another|one more)\\s+)?" + A_PHOTO + "(\\s+please)?\\s*[.!]?\\s*$"),
            GO_ON = Pattern.compile("(?i)\\b(resume|continue|go on|carry on|again|keep going|add to)\\b"),
            NOT = Pattern.compile("(?i)\\b(stop|don't|do not|never|no)\\b|^\\s*(how|what|why|where|which|when|can i|could i|do i)\\b"),
            LISTEN = Pattern.compile("(?i)\\b(record(?! player)|start (the |a )?(voice |sound |audio )?record(er|ing)|(make|take|new|another) (a |an )?(new )?(voice |sound |audio )?(note|memo|recording)"
                    + "|listen to (me|this|us)|dictate|take this down|note this down)\\b|^\\s*(a )?voice (note|memo)\\b");

    /** The person's own words ask for a photo: "take a photo", "selfie". */
    public static boolean askedForPhoto(@Nullable String personSaid) {
        return personSaid != null && PHOTO.matcher(personSaid).find() && !NOT.matcher(personSaid).find();
    }

    /** The person's own words ask the voice recorder to start ("record a voice note"), or to carry on. */
    public static boolean askedForVoice(@NonNull String step, @Nullable String personSaid) {
        if (personSaid == null || NOT.matcher(personSaid).find()) return false;
        return LISTEN.matcher(personSaid).find() || "go_on".equals(step) && GO_ON.matcher(personSaid).find();
    }

    /**
     * The same rules for the SCREEN recorder (BOT-A29, second half). A start takes the person's own
     * words and then Android's own consent prompt, which only the person can accept: it is answered
     * ASK_ANDROID. Pause, resume and stop follow the service's own state string (NONE, IN_PROGRESS
     * or PAUSED); a computer on the bridge may stop one.
     */
    @NonNull
    public static Verdict decideScreen(@Nullable String step, @Nullable String state, @Nullable String personSaid) {
        boolean paused = "PAUSED".equals(state);
        boolean recording = paused || "IN_PROGRESS".equals(state);
        String s = step == null ? "status" : step.trim().toLowerCase(Locale.US);
        if ("start".equals(s)) {
            if (recording) return Verdict.WRONG_STATE;
            return askedToRecord(personSaid) ? Verdict.ASK_ANDROID : Verdict.NOT_ASKED;
        }
        return decide(s, recording, paused, false, true, null);
    }

    private static final Pattern ASKED_FOR_BUBBLE = Pattern.compile(
            "(?i)\\b(web ?cam|face ?cam|camera bubble|bubble|my face|selfie)\\b");
    private static final Pattern ASKED_AWAY = Pattern.compile(
            "(?i)\\b(hide|close|remove|stop|turn off|don't|do not|no)\\b");

    /**
     * The floating camera bubble (BOT-A29, last half). Showing it turns the camera on, so that takes
     * the person's own words; drawing over other apps and the camera permission are theirs to allow.
     * Hiding, shrinking, growing and moving a bubble that is already up need no words.
     */
    @NonNull
    public static Verdict decideBubble(@Nullable String step, boolean shown, boolean overlayAllowed,
                                       boolean cameraAllowed, @Nullable String personSaid) {
        String s = step == null ? "status" : step.trim().toLowerCase(Locale.US);
        switch (s) {
            case "status": return Verdict.STATUS;
            case "show":
                if (shown) return Verdict.WRONG_STATE;
                if (personSaid == null || !ASKED_FOR_BUBBLE.matcher(personSaid).find()
                        || ASKED_AWAY.matcher(personSaid).find()) return Verdict.NOT_ASKED;
                if (!overlayAllowed) return Verdict.NO_OVERLAY;
                return cameraAllowed ? Verdict.GO : Verdict.NO_PERMISSION;
            case "hide": case "shrink": case "grow":
            case "top_left": case "top_right": case "bottom_left": case "bottom_right":
                return shown ? Verdict.GO : Verdict.WRONG_STATE;
            default:
                return Verdict.UNKNOWN;
        }
    }

    /** What Joybot says, straight from the recorders' real state, when asked if Capture is recording. */
    public enum StatusReply { NOT_RECORDING, RECORDING, PAUSED, SCREEN_RECORDING, SCREEN_PAUSED }

    private static final Pattern ASKS_STATUS = Pattern.compile(
            "(so )?(is|are|am) (it|capture|the camera|the app|joy creator|anything|something|we|i|the recorder|the screen)"
            + "( still| currently)? (running|recording|filming)( now| right now| yet)?"
            + "|(capture|recording|recorder|camera) status|is (a |the )?recording (running|going|on)( now| right now)?");

    /** "Is Capture running", "is it recording", "am I recording": a question about the state, never a request to start. */
    public static boolean asksRecordingStatus(@Nullable String text) {
        if (text == null) return false;
        String t = text.toLowerCase(Locale.US).replaceAll("[^a-z ]", " ").replaceAll("\\s+", " ").trim();
        return ASKS_STATUS.matcher(t).matches();
    }

    /** The answer from the camera recorder's state and the screen recorder's state string (NONE, IN_PROGRESS, PAUSED). */
    @NonNull
    public static StatusReply statusReply(boolean cameraRecording, boolean cameraPaused, @Nullable String screenState) {
        if (cameraRecording) return cameraPaused ? StatusReply.PAUSED : StatusReply.RECORDING;
        if ("PAUSED".equals(screenState)) return StatusReply.SCREEN_PAUSED;
        if ("IN_PROGRESS".equals(screenState)) return StatusReply.SCREEN_RECORDING;
        return StatusReply.NOT_RECORDING;
    }

    @NonNull
    public static Verdict decide(@Nullable String step, boolean recording, boolean paused, boolean dual,
                                 boolean permissionsOk, @Nullable String personSaid) {
        String s = step == null ? "status" : step.trim().toLowerCase(Locale.US);
        switch (s) {
            case "status": return Verdict.STATUS;
            case "start":
                if (recording) return Verdict.WRONG_STATE;
                if (!askedToRecord(personSaid)) return Verdict.NOT_ASKED;
                return permissionsOk ? Verdict.GO : Verdict.NO_PERMISSION;
            case "pause":
                if (!recording || paused) return Verdict.WRONG_STATE;
                return dual ? Verdict.NO_DUAL_PAUSE : Verdict.GO;
            case "resume":
                if (!recording || !paused) return Verdict.WRONG_STATE;
                return dual ? Verdict.NO_DUAL_PAUSE : Verdict.GO;
            case "stop":
                return recording ? Verdict.GO : Verdict.WRONG_STATE;
            default:
                return Verdict.UNKNOWN;
        }
    }
}
