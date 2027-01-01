package com.fadcam.ui.lobby;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * What the lobby showed last, as words that can be put away and read back: so the next start of the app paints the person's own
 * work in its first picture, not "Nothing edited yet" until the phone has been read (12-23). Plain data, no Android
 * ({@code tools/jvm-harness/run-lobbynote.sh}); {@link LobbyMemory} keeps it.
 */
final class LobbyNote {

    private static final int VERSION = 1;
    /** More projects or drawings than this are not remembered; the first picture then says a smaller number for a moment. */
    private static final int MOST = 500;

    static final class Project {
        String id, name, video, cover;
        /** {@code used}: last in hand on this phone, looked at or worked on. */
        long created, modified, used;
    }

    static final class Drawing {
        String file, name, thumb;
        long modified;
    }

    /** One card of the Recent work row. */
    static final class Card {
        String kind, name, thumb, project, drawing, category;
        long when;
        boolean image;
        LibraryItem part;
    }

    final List<Project> projects = new ArrayList<>();
    final List<Drawing> drawings = new ArrayList<>();
    final List<Card> cards = new ArrayList<>();
    int libraryItems = -1;
    boolean folderAway, filmed;

    String write() {
        try {
            JSONObject o = new JSONObject().put("v", VERSION).put("items", libraryItems).put("away", folderAway).put("filmed", filmed);
            JSONArray a = new JSONArray();
            for (Project p : projects.subList(0, Math.min(MOST, projects.size()))) {
                a.put(new JSONObject().putOpt("id", p.id).putOpt("name", p.name).putOpt("video", p.video).putOpt("cover", p.cover)
                        .put("created", p.created).put("modified", p.modified).put("used", p.used));
            }
            o.put("projects", a);
            a = new JSONArray();
            for (Drawing d : drawings.subList(0, Math.min(MOST, drawings.size()))) {
                a.put(new JSONObject().putOpt("file", d.file).putOpt("name", d.name).putOpt("thumb", d.thumb).put("modified", d.modified));
            }
            o.put("drawings", a);
            a = new JSONArray();
            for (Card c : cards) {
                JSONObject j = new JSONObject().putOpt("kind", c.kind).putOpt("name", c.name).putOpt("thumb", c.thumb).putOpt("project", c.project)
                        .putOpt("drawing", c.drawing).putOpt("category", c.category).put("when", c.when).put("image", c.image);
                if (c.part != null) j.put("part", part(c.part));
                a.put(j);
            }
            return o.put("cards", a).toString();
        } catch (JSONException e) {
            return "";
        }
    }

    /** The note {@link #write} made, or null when it is not one (cut short, from another version). */
    static LobbyNote read(String text) {
        try {
            JSONObject o = new JSONObject(text);
            if (o.optInt("v") != VERSION) return null;
            LobbyNote n = new LobbyNote();
            n.libraryItems = o.getInt("items");
            n.folderAway = o.getBoolean("away");
            n.filmed = o.getBoolean("filmed");
            JSONArray a = o.getJSONArray("projects");
            for (int i = 0; i < a.length(); i++) {
                JSONObject j = a.getJSONObject(i);
                Project p = new Project();
                p.id = j.getString("id");
                p.name = j.getString("name");
                p.video = say(j, "video");
                p.cover = say(j, "cover");
                p.created = j.getLong("created");
                p.modified = j.getLong("modified");
                p.used = j.optLong("used", p.modified);
                n.projects.add(p);
            }
            a = o.getJSONArray("drawings");
            for (int i = 0; i < a.length(); i++) {
                JSONObject j = a.getJSONObject(i);
                Drawing d = new Drawing();
                d.file = j.getString("file");
                d.name = j.getString("name");
                d.thumb = say(j, "thumb");
                d.modified = j.getLong("modified");
                n.drawings.add(d);
            }
            a = o.getJSONArray("cards");
            for (int i = 0; i < a.length(); i++) {
                JSONObject j = a.getJSONObject(i);
                Card c = new Card();
                c.kind = j.getString("kind");
                c.name = j.getString("name");
                c.thumb = say(j, "thumb");
                c.project = say(j, "project");
                c.drawing = say(j, "drawing");
                c.category = say(j, "category");
                c.when = j.getLong("when");
                c.image = j.getBoolean("image");
                if (j.has("part")) c.part = part(j.getJSONObject("part"));
                n.cards.add(c);
            }
            return n;
        } catch (JSONException | IllegalArgumentException e) {   // cut short, or a kind this version does not know
            return null;
        }
    }

    private static String say(JSONObject j, String key) {
        return j.isNull(key) ? null : j.optString(key, null);
    }

    /** Everything a card shows a sheet, character or look by. */
    private static JSONObject part(LibraryItem it) throws JSONException {
        return new JSONObject().put("key", it.key).put("kind", it.kind.name()).put("name", it.name).put("modified", it.modified).put("size", it.size)
                .put("shared", it.sharedIn).putOpt("file", it.fileKind == null ? null : it.fileKind.name()).putOpt("fileName", it.fileName)
                .putOpt("uri", it.uri).putOpt("thumb", it.thumb).putOpt("sheet", it.thumbSheet).putOpt("path", it.folderPath)
                .putOpt("project", it.projectId).putOpt("parent", it.parentName).putOpt("part", it.partId).putOpt("avatar", it.avatarDir)
                .put("builtIn", it.builtIn).put("inPack", it.inPack);
    }

    private static LibraryItem part(JSONObject j) throws JSONException {
        LibraryItem it = new LibraryItem(j.getString("key"), LibraryKind.valueOf(j.getString("kind")), j.getString("name"), j.getLong("modified"),
                j.getLong("size"), j.getBoolean("shared"));
        String file = say(j, "file");
        it.fileKind = file == null ? null : FileKind.valueOf(file);
        it.fileName = say(j, "fileName");
        it.uri = say(j, "uri");
        it.thumb = say(j, "thumb");
        it.thumbSheet = say(j, "sheet");
        it.folderPath = say(j, "path");
        it.projectId = say(j, "project");
        it.parentName = say(j, "parent");
        it.partId = say(j, "part");
        it.avatarDir = say(j, "avatar");
        it.builtIn = j.getBoolean("builtIn");
        it.inPack = j.getBoolean("inPack");
        return it;
    }
}
