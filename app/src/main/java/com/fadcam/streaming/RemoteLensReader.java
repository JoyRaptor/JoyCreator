package com.fadcam.streaming;

import android.content.Context;

import com.fadcam.ui.capture.LensList;
import com.fadcam.ui.capture.LensRule;
import com.fadcam.ui.capture.LensRule.Lens;
import com.fadcam.ui.capture.Lenses;

import java.util.ArrayList;
import java.util.List;

/** The phone's lenses for {@link RemoteLens}, read and ruled by the shared Capture classes (never a copy of them). */
public final class RemoteLensReader {

    private RemoteLensReader() {}

    /** The shared row, in its order. */
    public static List<Lens> row(Context c) {
        try {
            return LensList.read(c);
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public static List<RemoteLens> read(Context c, List<Lens> row) {
        List<RemoteLens> out = new ArrayList<>();
        for (Lens l : row) {
            out.add(new RemoteLens(l.id, l.facing == LensRule.FACING_FRONT ? "front" : "back", kindName(l.kind),
                    Lenses.canSwitch(l)));
        }
        return out;
    }

    /** The lit lens's camera id, or null. */
    public static String activeId(Context c, List<Lens> row) {
        Lens cur = Lenses.current(c, row);
        return cur == null ? null : cur.id;
    }

    static String kindName(LensRule.Kind k) {
        switch (k) {
            case FRONT: return RemoteLens.FRONT;
            case ULTRA: return RemoteLens.ULTRA;
            case TELE: return RemoteLens.TELE;
            case WIDE: return RemoteLens.WIDE;
            default: return RemoteLens.UNKNOWN;
        }
    }
}
