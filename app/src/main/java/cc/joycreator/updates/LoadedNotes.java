package cc.joycreator.updates;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Release notes ready to draw: the blocks and their pictures. Both loaders block. */
final class LoadedNotes {

    private static final String TAG = "LoadedNotes";
    private static final String FOLDER = "changelog/";
    private static final String OFFLINE_FILE = FOLDER + "main.md";
    private static final int MAX_PICTURE_PX = 1440;

    @NonNull final List<NotesBlock> blocks;
    @NonNull final Map<String, Bitmap> pictures;

    private LoadedNotes(@NonNull List<NotesBlock> blocks, @NonNull Map<String, Bitmap> pictures) {
        this.blocks = blocks;
        this.pictures = pictures;
    }

    /** The notes shipped in the app, or null. */
    @Nullable
    static LoadedNotes offline(@NonNull AssetManager assets) {
        try (InputStream in = assets.open(OFFLINE_FILE)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return of(assets, out.toString("UTF-8"));
        } catch (IOException e) {
            FLog.w(TAG, "The shipped release notes could not be read", e);
            return null;
        }
    }

    /** The newest notes from the repository, or null. */
    @Nullable
    static LoadedNotes online(@NonNull AssetManager assets) {
        String markdown = Updates.onlineNotes();
        return markdown == null ? null : of(assets, markdown);
    }

    @Nullable
    private static LoadedNotes of(AssetManager assets, String markdown) {
        List<NotesBlock> blocks = NotesParser.parse(markdown);
        if (blocks.isEmpty()) return null;
        Map<String, Bitmap> pictures = new HashMap<>();
        for (NotesBlock block : blocks) {
            if (block.kind != NotesBlock.Kind.PICTURE) continue;
            Bitmap bitmap = decode(assets, FOLDER + block.picture);
            if (bitmap != null) pictures.put(block.picture, bitmap);
        }
        return new LoadedNotes(blocks, pictures);
    }

    /** Null when the file is missing or is not a picture; the notes then simply go without it. */
    @Nullable
    private static Bitmap decode(AssetManager assets, String path) {
        try {
            BitmapFactory.Options size = new BitmapFactory.Options();
            size.inJustDecodeBounds = true;
            try (InputStream in = assets.open(path)) {
                BitmapFactory.decodeStream(in, null, size);
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 1;
            while (Math.max(size.outWidth, size.outHeight) / options.inSampleSize > MAX_PICTURE_PX) {
                options.inSampleSize *= 2;
            }
            try (InputStream in = assets.open(path)) {
                return BitmapFactory.decodeStream(in, null, options);
            }
        } catch (IOException e) {
            FLog.w(TAG, "No picture " + path);
            return null;
        }
    }
}
