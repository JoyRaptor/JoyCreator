package com.fadcam.joyfolder;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/** P084 part 2: presets and settings in the folder. The REAL JoyFolder, PresetFiles and SettingsFile on a temp folder. */
public class PresetFilesTest {
    static int pass, fail;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   " + detail); }
    }

    static JsonObject obj(String s) { return JsonParser.parseString(s).getAsJsonObject(); }

    public static void main(String[] a) throws Exception {
        File root = Files.createTempDirectory("presets").toFile();
        try {
            JoyFolder jf = JoyFolder.open(new FileJoyFs(root));
            PresetFiles.Kind G = PresetFiles.Kind.GRADE;

            // first run: the app's presets are written out, one readable file each
            String app = "{\"Warm evening\":{\"exposure\":0.2,\"saturation\":1.1},\"Cold/Blue\":{\"tint\":-0.3}}";
            PresetFiles.Sync s = PresetFiles.sync(jf, G, app, Collections.emptySet());
            check("first sync writes both presets", s.written == 2, "" + s.written);
            check("app keeps both", s.mirrored.size() == 2 && !s.changed, s.mirrored + " " + s.changed);
            check("readable file in Supplies/Looks", jf.fs.stat("Supplies/Looks/Warm evening.grade.json") != null, "");
            String text = new String(Versions.read(jf.fs, "Supplies/Looks/Warm evening.grade.json"), StandardCharsets.UTF_8);
            check("file names the preset and holds its settings", text.contains("\"name\": \"Warm evening\"")
                    && text.contains("\"exposure\": 0.2") && text.contains("\"joyPreset\": \"grade\""), text);
            check("a name with a slash makes a safe file name", PresetFiles.held(jf, G).containsKey("Cold/Blue"), "");
            check("files are Looks (supplies)", FileKind.of("Warm evening.grade.json") == FileKind.LOOK
                    && FileKind.of("x.fx.json") == FileKind.LOOK && FileKind.of("x.textlook.json") == FileKind.LOOK, "");
            check("TextLab looks stay TextLab looks", FileKind.endingOf("x.textlook.json").equals(".textlook.json")
                    && FileKind.endingOf("x.text.json").equals(".text.json"), "");

            // second run, nothing changed: nothing written, nothing changes
            s = PresetFiles.sync(jf, G, app, s.mirrored);
            check("second sync writes nothing", s.written == 0 && !s.changed, s.written + " " + s.changed);

            // edited in the folder: the folder's copy wins
            String rel = PresetFiles.held(jf, G).get("Warm evening").rel;
            jf.writeAtomic(rel, ("{\"joyPreset\":\"grade\",\"name\":\"Warm evening\",\"settings\":{\"exposure\":0.9}}")
                    .getBytes(StandardCharsets.UTF_8));
            s = PresetFiles.sync(jf, G, app, s.mirrored);
            check("an edit in the folder comes in", s.changed && obj(s.blob).getAsJsonObject("Warm evening")
                    .get("exposure").getAsDouble() == 0.9, s.blob);
            app = s.blob;

            // a preset dropped into the folder (another phone): comes in
            jf.writeAtomic("Supplies/Looks/Film.grade.json",
                    "{\"joyPreset\":\"grade\",\"name\":\"Film\",\"settings\":{\"grain\":0.4}}".getBytes(StandardCharsets.UTF_8));
            s = PresetFiles.sync(jf, G, app, s.mirrored);
            check("a preset added in the folder comes in", obj(s.blob).has("Film"), s.blob);
            app = s.blob;

            // deleted in the folder: it stays, unwritten, until GonePass has put it in the Trash (run-foldergone.sh)
            jf.fs.delete(PresetFiles.held(jf, G).get("Cold/Blue").rel);
            s = PresetFiles.sync(jf, G, app, s.mirrored);
            check("a preset deleted in the folder is not dropped without a copy, nor written again", obj(s.blob).has("Cold/Blue") && !s.changed
                    && s.written == 0 && !PresetFiles.held(jf, G).containsKey("Cold/Blue"), s.blob);
            JsonObject without = obj(s.blob);
            without.remove("Cold/Blue");
            app = without.toString();

            // a new one saved in the app after the first run: written through on save, kept
            PresetFiles.save(jf, G, "Night", obj("{\"exposure\":-0.5}"));
            check("save writes the file", PresetFiles.held(jf, G).containsKey("Night"), "");
            PresetFiles.save(jf, G, "Night", obj("{\"exposure\":-0.7}"));
            check("saving again rewrites the same file, no second one", PresetFiles.held(jf, G).size() == 3
                    && PresetFiles.held(jf, G).get("Night").settings.get("exposure").getAsDouble() == -0.7,
                    "" + PresetFiles.held(jf, G).keySet());
            check("the rewrite kept an earlier version", Versions.list(jf.fs, PresetFiles.held(jf, G).get("Night").rel).size() == 1, "");

            // deleted in the app: the file goes to Trash
            int trash = jf.trashItems().size();
            check("delete in the app trashes the file", PresetFiles.remove(jf, G, "Night", System.currentTimeMillis())
                    && !PresetFiles.held(jf, G).containsKey("Night") && jf.trashItems().size() == trash + 1, "");

            // kinds don't mix
            PresetFiles.save(jf, PresetFiles.Kind.FX, "Glow", obj("{\"effects\":[]}"));
            check("an FX preset is not a grade", !PresetFiles.held(jf, G).containsKey("Glow")
                    && PresetFiles.held(jf, PresetFiles.Kind.FX).containsKey("Glow"), "");
            check("a damaged file is skipped, not fatal", skipDamaged(jf), "");
            check("an empty or broken store reads as empty", PresetFiles.parse("not json").size() == 0
                    && PresetFiles.parse(null).size() == 0, "");

            // ── settings ──
            Map<String, Object> prefs = new HashMap<>();
            prefs.put("app_theme", "Midnight");
            prefs.put("video_frame_rate", 30);
            prefs.put("pref_playback_muted", true);
            prefs.put("video_bitrate", 12_000_000L);
            prefs.put("remote_auth_password_hash", "SECRET-HASH");
            prefs.put("remote_auth_sessions", "[{\"token\":\"SECRET\"}]");
            prefs.put("custom_storage_uri", "content://SECRET");
            prefs.put("location_data", "51.5,-0.1");
            prefs.put("opened_video_uris", "content://x");
            prefs.put("video_pos_abc", 1234L);
            prefs.put("audio_input_device_name", "Someone's mic");
            prefs.put("joy_ai_key", "sk-SECRET");
            check("settings are written", SettingsFile.write(jf, prefs), "");
            String st = new String(Versions.read(jf.fs, SettingsFile.FILE), StandardCharsets.UTF_8);
            check("chosen settings are in the file", st.contains("Midnight") && st.contains("video_frame_rate")
                    && st.contains("pref_playback_muted") && st.contains("12000000"), st);
            for (String bad : Arrays.asList("SECRET", "remote_auth", "custom_storage_uri", "location_data", "51.5",
                    "opened_video_uris", "video_pos", "audio_input_device_name", "mic", "joy_ai_key"))
                check("never written: " + bad, !st.contains(bad), "");
            check("unchanged settings are not rewritten", !SettingsFile.write(jf, prefs), "");
            check("settings live hidden, kept no versions", SettingsFile.FILE.startsWith(".joycreator/")
                    && !Versions.keeps(SettingsFile.FILE), "");

            // a fresh install: everything missing comes back typed
            Map<String, Object> back = SettingsFile.missing(jf, new HashSet<>());
            check("a fresh install gets them back, typed", "Midnight".equals(back.get("app_theme"))
                    && Integer.valueOf(30).equals(back.get("video_frame_rate"))
                    && Boolean.TRUE.equals(back.get("pref_playback_muted"))
                    && Long.valueOf(12_000_000L).equals(back.get("video_bitrate")), "" + back);
            // a choice made on this phone is never overwritten
            back = SettingsFile.missing(jf, new HashSet<>(Collections.singletonList("app_theme")));
            check("a setting this phone has is not overwritten", !back.containsKey("app_theme") && back.size() == 3, "" + back);
            // a hand-edited file can't smuggle in a key that isn't allowed
            jf.writeAtomic(SettingsFile.FILE, ("{\"joySettings\":1,\"settings\":{\"remote_auth_password_hash\":"
                    + "{\"type\":\"string\",\"value\":\"x\"},\"app_theme\":{\"type\":\"string\",\"value\":\"Day\"}}}")
                    .getBytes(StandardCharsets.UTF_8));
            back = SettingsFile.missing(jf, new HashSet<>());
            check("a key outside the allow-list is ignored on the way back", !back.containsKey("remote_auth_password_hash")
                    && "Day".equals(back.get("app_theme")), "" + back);
            jf.writeAtomic(SettingsFile.FILE, "garbage".getBytes(StandardCharsets.UTF_8));
            check("a broken settings file brings nothing back", SettingsFile.missing(jf, new HashSet<>()).isEmpty(), "");
            check("no secret key is allowed", !SettingsFile.ALLOWED.contains("remote_auth_password_hash")
                    && !SettingsFile.ALLOWED.contains("custom_storage_uri") && !SettingsFile.ALLOWED.contains("location_data"), "");
        } finally {
            deleteTree(root);
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static boolean skipDamaged(JoyFolder jf) throws Exception {
        jf.writeAtomic("Supplies/Looks/Broken.grade.json", "{oops".getBytes(StandardCharsets.UTF_8));
        boolean ok = PresetFiles.held(jf, PresetFiles.Kind.GRADE).containsKey("Warm evening")
                && !PresetFiles.held(jf, PresetFiles.Kind.GRADE).containsKey("Broken");
        jf.fs.delete("Supplies/Looks/Broken.grade.json");
        return ok;
    }

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
