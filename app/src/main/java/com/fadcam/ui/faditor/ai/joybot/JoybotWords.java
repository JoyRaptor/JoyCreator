package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * P074 slice 2: Joybot's own words (the "Did you know" tips, his first words and the no-internet message) in the
 * language he talks (Settings, Joybot's language). English lives in the code as before (TipBook, Greeting,
 * LobbyGuide); another language is one file, {@code assets/joybot/words/<tag>.json}: {@code "did"} (how "Did you
 * know" opens), {@code "tips"} (tip id to its words) and {@code "lines"} (the keys below). A word a file lacks stays
 * English, so a half-translated file never breaks a sentence. Pure Java; {@link JoybotWordsFiles} reads the file.
 */
public final class JoybotWords {

    /** Greeting.offline: "Hi, I'm Joybot." */
    public static final String HI = "hi";
    /** Greeting.offline, in the Studio: what the buttons do on the phone. */
    public static final String OFFLINE_VIDEO = "offline_video";
    /** Greeting.offline, elsewhere. */
    public static final String OFFLINE_OTHER = "offline_other";
    /** Greeting.offline: how to get more. */
    public static final String OFFLINE_CONNECT = "offline_connect";
    /** Greeting.connected: "Connected to %s." */
    public static final String CONNECTED_TO = "connected_to";
    /** Greeting.connected: buttons and what prompts cost. */
    public static final String CONNECTED_COSTS = "connected_costs";
    /** Greeting.connected: not a free model. */
    public static final String CONNECTED_PAID = "connected_paid";
    /** LobbyGuide.greeting: his first words in the lobby. */
    public static final String LOBBY_HI = "lobby_hi";
    /** LobbyGuide.greeting, with no AI. */
    public static final String LOBBY_OFFLINE = "lobby_offline";
    /** TipBook.offlineHope: what still works with no internet. */
    public static final String OFFLINE_HOPE = "offline_hope";

    private static final JoybotWords ENGLISH = new JoybotWords(null, new HashMap<>(), new HashMap<>(),
            new HashMap<>(), new HashMap<>());

    @Nullable private final String did;
    @NonNull private final Map<String, String> tips;
    @NonNull private final Map<String, String> lines;
    /** P074 last slice: offline help answers by topic id ({@code assets/joybot/help/<tag>.json}, "answers"). */
    @NonNull private final Map<String, String> help;
    /** ...and the words a question in this language uses for each topic ("keys": id to "word|word"). */
    @NonNull private final Map<String, String[]> helpKeys;

    private JoybotWords(@Nullable String did, @NonNull Map<String, String> tips, @NonNull Map<String, String> lines,
                        @NonNull Map<String, String> help, @NonNull Map<String, String[]> helpKeys) {
        this.did = did;
        this.tips = tips;
        this.lines = lines;
        this.help = help;
        this.helpKeys = helpKeys;
    }

    /** The words in the code. */
    @NonNull
    public static JoybotWords english() { return ENGLISH; }

    /** A language file's words; English for anything it lacks or cannot be read. */
    @NonNull
    public static JoybotWords parse(@Nullable String json) {
        return parse(json, null);
    }

    /** A language's words file and, optionally, its help file. */
    @NonNull
    public static JoybotWords parse(@Nullable String json, @Nullable String helpJson) {
        if (json == null || json.trim().isEmpty()) return ENGLISH;
        try {
            JSONObject o = new JSONObject(json);
            String did = o.optString("did", "").trim();
            Map<String, String> help = new HashMap<>();
            Map<String, String[]> keys = new HashMap<>();
            if (helpJson != null && !helpJson.trim().isEmpty()) {
                try {
                    JSONObject h = new JSONObject(helpJson);
                    help = map(h.optJSONObject("answers"));
                    for (Map.Entry<String, String> e : map(h.optJSONObject("keys")).entrySet()) {
                        java.util.List<String> ks = new java.util.ArrayList<>();
                        for (String k : e.getValue().split("\\|")) {
                            String n = k.trim().toLowerCase(java.util.Locale.ROOT);
                            if (n.length() >= 2) ks.add(n);
                        }
                        if (!ks.isEmpty()) keys.put(e.getKey(), ks.toArray(new String[0]));
                    }
                } catch (Exception ignored) {
                    // A broken help file costs only the help: tips and greetings still speak the language.
                }
            }
            return new JoybotWords(did.isEmpty() ? null : did, map(o.optJSONObject("tips")), map(o.optJSONObject("lines")),
                    help, keys);
        } catch (Exception e) {
            return ENGLISH;
        }
    }

    @NonNull
    private static Map<String, String> map(@Nullable JSONObject o) {
        Map<String, String> out = new HashMap<>();
        if (o == null) return out;
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {
            String k = it.next();
            String v = o.optString(k, "").trim();
            if (!v.isEmpty()) out.put(k, v);
        }
        return out;
    }

    public boolean isEnglish() { return this == ENGLISH; }

    /** "Did you know …" for [tip]: translated only when both the opener and the tip are, never half and half. */
    @NonNull
    public String said(@NonNull TipBook.Tip tip) {
        String t = tips.get(tip.id);
        if (did == null || t == null) return TipBook.said(tip);
        return did + " " + t;
    }

    /** A line by its key, or [english] when this language has none. A "%s" in it takes [arg]. */
    @NonNull
    public String line(@NonNull String key, @NonNull String english) {
        String v = lines.get(key);
        return v == null ? english : v;
    }

    /** A help topic's answer in this language, or its English answer. */
    @NonNull
    public String help(@NonNull HelpBook.Topic t) {
        String v = help.get(t.id);
        return v == null ? t.answer : v;
    }

    /** Whether this language has its own answer for a topic (else {@link #help} gives the English one). */
    public boolean hasHelp(@NonNull String topicId) { return help.containsKey(topicId); }

    /** How many help answers this language has. */
    public int helpCount() { return help.size(); }

    /**
     * How well a question (lower case, punctuation as spaces) fits a topic by this language's own words: the longest
     * one it contains, 0 for none. Plain "contains", since Chinese and others do not part words with spaces.
     */
    public int helpScore(@NonNull String topicId, @NonNull String question) {
        String[] ks = helpKeys.get(topicId);
        if (ks == null) return 0;
        int best = 0;
        for (String k : ks) if (k.length() > best && question.contains(k)) best = k.length();
        return best;
    }

    public int helpKeyCount() { return helpKeys.size(); }

    /** How many tips this language has (for tests and the log). */
    public int tipCount() { return tips.size(); }

    public boolean hasLine(@NonNull String key) { return lines.containsKey(key); }
}
