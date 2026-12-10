package com.fadcam.ui.faditor.ai.joybot;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.ByteArrayOutputStream;

import cc.joycreator.joybrush.android.HandsException;
import cc.joycreator.joybrush.android.JoybotHands;

/**
 * BOT4-d: the open JoyBrush drawing as a reference for a picture job, and the result put back into it.
 * The selection's box when something is selected, else the painted part, with its paper (as Export makes it),
 * scaled so its long side is at most {@link PictureRefs#MAX_SIDE} and sent as a PNG data: URL.
 */
public final class JoybotDrawingRef {

    private JoybotDrawingRef() {}

    /** True when a JoyBrush drawing is open to lend its picture (the chat may be anywhere). */
    public static boolean open() {
        return JoybotHands.isOpen();
    }

    /** The drawing's revision now ({@link JoybotHands#revision()}), or null when none is open. Blocking (UI read). */
    @WorkerThread
    @Nullable
    public static String revision() {
        return JoybotHands.isOpen() ? JoybotHands.revision() : null;
    }

    /** A reference made from the drawing. */
    public static final class Ref {
        @NonNull public final String url;
        /** True when the selection's box was used (else the painted part). */
        public final boolean selection;
        Ref(@NonNull String url, boolean selection) { this.url = url; this.selection = selection; }
    }

    /** The drawing as a reference. Blocking: waits for JoyBrush's snapshot. */
    @WorkerThread
    @NonNull
    public static Ref make() throws JoybotPictures.Problem {
        String box = JoybotHands.selectionBox();
        JoybotHands.Picture pic;
        try {
            pic = JoybotHands.picture(box, true);
        } catch (HandsException e) {
            throw new JoybotPictures.Problem(e.getMessage() == null ? "I couldn't take a picture of the drawing." : e.getMessage());
        }
        byte[] png = pic.getPng();
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(png, 0, png.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new JoybotPictures.Problem("The drawing's picture came back empty.");
        int[] size = PictureRefs.fit(bounds.outWidth, bounds.outHeight, PictureRefs.MAX_SIDE);
        if (size[0] == bounds.outWidth && size[1] == bounds.outHeight) {
            return new Ref(PictureRefs.dataUrl(png, "image/png"), box != null);
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = PictureRefs.sampleSize(bounds.outWidth, bounds.outHeight, PictureRefs.MAX_SIDE);
        Bitmap big = null, small = null;
        try {
            big = BitmapFactory.decodeByteArray(png, 0, png.length, o);
            if (big == null) throw new JoybotPictures.Problem("The drawing's picture couldn't be read.");
            small = big.getWidth() == size[0] && big.getHeight() == size[1] ? big
                    : Bitmap.createScaledBitmap(big, size[0], size[1], true);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.PNG, 100, out);
            return new Ref(PictureRefs.dataUrl(out.toByteArray(), "image/png"), box != null);
        } catch (OutOfMemoryError e) {
            throw new JoybotPictures.Problem("This phone ran short of memory shrinking the drawing; select a smaller part and try again.");
        } finally {
            if (small != null && small != big) small.recycle();
            if (big != null) big.recycle();
        }
    }

    /**
     * Put a finished picture into the open drawing on its own new layer named after [subject], through JoyBrush's place
     * path (Select's Paste; the layer and the paste are one Undo). Never replaces anything. Blocking.
     */
    @WorkerThread
    @NonNull
    public static String place(@NonNull byte[] bytes, @NonNull String subject) throws JoybotPictures.Problem {
        Bitmap b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        if (b == null) throw new JoybotPictures.Problem("The picture couldn't be read.");
        try {
            return JoybotHands.placePicture(b, JoybotPictures.nameFor(subject), null, "joybot:picture-" + java.util.UUID.randomUUID());
        } catch (HandsException e) {
            throw new JoybotPictures.Problem(e.getMessage() == null ? "JoyBrush couldn't take the picture." : e.getMessage());
        } finally {
            b.recycle();
        }
    }
}
