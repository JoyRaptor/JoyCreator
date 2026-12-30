package cc.joycreator.log;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What a debug log a person sends may hold, how long it gets, and finding words in it. See run-debuglog.sh. */
public class DebugLogTest {
    static int failed = 0, passed = 0;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (ok) passed++; else failed++;
    }

    /** None of the private words is left of the line. */
    static void out(String tag, String line, String... secrets) {
        String kept = Scrub.message(tag, line);
        for (String s : secrets) check("no \"" + s + "\" in: " + kept, !kept.contains(s));
    }

    static int times(String s, String word) {
        return s.split(java.util.regex.Pattern.quote(word), -1).length - 1;
    }

    static void kept(String tag, String line, String... words) {
        String kept = Scrub.message(tag, line);
        for (String w : words) check("\"" + w + "\" stays in: " + kept, kept.contains(w));
    }

    static final Pattern USES_PLACE = Pattern.compile("android\\.location\\b|\\bLocationManager\\b|\\bLocationListener\\b|\\bFusedLocation|\\bgetLat(?:itude|Long)\\b|\\bgetLongitude\\b"
            + "|\\bPlaceWatch\\b|\\bPlaceNews\\b|\\.place\\.(?:here|speed|course)\\b|\\b(?:latitude|longitude)\\b");
    static final Pattern CALL = Pattern.compile("(?<![\\w.])(?:android\\.util\\.|com\\.fadcam\\.)?F?Log\\.(?:d|i|w|e|v|wtf)\\(\\s*(\"[^\"]*\"|[\\w.]+)");
    static final Pattern QUOTES_AND_NOTES = Pattern.compile("(\"(?:[^\"\\\\\\n]++|\\\\.)*+\"|'(?:[^'\\\\\\n]|\\\\.)++')|//[^\\n]*+|/\\*(?:[^*]++|\\*(?!/))*+\\*/");

    /**
     * Classes that touch the place and log so much else that their numbers must stay. Their calls that fill in something named after
     * a place are counted here, and were read: a new one is to be read too, and made safe in Scrub, before the count is changed.
     */
    static final Map<String, Integer> READ = new TreeMap<>();
    static {
        READ.put("RecordingService", 3);            // they only say true or false
        // PiecedFilm, CameraTake, OneCameraTake (FR1-engine): they pass the place on into the film and say nothing of it; PiecedFilm names the kind
        // of a thing the film could not hold, never the thing. DEBUG_ASPECT and DEBUG_COMPARISON left with the lines that used them.
        for (String t : new String[]{"GLRecordingPipeline", "PiecedFilm", "CameraTake", "OneCameraTake", "DEBUG_RECORDING", "FAD-ENCODER", "MEDIACODEC_VERIFY",
                "FragmentedMp4MuxerWrap", "HomeFragment", "TorchDebug", "LibraryDetails", "WatermarkSettings"}) READ.put(t, 0);
    }

    /** Every class of the app that uses the phone's place and writes to the log is on Scrub's list, or read. */
    static void everyPlaceIsKnown() throws Exception {
        Set<String> list = Scrub.places();
        List<String> found = new ArrayList<>();
        for (String root : new String[]{"app/src/main/java", "studiokit/src/main/java"}) {
            List<Path> files;
            try (Stream<Path> s = Files.walk(Paths.get(root))) {
                files = s.filter(p -> p.toString().matches(".*\\.(java|kt)")).sorted().collect(Collectors.toList());
            }
            for (Path p : files) {
                String code = QUOTES_AND_NOTES.matcher(new String(Files.readAllBytes(p), "UTF-8")).replaceAll("$1");
                if (!USES_PLACE.matcher(code.replaceAll("\"(?:[^\"\\\\\\n]++|\\\\.)*+\"", "\"\"")).find()) continue;
                Map<String, Integer> filled = new TreeMap<>();
                for (Matcher m = CALL.matcher(code); m.find(); ) {
                    String tag = m.group(1);
                    if (tag.startsWith("\"")) tag = tag.substring(1, tag.length() - 1);
                    else {
                        Matcher c = Pattern.compile("\\bString\\s+" + Pattern.quote(tag) + "\\s*=\\s*\"([^\"]*)\"").matcher(code);
                        tag = c.find() ? c.group(1) : "?" + tag;
                    }
                    int depth = 1, end = m.end();
                    for (boolean in = false; end < code.length() && depth > 0; end++) {
                        char ch = code.charAt(end);
                        if (in && ch == '\\') end++;
                        else if (ch == '"') in = !in;
                        else if (!in) depth += ch == '(' ? 1 : ch == ')' ? -1 : 0;
                    }
                    String said = code.substring(m.end(), end).replaceAll("\"(?:[^\"\\\\\\n]++|\\\\.)*+\"", "\"\"");
                    boolean place = Pattern.compile("(?i)lat(?:itude|long)?\\b|lon(?:g|gitude)?\\b|lng\\b|location|address|\\bplace|\\bhere\\b|speed\\(|course|geo").matcher(said).find();
                    filled.merge(tag, place ? 1 : 0, Integer::sum);
                    if (place && !list.contains(tag)) System.out.println("  " + p.getFileName() + " fills in" + said.replaceAll("\\s+", " "));
                }
                for (Map.Entry<String, Integer> e : filled.entrySet()) {
                    found.add(e.getKey());
                    check(p.getFileName() + " knows the place and logs as " + e.getKey() + ": on the list, or read (" + e.getValue() + " calls fill in a place)",
                            list.contains(e.getKey()) || e.getValue().equals(READ.get(e.getKey())));
                }
            }
        }
        check("the look through the code finds the ones we know: " + found, found.containsAll(Arrays.asList("PlaceNews", "PlaceWatch", "RecordingService")));
        check("nothing is excused that is not there", found.containsAll(READ.keySet()));
    }
    public static void main(String[] a) throws Exception {
        check("before the lines are read, none is kept", !Scrub.message("Main", "Camera opened by Rosa").matches(".*[A-Za-z].*"));
        List<String> list = Files.readAllLines(Paths.get("app/src/main/assets/log/lines.txt"));
        Scrub.lines(list);
        check("the app's own lines are read", list.size() > 3000 && list.size() > 10000);

        // addresses and keys
        out("AiRequest", "asking https://api.example.com/v1/chat?key=abc123SECRETxyz now", "example", "abc123SECRETxyz");
        out("Net", "get http://user:pw@host/x", "user", "pw@");
        out("Net", "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.e30.abc", "eyJ", "abc");
        out("Net", "token=abcdef123456 password: hunter2 api_key = 'zzz999'", "abcdef", "hunter2", "zzz999");
        out("Net", "refused sk-ant-REDACTED", "ant-REDACTED");
        out("Bridge", "asked by 192.168.1.23:8080 and fe80:0:0:0:1c2d", "192.168", "1c2d");
        out("Mail", "sent to rosa.vermeer@example.org", "rosa", "example.org");

        // files, folders and names
        out("SomeTag", "could not open /storage/emulated/0/Rosa (old)/our trip.mp4: open failed: EACCES (Permission denied)", "Rosa", "old", "trip");
        kept("DocEdit", "could not read /storage/emulated/0/Rosa (old)/our trip.mp4: open failed: EACCES (Permission denied)", "could not read", "EACCES");
        out("DocEdit", "could not read /storage/emulated/0/Rosa (old)/our trip.mp4: open failed: EACCES (Permission denied)", "Rosa", "old", "trip");
        out("SomeTag", "failed for content://com.android.externalstorage.documents/tree/primary%3ARosa", "Rosa", "primary");
        out("SomeTag", "reading Our last film.mp4 took 12 ms", "last film");
        kept("FrameTimes", "could not read the frames of Our last film.mp4: 12", "could not read the frames of", "12");
        out("FrameTimes", "could not read the frames of Our last film.mp4: 12", "last film");
        out("SomeTag", "File name: 'Rosa's film' opened", "Rosa", "film");
        out("AnnotationService", "LOADING PROJECT: our last film ==========", "last film");
        out("TrashManagerClassic", "permanentlyDeleteItems: Item our last film not found in current metadata list", "last film");
        out("RecordsAdapter", "onBindViewHolder Pos 3: Name=our last film", "last film");
        out("NewTag", "opened Verjaardag Oma", "Verjaardag", "Oma");

        // a person's words
        out("TextObject", "  Text: \"dear diary, this is the camera\"", "camera", "dear");
        out("Prompter", "good evening to all of the camera people", "evening", "camera");
        out("QRScanner", "Detected: WIFI:S:home;P:secret;; (QR_CODE)", "home", "secret");
        out("RecordingService", "Watermark text generated: [the last day | 12/Dec/2026]", "last", "Dec");
        out("StudioMirror", "our camera film follows the folder", "camera", "film");
        out("FaditorEditor", "Opened read-only (newer schema v9): our camera film", "camera", "film");
        out("RecordingService", "METADATA_CHECK: Found location data in video: +52.3702+004.8952/", "52.3", "4.89");
        out("Any", "at +52.3702-004.8952/", "52.3", "4.89");
        out("Any", "note body = hello there my camera", "hello", "camera");
        out("Any", "parse failed {\"title\":\"our film\",\"n\":3}", "film", "title");

        // where the phone is
        for (String t : new String[]{"GeotagHelper", "RecordingService"}) {
            out(t, "Using location for SAF recording: 52.370216, 4.895168", "52.3", "4.89");
            out(t, "gps now at 52.370216, 4.895168", "52.3", "4.89");
            out(t, "moved to lat=52.37 lon=4.9", "52", "4.9");
        }
        out("GeotagHelper", "gps location update: 52.4, 4.9 (accuracy 12.5m)", "52", "4.9", "12.5");
        out("LocationHelper", "Providing location: ~52,37, ~4,90", "52", "90");
        out("LocationGeocoder", "Geocoded: Camera Street 12, Amsterdam", "Street", "Amsterdam", "12");
        // one number alone says enough, however it is written
        for (String n : new String[]{"52.3702", "52,3702", "-4.9", "4,9", "+004.8952", "52", "\u0665\u0662\u066b\u0663\u0667", "52.370216 (12.5 m)", "4.0E-4"}) {
            String[] figures = n.replaceAll("[^\\p{Nd}]+", " ").trim().split(" ");
            out("PlaceWatch", "no place from gps: " + n, figures);
            out("PlaceNews", "no answer: " + n, figures);
            out("PlaceNews", "a line nobody knows yet " + n, figures);
        }
        kept("PlaceWatch", "no place from gps: closed", "no place from");
        // in classes that log much else, these held the place until 25 December 2026, and old logs still have them; Greenwich and round numbers are no pair of long decimals
        for (String n : new String[]{"51.47783, -4.0E-4", "52.0, 4.9", "-4.0E-4, 51.47783", "52.370216, 4.895168"}) {
            String[] figures = n.replaceAll("[^0-9]+", " ").trim().split(" ");
            out("RecordingService", "Using location for SAF recording: " + n, figures);
            out("RecordingService", "Using location for internal recording: " + n, figures);
            out("FragmentedMp4MuxerWrap", "Location metadata set: " + n, figures);
        }
        out("RecordingService", "METADATA_CHECK: Found location data in video: +52.3+004.9/", "52", "4.9");
        kept("RecordingService", "Using location for SAF recording: 52.370216, 4.895168", "Using location for SAF recording:");
        for (String l : new String[]{"Using location for SAF recording", "Using location for internal recording", "METADATA_CHECK: Found location data in video"}) kept("RecordingService", l, l);
        kept("FragmentedMp4MuxerWrap", "Location metadata set", "Location metadata set");
        everyPlaceIsKnown();

        // what must stay, or the log is of no use
        kept("ScreenRecordingService", "Video config: 1080x1920 @30fps, bitrate=8000000 (high), orientation=1, audio=true (source=2)", "Video config: 1080x1920 @30fps, bitrate=8000000", "orientation=1, audio=true");
        kept("FragmentNav", "prewarmFragmentIfMissing: Failed for position 3", "prewarmFragmentIfMissing: Failed for position 3");
        kept("HomeFragment", "Service state callback deduplicated (same state=PAUSED, skipping UI reset)", "(same state=PAUSED, skipping UI reset)");
        kept("FragmentNav", "prewarmFragmentIfMissing: Failed for position 1    222 ms", "position 1    222 ms");
        out("FragmentNav", "prewarmFragmentIfMissing: Failed for position px", "px");
        kept("NoSuchTag", "nobody wrote this line=true, fps=30, now RECORDING_PAUSED", "true", "30");
        out("NoSuchTag", "nobody wrote this line=true, fps=30, now FINAL_CUT", "nobody", "wrote", "FINAL_CUT");

        // a name put in every part of every line: none may show, whatever words it is made of
        List<String> tried = new ArrayList<>();
        String tag = "*";
        for (String l : list) {
            if (l.startsWith("T\t")) tag = l.substring(2).equals("!") ? "*" : l.substring(2);
            else if (l.startsWith("P\t") && l.matches(".*[\1\3].*")) tried.add(tag + "\t" + l.substring(2).replace("\\n", "\n").replace("\\\\", "\\"));
        }
        for (String name : new String[]{"Grandma Rosa", "our last film", "FINAL_CUT", "OUR FILM", "Export", "CAMERA", "\u0411\u0430\u0431\u0443\u0448\u043a\u0430", "\u304a\u3070\u3042\u3061\u3083\u3093"}) {
            int shown = 0;
            for (String l : tried) {
                int at = l.indexOf('\t');
                String said = l.substring(at + 1).replace('\2', '7').replace("\1", name).replace("\3", "/storage/emulated/0/" + name + "/" + name + ".mp4");
                String none = l.substring(at + 1).replace('\2', '7').replace("\1", "").replace("\3", "");
                if (times(Scrub.message(l.substring(0, at), said), name) > times(none, name) && shown++ < 3) System.out.println("  " + said + " -> " + Scrub.message(l.substring(0, at), said));
            }
            check("\"" + name + "\" shows in none of " + tried.size() + " lines: " + shown, shown == 0 && tried.size() > 3000);
        }

        // faults
        String trace = Scrub.trace("java.io.FileNotFoundException: /storage/emulated/0/Rosa/a.mp4: open failed: ENOENT (No such file or directory)\n"
                + "\tat com.fadcam.Log.<init>(Log.java:12)\n\tat java.lang.Thread.run(Thread.java:919)\n"
                + "Caused by: org.json.JSONException: Unterminated string at character 9 of {\"note\":\n\"dear camera\"}\n\t... 12 more");
        check("no name in a trace", !trace.contains("Rosa"));
        check("no words of a read file in a trace", !trace.contains("dear") && !trace.contains("note"));
        check("the code and the kind stay", trace.contains("\tat com.fadcam.Log.<init>(Log.java:12)") && trace.contains("FileNotFoundException")
                && trace.contains("Caused by: org.json.JSONException") && trace.contains("... 12 more"));
        check("the reason stays", trace.contains("ENOENT"));

        // the line in the file
        String line = LogLine.of(LogLine.Kind.ERROR, 0, "T", "List<String>\n\tat x.<init>(A.java:1)");
        check("one row for each line", LogLine.count(line) == 2);
        check("signs are shown, not read as HTML", line.contains("List&lt;String&gt;") && line.contains("x.&lt;init&gt;"));
        check("the space at the start is kept", line.contains(">&#160;&#160;&#160;&#160;at x"));
        check("a colour a browser knows", line.contains("color=\"#e74c3c\""));

        // how long
        StringBuilder many = new StringBuilder(LogLine.CLEAN + "\n");
        for (int i = 0; i < 6000; i++) many.append("row ").append(i).append(LogLine.END);
        String last = LogLine.last(many.toString(), 5000, 1 << 30);
        check("the newest 5000 rows are kept", LogLine.count(last) == 5000 && last.startsWith("row 1000<") && last.endsWith("row 5999" + LogLine.END));
        check("and no more letters than allowed", LogLine.last(many.toString(), 5000, 1000).length() <= 1000);
        check("a short log stays whole", LogLine.last("a" + LogLine.END + "b" + LogLine.END, 5000, 1000).equals("a" + LogLine.END + "b" + LogLine.END));

        // a log an older version wrote
        String old = "<font color=\"34495e\">2026-01-02 03:04:05 INFO: [GeotagHelper]gps location update: 52.4, 4.9</font><br>"
                + "<font color=\"e74c3c\">2026-01-02 03:04:06 ERROR: [Net]failed for https://x.example/?token=abc\\njava.io.IOException: closed\n\tat a.b.C.d(E.java:1)\n</font><br>";
        String clean = OldLog.cleaned(old, 5000);
        check("an old log is cleaned: " + clean, !clean.contains("52.4") && !clean.contains("example") && !clean.contains("abc"));
        check("and stays a log", clean.contains("2026-01-02 03:04:05") && clean.contains("at a.b.C.d(E.java:1)"));

        // rows and finding
        List<String> rows = LogRows.split(LogLine.CLEAN + "\n" + "<font color=\"34495e\">a</font><br>b<br/>\nc<br>\n", 2);
        check("the last rows, without the mark: " + rows, rows.equals(Arrays.asList("b", "c")));
        check("old colours get their sign", LogRows.split("<font color=\"34495e\">a</font><br>", 9).get(0).contains("\"#34495e\""));
        check("every place, big or small", LogRows.find("Camera camera CAMERA", "camera").equals(Arrays.asList(0, 7, 14)));
        check("places fit where a small letter is longer", LogRows.find("\u0130\u0130 end)", ")").equals(Arrays.asList(6)));
        check("nothing looked for, nothing found", LogRows.find("abc", "").isEmpty());
        check("rows are counted", LogRows.find(Arrays.asList("x", "ax", "b"), "x").get(1).row == 1);

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}