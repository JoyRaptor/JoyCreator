package com.fadcam.joyfolder;

/** What takes room, in the parts the "Films and space" page shows, and how wide each is drawn. No Android in here. */
public final class SpaceParts {

    public enum Part { FILMS, PROJECTS, EXPORTS, DRAWINGS, PICTURES, PREVIEWS, OTHER, TRASH, FREE }

    /** How long can still be filmed, in the one unit people say it in. */
    public enum Unit { UNKNOWN, NONE, MINUTES, HOURS, DAYS }

    private final long[] bytes = new long[Part.values().length];

    public void add(Part p, long size) {
        if (size > 0) bytes[p.ordinal()] += size;
    }

    public long of(Part p) {
        return bytes[p.ordinal()];
    }

    public long[] all() {
        return bytes.clone();
    }

    /** Always in the list, even at nothing; the rest only when there is some. */
    public static boolean always(Part p) {
        return p == Part.FILMS || p == Part.FREE;
    }

    /** @param take its name is one a recorder of ours gives */
    public static Part partOf(String name, String origin, boolean take) {
        FileKind k = FileKind.of(name);
        if (k == FileKind.PROJECT) return Part.PROJECTS;
        if (k == FileKind.DRAWING) return Part.DRAWINGS;
        if ("export".equals(origin)) return Part.EXPORTS;
        if (take || "recording".equals(origin)) return Part.FILMS;
        if (k == FileKind.VIDEO || k == FileKind.AUDIO || k == FileKind.IMAGE) return Part.PICTURES;
        return Part.OTHER;
    }

    /**
     * How wide each part is in a bar {@code width} wide with {@code gap} between them: by size, but whatever is there at all is
     * at least {@code least} wide. A part of nothing gets no width and no gap.
     */
    public static float[] widths(long[] bytes, float width, float gap, float least) {
        float[] out = new float[bytes.length];
        int n = 0;
        for (long b : bytes) if (b > 0) n++;
        if (n == 0) return out;
        float room = Math.max(0f, width - gap * (n - 1));
        if (least * n >= room) {
            for (int i = 0; i < out.length; i++) if (bytes[i] > 0) out[i] = room / n;
            return out;
        }
        boolean[] small = new boolean[bytes.length];
        while (true) {                          // ends: every round but the last makes one more of them small
            double left = room, sum = 0;
            for (int i = 0; i < out.length; i++) {
                if (bytes[i] <= 0) continue;
                if (small[i]) left -= least;
                else sum += bytes[i];
            }
            boolean again = false;
            for (int i = 0; i < out.length; i++) {
                if (bytes[i] <= 0) continue;
                out[i] = small[i] ? least : (float) (left * bytes[i] / sum);
                if (out[i] < least) again = small[i] = true;
            }
            if (!again) return out;
        }
    }

    public static Unit unit(long seconds) {
        if (seconds < 0) return Unit.UNKNOWN;
        if (seconds < 60) return Unit.NONE;
        if (seconds < 3600) return Unit.MINUTES;
        return seconds < 2 * 86_400L ? Unit.HOURS : Unit.DAYS;
    }

    /** Rounded down: never more than there is room for. */
    public static int count(long seconds) {
        switch (unit(seconds)) {
            case MINUTES: return (int) (seconds / 60);
            case HOURS: return (int) (seconds / 3600);
            case DAYS: return (int) Math.min(9999, seconds / 86_400L);
            default: return 0;
        }
    }
}
