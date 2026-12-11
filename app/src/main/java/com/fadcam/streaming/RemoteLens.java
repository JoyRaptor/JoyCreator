package com.fadcam.streaming;

import java.util.List;
import java.util.Locale;

/**
 * One camera lens as the Remote page shows it: a small icon per lens, each marked front, wide, telephoto or
 * ultra-wide where known. Plain Java (the JSON); the lens facts and the rule for what is switchable come from the
 * shared Capture classes (LensList, LensRule, Lenses), read by {@link RemoteLensReader}.
 */
public final class RemoteLens {

    public static final String FRONT = "front", WIDE = "wide", TELE = "tele", ULTRA = "ultra", UNKNOWN = "unknown";

    public final String id;
    /** "front" or "back". */
    public final String facing;
    /** One of the kind constants. */
    public final String kind;
    /** True when the recorder can open this lens today (the shared rule {@code Lenses.canSwitch}). */
    public final boolean switchable;

    public RemoteLens(String id, String facing, String kind, boolean switchable) {
        this.id = id;
        this.facing = facing;
        this.kind = kind;
        this.switchable = switchable;
    }

    /** {"lenses":[{"id":"0","facing":"back","kind":"wide","switchable":true,"active":true},...]}; {@code activeId} is the lit lens. */
    public static String toJson(List<RemoteLens> lenses, String activeId) {
        StringBuilder s = new StringBuilder("{\"lenses\":[");
        for (int i = 0; i < lenses.size(); i++) {
            RemoteLens l = lenses.get(i);
            if (i > 0) s.append(',');
            s.append(String.format(Locale.US,
                    "{\"id\":\"%s\",\"facing\":\"%s\",\"kind\":\"%s\",\"switchable\":%b,\"active\":%b}",
                    esc(l.id), l.facing, l.kind, l.switchable, activeId != null && activeId.equals(l.id)));
        }
        return s.append("]}").toString();
    }

    private static String esc(String v) {
        return v == null ? "" : v.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
