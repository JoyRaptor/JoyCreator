package com.fadcam.ui.library;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the Details sheet knows about one film, picture or sound, and how it is written. The film and sound half is read
 * from FFprobe's own answer (JSON); a value that was not in the file stays 0 or "", and the sheet then says so rather than
 * showing a guess. Pure, tested on the PC ({@code tools/jvm-harness/run-detailsfacts.sh}).
 */
public final class DetailsFacts {

    public long durationMs;
    /** As it shows, with the phone's rotation applied. */
    public int width, height;
    public double fps;
    /** Bits a second for the whole file. */
    public long bitrate;
    /** "H.264", "HEVC"… or "". */
    public String picture = "";
    /** "AAC"… or "". */
    public String sound = "";
    public int channels, sampleRate;
    public boolean hasPicture, hasSound;
    /** When it was filmed, from the file itself; 0 when it does not say. */
    public long filmedMs;
    /** The camera that took a photo; "" for the rest. */
    public String camera = "";
    public boolean hasPlace;
    public double lat, lon;

    /** Reads FFprobe's JSON; null when it is not an answer about a file at all. */
    public static DetailsFacts ofProbe(String json) {
        JsonObject root;
        try {
            root = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException e) {
            return null;
        }
        JsonObject format = object(root, "format");
        JsonArray streams = root.get("streams") instanceof JsonArray ? root.getAsJsonArray("streams") : new JsonArray();
        if (format == null && streams.size() == 0) return null;
        DetailsFacts f = new DetailsFacts();
        if (format != null) {
            f.durationMs = Math.max(0, Math.round(number(format, "duration") * 1000));
            f.bitrate = Math.max(0, (long) number(format, "bit_rate"));
            f.tags(object(format, "tags"));
        }
        for (JsonElement e : streams) {
            if (!e.isJsonObject()) continue;
            JsonObject s = e.getAsJsonObject();
            String type = text(s, "codec_type");
            if ("video".equals(type) && !f.hasPicture && !isCover(s)) {
                f.hasPicture = true;
                f.picture = codec(text(s, "codec_name"));
                f.width = (int) number(s, "width");
                f.height = (int) number(s, "height");
                if (Math.abs(rotation(s)) % 180 == 90) {
                    int t = f.width;
                    f.width = f.height;
                    f.height = t;
                }
                f.fps = rate(text(s, "avg_frame_rate"));
                if (f.fps <= 0) f.fps = rate(text(s, "r_frame_rate"));
                if (f.durationMs == 0) f.durationMs = Math.max(0, Math.round(number(s, "duration") * 1000));
            } else if ("audio".equals(type) && !f.hasSound) {
                f.hasSound = true;
                f.sound = codec(text(s, "codec_name"));
                f.channels = (int) number(s, "channels");
                f.sampleRate = (int) number(s, "sample_rate");
            }
            f.tags(object(s, "tags"));
        }
        return f;
    }

    /** The date and place written in the file, wherever it keeps them; the first one found counts. */
    private void tags(JsonObject tags) {
        if (tags == null) return;
        if (filmedMs == 0) filmedMs = when(text(tags, "creation_time"));
        if (hasPlace) return;
        for (String k : new String[] {"location", "com.apple.quicktime.location.ISO6709", "location-eng"}) {
            if (place(text(tags, k))) return;
        }
    }

    private static final Pattern ISO6709 = Pattern.compile("^([+-]\\d+(?:\\.\\d+)?)([+-]\\d+(?:\\.\\d+)?)");

    /** Takes a place written "+37.4419-122.1430/"; false (and nothing changed) when it is not one. */
    public boolean place(String iso) {
        Matcher m = ISO6709.matcher(iso == null ? "" : iso.trim());
        if (!m.find()) return false;
        return place(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)));
    }

    /** 0,0 is what cameras write when they did not know: it is no place. Nor is nought over nought, which reads as no number. */
    public boolean place(double la, double lo) {
        if (!(Math.abs(la) <= 90) || !(Math.abs(lo) <= 180) || (la == 0 && lo == 0)) return false;
        lat = la;
        lon = lo;
        hasPlace = true;
        return true;
    }

    /** "2026-12-23T14:02:11.000000Z" as a time; 0 for nothing or for the 1904 and 1970 some cameras write. */
    static long when(String iso) {
        if (iso == null || iso.length() < 19) return 0;
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        f.setLenient(false);   // month 13 is no date; read loosely it becomes a day nobody filmed on
        Date d = f.parse(iso.substring(0, 19).replace(' ', 'T'), new ParsePosition(0));
        return d == null || d.getTime() < 946684800000L ? 0 : d.getTime();
    }

    /** The same from Android's own reader, which writes it "20261223T140211.000Z". */
    static long whenShort(String s) {
        if (s == null || !s.matches("\\d{8}T\\d{6}.*")) return 0;
        return when(s.substring(0, 4) + "-" + s.substring(4, 6) + "-" + s.substring(6, 11) + ":" + s.substring(11, 13) + ":" + s.substring(13, 15));
    }

    /** A photo's own date, "2026:12:23 14:02:11" on the camera's clock (it names no time zone); 0 for nothing. */
    public static long whenPhoto(String exif, TimeZone zone) {
        if (exif == null) return 0;
        SimpleDateFormat f = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US);
        f.setTimeZone(zone);
        f.setLenient(false);   // "2019:00:00", a year alone, is no day; read loosely it is the 30th of November before
        Date d = f.parse(exif, new ParsePosition(0));
        return d != null && d.getTime() > 0 ? d.getTime() : 0;
    }

    // ── how it is written ───────────────────────────────────────────────────────────────

    /** The running time, "0:47"; under a second in tenths, "0:00.4", never "0:00"; "" when not known. */
    public String length() {
        if (durationMs <= 0) return "";
        return durationMs < 1000 ? "0:00." + Math.max(1, durationMs / 100) : LibraryClock.of(durationMs);
    }

    private static final long DAY = 86_400_000L;

    /**
     * Whether "… ago" is said under a date: within the year, where it says more than the date does. Under an older date it
     * would count months ("128mo ago"), and under a date still to come (a camera's clock set wrong) it would say "just now".
     */
    public static boolean saysAgo(long when, long now) { return now - when < 360 * DAY && when - now <= DAY; }

    /** One line of Copy all: "Picture: 1080 × 1920, H.264". The marks for nothing and for still reading are left out, and a line of nothing else with them. */
    public static String copied(String label, String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.isEmpty() || "–".equals(p) || "…".equals(p)) continue;
            b.append(b.length() == 0 ? "" : ", ").append(p);
        }
        return b.length() == 0 ? "" : label + ": " + b + "\n";
    }

    /** "1080p", "4K"; for a photo "12 MP". "" when the size is not known, or too small to be said this way (an icon). */
    public String sizeName(boolean photo) {
        if (width <= 0 || height <= 0) return "";
        if (photo) {
            double mp = width * (double) height / 1e6;
            String small = trim(mp, 2);
            return mp >= 1 ? Math.round(mp) + " MP" : "0".equals(small) ? "" : small + " MP";
        }
        int s = Math.min(width, height);
        return s >= 4320 ? "8K" : s >= 2160 ? "4K" : s + "p";
    }

    /** "1080 × 1920", or "". */
    public String pixels() { return width > 0 && height > 0 ? width + " × " + height : ""; }

    /** "30", "29.97", "" when not known. A phone's 29.99 is its 30. */
    public String speed() {
        if (fps <= 0 || fps > 1000) return "";
        String s = Math.abs(fps - Math.rint(fps)) < 0.025 ? String.valueOf(Math.round(fps)) : trim(fps, 2);
        return "0".equals(s) ? "" : s;   // one still under a long sound: a speed too small to write is not 0
    }

    /** "12.4 Mbps", "128 kbps", "" when not known. */
    public String rate() {
        if (bitrate <= 0) return "";
        long kbps = Math.max(1, Math.round(bitrate / 1000.0));
        return kbps >= 1000 ? trim(bitrate / 1e6, 1) + " Mbps" : kbps + " kbps";
    }

    /** "48 kHz", "44.1 kHz", "22.05 kHz", "". */
    public String pitch() { return sampleRate <= 0 ? "" : trim(sampleRate / 1000.0, 3) + " kHz"; }

    /** "40.712800, -74.006000", as maps take it. */
    public String coordinates() { return hasPlace ? String.format(Locale.US, "%.6f, %.6f", lat, lon) : ""; }

    /** "/storage/emulated/0/Joy Creator/Clips/x.mp4" as folders a person knows: "Phone › Joy Creator › Clips"; a file in the app's own
     * folder (Android/data/…/files/FadCam or Joy Creator) is in {@code own} storage, whatever that folder is called. */
    public static String folders(String path, String phone, String card, String own) {
        if (path == null || !path.startsWith("/storage/")) return "";
        boolean inPhone = path.startsWith("/storage/emulated/");
        int at = path.indexOf('/', (inPhone ? "/storage/emulated/" : "/storage/").length());
        if (at < 0) return "";
        String rest = path.substring(at + 1), home = inPhone ? phone : card;
        Matcher mine = OWN.matcher(rest);
        if (mine.find()) {
            rest = rest.substring(mine.end());
            home = own;
        }
        int name = rest.lastIndexOf('/');
        return name <= 0 ? home : home + " › " + rest.substring(0, name).replace("/", " › ");
    }

    /** The recordings folder of before, as it is still called on phones that have one; never shown. */
    private static final String OLD_FOLDER = "FadCam";
    private static final Pattern OWN = Pattern.compile("^Android/data/[^/]+/files/(?:(?:" + OLD_FOLDER + "|Joy Creator)/)?");

    /** The name people know for FFmpeg's or Android's own word ("h264", "mp4a-latm"). */
    static String codec(String c) {
        String s = c.toLowerCase(Locale.ROOT);
        switch (s) {
            case "h264": case "avc": return "H.264";
            case "hevc": case "h265": return "HEVC";
            case "mp4a-latm": return "AAC";
            case "mpeg": return "MP3";
            case "raw": return "PCM";
            case "x-vnd.on2.vp8": return "VP8";
            case "x-vnd.on2.vp9": return "VP9";
            case "av01": return "AV1";
            case "mpeg4": case "mp4v-es": return "MPEG-4";
            case "opus": return "Opus";
            case "vorbis": return "Vorbis";
            case "amr_nb": case "amr": return "AMR";
            case "amr_wb": case "amr-wb": return "AMR-WB";
            default: return s.startsWith("pcm_") ? "PCM" : s.toUpperCase(Locale.ROOT);
        }
    }

    /** An MP3's cover art is not a film. */
    private static boolean isCover(JsonObject s) {
        JsonObject d = object(s, "disposition");
        return d != null && number(d, "attached_pic") == 1;
    }

    private static int rotation(JsonObject s) {
        if (s.get("side_data_list") instanceof JsonArray) {
            for (JsonElement e : s.getAsJsonArray("side_data_list")) {
                if (e.isJsonObject() && e.getAsJsonObject().has("rotation")) {
                    return (int) Math.round(number(e.getAsJsonObject(), "rotation"));
                }
            }
        }
        JsonObject t = object(s, "tags");
        return t == null ? 0 : (int) number(t, "rotate");
    }

    private static double rate(String r) {
        int slash = r.indexOf('/');
        if (slash < 0) return parse(r);
        double d = parse(r.substring(slash + 1));
        return d == 0 ? 0 : parse(r.substring(0, slash)) / d;
    }

    private static String trim(double v, int places) {
        String s = String.format(Locale.US, "%." + places + "f", v);
        while (s.contains(".") && s.endsWith("0")) s = s.substring(0, s.length() - 1);
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    private static JsonObject object(JsonObject o, String k) {
        return o.get(k) instanceof JsonObject ? o.getAsJsonObject(k) : null;
    }

    private static String text(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    private static double number(JsonObject o, String k) { return parse(text(o, k)); }

    private static double parse(String s) {
        try {
            double d = Double.parseDouble(s.trim());
            return Double.isNaN(d) || Double.isInfinite(d) ? 0 : d;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
