package cc.joycreator.avatar.file;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** The characters that ship inside the app (assets/avatar/). Topps is the demo and opens ready to play (owner's ruling). */
public final class CharacterAssets {
    public static final String TOPPS = "avatar/topps.character.json";
    public static final String PIP = "avatar/pip.character.json";

    private CharacterAssets() {}

    public static CharacterDoc load(Context c, String assetPath) throws IOException, org.json.JSONException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 20);
        try (InputStream in = c.getAssets().open(assetPath)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        CharacterDoc doc = CharacterDoc.parse(new String(out.toByteArray(), StandardCharsets.UTF_8));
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
