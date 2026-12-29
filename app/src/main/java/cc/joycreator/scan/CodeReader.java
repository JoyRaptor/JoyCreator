package cc.joycreator.scan;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Finds a QR code or barcode in what the camera sees or in a picture. Knows nothing of Android; null: there is none. */
public final class CodeReader {

    public static final List<BarcodeFormat> KINDS = Collections.unmodifiableList(Arrays.asList(
            BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417,
            BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
            BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93));

    /** A picture is not looked at smaller than this. */
    private static final int LEAST = 150;

    private CodeReader() { }

    /** One upright picture of the camera, by its brightness. */
    public static Result frame(byte[] luma, int w, int h) {
        return look(new PlanarYUVLuminanceSource(luma, w, h, 0, 0, w, h, false));
    }

    /** The same for one of many: each is looked at as it is, and in turn also white on black or lying on its side. */
    public static Result frame(byte[] luma, int w, int h, long nth) {
        Result r = frame(luma, w, h);
        if (r != null) return r;
        if (nth % 2 == 0) return look(new PlanarYUVLuminanceSource(luma, w, h, 0, 0, w, h, false).invert());
        return frame(upright(ByteBuffer.wrap(luma), w, w, h, 90), h, w);
    }

    /** A picture, which has time: as it is, white on black and on its side; then smaller and smaller, which takes out the grain. */
    public static Result picture(int[] dots, int w, int h) {
        while (true) {
            Result r = once(dots, w, h);
            if (r != null || Math.max(w, h) < 2 * LEAST) return r;
            dots = half(dots, w, h);
            w /= 2;
            h /= 2;
            if (w == 0 || h == 0) return null;
        }
    }

    /** Each dot the middle of four. */
    private static int[] half(int[] dots, int w, int h) {
        int to = w / 2, high = h / 2;
        int[] out = new int[to * high];
        for (int y = 0; y < high; y++) for (int x = 0; x < to; x++) {
            int at = 2 * y * w + 2 * x, sum = 0;
            for (int d : new int[]{dots[at], dots[at + 1], dots[at + w], dots[at + w + 1]}) sum += (d >> 16 & 255) + 2 * (d >> 8 & 255) + (d & 255);
            out[y * to + x] = 0xFF000000 | sum / 16 * 0x010101;
        }
        return out;
    }

    private static Result once(int[] dots, int w, int h) {
        LuminanceSource up = new RGBLuminanceSource(w, h, dots);
        Result r = look(up);
        if (r == null) r = look(up.invert());
        if (r != null) return r;
        int[] side = new int[dots.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) side[x * h + h - 1 - y] = dots[y * w + x];
        return look(new RGBLuminanceSource(h, w, side));
    }

    /** Light and shade judged place by place, which suits a QR code in the shadow; then as a whole, which suits thin bars. */
    private static Result look(LuminanceSource s) {
        Map<DecodeHintType, Object> how = new EnumMap<>(DecodeHintType.class);
        how.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        how.put(DecodeHintType.POSSIBLE_FORMATS, KINDS);
        MultiFormatReader reader = new MultiFormatReader();
        reader.setHints(how);
        for (int i = 0; i < 2; i++) {
            try {
                return reader.decodeWithState(new BinaryBitmap(i == 0 ? new HybridBinarizer(s) : new GlobalHistogramBinarizer(s)));
            } catch (NotFoundException none) {
                reader.reset();
            } catch (RuntimeException broken) {         // a torn code can send the reader over an edge
                reader.reset();
            }
        }
        return null;
    }

    /**
     * The camera's brightness without the slack at the end of its rows, turned clockwise by {@code turn} (0, 90, 180, 270):
     * the reader of thin bars wants them upright. {@code w} and {@code h} are as the camera gives them.
     */
    public static byte[] upright(ByteBuffer luma, int stride, int w, int h, int turn) {
        byte[] out = new byte[w * h], row = new byte[w];
        ByteBuffer from = luma.duplicate();
        for (int y = 0; y < h; y++) {
            from.position(y * stride);
            from.get(row, 0, w);
            // where the row begins once turned, and how far apart its dots then are
            int at, step;
            if (turn == 90) { at = h - 1 - y; step = h; }
            else if (turn == 180) { at = (h - y) * w - 1; step = -1; }
            else if (turn == 270) { at = (w - 1) * h + y; step = -h; }
            else { at = y * w; step = 1; }
            for (int x = 0; x < w; x++, at += step) out[at] = row[x];
        }
        return out;
    }
}
