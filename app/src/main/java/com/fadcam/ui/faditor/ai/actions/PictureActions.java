package com.fadcam.ui.faditor.ai.actions;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.CutOut;
import com.fadcam.ui.faditor.ai.joybot.JoybotPictures;
import com.fadcam.ui.library.LibraryItem;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;

/**
 * Pictures as ingredients (owner, 12-09): Joybot's tools that work ON a picture so our rooms can use it. First: the cut-out,
 * which takes a picture's plain background away ({@link CutOut}) and keeps the result as a NEW see-through PNG beside it in
 * the Joy Creator folder (the original is never touched, so there is nothing to undo). Honest by measurement: a result that
 * took almost nothing or almost everything is refused in words, not saved as if it worked.
 */
final class PictureActions {
    private PictureActions() { }

    private static final String FAMILY = "pictures";
    /** Larger pictures are read at a lower size first, so a phone never holds a 50-megapixel array. */
    private static final int MAX_SIDE = 2048;

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("cut_out_picture", "Cut a picture out of its background")
                .help("Takes the plain background off a picture from the Library and saves the subject as a NEW see-through"
                        + " PNG beside it (\"<name> cut out.png\"); the original stays. Works on a plain or nearly plain"
                        + " background (a generated picture asked for on a flat colour, a drawing on paper, a logo on white);"
                        + " a busy photo background is refused honestly. item: its name or key from list_library."
                        + " background: #RRGGBB to cut that colour instead of the edge's colour. tolerance 0-1 (default 0.12):"
                        + " raise it for an uneven background. keep_specks=true keeps small separate bits."
                        + " To make art from a generated picture: ask the picture model for a plain flat background, cut it out,"
                        + " then trace it (joybrush_trace) or place it.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Library › a picture")
                .text("item", true, "The picture's name, or its key from list_library")
                .color("background", false, "#RRGGBB to cut instead of the colour round the edge")
                .number("tolerance", false, "0-1, how close to the background a colour may be (default 0.12)", 0.0, 1.0)
                .flag("keep_specks", false, "true keeps small separate bits")
                .build(), PictureActions::cutOut);

        // BOT4-d (12-09): a picture designed as SVG, drawn here: no paid picture model, exact shapes and colours.
        r.add(ActionSpec.of("design_picture", "Design a picture as SVG")
                .help("Draws a picture YOU design as SVG (a logo, badge, icon, geometric poster, simple diagram) and keeps it as a"
                        + " see-through PNG in the Library; free, no picture model. Write plain SVG with a viewBox: rect, circle,"
                        + " ellipse, line, polyline, polygon, path, text, g; fill, stroke, stroke-width, opacity, transform. A"
                        + " gradient fills with its first colour; filters, masks, clip paths and images are skipped (the reply"
                        + " names them). size: the longest side in px (default 1024, at most 2048). keep_svg=true also keeps the"
                        + " .svg file. Then place it in a drawing (joybrush_place_picture) or a video, or trace it into lines.")
                .wing("APP", FAMILY).effect(Effect.EDIT)
                .where("Library")
                .text("svg", true, "The whole SVG document, <svg viewBox=\"...\">...</svg>")
                .text("name", true, "A readable name for the picture")
                .number("size", false, "Longest side in px (default 1024)", 64.0, 2048.0)
                .flag("keep_svg", false, "true also keeps the .svg file beside the PNG")
                .build(), PictureActions::design);
    }

    @NonNull
    private static ActionResult design(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String svg = a.str("svg"), name = a.str("name");
        if (svg == null || svg.trim().isEmpty()) throw new ActionError("Write the picture as SVG in svg.");
        if (name == null || name.trim().isEmpty()) throw new ActionError("Give the picture a name.");
        Double size = a.num("size");
        com.fadcam.ui.faditor.ai.joybot.SvgPicture.Result drawn;
        try {
            drawn = com.fadcam.ui.faditor.ai.joybot.SvgPicture.render(svg, size == null ? 1024 : (int) Math.round(size));
        } catch (com.fadcam.ui.faditor.ai.joybot.SvgPicture.Problem p) {
            throw new ActionError(p.getMessage());
        }
        int w = drawn.bitmap.getWidth(), h = drawn.bitmap.getHeight();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        drawn.bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes);
        drawn.bitmap.recycle();
        JoybotPictures.Saved saved;
        String svgWhere = "";
        try {
            saved = JoybotPictures.saveBytes(ctx.app, ctx.projectId, bytes.toByteArray(), "image/png", name.trim());
            if (Boolean.TRUE.equals(a.bool("keep_svg"))) {
                svgWhere = " and the SVG as " + com.fadcam.ui.faditor.ai.joybot.JoybotFiles.keep(ctx.app, ctx.projectId,
                        new java.io.ByteArrayInputStream(svg.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                        name.trim(), "svg", "SVG").where();
            }
        } catch (JoybotPictures.Problem p) {
            throw new ActionError(p.getMessage());
        }
        return ActionResult.changed("Drew " + drawn.shapes + (drawn.shapes == 1 ? " shape" : " shapes") + " and kept the picture as "
                + saved.where() + svgWhere + ", " + w + "×" + h + " px, see-through around the shapes."
                + (drawn.skipped.isEmpty() ? "" : " Skipped: " + String.join(", ", drawn.skipped) + "."), new java.util.ArrayList<>());
    }

    /** A Library picture by name or key, and the picture itself (read at most {@link #MAX_SIDE}). For other families too. */
    static final class Found {
        @NonNull final LibraryItem item;
        @NonNull final Bitmap bitmap;
        Found(@NonNull LibraryItem item, @NonNull Bitmap bitmap) { this.item = item; this.bitmap = bitmap; }
        /** Its name without the file ending. */
        @NonNull String base() { return item.name.replaceAll("(?i)\\.(png|jpe?g|webp|gif|bmp|heic)$", ""); }
    }

    @NonNull
    static Found libraryPicture(@NonNull AppCtx ctx, @Nullable String ref, @NonNull String whatFor) throws ActionError {
        if (ref == null || ref.trim().isEmpty()) throw new ActionError("Which picture? Give its name or its key from list_library.");
        List<LibraryItem> all = LibraryActions.readLibrary(ctx.app);
        LibraryItem it = LibraryActions.find(ctx.app, all, ref.trim());
        if (!it.isImage() || it.uri == null || it.uri.isEmpty()) {
            throw new ActionError("“" + it.name + "” isn't a picture. " + whatFor + " work on pictures (PNG, JPEG, WebP).");
        }
        return new Found(it, read(ctx, Uri.parse(it.uri)));
    }

    @NonNull
    private static ActionResult cutOut(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        Found found = libraryPicture(ctx, a.str("item"), "Cut-outs");
        LibraryItem it = found.item;
        Bitmap bmp = found.bitmap;
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        bmp.recycle();
        Double tol = a.num("tolerance");
        Integer bg = a.color("background");
        CutOut.Result res = CutOut.cut(px, w, h, tol == null ? 0.12 : tol, bg == null ? null : bg & 0xFFFFFF,
                Boolean.TRUE.equals(a.bool("keep_specks")));
        String bgHex = String.format(Locale.US, "#%06X", res.background);
        int pct = (int) Math.round(res.cutFraction * 100);
        if (res.cutFraction < 0.03) {
            throw new ActionError("Nothing came off: almost none of “" + it.name + "” is close to " + bgHex
                    + " round the edge. The background may be busy (a photo), or try a higher tolerance or name the background colour.");
        }
        if (res.cutFraction > 0.985) {
            throw new ActionError("That would take away the whole picture (" + pct + "% matched " + bgHex
                    + "). Try a lower tolerance, or name the background colour.");
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(res.argb, 0, w, 0, 0, w, h);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        out.compress(Bitmap.CompressFormat.PNG, 100, bytes);
        out.recycle();
        String base = it.name.replaceAll("(?i)\\.(png|jpe?g|webp|gif|bmp|heic)$", "");
        JoybotPictures.Saved saved;
        try {
            saved = JoybotPictures.saveBytes(ctx.app, ctx.projectId, bytes.toByteArray(), "image/png", base + " cut out");
        } catch (JoybotPictures.Problem p) {
            throw new ActionError(p.getMessage());
        }
        return ActionResult.changed("Cut out: " + pct + "% of the picture was background (" + bgHex + ")"
                + (res.specks > 0 ? ", plus " + res.specks + " stray speck" + (res.specks == 1 ? "" : "s") : "")
                + ". Kept as " + saved.where() + "; the original is unchanged. " + w + "×" + h + " px.",
                new java.util.ArrayList<>());
    }

    /** A camera keeps a photo as the sensor saw it and only notes which way is up: here it is turned that way. */
    @NonNull
    private static Bitmap upright(@NonNull AppCtx ctx, @NonNull Uri uri, @NonNull Bitmap b) {
        int turn = 0;
        try (InputStream in = ctx.app.getContentResolver().openInputStream(uri)) {
            if (in != null) turn = new androidx.exifinterface.media.ExifInterface(in).getRotationDegrees();
        } catch (Exception | LinkageError ignored) {   // no such note in this file: it is as it should be
        }
        if (turn == 0) return b;
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setRotate(turn);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    @NonNull
    private static Bitmap read(@NonNull AppCtx ctx, @NonNull Uri uri) throws ActionError {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = ctx.app.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b;
            try (InputStream in = ctx.app.getContentResolver().openInputStream(uri)) {
                b = BitmapFactory.decodeStream(in, null, o);
            }
            if (b == null) throw new ActionError("I couldn't read that picture.");
            return upright(ctx, uri, b);
        } catch (ActionError e) {
            throw e;
        } catch (Exception e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("I couldn't open that picture", e));
        }
    }
}
