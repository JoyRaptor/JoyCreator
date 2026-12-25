package cc.joycreator.watch;

import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.media.Image;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

/** The camera's picture kept for a moment, so that the camera gets its own back at once: brightness, and colour at half the size. */
public final class CameraPicture {
    public final int width, height;
    /** Brightness, then V and U in turn, without gaps (NV21). */
    private final byte[] all;

    CameraPicture(int width, int height, byte[] nv21) {
        this.width = width;
        this.height = height;
        this.all = nv21;
    }

    /** Null when there is none, or it is not a camera's. */
    @Nullable public static CameraPicture of(@Nullable Image image) {
        if (image == null || image.getFormat() != ImageFormat.YUV_420_888) return null;
        int w = image.getWidth() & ~1, h = image.getHeight() & ~1;
        byte[] all = new byte[w * h * 3 / 2];
        Image.Plane[] planes = image.getPlanes();
        put(planes[0], w, h, all, 0, 1);
        put(planes[2], w / 2, h / 2, all, w * h, 2);
        put(planes[1], w / 2, h / 2, all, w * h + 1, 2);
        return new CameraPicture(w, h, all);
    }

    private static void put(Image.Plane from, int w, int h, byte[] to, int at, int step) {
        ByteBuffer b = from.getBuffer().duplicate();
        int row = from.getRowStride(), pixel = from.getPixelStride(), end = b.limit();
        byte[] line = new byte[(w - 1) * pixel + 1];
        for (int y = 0; y < h; y++) {
            b.position(Math.min(end, y * row));
            int have = Math.min(line.length, b.remaining());
            b.get(line, 0, have);
            for (int x = 0, i = 0; x < w && i < have; x++, i += pixel) to[at + (y * w + x) * step] = line[i];
        }
    }

    /** In colour, halved until the longer side is no longer than {@code longest}. */
    @NonNull public Bitmap bitmap(int longest) {
        int k = 1;
        while (Math.max(width, height) / k > longest) k *= 2;
        int w = width / k, h = height / k;
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int sum = 0;
                for (int j = 0; j < k; j++) for (int i = 0; i < k; i++) sum += all[(y * k + j) * width + x * k + i] & 255;
                int light = sum / (k * k), at = width * height + y * k / 2 * width + x * k / 2 * 2;
                int v = (all[at] & 255) - 128, u = (all[at + 1] & 255) - 128;
                int r = light + (1436 * v >> 10), g = light - (352 * u + 731 * v >> 10), b = light + (1815 * u >> 10);
                out[y * w + x] = 0xFF000000 | step(r) << 16 | step(g) << 8 | step(b);
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
    }

    private static int step(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }

    /** As a JPEG, whole size; null when it could not be made. */
    @Nullable public byte[] jpeg(int quality) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        boolean made = new YuvImage(all, ImageFormat.NV21, width, height, null).compressToJpeg(new Rect(0, 0, width, height), quality, out);
        return made ? out.toByteArray() : null;
    }
}
