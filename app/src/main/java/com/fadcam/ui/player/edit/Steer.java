package com.fadcam.ui.player.edit;

/**
 * FFmpeg sendcmd lines ({@code <time> crop@fb0 x 12, crop@fb0 y 8;}) that reach their filter in every FFmpeg. The phone
 * carries FFmpeg 6.0, which files a filter written {@code crop@fb0} under {@code fb0} alone; older and newer ones use the
 * whole {@code crop@fb0}. A command to a name nobody has is ignored in silence, so without this the crop windows of
 * Steady it, Lock on my eyes, Follow my face and Blur faces, and the music's ducking, stood still on the phone while
 * they worked on a PC. Pure.
 */
public final class Steer {

    private Steer() {}

    /** Every line's commands, then the same ones again under the short names. */
    public static String both(String lines) {
        StringBuilder b = new StringBuilder(lines.length() * 2);
        for (String l : lines.split("\n")) {
            l = l.trim();
            int gap = l.indexOf(' ');
            if (gap < 0 || !l.endsWith(";")) { b.append(l).append('\n'); continue; }
            String said = l.substring(gap + 1, l.length() - 1);
            b.append(l, 0, l.length() - 1).append(", ").append(said.replaceAll("\\w+@", "")).append(";\n");
        }
        return b.toString();
    }
}
