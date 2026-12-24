package com.fadcam.ui.lobby;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The lobby as it was when it was last looked at, kept in the app's cache, with small copies of its pictures. A new start reads
 * it while the lobby is being built, so its first picture is the person's own work, in place, and nothing moves under a finger
 * when the real read of the phone lands a moment later (12-23: it said "Nothing edited yet" to everyone for a second or more,
 * and then its New row slid down). What is gone from the phone since is left out before it is shown.
 */
public final class LobbyMemory {

    private static final String TAG = "LobbyMemory";
    private static final int HERO_PX = 720, CARD_PX = 320;

    private static final CountDownLatch READ = new CountDownLatch(1);
    private static boolean asked;
    @Nullable private static volatile LobbyNote note;
    @Nullable private static volatile String kept;
    private static final Map<String, Bitmap> PICTURES = new ConcurrentHashMap<>();
    /** How wide a copy of each picture this run of the app has already put away. */
    private static final Map<String, Integer> COPIED = new ConcurrentHashMap<>();

    private LobbyMemory() {}

    /** Starts reading, once. The first thing a start of the app does, so that it is done before the lobby is built. */
    public static synchronized void warm(@NonNull Context c) {
        if (asked) return;
        asked = true;
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            LobbyNote n = null;
            try {
                n = readNote(app);
                note = n;
            } catch (Exception e) {
                FLog.w(TAG, "the last lobby could not be read", e);
            } finally {
                READ.countDown();
            }
            if (n != null) readPictures(app, n);
        }, "lobby-memory").start();
    }

    /** The last lobby, or null when there is none (or it is not read in time: then the lobby reads the phone, as it always did). */
    @Nullable
    static LobbyNote last(@NonNull Context c) {
        warm(c);
        try {
            if (!READ.await(150, TimeUnit.MILLISECONDS)) return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        return note;
    }

    /** A small copy of a picture the lobby showed last time, until the real one is read; or null. */
    @Nullable
    static Bitmap picture(@NonNull String link) {
        return PICTURES.get(link);
    }

    /** Let go of the small copies (the app went to the background). */
    static void trim() {
        PICTURES.clear();
    }

    /** Puts the lobby away as it is now. Any thread but the main one. */
    static synchronized void keep(@NonNull Context app, @NonNull LobbyNote now) {
        String text = now.write();
        if (text.isEmpty() || text.equals(kept)) return;
        File dir = dir(app), part = new File(dir, "last.part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            FLog.w(TAG, "the lobby could not be put away", e);
            return;
        }
        if (part.renameTo(new File(dir, "last.json"))) kept = text;
        Set<String> used = new HashSet<>();
        if (!now.projects.isEmpty() && now.projects.get(0).cover != null) used.add(fileOf(now.projects.get(0).cover));
        for (LobbyNote.Card card : now.cards) if (card.thumb != null) used.add(fileOf(card.thumb));
        File[] all = dir.listFiles((d, name) -> name.endsWith(".webp"));
        if (all != null) for (File f : all) if (!used.contains(f.getName())) f.delete();
    }

    /** A picture the lobby has just read, put away small. Any thread but the main one. */
    static void keepPicture(@NonNull Context app, @NonNull String link, @NonNull Bitmap b, boolean hero) {
        if (link.startsWith("/")) return;                      // a drawing's own small picture: read again as it is
        int want = Math.min(b.getWidth(), hero ? HERO_PX : CARD_PX);
        Integer had = COPIED.get(link);
        if (want <= 0 || had != null && had >= want) return;
        COPIED.put(link, want);
        File to = new File(dir(app), fileOf(link)), part = new File(to.getPath() + ".part" + Thread.currentThread().getId());
        try {
            Bitmap small = want == b.getWidth() ? b
                    : Bitmap.createScaledBitmap(b, want, Math.max(1, Math.round(b.getHeight() * (want / (float) b.getWidth()))), true);
            try (FileOutputStream out = new FileOutputStream(part)) {
                small.compress(Bitmap.CompressFormat.WEBP, 80, out);
            }
            if (small != b) small.recycle();
            if (!part.renameTo(to)) part.delete();
        } catch (Exception | OutOfMemoryError e) {
            part.delete();
        }
    }

    // ── the files ──

    @NonNull
    private static File dir(@NonNull Context app) {
        File d = new File(app.getCacheDir(), "lobby");
        d.mkdirs();
        return d;
    }

    @Nullable
    private static LobbyNote readNote(@NonNull Context app) throws java.io.IOException {
        File f = new File(dir(app), "last.json");
        if (!f.exists()) return null;
        byte[] b = new byte[(int) f.length()];
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f))) {
            in.readFully(b);
        }
        String text = new String(b, StandardCharsets.UTF_8);
        LobbyNote n = LobbyNote.read(text);
        if (n == null) return null;
        kept = text;
        // Gone since (the app was closed before its lobby was seen again): a card must never open nothing.
        File drawings = cc.joycreator.joybrush.android.library.DrawingLibrary.dir(app);
        int cards = n.cards.size();
        n.projects.removeIf(p -> !ProjectStorage.isOn(app, p.id));
        n.drawings.removeIf(d -> !new File(drawings, d.file).exists());
        n.cards.removeIf(c -> c.project != null && !ProjectStorage.isOn(app, c.project) || c.drawing != null && !new File(drawings, c.drawing).exists());
        return cards > 0 && n.cards.isEmpty() ? null : n;       // never "Nothing yet" out of an old note
    }

    private static void readPictures(@NonNull Context app, @NonNull LobbyNote n) {
        Set<String> links = new java.util.LinkedHashSet<>();
        if (!n.projects.isEmpty()) links.add(n.projects.get(0).cover);
        for (LobbyNote.Card c : n.cards) if (c.part == null || c.part.thumbSheet == null) links.add(c.thumb);
        for (String link : links) {
            if (link == null || link.isEmpty()) continue;
            File f = link.startsWith("/") ? new File(link) : new File(dir(app), fileOf(link));
            if (!f.exists() || f.length() > 1_500_000L) continue;
            try {
                Bitmap b = BitmapFactory.decodeFile(f.getPath());
                if (b != null) PICTURES.put(link, b);
            } catch (OutOfMemoryError e) {
                return;
            }
        }
    }

    @NonNull
    private static String fileOf(@NonNull String link) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(link.getBytes(StandardCharsets.UTF_8));
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 12; i++) s.append(Character.forDigit(h[i] >> 4 & 15, 16)).append(Character.forDigit(h[i] & 15, 16));
            return s + ".webp";
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(link.hashCode()) + ".webp";
        }
    }
}
