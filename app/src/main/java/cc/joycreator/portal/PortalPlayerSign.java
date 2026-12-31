package cc.joycreator.portal;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;

import androidx.core.graphics.PathParser;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The signs on the keys of a player: one set for YouTube, VLC, Spotify and all others, so that a deed has the same sign and the
 * same place wherever he is. What a key does stands in keybar-profiles.json as "act"; the shortcut stays each program's own.
 * Drawn on a square of 24: "solid" is filled with round corners, "line" is a stroke.
 */
final class PortalPlayerSign {
    /** The order of every player: what is done all the time first. A test keeps the file to it. */
    static final List<String> VIDEO = List.of("back", "play", "forward", "full", "captions", "mute", "quieter", "louder", "prev", "next",
            "slower", "faster", "skip", "theater", "mini", "frame", "shot", "search", "restart");
    static final List<String> MUSIC = List.of("prev", "play", "next", "back", "forward", "quieter", "louder", "mute", "like", "shuffle",
            "repeat", "search");

    private static final class Sign {
        private final String[] of;
        /** Under the sign, where the sign alone may not be known. */
        final String word;
        Path solid, line;

        Sign(String[] of) {
            this.of = of;
            word = of[3];
        }

        /** Read when it is first drawn. */
        void ready() {
            if (solid != null || line != null) return;
            if (!of[1].isEmpty()) solid = PathParser.createPathFromPathData(of[1]);
            if (!of[2].isEmpty()) line = PathParser.createPathFromPathData(of[2]);
        }
    }

    private static final String SPEAKER = "M3.6 9.8v4.4h3.200l4.400 3.700V6.100L6.800 9.800z", DIAL = "M4.600 17.200a8.600 8.600 0 1 1 14.800 0";
    /** act, solid, line, word */
    private static final String[][] DRAWN = {
            {"play", "M4.200 6.400v11.200l8.600-5.600z", "M16.700 6.200v11.600M20.700 6.200v11.600", ""},
            {"back", "", "M10.800 4.400H12a8.300 8.300 0 1 1-8.300 8.300M13.600 1.600l-3 2.800 3 2.800", ""},
            {"forward", "", "M13.200 4.400H12a8.300 8.300 0 1 0 8.300 8.300M10.400 1.600l3 2.800-3 2.800", ""},
            {"full", "", "M4 9V6a2 2 0 0 1 2-2h3M15 4h3a2 2 0 0 1 2 2v3M20 15v3a2 2 0 0 1-2 2h-3M9 20H6a2 2 0 0 1-2-2v-3", ""},
            {"captions", "", "M5.500 5h13A2.500 2.500 0 0 1 21 7.500v9a2.500 2.500 0 0 1-2.500 2.500h-13A2.500 2.500 0 0 1 3 16.500v-9A2.500 2.500 0 0 1 5.500 5z"
                    + "M10.600 10.300a2.300 2.300 0 1 0 0 3.400M17 10.300a2.300 2.300 0 1 0 0 3.400", ""},
            {"mute", SPEAKER, "M15.400 9.600l4.800 4.800M20.200 9.600l-4.800 4.800", ""},
            {"quieter", SPEAKER, "M15 12h5.800", ""},
            {"louder", SPEAKER, "M15 12h5.800M17.900 9.100v5.800", ""},
            {"prev", "M18.800 6.400v11.200L10.200 12z", "M5.600 6.200v11.600", ""},
            {"next", "M5.200 6.400v11.200l8.600-5.600z", "M18.400 6.200v11.600", ""},
            {"slower", "", DIAL + "M12 13.400L7.800 10.600", "Slower"},
            {"faster", "", DIAL + "M12 13.400l4.200-2.800", "Faster"},
            {"skip", "M4 7v10l6.800-5zM13 7v10l6.800-5z", "", "Intro"},
            {"theater", "", "M4.500 7.200h15A1.500 1.500 0 0 1 21 8.700v6.600a1.500 1.500 0 0 1-1.500 1.500h-15A1.500 1.500 0 0 1 3 15.300V8.700a1.500 1.500 0 0 1 1.500-1.500z", "Theater"},
            {"mini", "M13.200 12.800h4.600v3h-4.600z", "M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "Mini"},
            {"frame", "M10.400 6.800v10.400l8-5.200z", "M5.600 6.200v11.600", "Frame"},
            {"shot", "", "M4.800 8h2.700L9 5.600h6L16.500 8h2.700A1.800 1.800 0 0 1 21 9.800v7a1.800 1.800 0 0 1-1.800 1.800H4.800A1.800 1.800 0 0 1 3 16.800v-7A1.800 1.800 0 0 1 4.800 8z"
                    + "M12 9.900a3.200 3.200 0 1 0 0 6.400a3.200 3.200 0 1 0 0-6.400z", "Snapshot"},
            {"search", "", "M10.800 4.300a6.500 6.500 0 1 0 0 13a6.500 6.500 0 1 0 0-13zM15.600 15.600l4.600 4.600", ""},
            {"restart", "M10.400 9.900v5.600l4.400-2.800z", "M10.800 4.400H12a8.300 8.300 0 1 1-8.300 8.300M13.600 1.600l-3 2.800 3 2.800", "Restart"},
            {"like", "", "M12 19.400C6.400 15.500 3.500 12.400 3.500 9.100a4.300 4.300 0 0 1 8.500-1.300a4.300 4.300 0 0 1 8.500 1.300c0 3.300-2.900 6.400-8.500 10.300z", ""},
            {"shuffle", "", "M3.500 7h2.800c1.700 0 3 .8 3.900 2.200l3.600 5.600c.9 1.400 2.200 2.200 3.900 2.200H20M3.500 17h2.800c1.400 0 2.500-.5 3.300-1.400M14.400 8.400C15.200 7.500 16.300 7 17.700 7H20"
                    + "M17.600 4.400L20.200 7l-2.600 2.600M17.600 14.400l2.600 2.600-2.600 2.600", ""},
            {"repeat", "", "M5 11V9.500A2.500 2.500 0 0 1 7.500 7H19M16.500 4.400L19.100 7l-2.600 2.600M19 13v1.500a2.500 2.500 0 0 1-2.500 2.500H5M7.500 14.400L4.900 17l2.600 2.600", ""}};
    private static final Map<String, Sign> SIGNS = new HashMap<>();

    static {
        for (String[] d : DRAWN) SIGNS.put(d[0], new Sign(d));
    }

    private PortalPlayerSign() {
    }

    static boolean has(String act) {
        return SIGNS.containsKey(act);
    }

    /** What stands under it, or nothing where the sign says it all. */
    static String word(String act) {
        Sign s = SIGNS.get(act);
        return s == null ? "" : s.word;
    }

    /** `side`: how large the square of 24 comes out. `number`: how far it jumps, in the round arrow. */
    static void draw(Canvas c, Paint paint, String act, String number, float x, float y, float side, int colour) {
        Sign s = SIGNS.get(act);
        if (s == null) return;
        s.ready();
        int kept = c.save();
        c.translate(x - side / 2, y - side / 2);
        c.scale(side / 24, side / 24);
        paint.setColor(colour);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        if (s.solid != null) {
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeWidth(1.8f);
            c.drawPath(s.solid, paint);
        }
        if (s.line != null) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(act.equals("play") ? 2.7f : 1.9f);
            c.drawPath(s.line, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        if (!number.isEmpty() && (act.equals("back") || act.equals("forward"))) {
            Typeface was = paint.getTypeface();
            paint.setTypeface(Typeface.create(was, Typeface.BOLD));
            paint.setTextSize(number.length() > 1 ? 7.4f : 8.4f);
            c.drawText(number, 12, 12.7f - (paint.ascent() + paint.descent()) / 2, paint);
            paint.setTypeface(was);
        }
        c.restoreToCount(kept);
    }
}
