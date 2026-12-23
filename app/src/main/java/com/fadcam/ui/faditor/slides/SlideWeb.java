package com.fadcam.ui.faditor.slides;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.GeneratedSource;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which places on the web a project's cards may use, and the copies kept of what came from them.
 *
 * <p>The answers live in the app, by project, never inside the project: a project from someone else can't bring its
 * own yes (and gets a new number on arrival, ProjectBundle). A copy the person saves lives in the project ({@value #COPIES}), so it goes wherever the project goes.</p>
 */
public final class SlideWeb {

    /** The folder of saved copies inside a project. */
    public static final String COPIES = "slide_web";
    private static final int MOST_BYTES = 40 * 1024 * 1024;
    private static final long MOST_MS = 15_000;

    /** Told (on the main thread) when a card wants something from a place the person hasn't answered about. */
    public interface Asker { void wants(@NonNull String projectId, @NonNull String place, boolean picture); }

    @Nullable private static volatile Asker asker;
    /** What the last drawing of a card's page went without, by the page's path. */
    private static final Map<String, Set<String>> WENT_WITHOUT = new ConcurrentHashMap<>();

    private SlideWeb() { }

    // ── the person's answers ─────────────────────────────────────────────────

    @NonNull
    private static SharedPreferences answers(@NonNull Context c) {
        return c.getSharedPreferences("slide_web", Context.MODE_PRIVATE);
    }

    @NonNull
    private static Set<String> set(@NonNull Context c, @NonNull String key) {
        return new HashSet<>(answers(c).getStringSet(key, new HashSet<>()));
    }

    public static synchronized void allow(@NonNull Context c, @NonNull String projectId, @NonNull Collection<String> places) {
        answer(c, "yes:" + projectId, "no:" + projectId, places);
    }

    public static synchronized void notNow(@NonNull Context c, @NonNull String projectId, @NonNull Collection<String> places) {
        answer(c, "no:" + projectId, "yes:" + projectId, places);
    }

    private static void answer(@NonNull Context c, @NonNull String into, @NonNull String outOf, @NonNull Collection<String> places) {
        if (places.isEmpty()) return;
        Set<String> in = set(c, into), out = set(c, outOf);
        in.addAll(places);
        out.removeAll(places);
        answers(c).edit().putStringSet(into, in).putStringSet(outOf, out).apply();
    }

    public static boolean allowed(@NonNull Context c, @NonNull String projectId, @NonNull String place) {
        return set(c, "yes:" + projectId).contains(place);
    }

    public static boolean refused(@NonNull Context c, @NonNull String projectId, @NonNull String place) {
        return set(c, "no:" + projectId).contains(place);
    }

    /** The person wrote or changed this card themselves: the places THEY put in are fine; ones already there still ask. */
    public static void personWrote(@NonNull Context c, @NonNull String projectId, @NonNull String html, @Nullable String before) {
        Set<String> places = SlideOffline.namedIn(html);
        places.removeAll(SlideOffline.namedIn(before));
        allow(c, projectId, places);
    }

    public static void setAsker(@Nullable Asker a) { asker = a; }

    /** Clears the asker only if it is still {@code a}: a second editor may already have put its own in. */
    public static void clearAsker(@Nullable Asker a) { if (asker == a) asker = null; }

    static void ask(@NonNull String projectId, @NonNull String place, boolean picture) {
        new Handler(Looper.getMainLooper()).post(() -> {
            Asker a = asker;
            if (a != null) a.wants(projectId, place, picture);
        });
    }

    // ── fetching and copies ──────────────────────────────────────────────────

    /** The project folder a card's page is in: {@code <project>/slides/<card>.html}. */
    @Nullable
    static File projectOf(@NonNull File html) {
        File slides = html.getParentFile();
        return slides == null ? null : slides.getParentFile();
    }

    @NonNull
    private static File fetchedDir(@NonNull Context c, @NonNull File project) {
        return new File(new File(c.getCacheDir(), COPIES), project.getName());
    }

    @Nullable
    private static File find(@NonNull File dir, @NonNull String url) {
        String key = SlideOffline.copyKey(url) + ".";
        File[] all = dir.listFiles((d, n) -> n.startsWith(key) && !n.endsWith(".part"));
        return all == null || all.length == 0 ? null : all[0];
    }

    @Nullable
    static File savedCopy(@NonNull File project, @NonNull String url) { return find(new File(project, COPIES), url); }

    /**
     * Brings {@code url} and keeps it in the phone's cache; when the place doesn't answer, what it gave last time.
     * Null when there is neither. A plain http address is asked for over https (this phone refuses the plain kind).
     */
    @Nullable
    static File fetch(@NonNull Context c, @NonNull File project, @NonNull String url, boolean picture) {
        File dir = fetchedDir(c, project);
        HttpURLConnection line = null;
        try {
            URL u = new URL(url);
            boolean here = "127.0.0.1".equals(u.getHost()) || "localhost".equals(u.getHost());
            if ("http".equalsIgnoreCase(u.getProtocol()) && !here) u = new URL("https" + url.substring(4));
            line = (HttpURLConnection) u.openConnection();
            line.setConnectTimeout(6000);
            line.setReadTimeout(8000);
            line.setRequestProperty("User-Agent", "JoyCreator");   // the usual one names the phone
            if (line.getResponseCode() != 200) return find(dir, url);
            String type = line.getContentType() == null ? ""
                    : line.getContentType().replaceFirst(";.*$", "").trim().toLowerCase(Locale.ROOT);
            if (picture && type.startsWith("text/")) return find(dir, url);   // a sign-in page, not the picture
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            long until = System.currentTimeMillis() + MOST_MS;
            try (InputStream in = line.getInputStream()) {
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) != -1; ) {
                    body.write(buf, 0, n);
                    if (body.size() > MOST_BYTES || System.currentTimeMillis() > until) throw new IOException("too big or too slow");
                }
            }
            File out = new File(dir, SlideOffline.copyName(url, type));
            write(out, body.toByteArray());
            return out;
        } catch (Exception e) {
            FLog.w("SlideWeb", "not brought: " + e.getClass().getSimpleName());
            return find(dir, url);
        } finally {
            if (line != null) line.disconnect();
        }
    }

    private static synchronized void write(@NonNull File out, @NonNull byte[] body) throws IOException {
        File dir = out.getParentFile();
        if (dir == null || !dir.isDirectory() && !dir.mkdirs()) throw new IOException("no folder for " + out.getName());
        File part = new File(dir, out.getName() + ".part");
        try (FileOutputStream o = new FileOutputStream(part)) { o.write(body); }
        if (!part.renameTo(out)) throw new IOException("couldn't keep " + out.getName());   // replaces, on Android
    }

    /** What came from the web for this project's cards and has no copy in the project yet. */
    @NonNull
    public static List<File> unsaved(@NonNull Context c, @NonNull File project) {
        List<File> out = new ArrayList<>();
        File[] all = fetchedDir(c, project).listFiles((d, n) -> !n.endsWith(".part"));
        if (all == null) return out;
        for (File f : all) if (!new File(new File(project, COPIES), f.getName()).isFile()) out.add(f);
        return out;
    }

    /** Puts a copy of each in the project: the cards then work with no internet. False when one couldn't be written. */
    public static boolean saveCopies(@NonNull Context c, @NonNull File project) {
        boolean all = true;
        for (File f : unsaved(c, project)) {
            byte[] body = new byte[(int) f.length()];
            try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
                in.readFully(body);
                write(new File(new File(project, COPIES), f.getName()), body);
            } catch (IOException e) {
                FLog.w("SlideWeb", "copy not saved", e);
                all = false;
            }
        }
        return all;
    }

    /** Whether there is something new to offer a copy of. Says yes once for each thing, so the offer never nags. */
    public static synchronized boolean offerCopies(@NonNull Context c, @NonNull File project) {
        Set<String> told = set(c, "told:" + project.getName());
        boolean fresh = false;
        for (File f : unsaved(c, project)) fresh |= told.add(f.getName());
        if (fresh) answers(c).edit().putStringSet("told:" + project.getName(), told).apply();
        return fresh;
    }

    // ── what a drawing went without ──────────────────────────────────────────

    static void drewWithout(@NonNull File html, @NonNull Set<String> urls) {
        WENT_WITHOUT.put(html.getAbsolutePath(), new LinkedHashSet<>(urls));
    }

    /** After a card is drawn for the film: remembers beside the drawing what it went without (or that nothing was). */
    static void noteMissing(@NonNull File project, @NonNull File html, @NonNull String contentHash) {
        Set<String> urls = WENT_WITHOUT.remove(html.getAbsolutePath());
        File f = missingFile(project, contentHash);
        if (urls == null || urls.isEmpty()) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            return;
        }
        try {
            write(f, String.join("\n", urls).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            FLog.w("SlideWeb", "missing pictures not noted", e);
        }
    }

    @NonNull
    private static File missingFile(@NonNull File project, @NonNull String contentHash) {
        return new File(new File(project, SlideCache.CACHE_DIR_NAME), contentHash + ".missing");
    }

    @NonNull
    private static Set<String> missing(@NonNull File project, @NonNull GeneratedSource gs) {
        Set<String> out = new LinkedHashSet<>();
        if (gs.contentHash == null) return out;
        File f = missingFile(project, gs.contentHash);
        String all = f.isFile() ? SlideHtmlReader.read(f) : null;
        if (all != null) for (String u : all.split("\n")) if (!u.trim().isEmpty()) out.add(u.trim());
        return out;
    }

    @NonNull
    private static List<GeneratedSource> cards(@NonNull FaditorProject p) {
        List<GeneratedSource> out = new ArrayList<>();
        for (Clip k : p.getTimeline().getClips()) if (k.getGeneratedSource() != null) out.add(k.getGeneratedSource());
        for (TextOverlayItem o : p.getTimeline().getTextOverlays()) {
            if (o.getGeneratedSource() != null) out.add(o.getGeneratedSource());
        }
        return out;
    }

    /** The places whose pictures the drawn cards of {@code p} are missing. */
    @NonNull
    public static Set<String> missingFrom(@NonNull File project, @NonNull FaditorProject p) {
        Set<String> out = new LinkedHashSet<>();
        for (GeneratedSource gs : cards(p)) for (String u : missing(project, gs)) out.add(place(u));
        return out;
    }

    /** Cards drawn without something the person allows are drawn again next time. True when there is one. */
    public static boolean drawMissingAgain(@NonNull Context c, @NonNull File project, @NonNull FaditorProject p) {
        boolean any = false;
        for (GeneratedSource gs : cards(p)) {
            for (String u : missing(project, gs)) {
                if (allowed(c, project.getName(), place(u)) || savedCopy(project, u) != null) {
                    gs.renderStateHash = null;
                    any = true;
                }
            }
        }
        return any;
    }

    @NonNull
    static String place(@NonNull String url) {
        String h = android.net.Uri.parse(url).getHost();
        return h == null ? url : h.toLowerCase(Locale.ROOT);
    }
}
