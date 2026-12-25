package cc.joycreator.avatar.intake;

import android.graphics.Bitmap;

import cc.joycreator.avatar.file.MouthFit;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * A picture of mouths read into drawings, each with its sound (P113), ready for {@link MouthFit}. Slow: off the main thread.
 */
public final class MouthSheet {
    /** A mouth is small on a character: more detail than this only makes the file big. */
    private static final int SIDE = 320;
    /** Fewer drawings than this are no sheet of mouths. */
    private static final int LEAST = 2;

    public final List<MouthFit.Mouth> mouths = new ArrayList<>();
    /** Drawings found; the numbers of those with no sound; sounds without a drawing that a voice needs; sounds whose drawing is only the nearest. */
    public int found;
    public final List<Integer> spare = new ArrayList<>();
    public final List<String> missing = new ArrayList<>(), unsure = new ArrayList<>();

    private MouthSheet() {
    }

    /** {@code named}: the number on the sheet (row by row from 1) to the room's sound, or null. Null when the picture is no sheet of mouths. */
    public static MouthSheet read(Bitmap sheet, int across, int down, Map<Integer, String> named) {
        int w = sheet.getWidth(), h = sheet.getHeight();
        int[] px = new int[w * h];
        sheet.getPixels(px, 0, w, 0, 0, w, h);
        List<MouthSort.Cut> cuts = MouthSort.cut(SheetCutter.read(px, w, h), across, down);
        if (cuts.size() < LEAST) return null;
        MouthSort.Sorted s = MouthSort.sortCuts(cuts, named);
        MouthSheet out = new MouthSheet();
        out.found = cuts.size();
        for (Map.Entry<String, Integer> e : s.of.entrySet()) {
            MouthSort.Cut c = cuts.get(e.getValue());
            Bitmap b = Bitmap.createBitmap(c.piece.px, c.piece.w, c.piece.h, Bitmap.Config.ARGB_8888);
            double k = SIDE / (double) Math.max(b.getWidth(), b.getHeight());
            if (k < 1) {
                Bitmap small = Bitmap.createScaledBitmap(b, Math.max(1, (int) Math.round(b.getWidth() * k)), Math.max(1, (int) Math.round(b.getHeight() * k)), true);
                if (small != b) b.recycle();
                b = small;
            }
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, png);
            b.recycle();
            out.mouths.add(new MouthFit.Mouth(e.getKey(), c.n, "data:image/png;base64," + android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP), c.piece.w, c.piece.h));
        }
        for (int i : s.spare) out.spare.add(cuts.get(i).n);
        for (String q : s.empty) if (MouthSort.NEEDED.contains(q)) out.missing.add(q);
        out.unsure.addAll(s.unsure);
        return out;
    }

    /** "Neutral is 1, Aa is 3 ...", in the order of the sheet. */
    public String which() {
        List<MouthFit.Mouth> l = new ArrayList<>(mouths);
        Collections.sort(l, (a, b) -> Integer.compare(a.n, b.n));
        StringBuilder b = new StringBuilder();
        for (MouthFit.Mouth m : l) b.append(b.length() == 0 ? "" : ", ").append(m.n).append(" is ").append(m.sound);
        return b.toString();
    }
}
