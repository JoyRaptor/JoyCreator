import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * About names FFmpeg, x264 and the other libraries inside the ffmpeg kit the app ships. Every one named has its licence text in
 * assets/licenses/ffmpeg-kit.txt, letter for letter the kit's own; none is named that the kit's code does not show; and nothing
 * is said about where the source is, for that is not settled. See run-aboutlibraries.sh.
 */
public class AboutLibrariesTest {
    static int passed = 0, failed = 0;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (ok) passed++; else failed++;
    }

    /** What shows that a library is in the kit's code, and where. Ogg shows itself only through the two that cannot work without it. */
    static final Map<String, String[]> PROOF = new LinkedHashMap<>();
    static {
        PROOF.put("FFmpeg", new String[]{"libavcodec.so", "FFmpeg version n6.0"});
        PROOF.put("FFmpegKit", new String[]{"libffmpegkit.so", "ffmpeg-kit"});
        PROOF.put("x264", new String[]{"libavcodec.so", "x264 - core"});
        PROOF.put("LAME", new String[]{"libavcodec.so", "bug in LAME encoding library"});
        PROOF.put("Opus", new String[]{"libavcodec.so", "src/opus_encoder.c"});
        PROOF.put("Vorbis", new String[]{"libavcodec.so", "Xiph.Org libVorbis I"});
        PROOF.put("Theora", new String[]{"libavcodec.so", "Xiph.Org libtheora 1.1"});
        PROOF.put("Ogg", new String[]{"libavcodec.so", "Xiph.Org libVorbis I"});
        PROOF.put("libvpx", new String[]{"libavcodec.so", "WebM Project VP9 Encoder"});
        PROOF.put("libwebp", new String[]{"libavcodec.so", "libwebp encoder"});
        PROOF.put("libpng", new String[]{"libavfilter.so", "libpng does not support gamma"});
        PROOF.put("FreeType", new String[]{"libavfilter.so", "truetype-engine"});
        PROOF.put("zimg", new String[]{"libavfilter.so", "zimg/colorspace/colorspace.cpp"});
        PROOF.put("soxr", new String[]{"libswresample.so", "soxr_create"});
        PROOF.put("OpenSSL", new String[]{"libavformat.so", "OpenSSL Default Provider"});
        PROOF.put("libiconv", new String[]{"libavformat.so", "UCS-2-INTERNAL"});
        PROOF.put("libc++", new String[]{"libc++_shared.so", "NSt6__ndk1"});
        PROOF.put("cpu_features", new String[]{"libffmpegkit_abidetect.so", "GetAarch64FeaturesEnumValue"});
    }

    /** The one without its text: the WTFPL asks for nothing when a program is passed on, its words are rude, and children may open About. */
    static final String NO_TEXT = "zimg";

    public static void main(String[] a) throws Exception {
        Map<String, byte[]> kit = new TreeMap<>();
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(Paths.get("app/libs/ffmpeg-kit-full-6.0-2.LTS.aar")))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                String n = e.getName();
                if (!e.isDirectory() && (n.startsWith("res/raw/") || n.startsWith("jni/arm64-v8a/"))) kit.put(n.substring(n.lastIndexOf('/') + 1), all(in));
            }
        }

        String strings = read("app/src/main/res/values/strings_about.xml"), said = string(strings, "aboutjoy_ffmpeg");
        List<String> named = names(said);
        System.out.println("named in About: " + named);
        check("About names FFmpeg and x264", named.contains("FFmpeg") && named.contains("x264"));
        check("and says under what the kit is: " + said, said.contains("GNU General Public License, version 3 or later"));

        Path file = Paths.get("app/src/main/assets/licenses/ffmpeg-kit.txt");
        String notice = Files.exists(file) ? read(file.toString()) : "";
        Map<String, String> texts = sections(notice);
        for (String lib : PROOF.keySet()) check("About names " + lib + ", which is in the kit", named.contains(lib));
        for (String lib : named) {
            String text = texts.get(lib);
            if (lib.equals(NO_TEXT)) {
                check(lib + " has its licence's name and its project's address, no text", text != null
                        && text.trim().equals("zimg is under the WTFPL, version 2. Its project: https://github.com/sekrit-twc/zimg"));
                String own = new String(kit.get("license_zimg.txt"), StandardCharsets.UTF_8);
                check("the kit's file for it holds no other notice", own.split("Copyright", -1).length == 2 && own.contains("Sam Hocevar") && own.length() < 500);
            } else if (lib.equals("libc++")) {               // the kit has no text for it: the NDK's, the Apache part by pointing to it
                check("libc++ has LLVM's exception and points to the Apache text", text != null && text.contains("above, under OpenSSL")
                        && text.contains("LLVM Exceptions to the Apache 2.0 License") && text.contains("Sections 4(a), 4(b) and 4(d)")
                        && text.contains("The libc++ library is dual licensed"));
                check("which is there, whole", texts.get("OpenSSL").contains("TERMS AND CONDITIONS FOR USE") && texts.get("OpenSSL").contains("END OF TERMS AND CONDITIONS"));
            } else {
                check(lib + " has a licence text", text != null && text.trim().length() > 200);
            }
            String[] proof = PROOF.get(lib);
            check(lib + " shows in the kit's code", proof != null && new String(kit.get(proof[0]), StandardCharsets.ISO_8859_1).contains(proof[1]));
            if (!lib.equals(NO_TEXT) && !lib.equals("libc++")) check(lib + "'s text is one of the kit's own", text != null && kit.entrySet().stream().anyMatch(e -> e.getKey().startsWith("license")
                    && even(new String(e.getValue(), StandardCharsets.UTF_8)).equals(even(text))));
        }
        for (String lib : texts.keySet()) check("the text of " + lib + " belongs to one that is named", named.contains(lib));
        for (String other : new String[]{"libjpeg", "TIFF", "GIFLIB", "x265", "libass", "OpenH264"}) check(other + " is not named", !said.contains(other));

        String ours = notice.contains("\n====") ? notice.substring(0, notice.indexOf("\n====", notice.indexOf("\n====") + 5)) : notice;
        for (String s : new String[]{said, ours, string(strings, "aboutjoy_ffmpeg_hint")}) {
            check("nothing about where the source is", !s.matches("(?is).*(arthenica|github|wiki|source code|https?:).*"));
        }

        String credits = read("app/src/main/java/com/fadcam/ui/about/AboutCredits.java");
        check("About shows the words and the notice", credits.contains("R.string.aboutjoy_ffmpeg)") && credits.contains("\"licenses/ffmpeg-kit.txt\"")
                && credits.contains("showNotice(c, FFMPEG_NOTICE, R.string.aboutjoy_ffmpeg_read"));

        // a tap opens the pop-up at once: nothing is read, cut or measured before it stands, and no notice goes another way
        int from = credits.indexOf("private static void showNotice("), to = credits.indexOf("\n    }\n", from);
        String show = credits.substring(from, to);
        String box = read("app/src/main/java/com/fadcam/ui/about/LongNotice.java");
        check("the tap reads nothing itself", !show.contains("getAssets") && !show.contains("readLine") && show.contains(".show()"));
        check("every notice goes the same way, the older ones too", !show.contains("ScrollView") && !show.contains("LONG)") && show.contains("new LongNotice("));
        check("it is read and measured on a thread of its own", box.contains("new Thread(") && box.contains("PrecomputedTextCompat.create("));
        check("and put in a little at a time", box.contains("notifyItemRangeInserted("));
        check("not any more once the pop-up is closed", box.contains("onDetachedFromWindow"));

        java.lang.reflect.Method cut = Class.forName("com.fadcam.ui.about.NoticeText").getDeclaredMethod("pieces", String.class);
        java.lang.reflect.Method load = Class.forName("com.fadcam.ui.about.NoticeText").getDeclaredMethod("read", InputStream.class);
        cut.setAccessible(true);
        load.setAccessible(true);
        for (String n : new String[]{"ffmpeg-kit", "mediapipe-models", "deepfilternet3", "localvqe"}) {
            Path at = Paths.get("app/src/main/assets/licenses/" + n + ".txt");
            String text = (String) load.invoke(null, Files.newInputStream(at));
            @SuppressWarnings("unchecked") List<String> pieces = (List<String>) cut.invoke(null, text);
            int longest = pieces.stream().mapToInt(String::length).max().getAsInt();
            check(n + ": " + pieces.size() + " pieces, the longest " + longest + " letters, are the whole text", text.equals(read(at.toString()))
                    && (String.join("\n", pieces) + "\n").equals(text.endsWith("\n") ? text : text + "\n") && longest < 6000);
        }
        check("no text, no pieces", ((List<?>) cut.invoke(null, "")).isEmpty());

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** The libraries in the sentence: what stands in it as a name of its own. */
    static List<String> names(String said) {
        List<String> out = new ArrayList<>();
        for (Matcher m = Pattern.compile("[A-Za-z][A-Za-z0-9_]*\\+*").matcher(said); m.find(); ) {
            String w = m.group();
            boolean name = PROOF.containsKey(w) || w.startsWith("lib") || w.matches("x26\\d|[a-z]+_[a-z]+") || w.matches("(?!GNU|LLVM)[A-Z]{3,}|[A-Z]+[a-z]+[A-Z]\\w*");
            if (name && !out.contains(w)) out.add(w);
        }
        return out;
    }

    /** "==== / names, licence / ====" and then the text, up to the next. A text may belong to more than one. */
    static Map<String, String> sections(String notice) {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher m = Pattern.compile("(?m)^={20,}\\n(.+?): (.+)\\n={20,}\\n").matcher(notice);
        List<int[]> at = new ArrayList<>();
        List<String> who = new ArrayList<>();
        while (m.find()) {
            at.add(new int[]{m.start(), m.end()});
            who.add(m.group(1));
        }
        for (int i = 0; i < at.size(); i++) {
            String text = notice.substring(at.get(i)[1], i + 1 < at.size() ? at.get(i + 1)[0] : notice.length());
            for (String n : who.get(i).split(", | and ")) out.put(n.replace(" 6.0", "").replace("LLVM ", ""), text);
        }
        return out;
    }

    static String even(String s) { return s.replace("\r", "").replace("\f", "").replaceAll("[ \t]+\n", "\n").trim(); }

    static String string(String xml, String name) {
        Matcher m = Pattern.compile("<string name=\"" + name + "\">(.*?)</string>", Pattern.DOTALL).matcher(xml);
        return m.find() ? m.group(1).replace("\\'", "'") : "";
    }

    static String read(String path) throws Exception { return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8).replace("\r", ""); }

    static byte[] all(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        return out.toByteArray();
    }
}
