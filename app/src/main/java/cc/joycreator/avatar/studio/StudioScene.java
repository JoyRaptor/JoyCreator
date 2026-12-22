package cc.joycreator.avatar.studio;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.scene.SceneFile;
import cc.joycreator.avatar.scene.SceneMotion;
import cc.joycreator.avatar.scene.SceneToStudio;
import cc.joycreator.avatar.ui.SetPaint;

import com.fadcam.joyfolder.android.JoyFolderHome;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Send to Studio, not flattened (slice 3): a scene made ready for a Studio project at the scene's frame. Each backdrop, object and
 * foreground becomes a picture layer, each character a character layer carrying its take, in the room's back-to-front order and at
 * the room's sizes ({@link SceneToStudio}), moving with the scene's camera lane and wind ({@link SceneMotion}). Everything is made off
 * the main thread; Studio only places it.
 */
public final class StudioScene {
    /** A scene with no take at all is sent this long (Studio's still-picture length). */
    public static final long EMPTY_MS = 5000;

    private StudioScene() {}

    /** One layer, ready: where it goes, its picture, and for a character the drop it carries. */
    public static final class Layer {
        public final SceneToStudio.Layer plan;
        public final String name;
        public final File picture;
        /** Null for a picture layer. */
        public final StudioCharacter.Prepared character;
        /** How it moves with the scene's camera and wind, and its haze (item 4); null = it stands as planned. */
        public final SceneMotion.Moving motion;

        Layer(SceneToStudio.Layer plan, String name, File picture, StudioCharacter.Prepared character, SceneMotion.Moving motion) {
            this.plan = plan;
            this.name = name;
            this.picture = picture;
            this.character = character;
            this.motion = motion;
        }

        /** The sprite sheet's id: one per picture or character, so a second send shares it. */
        public String sheetId() {
            return character != null ? character.sheetId() : "scene-" + picture.getName();
        }
    }

    public static final class Prepared {
        public final String name, shape;
        public final long lengthMs;
        public final List<Layer> layers;

        Prepared(String name, String shape, long lengthMs, List<Layer> layers) {
            this.name = name;
            this.shape = shape;
            this.lengthMs = lengthMs;
            this.layers = layers;
        }
    }

    /**
     * Keeps a copy of the scene's text where Studio's project can find its characters again later (their ref names this file). The
     * name is the text's hash, so sending the same scene twice keeps one copy.
     */
    public static File stash(Context c, String text) throws Exception {
        File dir = new File(c.getFilesDir(), "avatar_scene_drops");
        if (!dir.exists() && !dir.mkdirs()) throw new java.io.IOException("no folder");
        byte[] raw = text.getBytes(StandardCharsets.UTF_8);
        File f = new File(dir, hash(raw) + ".scene.json");
        if (!f.exists() || f.length() != raw.length) {
            File tmp = new File(dir, f.getName() + ".part");
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                o.write(raw);
            }
            if (!tmp.renameTo(f)) throw new java.io.IOException("not kept");
        }
        // FILE-b: the project's cast will point at this file; keep it in the Joy Creator folder too, so an uninstall does not
        // take the cast with it (CharacterLoader reads it back from there)
        final Context app = c.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            try {
                com.fadcam.joyfolder.studio.SceneDropCopy.keep(JoyFolderHome.open(app), f);
            } catch (Exception ignored) {
                // the next folder sync catches it up
            }
        });
        return f;
    }

    static String hash(byte[] raw) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-1").digest(raw);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(String.format("%02x", d[i]));
        return sb.toString();
    }

    public static void prepare(Context c, File sceneFile, File assetsDir, Consumer<Prepared> done) {
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        JoyFolderHome.io().execute(() -> {
            Prepared p;
            try {
                p = prepareNow(app, sceneFile, assetsDir);
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("AvatarStudio", "scene not made ready", e);
                p = null;
            }
            final Prepared fp = p;
            main.post(() -> done.accept(fp));
        });
    }

    public static Prepared prepareNow(Context c, File sceneFile, File assetsDir) throws Exception {
        String text;
        try (FileInputStream in = new FileInputStream(sceneFile); ByteArrayOutputStream bo = new ByteArrayOutputStream()) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) bo.write(buf, 0, n);
            text = new String(bo.toByteArray(), StandardCharsets.UTF_8);
        }
        SceneFile.Parsed sp = SceneFile.read(text);
        if (!sp.ok()) return null;
        if (!assetsDir.exists() && !assetsDir.mkdirs()) return null;
        final String tag = sceneFile.getName().replace(".scene.json", "");

        // the pictures the scene's things name: the sets painted, the added ones decoded
        Map<String, int[]> sizes = new HashMap<>();
        Map<String, File> files = new HashMap<>();
        org.json.JSONArray items = sp.scene.items();
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null || "cast".equals(it.optString("kind"))) continue;
            if (it.has("made")) it.put("img", "set:" + it.optString("made"));
            List<String> ids = new ArrayList<>();
            ids.add(it.optString("img", ""));
            org.json.JSONArray loop = it.optJSONArray("frames");
            if (loop != null && loop.length() > 0) ids.set(0, loop.optString(0, ids.get(0)));
            for (String id : ids) {
                if (id.isEmpty() || sizes.containsKey(id)) continue;
                Bitmap b = id.startsWith("set:") ? SetPaint.paint(id.substring(4)) : decode(sp.pictures.get(id));
                if (b == null) continue;
                File f = new File(assetsDir, "scene-" + tag + "-" + id.replaceAll("[^A-Za-z0-9]+", "_") + ".png");
                try (FileOutputStream out = new FileOutputStream(f)) {
                    b.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                sizes.put(id, new int[]{b.getWidth(), b.getHeight()});
                files.put(id, f);
                b.recycle();
            }
        }

        // the cast: each one's character, its take, and the box it fills at rest
        Map<String, SceneToStudio.Cast> cast = new HashMap<>();
        Map<String, CharacterLoader.Loaded> loaded = new HashMap<>();
        Map<String, String> refs = new HashMap<>();
        Map<String, Double> takeLength = new HashMap<>();
        long length = 0;
        for (JSONObject it : sp.scene.cast()) {
            String id = it.optString("id");
            String ref = sp.characters.containsKey(id) && !sp.unreadable.contains(id) ? CharacterLoader.sceneRef(sceneFile.getAbsolutePath(), id)
                    : "pip".equals(it.optString("stock")) ? CharacterLoader.assetRef(CharacterAssets.PIP)
                    : "topps".equals(it.optString("stock")) ? CharacterLoader.assetRef(CharacterAssets.TOPPS) : null;
            CharacterLoader.Loaded l = ref == null ? null : CharacterLoader.load(c, ref);
            if (l == null || l.doc.w <= 0 || l.doc.h <= 0) continue;
            loaded.put(id, l);
            refs.put(id, ref);
            double[] box = SolverPoser.restBox(l.doc, new CharacterPictures(l.doc, l.beside));
            cast.put(id, new SceneToStudio.Cast(l.doc.w, l.doc.h, box, l.doc.json.optJSONObject("settings")));
            Take t = sp.takes.get(id);
            if (t != null && t.n > 0) {
                length = Math.max(length, TakeClock.lengthMs(t));
                takeLength.put(id, TakeClock.lengthMs(t) / 1000.0);
            }
        }
        // the camera lane, the wind and the haze, played as the room plays the whole scene (item 4); the lane can make it longer
        SceneMotion.Result motion = SceneMotion.bake(sp.scene, sizes, cast, takeLength);
        length = Math.max(length, Math.round(motion.length * 1000));
        if (length <= 0) length = EMPTY_MS;

        List<Layer> out = new ArrayList<>();
        for (SceneToStudio.Layer pl : SceneToStudio.plan(sp.scene, sizes, cast)) {
            JSONObject it = sp.scene.item(pl.id);
            String name = it == null ? "" : it.optString("name", "");
            if (pl.img != null) {
                File f = files.get(pl.img);
                if (f != null) out.add(new Layer(pl, name, f, null, motion.layers.get(pl.id)));
                continue;
            }
            CharacterLoader.Loaded l = loaded.get(pl.id);
            Take t = sp.takes.get(pl.id);
            if (t == null || t.n <= 0) {
                t = new Take();
                t.n = (int) Math.max(1, length * Take.FPS / 1000);
            }
            StudioCharacter.Prepared p = StudioCharacter.prepareLoaded(c, refs.get(pl.id), l, t, voiceOf(sp, pl.id, l, t), "scene-" + tag + "-" + pl.id, assetsDir);
            if (p != null) out.add(new Layer(pl, name.isEmpty() ? p.name : name, p.picture, p, motion.layers.get(pl.id)));
        }
        return new Prepared(sp.scene.name(), sp.scene.shape(), length, out);
    }

    /**
     * The voice that plays with a cast member's take: the one its take carries in the scene file, else the character's own take.voice when
     * that take is the same length as the scene's take of it (the same take, so the voice lines up with its lanes). Null: silent.
     */
    static JSONObject voiceOf(SceneFile.Parsed sp, String id, CharacterLoader.Loaded l, Take sceneTake) {
        JSONObject v = sp.voices.get(id);
        if (v != null && cc.joycreator.avatar.perform.TakeVoiceFile.read(v) != null) return v;
        JSONObject own = l.doc.json.optJSONObject("take");
        if (own == null || own.optInt("n", -1) != sceneTake.n || !sp.takes.containsKey(id)) return null;
        JSONObject ov = own.optJSONObject("voice");
        return ov != null && cc.joycreator.avatar.perform.TakeVoiceFile.read(ov) != null ? ov : null;
    }

    private static Bitmap decode(String data) {
        if (data == null) return null;
        int comma = data.indexOf(',');
        if (!data.startsWith("data:") || comma < 0) return null;
        try {
            byte[] raw = Base64.decode(data.substring(comma + 1), Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(raw, 0, raw.length);
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }
}
