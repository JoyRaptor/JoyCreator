package cc.joycreator.joybrush.androidkit.gl

/**
 * Requirement 5 after a history move (undo, redo, a cancelled media stroke): does a tile's restored look still agree with
 * its payload? Pure (no GL), so the rule is tested on the JVM.
 *
 * A look restored together with its payload agrees. A look restored ALONE agrees when the look it replaces was the agreed
 * one: the funnel writes a look-only change only to a tile whose payload it did not change, and only after that tile's
 * load settled agreement (a disagreeing payload is dropped as the tile loads), so both ends of such a change agree with the
 * same payload. Before 2026-10-27 every look-only restore was taken for a write that bypassed the funnel: the shading ring
 * a stroke redraws around itself is look-only, so undoing an oil stroke dropped its neighbours' paint (the owner's Note 9:
 * tiles showing a different moment than their neighbours, and a drop step that cleared redo).
 *
 * A look-only change whose replaced end never agreed (a real bypass, e.g. pixels moved over the paint) still disagrees.
 */
internal object MediaAgreement {
    /**
     * [hasPayload]: the tile has a payload now. [payloadInChange]: this history move restored the payload too.
     * [replacedLook]: the look texture the move took off the tile. [agreedBefore]: the agreed look before the move (null: none).
     */
    fun agrees(hasPayload: Boolean, payloadInChange: Boolean, replacedLook: Int, agreedBefore: Int?): Boolean =
        hasPayload && (payloadInChange || agreedBefore == replacedLook)

    /**
     * A payload that history restored WITHOUT its tile's look, on a tile nothing vouches for (its agreement went when the look
     * itself was undone while the tile had no payload). It agrees: the funnel wrote it over the look that stands there now
     * (paint hunt, 2026-12-24: Proto Pencil and 2B, a drop step that ate a press of Undo and lost Redo). One exception:
     * [forward] false and [hadPayload] false is a dropped stale payload coming back, as stale as when it was dropped.
     */
    fun agreesAlone(hasPayload: Boolean, forward: Boolean, hadPayload: Boolean): Boolean = hasPayload && (forward || hadPayload)
}
