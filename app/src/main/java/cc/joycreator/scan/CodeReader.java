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

    private CodeReader() { }

    /** One upright picture of the camera, by its brightness. */
    public static Result frame(byte[] luma, int w, int h) {
        return look(new PlanarYUVLuminanceSource(luma, w, h, 0, 0, w, h, false));
    }

    /** A picture, which has time: as it is, on its side, and white on black. */
    public static Result picture(int[] dots, int w, int h) {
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
