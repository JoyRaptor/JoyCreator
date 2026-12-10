package com.fadcam.streaming;

import java.util.List;
import java.util.Locale;

/**
 * One camera lens as the Remote page shows it (owner 12-10, B1 extended): a small icon per lens, each marked
 * front, wide, telephoto or ultra-wide where known. Plain Java; the Android side reads the numbers.
 */
public final class RemoteLens {

    public static final String FRONT = "front", WIDE = "wide", TELE = "tele", ULTRA = "ultra", UNKNOWN = "unknown";

    public final String id;
    /** "front" or "back". */
    public final String facing;
    /** One of the kind constants. */
    public final String kind;
    /** True when the recorder can switch to this lens today (it can only choose front or back, the main lens). */
    public final boolean switchable;

    public RemoteLens(String id, String facing, String kind, boolean switchable) {
        this.id = id;
        this.facing = facing;
        this.kind = kind;
        this.switchable = switchable;
    }

    /**
     * The kind from the 35 mm equivalent focal length (focal length x 36 / sensor width, both in mm).
     * Front lenses are "front" whatever their length; a missing number is "unknown".
     */
    public static String kind(boolean front, float focalMm, float sensorWidthMm) {
        if (front) return FRONT;
        if (focalMm <= 0f || sensorWidthMm <= 0f) return UNKNOWN;
        float eq = focalMm * 36f / sensorWidthMm;
        if (eq < 21f) return ULTRA;
        if (eq >= 60f) return TELE;
        return WIDE;
    }

    /** {"lenses":[{"id":"0","facing":"back","kind":"wide","switchable":true,"active":true},...]}. */
    public static String toJson(List<RemoteLens> lenses, String activeFacing) {
        StringBuilder s = new StringBuilder("{\"lenses\":[");
        boolean markedActive = false;
        for (int i = 0; i < lenses.size(); i++) {
            RemoteLens l = lenses.get(i);
            boolean active = !markedActive && l.switchable && l.facing.equals(activeFacing);
            if (active) markedActive = true;
            if (i > 0) s.append(',');
            s.append(String.format(Locale.US,
                    "{\"id\":\"%s\",\"facing\":\"%s\",\"kind\":\"%s\",\"switchable\":%b,\"active\":%b}",
                    esc(l.id), l.facing, l.kind, l.switchable, active));
        }
        return s.append("]}").toString();
    }

    private static String esc(String v) {
        return v == null ? "" : v.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
