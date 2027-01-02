package cc.joycreator.portal;

import androidx.annotation.NonNull;

/**
 * What the three places at the edge of the live screen can do, and where everything beside the picture goes. Plain arithmetic,
 * tested off the phone; {@link PortalSides} draws it.
 */
enum PortalZones {
    RIGHT("right", ""), MIDDLE("middle", ""), DOUBLE("double", ""),
    DESKTOP("desktop", "Win+D"), WINDOWS("windows", "Win+Tab"), START("start", "Win"),
    ESC("esc", "Esc"), ENTER("enter", "Enter"), UNDO("undo", "Ctrl+Z"), REDO("redo", "Ctrl+Y"),
    COPY("copy", "Ctrl+C"), PASTE("paste", "Ctrl+V"), SPACE("space", "Space"),
    CTRL("ctrl", "ctrl"), SHIFT("shift", "shift"), ALT("alt", "alt");

    /** What is kept. */
    final String id;
    /** What it sends; for a key that stays down its name. */
    final String send;

    PortalZones(String id, String send) {
        this.id = id;
        this.send = send;
    }

    /** It changes what the next click is. */
    boolean click() {
        return this == RIGHT || this == MIDDLE || this == DOUBLE;
    }

    /** It stays down until it is tapped again. */
    boolean held() {
        return this == CTRL || this == SHIFT || this == ALT;
    }

    @NonNull static PortalZones of(String id, int place) {
        for (PortalZones z : values()) if (z.id.equals(id)) return z;
        return place == 0 ? RIGHT : place == 1 ? DESKTOP : WINDOWS;
    }

    // ---------------------------------------------------------------- the room beside the picture, all in dp

    /** A column of signs; the least that two columns of keys need, and the most the keys take. */
    static final int COL = 52, TWO = 104, MOST = 236;

    /** A name on two lines, broken at the joint nearest its middle; as it is when short or without one. */
    static String twoLines(String name) {
        if (name.length() < 8) return name;
        int best = -1;
        for (int i = 1; i < name.length() - 1; i++) {
            if (" -_.".indexOf(name.charAt(i)) >= 0 && (best < 0 || Math.abs(2 * i - name.length()) < Math.abs(2 * best - name.length()))) best = i;
        }
        if (best < 0) return name;
        return name.substring(0, name.charAt(best) == ' ' ? best : best + 1) + "\n" + name.substring(best + 1);
    }

    /** What is free beside the whole picture, both sides together. */
    static double free(double wide, double tall, double picW, double picH) {
        if (picW <= 0 || picH <= 0) {               // not known yet: most are this shape
            picW = 16;
            picH = 9;
        }
        return Math.max(0, wide - picW * Math.min(wide / picW, tall / picH));
    }

    /** Both columns stand beside the picture and cover nothing of it. */
    static boolean fits(double free) {
        return free >= 2 * COL;
    }

    /** With the keys out there is still a column for the three places. */
    static boolean stays(double free) {
        return free - COL >= TWO;
    }

    static double keys(double free) {
        return Math.min(MOST, Math.max(TWO - 8, free - (stays(free) ? COL : 0)));
    }

    /** How far the picture leans out of the way, -1 to the left and 1 to the right. */
    static double lean(double free, boolean out, boolean lefty) {
        if (!out || free <= 0) return 0;
        double to = stays(free) ? 2 * COL / free - 1 : -1;
        return lefty ? -to : to;
    }
}
