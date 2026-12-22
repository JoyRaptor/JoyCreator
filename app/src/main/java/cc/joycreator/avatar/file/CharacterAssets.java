package cc.joycreator.avatar.file;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** The characters that ship inside the app (assets/avatar/): which ones, and which is the default, is {@link StarterSet}'s data. */
public final class CharacterAssets {
    public static final String TOPPS = "avatar/topps.character.json";
    public static final String PIP = "avatar/pip.character.json";

    private static volatile StarterSet set;

    private CharacterAssets() {}

    /** The characters that come with the app and the walk-through's choices (read once: assets do not change while the app runs). */
    public static StarterSet set(Context c) {
        StarterSet s = set;
        if (s != null) return s;
        org.json.JSONObject list = null;
        String[] mine = null;
        try {
            list = new org.json.JSONObject(text(c, StarterSet.LIST));
            mine = c.getAssets().list(StarterSet.MINE);
        } catch (IOException | org.json.JSONException e) {
            android.util.Log.e("AvatarRoom", "the list of characters did not read", e);
        }
        return set = new StarterSet(list, mine);
    }

    /** The entry's name in the person's language; one with no translation shows the list's (or the file's) own. */
    public static String name(Context c, StarterSet.Entry e) {
        int id = c.getResources().getIdentifier("avatar_starter_" + e.id.replace('-', '_'), "string", c.getPackageName());
        return id == 0 ? e.name : c.getString(id);
    }

    /** The default character: the first of the set that opens (a file that will not read is passed over). Null when none does. */
    public static CharacterDoc first(Context c) {
        for (StarterSet.Entry e : set(c).characters()) {
            try {
                return load(c, e.asset);
            } catch (Exception x) {
                android.util.Log.e("AvatarRoom", e.asset + " did not open", x);
            }
        }
        return null;
    }

    public static CharacterDoc load(Context c, String assetPath) throws IOException, org.json.JSONException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 20);
        try (InputStream in = c.getAssets().open(assetPath)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        CharacterDoc doc = CharacterDoc.parse(new String(out.toByteArray(), StandardCharsets.UTF_8));
        StarterSet.Entry e = set(c).ofAsset(assetPath);
        if (e != null) doc.json.put("demo", e.id);                             // (which built-in it is, whatever tool saved the file)
        if (assetPath.startsWith(StarterSet.MINE)) {
            doc.json.remove("uid");                                            // (saved on the owner's phone: a person's copy is their own)
            if (e != null && !e.name.equals(doc.name)) {                       // the file's name is the character's, in the bar as on its card
                doc.json.put("name", e.name);
                doc = CharacterDoc.parse(doc.json.toString());
            }
        }
        if (!Js.truthy(Js.get(doc.json, "uid"))) doc.json.put("uid", java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12));   // one uid for every save of this copy
        return doc;
    }

    /** The old Topps's differing parts (TOPPS-1), read once. */
    private static volatile String previousText;

    /**
     * TOPPS-1: a copy of the Topps an older app shipped, read from the person's folder and never changed, comes back as the shipped
     * (repaired) Topps, keeping its uid, save time and take; any other character comes back as it is. The file is not rewritten.
     * Call off the main thread (it reads the built-in Topps).
     */
    public static CharacterDoc upgradeOldTopps(Context c, CharacterDoc doc, String path) {
        if (doc == null || !"topps".equals(doc.json.optString("demo", ""))) return doc;
        try {
            String prev = previousText;
            if (prev == null) previousText = prev = text(c, ToppsUpgrade.PREVIOUS);
            org.json.JSONObject shipped = load(c, TOPPS).json;
            if (!ToppsUpgrade.isOldUnchanged(shipped, new org.json.JSONObject(prev), doc.json)) return doc;
            CharacterDoc up = CharacterOpen.read(ToppsUpgrade.upgrade(shipped, doc.json).toString());
            if (up == null) return doc;
            android.util.Log.i("AvatarRoom", "TOPPS-1: an unchanged copy of the old Topps opens as the repaired one: " + path);
            return up;
        } catch (Exception | OutOfMemoryError e) {
            android.util.Log.w("AvatarRoom", "TOPPS-1: could not check " + path, e);
            return doc;
        }
    }

    /** TOPPS-1: the Topps shipped until 12-18 (the pilot's 11-19 one), for the tests that compare with the pilot's pictures of him. */
    public static CharacterDoc previousTopps(Context c) throws IOException, org.json.JSONException {
        return CharacterDoc.parse(ToppsUpgrade.previous(load(c, TOPPS).json, new org.json.JSONObject(text(c, ToppsUpgrade.PREVIOUS))).toString());
    }

    private static String text(Context c, String assetPath) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
        try (InputStream in = c.getAssets().open(assetPath)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
