package com.fadcam.ui.dialogkit;

import androidx.annotation.Nullable;

/**
 * Every kind of pop-up in the pose table of UI-DIALOGS, with what Joybot does in it.
 *
 * <p>Act names are animations in {@code assets/joybot/acts.json}. A kind with no act has no Joybot (settings
 * lists, tool sheets). {@link Tone} picks the button colours and the title colour.</p>
 */
public enum DialogKind {
    //            act                   seat          arrival           tone          X when nothing else closes it
    YES_NO       ("talk",               Seat.UNDER,   Arrival.POP,      Tone.GO,      false),
    UNLOCK       ("talk",               Seat.UNDER,   Arrival.POP,      Tone.GO,      false),
    COST         ("talk",               Seat.UNDER,   Arrival.POP,      Tone.GO,      false),
    INSTALL      ("present-right",      Seat.UNDER,   Arrival.POP,      Tone.GO,      false),
    DELETE       ("discarding-clip",    Seat.CORNER,  Arrival.FLY,      Tone.DANGER,  false),
    OVERWRITE    ("comparing-videos",   Seat.CORNER,  Arrival.FLY,      Tone.CAREFUL, false),
    RESET        ("confused",           Seat.CORNER,  Arrival.FLY,      Tone.CAREFUL, false),
    FORK         ("choosing-video",     Seat.CORNER,  Arrival.HOP,      Tone.GO,      true),
    PICK         ("inspecting-files",   Seat.CORNER,  Arrival.HOP,      Tone.CYAN,    true),
    SETTING_LIST (null,                 Seat.NONE,    Arrival.NONE,     Tone.CYAN,    true),
    NAME         ("taking-notes",       Seat.CORNER,  Arrival.HOP,      Tone.GO,      false),
    NUMBER       ("taking-notes",       Seat.CORNER,  Arrival.HOP,      Tone.GO,      false),
    WORDS        ("transcribing-audio", Seat.CORNER,  Arrival.HOP,      Tone.GO,      false),
    PIN          ("salute",             Seat.CORNER,  Arrival.HOP,      Tone.GO,      false),
    WARN_MISSING ("checking-errors",    Seat.CORNER,  Arrival.FLY,      Tone.CAREFUL, true),
    WARN_PHONE   ("confused",           Seat.CORNER,  Arrival.FLY,      Tone.CAREFUL, true),
    WARN         ("oops",               Seat.CORNER,  Arrival.FLY,      Tone.CAREFUL, true),
    ERROR_EXPORT ("checking-errors",    Seat.CORNER,  Arrival.FLY,      Tone.DANGER,  true),
    ERROR_FILE   ("checking-errors",    Seat.CORNER,  Arrival.FLY,      Tone.DANGER,  true),
    ERROR        ("oops",               Seat.CORNER,  Arrival.FLY,      Tone.DANGER,  true),
    HELP         ("reading",            Seat.CORNER,  Arrival.POP,      Tone.CYAN,    true),
    WELCOME      ("salute",             Seat.CORNER,  Arrival.POP,      Tone.GO,      true),
    RESULT       ("present-right",        Seat.CORNER,  Arrival.POP,      Tone.GO,      true),
    /** The default for a builder nobody has given a kind yet: the new look, without Joybot (spec, routing). */
    NOTICE       (null,                 Seat.NONE,    Arrival.NONE,     Tone.GO,      true),
    EXPORT       ("joining-film",       Seat.CORNER,  Arrival.FLY,      Tone.CYAN,    false),
    WORKING      ("inspecting-files",   Seat.CORNER,  Arrival.FLY,      Tone.CYAN,    false),
    TRACKING     ("inspecting-video",   Seat.CORNER,  Arrival.FLY,      Tone.CYAN,    false),
    TRANSCRIBE   ("transcribing-audio", Seat.CORNER,  Arrival.FLY,      Tone.CYAN,    false),
    AI_JOB       ("think",              Seat.CORNER,  Arrival.FLY,      Tone.CYAN,    false),
    PERMISSION_MIC("listening",         Seat.CORNER,  Arrival.POP,      Tone.GO,      false),
    PERMISSION   ("present-right",      Seat.CORNER,  Arrival.POP,      Tone.GO,      false),
    MENU         ("checklists",         Seat.CORNER,  Arrival.POP,      Tone.CYAN,    false),
    PICKER_GRID  (null,                 Seat.NONE,    Arrival.NONE,     Tone.CYAN,    false);

    /** Where he sits: in the card's lower-left corner, under a yes/no pointing up at the joint, or nowhere. */
    public enum Seat { CORNER, UNDER, NONE }

    /** How he comes in, by the size of the ask (spec, "How he arrives"). FLY runs POP until the sprites session lands it. */
    public enum Arrival { POP, HOP, FLY, NONE }

    /** Button colours (palette pairs) and the title colour. */
    public enum Tone { GO, DANGER, CAREFUL, CYAN }

    @Nullable public final String act;
    public final Seat seat;
    public final Arrival arrival;
    public final Tone tone;
    /** Whether a bare X is drawn, but only ever when there is no No or Cancel (a yes/no never has one). */
    public final boolean xWhenAlone;

    DialogKind(@Nullable String act, Seat seat, Arrival arrival, Tone tone, boolean xWhenAlone) {
        this.act = act;
        this.seat = seat;
        this.arrival = arrival;
        this.tone = tone;
        this.xWhenAlone = xWhenAlone;
    }

    public boolean hasJoybot() { return act != null && seat != Seat.NONE; }

    /**
     * The kind a builder gets when its caller has not named one: a danger builder is a delete; two buttons and no
     * third are a yes/no; three buttons a short fork; a typing box a name; otherwise the plain notice.
     */
    public static DialogKind guess(boolean danger, boolean positive, boolean negative, boolean neutral, boolean typing) {
        if (typing) return NAME;
        if (danger) return DELETE;
        if (positive && negative && neutral) return FORK;
        if (positive && negative) return YES_NO;
        return NOTICE;
    }
}
