package com.fadcam.ui.player.edit;

import com.arthenica.ffmpegkit.FFprobeKit;

/** Harness stand-in: the same facts from the PC's ffprobe. */
final class MediaProbe {
    static String input(android.content.Context c, android.net.Uri u) { return u.getPath(); }

    static MediaFacts read(String input, String name, long bytes) {
        double dur = 0, fps = 0;
        int w = 0, h = 0;
        boolean v = false, a = false;
        String codec = "";
        for (String l : ask(input, "format=duration").split("\n")) if (!l.trim().isEmpty()) dur = Double.parseDouble(l.trim());
        for (String l : ask(input, "stream=codec_type,codec_name,width,height,r_frame_rate").split("\n")) {
            String[] p = l.trim().split(",");
            if (l.contains("video")) {
                v = true;
                w = Integer.parseInt(p[2]);
                h = Integer.parseInt(p[3]);
                String[] r = p[4].split("/");
                fps = Double.parseDouble(r[0]) / Double.parseDouble(r[1]);
            } else if (l.contains("audio")) { a = true; codec = p[0]; }
        }
        if (dur <= 0) return null;
        return new MediaFacts(Math.round(dur * 1000), w, h, fps, v, a, 0, codec, new java.io.File(input).length(), name.substring(name.lastIndexOf('.') + 1));
    }

    private static String ask(String input, String what) {
        return FFprobeKit.executeWithArguments(new String[]{"-v", "error", "-show_entries", what, "-of", "csv=p=0", input}).getOutput();
    }
}
