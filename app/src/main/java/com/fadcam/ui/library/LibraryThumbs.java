package com.fadcam.ui.library;

import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.RequestOptions;
import com.bumptech.glide.request.target.Target;
import com.bumptech.glide.signature.ObjectKey;
import com.fadcam.R;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.text.FontLibrary;

import java.io.File;

/**
 * The picture on a card, through Glide (already the app's image loader: it recycles with the list,
 * caches, and draws a video's frame as readily as a photo's pixels).
 *
 * <p>Until a picture lands, and wherever there is none, the kind's glyph shows, so a missing file is
 * never an error on the screen. The glyph steps aside once the picture is in, because a sprite
 * sheet's transparent pixels would otherwise show it through. A font draws its own specimen.</p>
 */
public final class LibraryThumbs {

    /** One second in: a recording's first frame is very often black (the lobby's rule too). */
    private static final long FRAME_US = 1_000_000L;

    private LibraryThumbs() {}

    /**
     * @param picture the image view, laid over {@code glyph}
     * @param glyph   the kind's glyph (or a font's specimen), shown wherever the picture is not
     * @param sizePx  the longest side to decode at
     */
    public static void bind(@NonNull LibraryItem it, @NonNull ImageView picture, @NonNull TextView glyph,
                     int sizePx) {
        Glide.with(picture).clear(picture);
        picture.setImageDrawable(null);
        picture.setTag(null);
        com.fadcam.vislab.room.LookStripPictures.forget(picture);   // a look's still on its way is not this item's
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        glyph.setTypeface(SheetKit.icons(glyph.getContext()));
        // A supply with no picture of its own still says what it is: a brush, a grade, a pack (W1-P085).
        SupplyGroup shelf = SupplyGroup.of(it);
        LibraryKindArt.show(glyph, shelf != null ? null : it.kind, shelf != null ? shelf.glyph : LibraryKindStyle.glyph(it.kind));   // ICON-a
        glyph.setVisibility(View.VISIBLE);

        if (it.fileKind == FileKind.FONT && it.fontPath != null) {
            Typeface face = FontLibrary.typefaceForFile(it.fontPath);
            if (face != null) {
                // The font's name drawn in itself, then the longest sample line it can fully draw.
                android.graphics.Paint probe = new android.graphics.Paint();
                probe.setTypeface(face);
                String sample = LibraryFontSample.line(cp -> probe.hasGlyph(new String(Character.toChars(cp))));
                if (sample == null) return;   // draws none of it: keep the kind's glyph, not boxes
                glyph.setTypeface(face);
                glyph.setText(LibraryFontSample.tileText(it.name, sample));
            }
            return;
        }
        if (LibraryPreviewPlan.styleOf(it) == LibraryPreviewPlan.Style.WAVEFORM) {
            bindWaveform(it, picture, glyph);
            return;
        }
        LibraryPreviewPlan.Style style = LibraryPreviewPlan.styleOf(it);
        if (style == LibraryPreviewPlan.Style.LOOK_STILL) {
            bindLook(it, picture, glyph);
            return;
        }
        if (style == LibraryPreviewPlan.Style.SWATCHES || style == LibraryPreviewPlan.Style.PAPER
                || style == LibraryPreviewPlan.Style.BRUSH_STROKE) {
            bindSupply(it, style, picture, glyph);
            return;

        }
        if (LibraryPreviewPlan.styleOf(it) == LibraryPreviewPlan.Style.CLIP_LOOP) {
            // The still (first frame) loads as usual underneath; the loop swaps in once its few frames are read.
            bindClip(it, picture, glyph, sizePx);
        }
        Object model = modelOf(it.thumb);
        if (model == null) return;
        if (it.thumbSheet != null && com.fadcam.joyfolder.SheetName.parse(it.thumbSheet) != null) {
            bindSheet(it, model, picture, glyph, sizePx);
            return;
        }
        RequestOptions o = new RequestOptions()
                .centerCrop()
                .override(sizePx, sizePx)
                .frame(FRAME_US)
                // A drawing's thumbnail is redrawn in place as the drawing changes.
                .signature(new ObjectKey(it.thumb + "|" + it.modified))
                .dontAnimate();
        Glide.with(picture).load(model).apply(o).listener(new RequestListener<Drawable>() {
            @Override
            public boolean onLoadFailed(@Nullable GlideException e, Object m,
                                        @NonNull Target<Drawable> t, boolean first) {
                return false;
            }

            @Override
            public boolean onResourceReady(@NonNull Drawable d, @NonNull Object m, Target<Drawable> t,
                                           @NonNull DataSource s, boolean first) {
                glyph.setVisibility(View.INVISIBLE);
                return false;
            }
        }).into(picture);
    }

    /**
     * A moving picture: the whole sheet, played a frame at a time ({@link SheetDrawable}; it plays only while
     * the card is on screen). Cards crop it like any picture.
     */
    private static void bindSheet(@NonNull LibraryItem it, @NonNull Object model, @NonNull ImageView picture,
                                  @NonNull TextView glyph, int sizePx) {
        // R3-LIB-01: the whole sheet, but only as large as its cells need: the card's size times the grid, so every
        // frame still has the card's own resolution (fitted to the card's size, the whole sheet would shrink every
        // frame with it). A 4096 px sheet of 8 x 8 cells for a 128 px card decodes at about 1024 px, not 4096.
        com.fadcam.joyfolder.SheetName grid = com.fadcam.joyfolder.SheetName.parse(it.thumbSheet);
        int cell = Math.max(1, sizePx);
        int w = grid == null ? Target.SIZE_ORIGINAL : Math.max(cell, grid.cols * cell);
        int h = grid == null ? Target.SIZE_ORIGINAL : Math.max(cell, grid.rows * cell);
        Glide.with(picture).asBitmap().load(model)
                .apply(new RequestOptions().signature(new ObjectKey(it.thumb + "|" + it.modified + "|" + w + "x" + h))
                        .dontTransform().override(w, h))
                .into(new com.bumptech.glide.request.target.CustomViewTarget<ImageView, android.graphics.Bitmap>(picture) {
                    @Override
                    public void onResourceReady(@NonNull android.graphics.Bitmap bmp,
                                                @Nullable com.bumptech.glide.request.transition.Transition<? super android.graphics.Bitmap> t) {
                        SheetDrawable d = SheetDrawable.of(bmp, it.thumbSheet);
                        if (d == null) return;
                        com.fadcam.FLog.d("LibraryThumbs", "sheet card " + it.thumbSheet + " decoded " + bmp.getWidth() + "x"
                                + bmp.getHeight() + " (" + (bmp.getByteCount() >> 10) + " KiB), asked for " + w + "x" + h);
                        view.setImageDrawable(d);
                        glyph.setVisibility(View.INVISIBLE);
                        if (view.isShown()) d.start();
                    }

                    @Override
                    public void onLoadFailed(@Nullable Drawable errorDrawable) {
                    }

                    @Override
                    protected void onResourceCleared(@Nullable Drawable placeholder) {
                        Drawable d = view.getDrawable();
                        if (d instanceof SheetDrawable) ((SheetDrawable) d).stop();
                        view.setImageDrawable(null);
                    }
                });
    }

    private static final android.util.LruCache<String, float[]> WAVES = new android.util.LruCache<>(200);
    private static com.fadcam.ui.faditor.util.AudioExtractor extractor;
    private static final int BARS = 28;

    /** An audio tile: the glyph shows while the loudness is read (once; kept in memory and, for files, on disk). */
    private static void bindWaveform(@NonNull LibraryItem it, @NonNull ImageView picture, @NonNull TextView glyph) {
        final String key = LibraryPreviewPlan.cacheKey(it.uri, it.modified, it.size, BARS);
        picture.setTag(key);
        float[] have = WAVES.get(key);
        if (have != null) {
            showWaves(have, it, picture, glyph);
            return;
        }
        if (extractor == null) extractor = new com.fadcam.ui.faditor.util.AudioExtractor(picture.getContext());
        extractor.generateWaveform(Uri.parse(it.uri), new com.fadcam.ui.faditor.util.AudioExtractor.WaveformCallback() {
            @Override
            public void onWaveformReady(@NonNull int[] wave) {
                float[] bars = LibraryPreviewPlan.bars(wave, BARS);
                WAVES.put(key, bars);
                if (key.equals(picture.getTag())) showWaves(bars, it, picture, glyph);
            }

            @Override
            public void onError(@NonNull Exception error) {
            }
        });
    }

    private static void showWaves(@NonNull float[] bars, @NonNull LibraryItem it, @NonNull ImageView picture,
                                  @NonNull TextView glyph) {
        android.content.Context c = picture.getContext();
        boolean slow = android.provider.Settings.Global.getFloat(c.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        int[] pair = LibraryKindStyle.colours(c, it.kind);
        picture.setScaleType(ImageView.ScaleType.FIT_XY);
        WaveformDrawable d = new WaveformDrawable(bars, 0xFF1E1F22, pair[0], 0xFFFFFFFF, slow);
        picture.setImageDrawable(d);
        glyph.setVisibility(View.INVISIBLE);
        if (picture.isShown()) d.start();
    }

    private static final android.util.LruCache<String, String> SUPPLY_TEXT = new android.util.LruCache<>(200);
    private static final java.util.concurrent.ExecutorService SUPPLY_READER =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    /** A supply file is a few hundred bytes of JSON; anything bigger is not one, so it is never read whole. */
    private static final int SUPPLY_MAX_BYTES = 64 * 1024;

    /** A MusicScape look: the glyph shows until the look has drawn itself (kept in memory and in the app's cache). */
    private static void bindLook(@NonNull LibraryItem it, @NonNull ImageView picture, @NonNull TextView glyph) {
        final String key = LibraryPreviewPlan.cacheKey(it.uri, it.modified, it.size, 0);
        picture.setTag(key);
        final android.content.Context c = picture.getContext().getApplicationContext();
        SUPPLY_READER.execute(() -> {
            String have = SUPPLY_TEXT.get(key);
            String text = have != null ? have : readText(c, it.uri);
            if (text == null) return;
            SUPPLY_TEXT.put(key, text);
            picture.post(() -> {
                if (!key.equals(picture.getTag())) return;
                com.fadcam.vislab.room.LookStripPictures.showKept(c, text, picture, () -> glyph.setVisibility(View.INVISIBLE));
            });
        });
    }

    /** A palette, paper or brush tile: the glyph shows while the small file is read once (kept in memory), then its own look. */
    private static void bindSupply(@NonNull LibraryItem it, @NonNull LibraryPreviewPlan.Style style,
                                   @NonNull ImageView picture, @NonNull TextView glyph) {
        final String key = LibraryPreviewPlan.cacheKey(it.uri, it.modified, it.size, 0);
        picture.setTag(key);
        String have = SUPPLY_TEXT.get(key);
        if (have != null) {
            showSupply(have, style, it, picture, glyph);
            return;
        }
        final android.content.Context c = picture.getContext().getApplicationContext();
        SUPPLY_READER.execute(() -> {
            String text = readText(c, it.uri);
            if (text == null) return;
            SUPPLY_TEXT.put(key, text);
            picture.post(() -> {
                if (key.equals(picture.getTag())) showSupply(text, style, it, picture, glyph);

            });
        });
    }

    private static final java.util.concurrent.ExecutorService CLIP_POOL =
            java.util.concurrent.Executors.newFixedThreadPool(2);

    /**
     * A sprite clip's card: up to {@link LibraryPreviewPlan#MAX_TILE_FRAMES} frames read off the main thread at the
     * card's size, then played as a loop. A recycled card is guarded by a tag, so a late loop never lands on the
     * wrong card. If a frame cannot be read the still stays.
     */
    private static void bindClip(@NonNull LibraryItem it, @NonNull ImageView picture, @NonNull TextView glyph,
                                 int sizePx) {
        final String tag = "clip:" + it.key + "|" + it.modified + "|" + sizePx;
        picture.setTag(tag);
        final java.util.List<String> all = it.clipFrames;
        final java.util.List<Integer> picks = LibraryPreviewPlan.pickFrames(all.size(), LibraryPreviewPlan.MAX_TILE_FRAMES);
        final android.content.Context c = picture.getContext().getApplicationContext();
        final boolean slow = android.provider.Settings.Global.getFloat(c.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        final long delay = LibraryPreviewPlan.frameDelayMs(LibraryPreviewPlan.clipFps(it.clipFps), slow, false);
        CLIP_POOL.execute(() -> {
            java.util.List<android.graphics.Bitmap> bmps = new java.util.ArrayList<>();
            for (int i : picks) {
                if (!tag.equals(picture.getTag())) return;
                Object m = modelOf(all.get(i));
                if (m == null) continue;
                try {
                    bmps.add(Glide.with(c).asBitmap().load(m).override(sizePx, sizePx).submit().get());
                } catch (Exception e) {
                    // an unreadable frame is left out; the clip plays the rest
                }
            }
            if (bmps.size() < 2) return;
            picture.post(() -> {
                if (!tag.equals(picture.getTag())) return;
                // The still may still be loading; cancel it so it cannot land on top of the loop.
                Glide.with(c).clear(picture);
                ClipDrawable d = new ClipDrawable(bmps, delay);
                picture.setImageDrawable(d);
                glyph.setVisibility(View.INVISIBLE);
                if (picture.isShown()) d.start();
            });
        });
    }

    @Nullable
    private static String readText(@NonNull android.content.Context c, @NonNull String uri) {
        try (java.io.InputStream in = c.getContentResolver().openInputStream(Uri.parse(uri))) {
            if (in == null) return null;
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0 && out.size() < SUPPLY_MAX_BYTES) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) {
            return null;   // the glyph stays: a file that cannot be read is never an error on a tile
        }
    }

    private static void showSupply(@NonNull String text, @NonNull LibraryPreviewPlan.Style style, @NonNull LibraryItem it,
                                   @NonNull ImageView picture, @NonNull TextView glyph) {
        int[] colours = style == LibraryPreviewPlan.Style.SWATCHES ? SupplySwatch.colours(text, 12) : new int[0];
        if (style == LibraryPreviewPlan.Style.SWATCHES && colours.length == 0) return;   // nothing to show: keep the glyph
        int[] pair = LibraryKindStyle.colours(picture.getContext(), it.kind);
        int base = style == LibraryPreviewPlan.Style.PAPER ? SupplySwatch.paperColour(text) : 0xFF1E1F22;
        float width = style == LibraryPreviewPlan.Style.BRUSH_STROKE ? SupplySwatch.brushWidth(text) : 0f;
        picture.setScaleType(ImageView.ScaleType.FIT_XY);
        picture.setImageDrawable(new SupplyDrawable(style, colours, base, pair[0], width));
        glyph.setVisibility(View.INVISIBLE);
    }

    /** A content:// or file:// link, or an absolute path, as something Glide can open. */
    @Nullable
    private static Object modelOf(@Nullable String thumb) {
        if (thumb == null || thumb.isEmpty()) return null;
        if (thumb.startsWith("/")) return new File(thumb);
        return Uri.parse(thumb);
    }
}
