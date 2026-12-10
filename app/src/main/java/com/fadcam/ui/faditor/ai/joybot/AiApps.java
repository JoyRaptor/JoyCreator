package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Launch buttons for AI apps (FUTURE_PLANS B-2) and Joybot noticing which one you use (B-4): the first
 * time something is shared in from ChatGPT, Gemini, Claude, OpenArt or Copilot he offers to keep a button
 * for it, instead of a setup questionnaire. Also "add your own". The button opens the installed app and
 * falls back to the browser ({@code AiLaunch}), with a packed prompt on the clipboard ({@link #pack}).
 * Pure Java (tested off device in AiAppsTest); the kept list is one small string kept on the phone only.
 */
public final class AiApps {
    private AiApps() { }

    /** One service. {@code pkg} "" means a button the person added themselves (browser only). */
    public static final class App {
        @NonNull public final String id;
        @NonNull public final String name;
        @NonNull public final String pkg;
        @NonNull public final String url;

        App(@NonNull String id, @NonNull String name, @NonNull String pkg, @NonNull String url) {
            this.id = id;
            this.name = name;
            this.pkg = pkg;
            this.url = url;
        }
    }

    public static final App[] CATALOG = {
            new App("chatgpt", "ChatGPT", "com.openai.chatgpt", "https://chatgpt.com"),
            new App("gemini", "Gemini", "com.google.android.apps.bard", "https://gemini.google.com"),
            new App("claude", "Claude", "com.anthropic.claude", "https://claude.ai"),
            new App("openart", "OpenArt", "ai.openart.app", "https://openart.ai"),
            new App("copilot", "Copilot", "com.microsoft.copilot", "https://copilot.microsoft.com"),
    };

    private static final String ROW = "\n";
    private static final String COL = "\t";
    private static final Pattern BARE = Pattern.compile("^[A-Za-z0-9.-]+(:\\d+)?(/\\S*)?$");
    private static final Pattern WEB = Pattern.compile("^https?://[A-Za-z0-9.-]+(:\\d+)?(/\\S*)?$", Pattern.CASE_INSENSITIVE);

    @Nullable
    private static App catalog(@NonNull String id) {
        for (App a : CATALOG) if (a.id.equals(id)) return a;
        return null;
    }

    /** The buttons to show, in the order they were kept. {@code stored} is the string kept on the phone. */
    @NonNull
    public static List<App> kept(@Nullable String stored) {
        List<App> out = new ArrayList<>();
        if (stored == null || stored.isEmpty()) return out;
        for (String row : stored.split(ROW)) {
            if (row.isEmpty()) continue;
            String[] f = row.split(COL, -1);
            if (f.length == 3 && f[0].equals("own")) {
                if (!f[1].isEmpty() && WEB.matcher(f[2]).matches()) out.add(new App(ownId(f[2]), f[1], "", f[2]));
            } else if (f.length == 1) {
                App a = catalog(f[0]);
                if (a != null) out.add(a);
            }
        }
        return out;
    }

    /** P067: the catalog services not kept yet, in catalog order, so any of them can be added by hand. */
    @NonNull
    public static List<App> notKept(@Nullable String stored) {
        List<App> kept = kept(stored), out = new ArrayList<>();
        for (App a : CATALOG) {
            boolean has = false;
            for (App k : kept) if (k.id.equals(a.id)) { has = true; break; }
            if (!has) out.add(a);
        }
        return out;
    }

    /**
     * The service called {@code name} (catalog name or id, or a kept own button's name), case and spaces ignored;
     * null when none. Catalog services are found whether kept or not.
     */
    @Nullable
    public static App find(@Nullable String name, @Nullable String stored) {
        String n = name == null ? "" : name.replaceAll("\\s+", "").toLowerCase(Locale.US);
        if (n.isEmpty()) return null;
        for (App a : CATALOG) if (a.id.equals(n) || a.name.replaceAll("\\s+", "").toLowerCase(Locale.US).equals(n)) return a;
        for (App a : kept(stored)) if (a.name.replaceAll("\\s+", "").toLowerCase(Locale.US).equals(n)) return a;
        return null;
    }

    /** {@code stored} with the catalog service {@code id} kept (once). */
    @NonNull
    public static String keep(@Nullable String stored, @NonNull String id) {
        String s = stored == null ? "" : stored;
        if (catalog(id) == null) return s;
        for (App a : kept(s)) if (a.id.equals(id)) return s;
        return s.isEmpty() ? id : s + ROW + id;
    }

    /** Add your own: a name and an address (https:// is added when missing). Refused: returns {@code stored} unchanged. */
    @NonNull
    public static String keepOwn(@Nullable String stored, @Nullable String name, @Nullable String address) {
        String s = stored == null ? "" : stored;
        String n = name == null ? "" : name.replaceAll("[\\s|;]+", " ").trim();
        String u = address == null ? "" : address.trim();
        if (n.isEmpty() || u.isEmpty()) return s;
        if (!WEB.matcher(u).matches()) {
            if (!BARE.matcher(u).matches()) return s;
            u = "https://" + u;
        }
        for (App a : kept(s)) if (a.id.equals(ownId(u))) return s;
        String row = "own" + COL + n + COL + u;
        return s.isEmpty() ? row : s + ROW + row;
    }

    /** {@code stored} without the button {@code id} (a catalog id or an own id). */
    @NonNull
    public static String unkeep(@Nullable String stored, @NonNull String id) {
        StringBuilder sb = new StringBuilder();
        for (String row : (stored == null ? "" : stored).split(ROW)) {
            if (row.isEmpty()) continue;
            String[] f = row.split(COL, -1);
            String rid = f.length == 3 ? ownId(f[2]) : row;
            if (rid.equals(id)) continue;
            if (sb.length() > 0) sb.append(ROW);
            sb.append(row);
        }
        return sb.toString();
    }

    /** Remember that the offer for {@code id} was said no to, so it isn't made again. */
    @NonNull
    public static String decline(@Nullable String declined, @NonNull String id) {
        String d = declined == null ? "" : declined;
        return has(d, id) ? d : d.isEmpty() ? id : d + ROW + id;
    }

    /**
     * The service to offer a button for after something was shared in from package {@code pkg}, or null: not an AI
     * app we know, already kept, or already declined.
     */
    @Nullable
    public static App noticed(@Nullable String pkg, @Nullable String kept, @Nullable String declined) {
        if (pkg == null || pkg.isEmpty()) return null;
        for (App a : CATALOG) {
            if (!a.pkg.equals(pkg)) continue;
            if (has(kept == null ? "" : kept, a.id) || has(declined == null ? "" : declined, a.id)) return null;
            return a;
        }
        return null;
    }

    /**
     * The words to put on the clipboard before opening the app: what the person wants, then the size and shape
     * the picture will be used at, and "no watermark". Size 0 leaves the size out.
     */
    @NonNull
    public static String pack(@Nullable String words, int w, int h) {
        String t = words == null ? "" : words.trim();
        if (t.isEmpty()) t = "A picture for my video.";
        StringBuilder sb = new StringBuilder(t);
        if (w > 0 && h > 0) {
            int g = gcd(w, h);
            sb.append(String.format(Locale.US, "\n\nSize: %dx%d (%d:%d).", w, h, w / g, h / g));
        }
        sb.append("\nNo watermark.");
        return sb.toString();
    }

    private static boolean has(@NonNull String list, @NonNull String id) {
        for (String r : list.split(ROW)) if (r.equals(id)) return true;
        return false;
    }

    private static int gcd(int a, int b) { return b == 0 ? a : gcd(b, a % b); }

    @NonNull
    private static String ownId(@NonNull String url) {
        return "own-" + Integer.toHexString(url.toLowerCase(Locale.US).hashCode());
    }
}
