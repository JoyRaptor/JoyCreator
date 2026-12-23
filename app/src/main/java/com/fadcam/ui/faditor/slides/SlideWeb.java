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
    public interface Asker {
        void wants(@NonNull String projectId, @NonNull String place, boolean picture);
        /** A place the person allows didn't give {@code url}. */
        default void failed(@NonNull String projectId, @NonNull String url) { }
    }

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
        own(c, projectId, places);
    }

    /** Places the person put in themselves, or asked Joybot for: allowed, and wherever they pass a request on to is fine too. */
    public static synchronized void own(@NonNull Context c, @NonNull String projectId, @NonNull Collection<String> places) {
        allow(c, projectId, places);
        answer(c, "mine:" + projectId, "no:" + projectId, places);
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

    static void sayFailed(@NonNull String projectId, @NonNull String url) {
        new Handler(Looper.getMainLooper()).post(() -> {
            Asker a = asker;
            if (a != null) a.failed(projectId, url);
        });
    }

    /** A test's stand-in website is on this phone; everything else on this phone is out of bounds. */
    @androidx.annotation.VisibleForTesting public static volatile int standInPort = -1;

    /** The phone itself, where the app's own doors are (Joybot's line to the computer): no card gets there, asked or not. */
    static boolean isOwnDoor(@NonNull android.net.Uri u) {
        return SlideOffline.isThisPhone(u.getHost()) && (standInPort < 0 || u.getPort() != standInPort);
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
     * Null when there is neither. {@code stoppedAt[0]}: the address of another website this one passed the request on to,
     * when the person hasn't allowed that one; it was not asked.
     */
    @Nullable
    static File fetch(@NonNull Context c, @NonNull File project, @NonNull String url, boolean picture, @NonNull String[] stoppedAt) {
        File f = fetchNew(c, project, url, picture, stoppedAt);
        return f != null ? f : find(fetchedDir(c, project), url);
    }

    /** As {@link #fetch}, but null when the place doesn't answer now. Plain http is asked for over https (this phone refuses the plain kind). */
    @Nullable
    private static File fetchNew(@NonNull Context c, @NonNull File project, @NonNull String url, boolean picture,
            @NonNull String[] stoppedAt) {
        File dir = fetchedDir(c, project);
        HttpURLConnection line = null;
        try {
            long until = System.currentTimeMillis() + MOST_MS;
            boolean mine = set(c, "mine:" + project.getName()).contains(place(url));
            String at = url;
            for (int hop = 0; ; hop++) {   // passed on by hand: each address on the way is held to the same rules
                if (!at.regionMatches(true, 0, "http", 0, 4) || isOwnDoor(android.net.Uri.parse(at))) return null;
                if (hop > 0 && !mine && !allowed(c, project.getName(), place(at)) && !SlideOffline.sameSite(place(at), place(url))) {
                    stoppedAt[0] = at;
                    return null;
                }
                URL u = new URL(at);
                if ("http".equalsIgnoreCase(u.getProtocol()) && !SlideOffline.isThisPhone(u.getHost())) u = new URL("https" + at.substring(4));
                line = (HttpURLConnection) u.openConnection();
                line.setInstanceFollowRedirects(false);
                line.setConnectTimeout(6000);
                line.setReadTimeout(8000);
                line.setRequestProperty("User-Agent", "JoyCreator");   // the usual one names the phone
                int code = line.getResponseCode();
                if (code == 200) break;
                String to = code == 301 || code == 302 || code == 303 || code == 307 || code == 308 ? line.getHeaderField("Location") : null;
                if (to == null || hop == 5 || System.currentTimeMillis() > until) return null;
                at = new URL(u, to).toString();
                line.disconnect();
            }
            String type = line.getContentType() == null ? ""
                    : line.getContentType().replaceFirst(";.*$", "").trim().toLowerCase(Locale.ROOT);
            if (picture && type.startsWith("text/")) return null;   // a sign-in page, not the picture
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream in = line.getInputStream()) {
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) != -1; ) {
                    body.write(buf, 0, n);
                    if (body.size() > MOST_BYTES || System.currentTimeMillis() > until) throw new IOException("too big or too slow");
                }
            }
            File out = new File(dir, SlideOffline.copyName(url, type));
            write(out, body.toByteArray());
            noteAddress(dir, url);
            return out;
        } catch (Exception e) {
            FLog.w("SlideWeb", "not brought: " + e.getClass().getSimpleName());
            return null;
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

    /** Beside the copies: which address each came from, so they can be refreshed. */
    private static final String ADDRESSES = "addresses.txt";

    private static synchronized void noteAddress(@NonNull File dir, @NonNull String url) throws IOException {
        Set<String> all = addresses(dir);
        if (all.add(url)) write(new File(dir, ADDRESSES), String.join("\n", all).getBytes(StandardCharsets.UTF_8));
    }

    @NonNull
    private static Set<String> addresses(@NonNull File dir) {
        Set<String> out = new LinkedHashSet<>();
        String all = SlideHtmlReader.read(new File(dir, ADDRESSES));
        if (all != null) for (String u : all.split("\n")) if (!u.trim().isEmpty()) out.add(u.trim());
        return out;
    }

    /** Whether the project has copies that could be brought up to date. */
    public static boolean hasCopies(@NonNull File project) { return !addresses(new File(project, COPIES)).isEmpty(); }

    /**
     * Brings every copy in the project again from where it came. One that doesn't answer keeps its old copy. Returns the
     * addresses that didn't work; a place the person hasn't allowed is asked about and counts as one.
     */
    @NonNull
    public static List<String> refreshCopies(@NonNull Context c, @NonNull File project) {
        List<String> failed = new ArrayList<>();
        File copies = new File(project, COPIES);
        for (String url : addresses(copies)) {
            String place = place(url);
            boolean allowed = allowed(c, project.getName(), place) && !isOwnDoor(android.net.Uri.parse(url));
            String[] stoppedAt = new String[1];
            File old = find(copies, url);
            File fresh = allowed ? fetchNew(c, project, url, old != null && SlideOffline.typeOf(old.getName()).startsWith("image/"), stoppedAt) : null;
            if (!allowed) ask(project.getName(), place, false);
            else if (stoppedAt[0] != null) ask(project.getName(), place(stoppedAt[0]), false);
            try {
                if (fresh == null) throw new IOException("no answer");
                copy(fresh, new File(copies, fresh.getName()));
                if (old != null && !old.getName().equals(fresh.getName()) && !old.delete()) throw new IOException("old copy stays");
            } catch (IOException e) {
                failed.add(url);
            }
        }
        new Handler(Looper.getMainLooper()).post(GeneratedSlideView::reloadAll);
        return failed;
    }

    /** Every card of {@code p} that names a place on the web is drawn again next time. */
    public static void drawWebCardsAgain(@NonNull FaditorProject p) {
        for (GeneratedSource gs : cards(p)) {
            String path = gs.htmlUri == null ? null : android.net.Uri.parse(gs.htmlUri).getPath();
            if (path != null && !SlideOffline.namedIn(SlideHtmlReader.read(new File(path))).isEmpty()) gs.renderStateHash = null;
        }
    }

    private static void copy(@NonNull File from, @NonNull File to) throws IOException {
        byte[] body = new byte[(int) from.length()];
        try (DataInputStream in = new DataInputStream(new FileInputStream(from))) { in.readFully(body); }
        write(to, body);
    }

    /** What came from the web for this project's cards and has no copy in the project yet. */
    @NonNull
    public static List<File> unsaved(@NonNull Context c, @NonNull File project) {
        List<File> out = new ArrayList<>();
        File[] all = fetchedDir(c, project).listFiles((d, n) -> n.startsWith("web-") && !n.endsWith(".part"));
        if (all == null) return out;
        for (File f : all) if (!new File(new File(project, COPIES), f.getName()).isFile()) out.add(f);
        return out;
    }

    /** Puts a copy of each in the project: the cards then work with no internet. False when one couldn't be written. */
    public static boolean saveCopies(@NonNull Context c, @NonNull File project) {
        boolean all = true;
        File copies = new File(project, COPIES);
        try {
            for (File f : unsaved(c, project)) copy(f, new File(copies, f.getName()));
            for (String url : addresses(fetchedDir(c, project))) if (find(copies, url) != null) noteAddress(copies, url);
        } catch (IOException e) {
            FLog.w("SlideWeb", "copy not saved", e);
            all = false;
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

    /** The addresses the drawn cards of {@code p} had to go without. */
    @NonNull
    public static Set<String> missingFrom(@NonNull File project, @NonNull FaditorProject p) {
        Set<String> out = new LinkedHashSet<>();
        for (GeneratedSource gs : cards(p)) out.addAll(missing(project, gs));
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

    /** An address as the person reads it: no "https://", and cut when it is long. */
    @NonNull
    static String plain(@NonNull String url) {
        String u = url.replaceFirst("(?i)^https?://", "");
        return u.length() <= 70 ? u : u.substring(0, 67) + "…";
    }

    @NonNull
    static String place(@NonNull String url) {
        String h = android.net.Uri.parse(url).getHost();
        return h == null ? url : h.toLowerCase(Locale.ROOT);
    }
}
