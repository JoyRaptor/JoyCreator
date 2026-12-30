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

    /** {@link #filmedMs} is from Apple's creation date, which nothing found later replaces. */
    private boolean filmedByItsZone;

    /**
     * The date and place written in the file, wherever it keeps them; the first one found counts. But Apple's own creation
     * date ("2024-06-15T14:23:45+0200") counts before creation_time wherever the two stand: it is written on the clock of
     * the place with its zone, and a program that copies or exports the film leaves it alone, while creation_time (UTC) is
     * often set anew to the day of the copy.
     */
    private void tags(JsonObject tags) {
        if (tags == null) return;
        long apple = filmedByItsZone ? 0 : when(text(tags, "com.apple.quicktime.creationdate"));
        if (apple != 0) {
            filmedMs = apple;
            filmedByItsZone = true;
        }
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

    /**
     * A photo keeps each half of a place as three parts (degrees, minutes, seconds) of eight bytes: a number above the line
     * and one below. True when a part is written over nought, which is no number: the phone's readers hand such a part on
     * as nought, and the place would stand somewhere on the equator. Whichever end the file writes first, nought is four
     * nought bytes. False for null (no such note).
     */
    public static boolean overNought(byte[] parts) {
        if (parts == null) return false;
        for (int i = 4; i + 4 <= parts.length; i += 8) {
            if (parts[i] == 0 && parts[i + 1] == 0 && parts[i + 2] == 0 && parts[i + 3] == 0) return true;
        }
        return false;
    }

    /** What follows the seconds: "Z", "+0100", ".250+01:00", " -08". */
    private static final Pattern ZONE = Pattern.compile("(?:[.,]\\d+)?\\s*([+-])(\\d\\d):?([0-5]\\d)?");

    /** How far the clock a date was written by is ahead of UTC; 0 for "Z", and for a date that names no zone (films keep UTC). */
    private static long ahead(String afterSeconds) {
        Matcher m = ZONE.matcher(afterSeconds.trim());
        if (!m.matches()) return 0;
        int hours = Integer.parseInt(m.group(2)), minutes = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
        return hours > 14 ? 0 : (m.group(1).equals("-") ? -1 : 1) * (hours * 60 + minutes) * 60_000L;   // no place on earth is further
    }

    /** "2026-12-23T14:02:11.000000Z" or "2026-12-23T15:02:11+0100" as a time; 0 for nothing or for the 1904 and 1970 some cameras write. */
    static long when(String iso) {
        if (iso == null || iso.length() < 19) return 0;
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        f.setLenient(false);   // month 13 is no date; read loosely it becomes a day nobody filmed on
        Date d = f.parse(iso.substring(0, 19).replace(' ', 'T'), new ParsePosition(0));
        long at = d == null ? 0 : d.getTime() - ahead(iso.substring(19));
        return at < 946684800000L ? 0 : at;
    }

    /** The same from Android's own reader, which writes it "20261223T140211.000Z"; what follows the seconds goes along. */
    static long whenShort(String s) {
        if (s == null || !s.matches("\\d{8}T\\d{6}.*")) return 0;
        return when(s.substring(0, 4) + "-" + s.substring(4, 6) + "-" + s.substring(6, 11) + ":" + s.substring(11, 13) + ":" + s.substring(13));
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

    /** Whether "… ago" is said under a date; the Library's cards and the lobby follow the same rule. */
    public static boolean saysAgo(long when, long now) { return cc.joycreator.clock.Ago.says(when, now); }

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
