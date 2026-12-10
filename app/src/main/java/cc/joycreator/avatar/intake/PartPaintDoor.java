package cc.joycreator.avatar.intake;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.util.Log;
import android.widget.Toast;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.ui.RoleNames;
import cc.joycreator.avatar.ui.RoomEdit;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * AVA-k, the owner's idea (tasks/jobs/AVA-1_avatar_studio_redesign.md): a part in hand, "Paint in JoyBrush". Its picture, at
 * its own pixel size, becomes a JoyBrush drawing that remembers the character and the part ({@code StudioReturn}); JoyBrush's
 * "Back to Avatar Studio" hands the painting to {@link JoyBrushPartReturnActivity}, which keeps it in {@link #waiting} and
 * brings the room forward; the room {@link #take}s it and puts it in the part's place as ONE undo step ({@link PartPaint}).
 * The same shape as Studio's picture round trip (StudioFramePaint, JoyBrushBoardImportActivity).
 */
public final class PartPaintDoor {
    private static final String TAG = "AvatarRoom";

    private PartPaintDoor() {}

    /** Where paintings back from JoyBrush wait for the room (app storage: a closed app never loses one). */
    public static File waiting(Context c) {
        return new File(c.getFilesDir(), "avatar-painted");
    }

    /** What the room lends the door while it puts paintings in. Main thread. */
    public interface Room {
        /** The character file on the stage now (null: not saved, or a scene's character). */
        String characterPath();

        RoomEdit edit();

        /** A painting is in: show that part. */
        void landed(String partId);

        /** Save the character now; {@code done} gets its path, or null when it could not be saved. */
        void save(java.util.function.Consumer<String> done);
    }

    // ── going ──────────────────────────────────────────────────────────────────────────────────────

    /**
     * Main thread, after the character was saved to {@code characterPath} (null: it could not be, and nothing is sent). Picture
     * node {@code artId} of {@code doc} opens in JoyBrush as a new drawing.
     */
    public static void send(Activity from, CharacterDoc doc, String characterPath, String artId) {
        if (characterPath == null) {
            JoyToast.error(from, R.string.avatar_part_paint_not_saved, Toast.LENGTH_LONG).show();
            return;
        }
        CharacterDoc.Node art = doc == null || artId == null ? null : doc.find(artId);
        final String src = art == null ? null : doc.pictures.get(art.img);
        if (src == null || !src.startsWith("data:") || src.indexOf(',') < 0) {
            JoyToast.error(from, R.string.avatar_part_paint_unreadable, Toast.LENGTH_LONG).show();
            return;
        }
        final Context app = from.getApplicationContext();
        final String name = from.getString(R.string.avatar_part_paint_name,
                doc.name.isEmpty() ? from.getString(R.string.avatar_untitled) : doc.name, RoleNames.of(art.role, art.name.isEmpty() ? art.id : art.name));
        final String unreadable = from.getString(R.string.avatar_part_paint_unreadable);
        JoyToast.makeText(from, R.string.avatar_part_paint_working, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Intent open = null;
            String problem = null;
            File png = new File(app.getCacheDir(), "avatar-part-" + UUID.randomUUID() + ".png");
            try {
                if (!writePng(src, png)) problem = unreadable;
                else open = cc.joycreator.joybrush.android.handoff.StudioReturn.drawingFromAvatarPart(app, png, name, characterPath, artId);
                if (problem == null && open == null) problem = app.getString(R.string.studio_addimage_paint_no_drawing);
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "part not sent to JoyBrush", e);
                problem = unreadable;
            } finally {
                //noinspection ResultOfMethodCallIgnored
                png.delete();
            }
            final Intent go = open;
            final String why = problem;
            from.runOnUiThread(() -> {
                if (from.isFinishing() || from.isDestroyed()) return;
                if (go != null) from.startActivity(go);
                else JoyToast.error(from, from.getString(R.string.avatar_part_paint_failed,
                        cc.joycreator.joybrush.android.chrome.PlainWords.forPerson(why)), Toast.LENGTH_LONG).show();
            });
        }, "avatar-part-paint").start();
    }

    /** The picture's own pixels as a PNG file: a PNG's bytes as they are, anything else drawn once into one. */
    private static boolean writePng(String dataUrl, File png) throws IOException {
        byte[] raw = Base64.decode(dataUrl.substring(dataUrl.indexOf(',') + 1), Base64.DEFAULT);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        if (o.outWidth < 1 || o.outHeight < 1) return false;
        try (FileOutputStream out = new FileOutputStream(png)) {
            if ("image/png".equals(o.outMimeType)) {
                out.write(raw);
                return true;
            }
            Bitmap b = BitmapFactory.decodeByteArray(raw, 0, raw.length);
            if (b == null) return false;
            try {
                return b.compress(Bitmap.CompressFormat.PNG, 100, out);
            } finally {
                b.recycle();
            }
        }
    }

    // ── coming back ────────────────────────────────────────────────────────────────────────────────

    private static final class Ready {
        final PartPaintQueue.Entry entry;
        final String dataUrl;
        final int w, h;

        Ready(PartPaintQueue.Entry entry, String dataUrl, int w, int h) {
            this.entry = entry;
            this.dataUrl = dataUrl;
            this.w = w;
            this.h = h;
        }
    }

    /**
     * Main thread (the room's resume, and a character just opened by a door). The paintings waiting for the character on the
     * stage go in, each as one undo step, then the character is saved and only then are they forgotten. Nothing waiting: nothing
     * happens.
     */
    public static void take(Activity room, Room host) {
        final String character = host.characterPath();
        if (character == null || host.edit() == null) return;
        final File dir = waiting(room);
        new Thread(() -> {
            List<PartPaintQueue.Entry> got = PartPaintQueue.take(dir, character);
            if (got.isEmpty()) return;
            List<Ready> ready = new ArrayList<>();
            for (PartPaintQueue.Entry e : got) {
                try {
                    byte[] raw = readAll(e.picture);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
                    if (o.outWidth < 1 || o.outHeight < 1) throw new IOException("not a picture");
                    ready.add(new Ready(e, "data:image/png;base64," + Base64.encodeToString(raw, Base64.NO_WRAP), o.outWidth, o.outHeight));
                } catch (IOException | OutOfMemoryError ex) {
                    Log.w(TAG, "painting not read: " + e.id, ex);
                    PartPaintQueue.giveBack(e);
                }
            }
            room.runOnUiThread(() -> putIn(room, host, character, ready));
        }, "avatar-part-return").start();
    }

    private static void putIn(Activity room, Room host, String character, List<Ready> ready) {
        RoomEdit edit = host.edit();
        if (room.isFinishing() || edit == null || !character.equals(host.characterPath())) {
            for (Ready r : ready) PartPaintQueue.giveBack(r.entry);          // another character came on: they wait for this one
            return;
        }
        final List<PartPaintQueue.Entry> placed = new ArrayList<>();
        String last = null;
        boolean added = false, kept = false;
        for (Ready r : ready) {
            final int[] old = pixels(edit.doc(), r.entry.item);
            final PartPaint.Placed[] at = {null};
            boolean ok = edit.apply(room.getString(R.string.avatar_step_painted_part),
                    d -> at[0] = PartPaint.place(d.json, r.entry.item, r.dataUrl, r.w, r.h, old[0], old[1], r.entry.name, new Random()));
            if (ok && at[0] != null) {
                placed.add(r.entry);
                last = at[0].id;
                added |= !at[0].replaced;
            } else {
                kept = true;
                PartPaintQueue.giveBack(r.entry);
            }
        }
        if (kept) JoyToast.warn(room, R.string.avatar_part_painted_kept, Toast.LENGTH_LONG).show();
        if (placed.isEmpty()) return;
        host.landed(last);
        if (added) JoyToast.warn(room, R.string.avatar_part_painted_added, Toast.LENGTH_LONG).show();
        else JoyToast.done(room, R.string.avatar_part_painted_back, Toast.LENGTH_LONG).show();
        host.save(rel -> {
            for (PartPaintQueue.Entry e : placed) {
                if (rel != null) PartPaintQueue.forget(e);
                else PartPaintQueue.giveBack(e);     // not saved: still waiting (the room's own autosave keeps trying too)
            }
        });
    }

    /** The pixel size of picture node {@code id}'s picture, or {0, 0} (gone, or not readable). */
    private static int[] pixels(CharacterDoc doc, String id) {
        CharacterDoc.Node n = doc == null || id == null ? null : doc.find(id);
        String u = n == null ? null : doc.pictures.get(n.img);
        int comma = u == null || !u.startsWith("data:") ? -1 : u.indexOf(',');
        if (comma < 0) return new int[]{0, 0};
        try {
            byte[] raw = Base64.decode(u.substring(comma + 1), Base64.DEFAULT);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
            return new int[]{Math.max(0, o.outWidth), Math.max(0, o.outHeight)};
        } catch (RuntimeException e) {
            return new int[]{0, 0};
        }
    }

    private static byte[] readAll(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) b.write(buf, 0, n);
            return b.toByteArray();
        }
    }
}
