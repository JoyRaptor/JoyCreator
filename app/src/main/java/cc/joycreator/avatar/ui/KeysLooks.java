package cc.joycreator.avatar.ui;

import android.content.Context;
import android.view.View;
import android.widget.Toast;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.Looks;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.PoseKeys;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.TakeRecorder;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The room's half of AVA-j: pose keys dropped on the take and saved looks, kept through the room's own checked edits. Every change is one
 * named undo step: a key dropped or removed is written with the take ({@code commitTake}, as a recorded pass is; a key dropped during a
 * pass belongs to that pass's step), a look saved, worn, renamed or removed is a {@link RoomEdit} step on the character's file. The
 * buttons and the mood a look keeps are the performance's, set live; wearing marks its step in the file ({@link Looks#wearStep}) and
 * {@link Looks.Ledger} puts the buttons and mood from before (Undo) or after (Redo) back with it: one press, one step, all of it.
 */
public final class KeysLooks implements PoseKeyBar.Host, LooksShelf.Host {

    /** The room's checked edit: one named undo step (false when refused). */
    public interface Edits {
        boolean apply(String name, RoomEdit.Change change);
    }

    private final Context c;
    private final Supplier<CharacterDoc> character;
    private final Inputs inputs;
    private final Edits edits;
    private final Consumer<String> commitTake;
    private LooksShelf stageShelf;
    private java.lang.ref.WeakReference<LooksShelf> menuShelf;
    private final Looks.Ledger ledger = new Looks.Ledger();

    /**
     * @param commitTake writes the recorder's take into the character as one named undo step (the room's {@code commitTake})
     */
    public KeysLooks(Context c, Supplier<CharacterDoc> character, Inputs inputs, Edits edits, Consumer<String> commitTake) {
        this.c = c;
        this.character = character;
        this.inputs = inputs;
        this.edits = edits;
        this.commitTake = commitTake;
    }

    // ── pose keys ─────────────────────────────────────────────────────────────────────────────────

    @Override
    public Inputs inputs() {
        return inputs;
    }

    @Override
    public void dropKey(PoseKeys.Key k) {
        TakeRecorder rec = inputs.recorder;
        Take t = rec.take();
        if (rec.recording()) {                                                // into the pass, at this moment: the pass's own step keeps it
            if (t == null) return;
            k.t = rec.clock();
            PoseKeys.insert(t.keys, k);
            return;
        }
        if (t == null || t.n == 0) {
            JoyToast.makeText(c, R.string.avatar_kl_need_take, Toast.LENGTH_SHORT).show();
            return;
        }
        k.t = Math.max(0, Math.min(rec.clock(), t.seconds()));
        PoseKeys.insert(t.keys, k);
        commitTake.accept(c.getString(R.string.avatar_kl_step_drop, k.name));
        Take now = rec.take();
        if (now != null) rec.scrubTo(k.t);                                    // the playhead's frame, with the pose on it
    }

    @Override
    public void removeKey(int index) {
        TakeRecorder rec = inputs.recorder;
        Take t = rec.take();
        if (rec.recording() || t == null || index < 0 || index >= t.keys.size()) return;
        String name = t.keys.get(index).name;
        PoseKeys.remove(t.keys, index);
        commitTake.accept(c.getString(R.string.avatar_kl_step_remove, name));
    }

    // ── looks ─────────────────────────────────────────────────────────────────────────────────────

    @Override
    public CharacterDoc character() {
        return character.get();
    }

    @Override
    public List<String> buttonsOn() {
        List<String> on = new ArrayList<>();
        CharacterDoc d = character.get();
        JSONArray tr = d == null ? null : d.json.optJSONArray("triggers");
        for (int i = 0; tr != null && i < tr.length(); i++) {
            JSONObject t = tr.optJSONObject(i);
            if (t != null && inputs.isOn(t.optString("id"))) on.add(t.optString("id"));
        }
        return on;
    }

    @Override
    public String mood() {
        return inputs.moodName();
    }

    @Override
    public void saveLook() {
        saveLook(null);
    }

    /** As above, called {@code asked} (null: the next free name); what it is called, or null when it was not saved. */
    public String saveLook(String asked) {
        CharacterDoc d = character.get();
        if (d == null) return null;
        final String name = asked != null && !Looks.named(d.json, asked) ? asked : asked != null ? Looks.nextName(d.json, asked) : Looks.nextName(d.json, c.getString(R.string.avatar_kl_look_base));
        final List<String> on = buttonsOn();
        final String mood = mood();
        if (!edits.apply(c.getString(R.string.avatar_kl_step_save_look, name), doc -> Looks.add(doc.json, Looks.capture(doc.json, name, on, mood)))) return null;
        JoyToast.makeText(c, c.getString(R.string.avatar_kl_look_saved, name), Toast.LENGTH_SHORT).show();
        return name;
    }

    @Override
    public void wear(String lookId) {
        CharacterDoc d = character.get();
        JSONObject look = d == null ? null : Looks.find(d.json, lookId);
        if (look == null) return;
        final JSONObject worn;
        try {
            worn = new JSONObject(look.toString());
        } catch (org.json.JSONException e) {
            return;
        }
        // one press, ONE undo step that takes it all off: the layers and drawings are the file's step; the buttons and mood before and
        // after go in the ledger under the step's token, written into that same step, so Undo and Redo put them back too (edited())
        Looks.Live before = new Looks.Live(buttonsOn(), mood());
        String m = Looks.mood(worn);
        Looks.Live after = new Looks.Live(Looks.onButtons(d.json, worn), m != null ? m : before.mood);
        String prev = Looks.wornStep(d.json);
        final String token = ledger.record(prev, before, after);
        if (!edits.apply(c.getString(R.string.avatar_kl_step_wear, worn.optString("name")), doc -> Looks.wearStep(doc.json, worn, token))) {
            ledger.refused(prev);
            return;
        }
        putLive(after);
        refreshShelves();                                                      // (the ring moves to the worn card)
    }

    /** The buttons exactly as {@code l} has them, and its mood. */
    private void putLive(Looks.Live l) {
        CharacterDoc now = character.get();
        if (now == null || l == null) return;
        JSONArray tr = now.json.optJSONArray("triggers");
        for (int i = 0; tr != null && i < tr.length(); i++) {
            JSONObject t = tr.optJSONObject(i);
            if (t != null) inputs.setButton(t.optString("id"), l.on.contains(t.optString("id")));
        }
        if (l.mood != null) inputs.mood(l.mood, System.currentTimeMillis());
    }

    @Override
    public void renameLook(String lookId, String name) {
        CharacterDoc d = character.get();
        JSONObject look = d == null ? null : Looks.find(d.json, lookId);
        if (look == null || name == null || name.trim().isEmpty()) return;
        edits.apply(c.getString(R.string.avatar_kl_step_rename_look, look.optString("name")), doc -> Looks.rename(doc.json, lookId, name));
    }

    @Override
    public void removeLook(String lookId) {
        CharacterDoc d = character.get();
        JSONObject look = d == null ? null : Looks.find(d.json, lookId);
        if (look == null) return;
        edits.apply(c.getString(R.string.avatar_kl_step_remove_look, look.optString("name")), doc -> Looks.remove(doc.json, lookId));
    }

    // ── the shelves ───────────────────────────────────────────────────────────────────────────────

    /** The stage's folded shelf (made once; the room places it on the stage). */
    public LooksShelf stageShelf() {
        if (stageShelf == null) stageShelf = new LooksShelf(c, this, true, null);
        return stageShelf;
    }

    /** A Menu's shelf, open; {@code close} closes the Menu after a look is worn. */
    public View menuShelf(Context ctx, Runnable close) {
        LooksShelf s = new LooksShelf(ctx, this, false, close);
        menuShelf = new java.lang.ref.WeakReference<>(s);
        return s;
    }

    /** The stage's shelf shows on Perform only (folded until its caret is tapped). */
    public void stageShown(boolean shown) {
        if (stageShelf == null) return;
        stageShelf.setVisibility(shown ? View.VISIBLE : View.GONE);
        if (!shown) stageShelf.setOpen(false);
    }

    /** The character changed (a step, an undo, another character): the open shelves draw their cards again. */
    public void edited() {
        CharacterDoc d = character.get();
        if (d != null) putLive(ledger.changed(Looks.wornStep(d.json)));       // an undo or redo of a wear: its buttons and mood too
        refreshShelves();
    }

    private void refreshShelves() {
        if (stageShelf != null) stageShelf.refresh();
        LooksShelf m = menuShelf == null ? null : menuShelf.get();
        if (m != null && m.isAttachedToWindow()) m.refresh();
    }
}
