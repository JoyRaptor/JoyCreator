package cc.joycreator.avatar;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.Looks;
import cc.joycreator.avatar.file.PartOps;
import cc.joycreator.avatar.file.Stances;
import cc.joycreator.avatar.file.Tone;
import cc.joycreator.avatar.perform.JoybotReach;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.TakeRecorder;
import cc.joycreator.avatar.ui.CardHands;
import cc.joycreator.avatar.ui.SceneHands;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * The rest of Joybot's reach in Avatar Studio (R-AV1 to R-AV4), on the room's thread: the cards' own controls, a part's name and kind,
 * stances, colour sets, looks, takes, and the scene ({@link SceneHands}). Everything goes through the room's own edits, so each change is
 * one named step of its Undo, marked as his. A refusal is an {@link AvatarRoom.No} in words for the person.
 */
final class AvatarHands {
    private final AvatarRoomActivity a;
    private final SceneHands scene;

    AvatarHands(AvatarRoomActivity a) {
        this.a = a;
        this.scene = new SceneHands(a.sceneRoom);
    }

    private static AvatarRoom.No no(String why) {
        return new AvatarRoom.No(why);
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    // ── a change, as his ──

    /** The words (if any) that answer a name the room asks for while he presses; null outside a press. */
    static final class Press {
        final String answer;

        Press(String answer) {
            this.answer = answer;
        }
    }

    private Object characterTop() {
        return a.edit == null ? null : a.edit.top(false);
    }

    private boolean inScene() {
        return a.sceneRoom != null && a.sceneRoom.isOpen() && a.sceneRoom.scene() != null;
    }

    /** Runs {@code change} as his; {@link #stepped} says afterwards whether it made a step. */
    private String as(@Nullable String answer, Supplier<String> change) {
        final Object was = characterTop(), sceneWas = inScene() ? a.sceneRoom.topStep(false) : null;
        final String[] said = {null};
        final cc.joycreator.avatar.scene.Scene s = inScene() ? a.sceneRoom.scene() : null;
        Runnable run = () -> said[0] = change.get();
        Runnable inside = s == null ? run : () -> s.asJoybot(run);
        a.joybotPress = new Press(answer);
        try {
            if (a.edit == null) inside.run();
            else a.edit.asJoybot(inside);
        } catch (SceneHands.Not e) {
            throw no(e.getMessage());
        } finally {
            a.joybotPress = null;
        }
        boolean sceneNow = s != null && a.sceneRoom.scene() == s && a.sceneRoom.topStep(false) != sceneWas;
        stepped = characterTop() != was || sceneNow;
        if (stepped) a.joybotSceneStep = sceneNow ? a.sceneRoom.topStep(false) : null;
        return said[0];
    }

    private boolean stepped;

    /** Whether the last call made a step of Undo. */
    boolean stepped() {
        return stepped;
    }

    private String step(Supplier<String> change) {
        return as(null, change);
    }

    private CharacterDoc character() {
        if (a.character == null) throw no("No character is open.");
        return a.character;
    }

    // ── R-AV1: the cards ──

    /** The part in hand and the stage first, when they are given. */
    private void go(@Nullable String part, @Nullable String stage) {
        if (!blank(stage) && !a.joybotStage(stage)) throw no("No stage called " + stage + ". The stages are Set up, Arrange, Motion and Perform.");
        if (blank(part)) return;
        if (inScene()) {
            try {
                scene.choose(part);
            } catch (SceneHands.Not e) {
                throw no(e.getMessage());
            }
        } else if (a.inHand == null || !part.trim().equalsIgnoreCase(a.inHand)) {
            if (!a.joybotChoose(part)) throw no("No layer or part called " + part + " (avatar_describe lists the parts).");
        }
    }

    private View cardNow() {
        character();
        if (inScene() && !(a.stageIndex == 3 && a.sceneRoom.hand() != null)) return a.sceneRoom.cardView();
        return a.stageIndex < 2 ? a.parts : a.performPanel;
    }

    private String where() {
        CharacterDoc.Node n = a.inHand == null ? null : character().find(a.inHand);
        return a.getString(AvatarRoomActivity.STAGE_NAMES[a.stageIndex]) + (inScene() ? ", the scene" : n == null ? ", nothing in hand" : ", " + label(n) + " in hand");
    }

    private static String label(CharacterDoc.Node n) {
        return n.name.isEmpty() ? n.id : n.name;
    }

    String card(@Nullable String part, @Nullable String stage) {
        go(part, stage);
        String words = CardHands.describe(CardHands.read(cardNow()));
        return where() + ".\n" + (words.isEmpty() ? "This card has nothing to set." : words);
    }

    String control(@NonNull String name, @Nullable String section, @Nullable String value, @Nullable String part, @Nullable String stage) {
        go(part, stage);
        List<CardHands.Control> all = CardHands.read(cardNow()), hits = CardHands.find(all, name, section);
        if (hits.isEmpty()) throw no("This card has no “" + name.trim() + "”" + (blank(section) ? "" : " under " + section.trim()) + " (" + where() + "). avatar_card reads what it has.");
        if (hits.size() > 1) {
            List<String> which = new ArrayList<>();
            for (CardHands.Control c : hits) which.add(c.label + (c.section.isEmpty() ? "" : " (" + c.section + ")"));
            throw no("More than one control fits “" + name.trim() + "”: " + String.join(", ", which) + ". Give its whole name, and the section if two are called the same.");
        }
        final CardHands.Control c = hits.get(0);
        final boolean[] changed = {false};
        as(blank(value) ? null : value.trim(), () -> {
            try {
                changed[0] = CardHands.set(c, value);
            } catch (CardHands.Not e) {
                throw no(e.getMessage());
            }
            return "";
        });
        if (!changed[0]) {
            stepped = false;
            return c.words() + " is already set that way.";
        }
        List<CardHands.Control> now = CardHands.find(CardHands.read(cardNow()), c.label, c.section);
        String words = now.size() == 1 ? now.get(0).words() : c.label;
        return (stepped ? "Done: " : "Pressed: ") + words + "." + (stepped ? "" : " Nothing about the character changed: it is how it is shown, or a window opened for the person to choose in.");
    }

    // ── a part's name, kind and end ──

    private CharacterDoc.Node part(String what) {
        character();
        if (blank(what)) {
            CharacterDoc.Node held = a.inHand == null ? null : a.character.find(a.inHand);
            if (held != null) return held;
            throw no("Which part? avatar_describe lists them.");
        }
        CharacterDoc.Node n = a.byName(what);
        if (n == null) throw no("No layer or part called " + what.trim() + " (avatar_describe lists the parts).");
        return n;
    }

    String partName(String what) {
        return label(part(what));
    }

    String renamePart(String what, String name) {
        if (blank(name)) throw no("What should it be called?");
        CharacterDoc.Node n = part(what);
        String was = label(n);
        if (name.trim().equals(n.name)) return stay(was + " is called that already.");
        return as(name.trim(), () -> {
            a.renameNode(n.id);
            return was + " is called " + name.trim() + " now.";
        });
    }

    String partKind(String what, String kind) {
        CharacterDoc.Node n = part(what);
        String want = JoybotReach.norm(kind);
        String role = null, said = null;
        List<String> names = new ArrayList<>();
        for (String[] c : PartOps.ROLE_CHOICES) {
            String plain = c[1].replaceAll(" \\(.*\\)$", "");
            names.add(plain);
            if (role == null && !want.isEmpty() && (want.equals(JoybotReach.norm(plain)) || want.equals(c[0].toLowerCase(Locale.ROOT)) || want.equals("body") && c[0].equals("torso")
                    || want.equals("nothing") && c[0].equals("prop"))) {
                role = c[0];
                said = plain;
            }
        }
        if (role == null) throw no("A part can be: " + String.join(", ", names) + ".");
        final String r = role, s = said;
        String was = label(n);
        step(() -> {
            a.setRole(n.id, r);
            return "";
        });
        return stepped ? was + " is the character's " + s.toLowerCase(Locale.ROOT) + " now, with that part's pins." : was + " was that already.";
    }

    String removePart(String what) {
        CharacterDoc.Node n = part(what);
        String was = label(n);
        return step(() -> {
            a.removeNodeNow(n.id);
            return was + " is out of the character.";
        });
    }

    private String stay(String words) {
        stepped = false;
        return words;
    }

    // ── R-AV3: stances, colour sets, looks ──

    /** The one entry of a list a name means; refuses in words with what there is. */
    private JSONObject one(@Nullable JSONArray list, @Nullable String asked, String what, String none) {
        List<JSONObject> all = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) if (list.optJSONObject(i) != null) {
            all.add(list.optJSONObject(i));
            names.add(list.optJSONObject(i).optString("name"));
        }
        if (all.isEmpty()) throw no(none);
        if (blank(asked)) throw no("Which " + what + "? " + String.join(", ", names) + ".");
        JoybotReach.Pick p = JoybotReach.pick(asked, names);
        if (p.index >= 0) return all.get(p.index);
        throw no((p.several ? "More than one " + what + " fits " : "This character has no " + what + " called ") + asked.trim() + ". There are: " + String.join(", ", names) + ".");
    }

    private JSONObject stance(@Nullable String asked) {
        if (blank(asked) && a.poseEditing() != null) return Stances.find(character().json, a.poseEditing());
        return one(character().json.optJSONArray("poses"), asked, "stance", "This character has no stances yet. avatar_stance make starts one.");
    }

    String stanceName(@Nullable String asked) {
        return stance(asked).optString("name");
    }

    String stance(String how, @Nullable String name, @Nullable String kind, @Nullable String to) {
        character();
        switch (how) {
            case "make": {
                String k = JoybotReach.norm(kind), key = null;
                List<String> kinds = new ArrayList<>();
                for (String c : Stances.KINDS) {
                    kinds.add(Stances.kindLabel(c));
                    if (k.equals(JoybotReach.norm(c)) || k.equals(JoybotReach.norm(Stances.kindLabel(c)))) key = c;
                }
                boolean fours = k.equals("allfours") || k.equals("fours");
                if (key == null && !fours) throw no("A new stance starts from: " + String.join(", ", kinds) + " or All fours. Give kind.");
                if (fours && (!a.canFours() || Stances.fours(a.character.json) != null)) throw no(Stances.fours(a.character.json) != null ? "It has an all-fours stance already." : "All fours can't be worked out for this character: it needs a body, a head and two arms with pins.");
                String from = key;
                if (a.stageIndex != 1) a.selectStage(1);
                int had = count("poses");
                step(() -> {
                    a.addStanceKind(fours ? "fours" : from);
                    return "";
                });
                if (count("poses") == had) throw no("The stance could not be made.");
                JSONObject p = Stances.find(a.character.json, a.poseEditing());
                String made = p == null ? "The stance" : p.optString("name");
                if (!blank(name) && p != null && !name.trim().equals(made)) {            // its own name, in the same step
                    a.edit.joinNext();
                    a.edit.asJoybot(() -> a.edit.apply(a.edit.undoName(), d -> Stances.rename(d.json, Stances.find(d.json, a.poseEditing()), name.trim())));
                    made = name.trim();
                }
                return made + " is a new stance, shown on Arrange: what is moved now is moved for it only.";
            }
            case "show": {
                if (!blank(name) && JoybotReach.norm(name).startsWith("standing")) {
                    a.editStance(null);
                    return stay("The character is standing.");
                }
                JSONObject p = stance(name);
                if (a.stageIndex != 1) a.selectStage(1);
                a.editStance(p.optString("id"));
                return stay("Showing the stance " + p.optString("name") + " to work on.");
            }
            case "copy":
            case "rename":
            case "remove": {
                JSONObject p = stance(name);
                String was = p.optString("name");
                if (how.equals("rename") && blank(to)) throw no("What should " + was + " be called?");
                if (how.equals("rename") && to.trim().equals(was)) return stay(was + " is called that already.");
                a.editStance(p.optString("id"));
                return as(blank(to) ? null : to.trim(), () -> {
                    a.stanceAction(how);
                    return how.equals("copy") ? "A copy of " + was + " is there, with its own button." : how.equals("rename") ? was + " is called " + to.trim() + " now." : "The stance " + was + " is gone.";
                });
            }
            default:
                throw no("A stance can be made, shown, copied, renamed or removed.");
        }
    }

    private int count(String key) {
        JSONArray l = a.character.json.optJSONArray(key);
        return l == null ? 0 : l.length();
    }

    private JSONObject colours(@Nullable String asked) {
        if (blank(asked) && a.toneTrying() != null) {
            JSONObject t = Tone.find(character().json, a.toneTrying());
            if (t != null) return t;
        }
        return one(character().json.optJSONArray("palettes"), asked, "colour set", "This character has no colour sets yet. avatar_colours make starts one.");
    }

    String coloursName(@Nullable String asked) {
        return colours(asked).optString("name");
    }

    /** {@code changes}: "from colour, to colour" pairs as RGB, in degrees round the wheel. */
    String colours(String how, @Nullable String name, @Nullable String to, @Nullable List<int[]> changes) {
        character();
        switch (how) {
            case "make": {
                if (blank(name)) throw no("What should the colour set be called?");
                if (changes == null || changes.isEmpty()) throw no("Which colours change into which? Give changes, like \"#2060c0 to #c03020\".");
                final String[] made = {null};
                step(() -> {
                    a.toneEdit(a.getString(com.fadcam.R.string.avatar_step_tone_add), d -> {
                        JSONObject p = Tone.add(d, name.trim(), null, new java.util.Random());
                        for (int[] c : changes) {
                            if (!Tone.addStop(p, Tone.hsv(c[0])[0])) break;
                            JSONArray stops = p.getJSONArray("stops");
                            Tone.setStop(stops.getJSONObject(stops.length() - 1), "to", Tone.hsv(c[1])[0]);
                        }
                        made[0] = p.optString("id");
                    });
                    a.toneTry(made[0]);
                    return "";
                });
                if (!stepped) throw no("The colour set could not be made.");
                return "The colour set " + name.trim() + " is there, with its own button, and shown now. Its card on Set up has the finer settings.";
            }
            case "show": {
                if (!blank(name) && JoybotReach.norm(name).matches("own|none|off|itsown.*|usual")) {
                    a.toneTry(null);
                    return stay("The character has its own colours.");
                }
                JSONObject p = colours(name);
                a.toneTry(p.optString("id"));
                return stay("Showing the colour set " + p.optString("name") + ".");
            }
            case "rename": {
                JSONObject p = colours(name);
                String was = p.optString("name");
                if (blank(to)) throw no("What should " + was + " be called?");
                if (to.trim().equals(was)) return stay(was + " is called that already.");
                return as(to.trim(), () -> {
                    a.toneRename(p.optString("id"));
                    return was + " is called " + to.trim() + " now.";
                });
            }
            case "remove": {
                JSONObject p = colours(name);
                String was = p.optString("name"), id = p.optString("id");
                return step(() -> {
                    if (id.equals(a.toneTrying())) a.toneTry(null);
                    a.toneEdit("Remove a colour set", d -> Tone.remove(d, id));
                    return "The colour set " + was + " and its button are gone.";
                });
            }
            default:
                throw no("A colour set can be made, shown, renamed or removed.");
        }
    }

    private JSONObject look(@Nullable String asked) {
        return one(Looks.list(character().json), asked, "look", "This character has no saved looks yet. avatar_look save keeps what it wears now.");
    }

    String lookName(@Nullable String asked) {
        return look(asked).optString("name");
    }

    String look(String how, @Nullable String name, @Nullable String to) {
        character();
        switch (how) {
            case "save":
                return step(() -> {
                    String n = a.keysLooks.saveLook(blank(name) ? null : name.trim());
                    if (n == null) throw no("The look could not be saved.");
                    return "Saved what it wears now as the look " + n + ".";
                });
            case "wear": {
                JSONObject l = look(name);
                step(() -> {
                    a.keysLooks.wear(l.optString("id"));
                    return "";
                });
                return "It wears " + l.optString("name") + (stepped ? " now." : ".");
            }
            case "rename": {
                JSONObject l = look(name);
                String was = l.optString("name");
                if (blank(to)) throw no("What should " + was + " be called?");
                if (to.trim().equals(was)) return stay(was + " is called that already.");
                return step(() -> {
                    a.keysLooks.renameLook(l.optString("id"), to.trim());
                    return was + " is called " + to.trim() + " now.";
                });
            }
            case "remove": {
                JSONObject l = look(name);
                String was = l.optString("name");
                return step(() -> {
                    a.keysLooks.removeLook(l.optString("id"));
                    return "The look " + was + " is gone.";
                });
            }
            default:
                throw no("A look can be saved, worn, renamed or removed.");
        }
    }

    // ── R-AV4: takes ──

    String take(String how) {
        character();
        TakeRecorder rec = a.inputs.recorder;
        Take t = rec.take();
        boolean has = t != null && t.n > 0;
        switch (how) {
            case "record":
                if (rec.recording()) return stay("It is recording already.");
                if (inScene() && a.sceneRoom.hand() == null) throw no("Nobody is in hand in this scene: take someone first (avatar_part_choose).");
                if (a.stageIndex != 3) a.selectStage(3);
                a.toggleRecord();
                if (!rec.recording()) throw no("It could not start recording.");
                return stay("Recording what " + a.characterName() + " does" + (has ? ", over the take there is" : "") + ". avatar_take stop ends it and keeps it.");
            case "stop":
                if (rec.recording()) {
                    step(() -> {
                        a.toggleRecord();
                        return "";
                    });
                    Take k = rec.take();
                    return "Kept the take: " + String.format(Locale.US, "%.1f", k == null ? 0 : k.seconds()) + " seconds.";
                }
                if (rec.playing()) {
                    a.togglePlay();
                    return stay("Stopped.");
                }
                return stay("Nothing is recording or playing.");
            case "play":
                if (rec.recording()) throw no("It is recording. Stop first.");
                if (inScene()) {
                    try {
                        return stay(scene.play(true));
                    } catch (SceneHands.Not e) {
                        throw no(e.getMessage());
                    }
                }
                if (!has) throw no("There is no take yet. avatar_take record makes one.");
                if (a.stageIndex < 2) a.selectStage(3);
                if (!rec.playing()) a.togglePlay();
                return stay("Playing the take, " + String.format(Locale.US, "%.1f", t.seconds()) + " seconds.");
            case "back":
                if (rec.recording()) throw no("It is recording. Stop first.");
                if (!rec.hasPassToTakeBack()) throw no("There is no recording to take back.");
                return step(() -> {
                    a.takeBack();
                    return "The last recording is taken back; what was there before it stands.";
                });
            case "clear":
                if (rec.recording()) throw no("It is recording. Stop first.");
                if (!has) return stay("There is no take to clear.");
                return step(() -> {
                    a.clearTakeNow();
                    return "The take is cleared.";
                });
            default:
                throw no("A take can be recorded, stopped, played, taken back or cleared.");
        }
    }

    // ── R-AV2: scenes ──

    /** Runs one of the scene's acts as his step. */
    String scene(java.util.function.Function<SceneHands, String> act) {
        return step(() -> act.apply(scene));
    }

    String sceneNow() {
        if (!inScene()) return "No scene is open: " + a.characterName() + " stands alone.";
        return scene.describe();
    }

    /** Makes a scene and opens it; its uid. */
    String makeScene(String set, String name) {
        String key;
        try {
            key = SceneHands.setKey(set);
        } catch (SceneHands.Not e) {
            throw no(e.getMessage());
        }
        a.sceneRoom.create(key, name);
        String uid = a.sceneRoom.uidNow();
        if (uid == null) throw no("The scene could not be made.");
        return uid;
    }

    Boolean closeScene() {
        if (!inScene()) return Boolean.FALSE;
        a.sceneRoom.close(true);
        return Boolean.TRUE;
    }
}
