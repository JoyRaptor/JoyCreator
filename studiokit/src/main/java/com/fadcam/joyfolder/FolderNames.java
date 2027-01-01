package com.fadcam.joyfolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * FOLD-whichfolder (2027-01-01): which Joy Creator folder is this? Somebody who changes to another folder and back must not meet
 * notes about the one in the other. Every folder gets a word of its own on this device, by its address, and by the mark that lies
 * in it when it has one. Where that is not sure the folder gets a new word: then what is noted of any other counts as the past
 * only, and both versions of a work are kept. Nothing is written into the folder for it. Pure Java.
 */
public final class FolderNames {

    /** The mark's file, made where the deleted are looked for ({@code Mirrored}), never here. */
    private static final String MARK = JoyFolder.HIDDEN + "/folder-mark.json";

    private static final class Entry {
        final String address, tree;
        String name, mark;

        Entry(String address, String tree, String name, String mark) {
            this.address = address;
            this.tree = tree;
            this.name = name;
            this.mark = mark;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    /** The name of the folder that was in use when folders got names; "": there was none; null: not asked yet. */
    private String before;

    /** @param json what {@link #toJson} gave; null or unreadable: no folder has a name yet */
    public FolderNames(String json) {
        if (json == null) return;
        try {
            JsonObject all = JsonParser.parseString(json).getAsJsonObject();
            if (all.has("before")) before = all.get("before").getAsString();
            for (JsonElement e : all.getAsJsonArray("folders")) {
                JsonObject o = e.getAsJsonObject();
                entries.add(new Entry(o.get("address").getAsString(), o.get("tree").getAsString(), o.get("name").getAsString(),
                        o.has("mark") ? o.get("mark").getAsString() : null));
            }
        } catch (RuntimeException damaged) {
            entries.clear();
            before = "";   // then it is not known either which one that was
        }
    }

    public String toJson() {
        JsonArray all = new JsonArray();
        for (Entry e : entries) {
            JsonObject o = new JsonObject();
            o.addProperty("address", e.address);
            o.addProperty("tree", e.tree);
            o.addProperty("name", e.name);
            if (e.mark != null) o.addProperty("mark", e.mark);
            all.add(o);
        }
        JsonObject o = new JsonObject();
        if (before != null) o.addProperty("before", before);
        o.add("folders", all);
        return o.toString();
    }

    /** One address for one place: the Documents shortcut is spelled out, and capitals do not count on the phone's storage. */
    public static String address(String authority, String docId) {
        String disk = "com.android.externalstorage.documents".equals(authority) ? StorageIds.diskPath(docId) : null;
        return disk != null ? disk.toLowerCase(java.util.Locale.ROOT) : authority + "|" + docId;
    }

    /** The folder's mark; null when there is none, "" when it can't be read. */
    public static String markIn(JoyFs fs) {
        try {
            if (fs.stat(MARK) == null) return null;
            byte[] data = PackShelf.readAll(fs, MARK);
            return JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject().get("mark").getAsString();
        } catch (IOException | RuntimeException unread) {
            return "";
        }
    }

    /**
     * The name of the folder at {@code address}.
     *
     * @param mark       {@link #markIn}
     * @param surelyGone asked of the address (as a tree) of another folder with this mark: is there certainly nothing there any
     *                   more, so that this is that one renamed? Out of reach is not gone.
     */
    public String name(String address, String tree, String mark, Predicate<String> surelyGone) {
        Entry here = at(address);
        if (here != null) {
            if (mark == null) return here.name;   // never marked, or cleaned away: the address counts
            if (mark.isEmpty()) return "";        // can't be told now
            if (here.mark != null && !here.mark.equals(mark)) here.name = word();   // made anew, or two marks met in the sync
            here.mark = mark;
            return here.name;
        }
        Entry was = null;
        if (mark != null && !mark.isEmpty()) {
            int like = 0;
            for (Entry e : entries) if (mark.equals(e.mark)) { was = e; like++; }
            if (like != 1 || !surelyGone.test(was.tree)) was = null;   // a copy made by hand, or not to be told
        }
        if (was != null) entries.remove(was);
        here = new Entry(address, tree, was != null ? was.name : word(), mark == null || mark.isEmpty() ? null : mark);
        entries.add(here);
        return here.name;
    }

    /**
     * The name of the folder that notes without one are about: the one that lay at {@code address} when this was first asked. Ask
     * before {@link #name}. It stays that folder's, whatever lies there later.
     */
    public String before(String address, String tree) {
        if (before != null) return before;
        if (address == null) return before = "";
        Entry e = at(address);
        if (e == null) entries.add(e = new Entry(address, tree, word(), null));
        return before = e.name;
    }

    private Entry at(String address) {
        for (Entry e : entries) if (e.address.equals(address)) return e;
        return null;
    }

    private static String word() {
        return UUID.randomUUID().toString().substring(0, 13);
    }
}
