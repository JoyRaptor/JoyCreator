package com.fadcam.ui.capture;

import com.fadcam.ui.capture.LensRule.Lens;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * How the recorder opens a lens, no Android (FR1-lens2). A lens with its own camera id (DIRECT) opens as always. A lens
 * the phone shows only as a physical sub-camera of a logical back camera (PHYSICAL_ONLY, API 28+) opens its logical
 * parent, and every session output is routed to the sub-camera (OutputConfiguration.setPhysicalCameraId). When the
 * camera refuses that stream the recorder falls back once to the logical camera and the lens is remembered as not
 * working on this phone, so the row dims it again. A take never fails because of a lens choice.
 * Saved beside the camera selection: the back camera id (the parent) and the physical id (null for a DIRECT lens).
 */
public final class LensOpen {

    /** Build.VERSION_CODES.P: the first release that routes outputs to a physical sub-camera. */
    public static final int FIRST_SDK = 28;

    private LensOpen() {}

    /** The back camera id to save for {@code l}: its logical parent when physical-only, else its own id. */
    public static String backIdFor(Lens l) {
        if (l == null) return null;
        return l.reach == LensRule.Reach.PHYSICAL_ONLY && l.parentId != null ? l.parentId : l.id;
    }

    /** The physical id to save beside it: the lens's own id when physical-only, else null (clears an old one). */
    public static String physicalIdFor(Lens l) {
        if (l == null) return null;
        return l.reach == LensRule.Reach.PHYSICAL_ONLY && l.parentId != null ? l.id : null;
    }

    /**
     * The physical sub-camera the recorder routes its outputs to, or null for the opened camera itself.
     * Only on API 28+, only for the back camera, only for a saved physical id that really sits under the camera being
     * opened ({@code underOpened}: its getPhysicalCameraIds), and never one remembered as failing on this phone.
     */
    public static String physicalToUse(int sdk, boolean backChosen, String savedPhysical,
                                       Collection<String> underOpened, Collection<String> failed) {
        if (sdk < FIRST_SDK || !backChosen || savedPhysical == null || savedPhysical.isEmpty()) return null;
        if (underOpened == null || !underOpened.contains(savedPhysical)) return null;
        if (failed != null && failed.contains(savedPhysical)) return null;
        return savedPhysical;
    }

    /**
     * After the camera refused a session: true when it was a physical stream, so the recorder tries once more on the
     * logical camera with no physical id. A logical session that fails keeps the recorder's old handling.
     */
    public static boolean retryOnLogical(String physicalTried) {
        return physicalTried != null;
    }

    /** The failing set with {@code physical} added (a new set; the old one is left as it was). */
    public static Set<String> remember(Collection<String> failed, String physical) {
        Set<String> out = failed != null ? new HashSet<>(failed) : new HashSet<>();
        if (physical != null) out.add(physical);
        return out;
    }

    /**
     * The back lens id to light: the saved physical lens when it is in the row under the saved back camera and can
     * still be switched to, else the saved back camera id (a fallback cleared it, or Video settings changed the lens).
     */
    public static String litBackId(List<Lens> row, String backId, String savedPhysical) {
        if (savedPhysical == null || row == null) return backId;
        for (Lens l : row) {
            if (savedPhysical.equals(l.id) && l.parentId != null && l.parentId.equals(backId) && LensRule.canSwitch(l)) {
                return savedPhysical;
            }
        }
        return backId;
    }
}
