package com.fadcam.ui.faditor.sprite;

/**
 * P063: what SpriteLab does when it comes back on screen and the project file may have been changed
 * underneath it (a Joybot job that finished while the room was away, SP5 of the 11-10 work-loss audit).
 *
 * <p>Pure rule, no Android: the activity hands in the two project texts and whether it holds edits that are
 * not saved yet.</p>
 * <ul>
 *   <li>{@link #NOTHING}: same file, nothing to do (the usual resume), or a brand-new sheet, or an unreadable file.</li>
 *   <li>{@link #RELOAD}: the file moved on and nothing here is unsaved, so take the file.</li>
 *   <li>{@link #KEEP_MINE}: the file moved on but there are unsaved edits here. They win: reloading would throw
 *       them away. The next save keeps a copy of what it replaces (backups/replaced-*), so Joybot's version is
 *       not lost either.</li>
 * </ul>
 */
public final class SheetReloadDecision {
    public enum Verdict { NOTHING, RELOAD, KEEP_MINE }

    private SheetReloadDecision() {}

    public static Verdict decide(boolean newSheet, boolean unsavedEdits, String heldJson, String fileJson) {
        if (newSheet || fileJson == null || heldJson == null) return Verdict.NOTHING;
        if (fileJson.equals(heldJson)) return Verdict.NOTHING;
        return unsavedEdits ? Verdict.KEEP_MINE : Verdict.RELOAD;
    }
}
