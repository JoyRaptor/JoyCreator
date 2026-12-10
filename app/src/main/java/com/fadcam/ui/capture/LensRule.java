package com.fadcam.ui.capture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The lens row's pure rules, no Android: which kind each lens is (front, ultra-wide, wide, tele), the order the row
 * shows them in, the short multiplier, and which one is lit. Shared by Capture, the Remote and the screen-recorder
 * helper through {@link LensRow}; the camera reading lives in {@link LensList}.
 */
public final class LensRule {

    private LensRule() {}

    public static final int FACING_BACK = 0;
    public static final int FACING_FRONT = 1;

    /** What the icon draws. PLAIN is a lens we cannot place. */
    public enum Kind { ULTRA, WIDE, TELE, FRONT, PLAIN }

    /** Below this share of the main lens's field the lens is an ultra-wide; above TELE_FROM a tele. */
    static final float ULTRA_BELOW = 0.8f;
    static final float TELE_FROM = 1.4f;
    /**
     * With no main lens to compare against, a back lens at or under 4 mm is an ultra-wide: the same guess as
     * SharedPreferencesManager.isWideAngleCamera's note ("ultra-wide cameras typically have focal lengths <= 4mm").
     */
    static final float ULTRA_MAX_MM = 4f;
    /** A full-frame diagonal, for the 35 mm equivalent. */
    static final float FULL_FRAME_DIAG_MM = 43.27f;

    /** One lens as the camera reports it, and (after {@link #arrange}) what it is. */
    public static final class Lens {
        public final String id;
        public final int facing;
        /** Focal length in mm; 0 when the camera will not say. */
        public final float focalMm;
        /** Sensor diagonal in mm; 0 when the camera will not say. */
        public final float sensorDiagMm;
        public final Kind kind;
        /** The field next to the main back lens (0.5 = twice as wide, 3 = three times closer); 0 when unknown. */
        public final float times;

        public Lens(String id, int facing, float focalMm, float sensorDiagMm) {
            this(id, facing, focalMm, sensorDiagMm, Kind.PLAIN, 0f);
        }

        Lens(String id, int facing, float focalMm, float sensorDiagMm, Kind kind, float times) {
            this.id = id;
            this.facing = facing;
            this.focalMm = focalMm;
            this.sensorDiagMm = sensorDiagMm;
            this.kind = kind;
            this.times = times;
        }

        /** 35 mm equivalent focal length when the sensor is known, else the raw focal length; 0 when unknown. */
        public float equivalent() {
            if (focalMm <= 0f) return 0f;
            return sensorDiagMm > 0f ? focalMm * FULL_FRAME_DIAG_MM / sensorDiagMm : focalMm;
        }

        @Override
        public String toString() {
            return id + ":" + kind;
        }
    }

    /**
     * The row as shown: back lenses widest first (ultra, wide, tele), the front lens last. Only one front lens
     * (the recorder opens the first front camera), and a back lens with the same field as one already kept is a
     * duplicate id for the same glass and is dropped. {@code mainId} is the main back lens (Constants
     * DEFAULT_BACK_CAMERA_ID, "0"); when absent, the first back lens is main.
     */
    public static List<Lens> arrange(List<Lens> raw, String mainId) {
        List<Lens> back = new ArrayList<>();
        Lens front = null;
        Lens main = null;
        for (Lens l : raw) {
            if (l == null || l.id == null) continue;
            if (l.facing == FACING_FRONT) {
                if (front == null) front = l;
                continue;
            }
            if (l.facing != FACING_BACK) continue;
            if (l.id.equals(mainId)) main = l;
            back.add(l);
        }
        if (main == null && !back.isEmpty()) main = back.get(0);

        // Drop back duplicates, keeping the main lens over any twin.
        List<Lens> kept = new ArrayList<>();
        if (main != null) kept.add(main);
        for (Lens l : back) {
            if (l == main) continue;
            boolean twin = false;
            for (Lens k : kept) {
                if (sameField(k, l)) { twin = true; break; }
            }
            if (!twin) kept.add(l);
        }

        float mainEq = main != null ? main.equivalent() : 0f;
        boolean several = kept.size() > 1;
        List<Lens> out = new ArrayList<>();
        for (Lens l : kept) {
            float eq = l.equivalent();
            float times = mainEq > 0f && eq > 0f ? eq / mainEq : 0f;
            out.add(new Lens(l.id, l.facing, l.focalMm, l.sensorDiagMm, kindOf(l, l == main, several, times), times));
        }
        // Widest first; a lens we cannot place keeps its place after the ones we can.
        Collections.sort(out, (a, b) -> Integer.compare(rank(a), rank(b)) != 0
                ? Integer.compare(rank(a), rank(b))
                : Float.compare(a.equivalent(), b.equivalent()));
        if (front != null) out.add(new Lens(front.id, FACING_FRONT, front.focalMm, front.sensorDiagMm, Kind.FRONT, 0f));
        return out;
    }

    public static Kind kindOf(Lens l, boolean isMain, boolean several, float times) {
        if (l.facing == FACING_FRONT) return Kind.FRONT;
        if (isMain || !several) return Kind.WIDE;      // the main lens, or the only one, is the ordinary camera
        if (times > 0f) {
            if (times < ULTRA_BELOW) return Kind.ULTRA;
            if (times >= TELE_FROM) return Kind.TELE;
            return Kind.WIDE;
        }
        if (l.focalMm > 0f && l.focalMm <= ULTRA_MAX_MM) return Kind.ULTRA;
        return Kind.PLAIN;
    }

    private static int rank(Lens l) {
        switch (l.kind) {
            case ULTRA: return 0;
            case WIDE: return 1;
            case TELE: return 2;
            default: return 3;
        }
    }

    private static boolean sameField(Lens a, Lens b) {
        float ea = a.equivalent(), eb = b.equivalent();
        if (ea <= 0f || eb <= 0f) return false;
        return Math.abs(ea - eb) <= 0.03f * Math.max(ea, eb);
    }

    /** The lit lens's id: the front lens when the front is chosen, else the saved back lens, else the main one. */
    public static String activeId(List<Lens> row, boolean frontChosen, String backId) {
        if (row == null || row.isEmpty()) return null;
        String wide = null, anyBack = null;
        for (Lens l : row) {
            if (l.kind == Kind.FRONT) {
                if (frontChosen) return l.id;
                continue;
            }
            if (l.id.equals(backId) && !frontChosen) return l.id;
            if (wide == null && l.kind == Kind.WIDE) wide = l.id;
            if (anyBack == null) anyBack = l.id;
        }
        if (frontChosen) return null;
        return wide != null ? wide : anyBack;    // the saved lens is gone: the recorder falls back to main
    }

    /** Position of {@code id} in the row; -1 when it is not there. */
    public static int indexOf(List<Lens> row, String id) {
        if (row == null || id == null) return -1;
        for (int i = 0; i < row.size(); i++) if (id.equals(row.get(i).id)) return i;
        return -1;
    }

    /** The row is worth showing only when there is a choice. */
    public static boolean worthShowing(List<Lens> row) {
        return row != null && row.size() > 1;
    }

    /** "0.5×", "1×", "3×" from {@code times}; empty when unknown or the front lens. */
    public static String multiplier(Lens l) {
        if (l == null || l.kind == Kind.FRONT || l.times <= 0f) return "";
        float t = l.times;
        if (t < 1f) {
            float r = Math.round(t * 10f) / 10f;
            if (r <= 0f) r = 0.1f;
            return trim(r) + "×";
        }
        float r = t < 2f ? Math.round(t * 10f) / 10f : Math.round(t);
        return trim(r) + "×";
    }

    private static String trim(float v) {
        if (v == Math.rint(v)) return String.valueOf((int) v);
        return String.valueOf(v);
    }
}
