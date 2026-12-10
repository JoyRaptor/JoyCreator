import cc.joycreator.avatar.file.Tone;

import org.json.JSONArray;
import org.json.JSONObject;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

/**
 * AVA-j2: a look's card shows its colour sets. Tone.stopsOn picks the sets whose buttons the look has on; Tone.recolour is the
 * stage's colour-set shader on still pixels (the wave fully across). Checked on Topps's real pictures and Coral set: his greens
 * turn coral, greys and see-through pixels stay, a look without the button keeps his colours.
 */
public class LookTonesTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) { pass++; System.out.println("PASS " + what); } else { fail++; System.out.println("FAIL " + what); }
    }

    /** {saturated pixels, of them in the hue band [a, b)} (hues in degrees, band may wrap). */
    static int[] band(int[] px, double a, double b) {
        int sat = 0, in = 0;
        for (int c : px) {
            if ((c >>> 24) < 128) continue;
            double[] h = Tone.hsv(c);
            if (h[1] < 0.25 || h[2] < 0.2) continue;
            sat++;
            boolean inside = a <= b ? h[0] >= a && h[0] < b : h[0] >= a || h[0] < b;
            if (inside) in++;
        }
        return new int[]{sat, in};
    }

    public static void main(String[] args) throws Exception {
        JSONObject topps = new JSONObject(new String(Files.readAllBytes(Paths.get("app/src/main/assets/avatar/topps.character.json")), StandardCharsets.UTF_8));
        JSONObject coral = null;
        JSONArray pals = topps.getJSONArray("palettes");
        for (int i = 0; i < pals.length(); i++) if ("Coral".equals(pals.getJSONObject(i).optString("name"))) coral = pals.getJSONObject(i);
        ok(coral != null, "Topps has the Coral colour set");
        String trig = coral.getString("trig");

        List<double[]> on = Tone.stopsOn(topps, Collections.singletonList(trig));
        ok(on.size() == coral.getJSONArray("stops").length(), "Coral's button on: all its stops (" + on.size() + ")");
        ok(Tone.stopsOn(topps, Collections.singletonList("not-a-button")).isEmpty(), "a look without Coral's button: no stops");
        ok(Tone.stopsOn(topps, Collections.emptyList()).isEmpty() && Tone.stopsOn(topps, null).isEmpty(), "no buttons on: no stops");

        // all of Topps's pictures together
        JSONObject pics = topps.getJSONObject("pictures");
        int[] all = new int[0];
        for (String k : pics.keySet()) {
            String src = pics.getString(k);
            int comma = src.indexOf(',');
            if (!src.startsWith("data:") || comma < 0) continue;
            BufferedImage im = javax.imageio.ImageIO.read(new ByteArrayInputStream(Base64.getMimeDecoder().decode(src.substring(comma + 1))));
            if (im == null) continue;
            int[] px = im.getRGB(0, 0, im.getWidth(), im.getHeight(), null, 0, im.getWidth());
            int n = all.length;
            all = Arrays.copyOf(all, n + px.length);
            System.arraycopy(px, 0, all, n, px.length);
        }
        ok(all.length > 1000, "Topps's pictures read (" + all.length + " pixels)");
        int[] plainGreen = band(all, 120, 175);
        int[] toned = all.clone();
        Tone.recolour(toned, on);
        int[] tonedGreen = band(toned, 120, 175), tonedRed = band(toned, 340, 30), plainRed = band(all, 340, 30);
        System.out.println("  plain: " + plainGreen[1] + " green, " + plainRed[1] + " red of " + plainGreen[0] + " coloured; Coral: "
                + tonedGreen[1] + " green, " + tonedRed[1] + " red of " + tonedGreen[0]);
        ok(plainGreen[1] > plainGreen[0] / 5, "plain Topps is largely green");
        ok(tonedGreen[1] < plainGreen[1] / 10, "with Coral his greens are gone");
        ok(tonedRed[1] > plainRed[1] + plainGreen[1] / 2, "...turned coral red");
        boolean alphaKept = true, greysKept = true;
        for (int i = 0; i < all.length; i++) {
            if ((all[i] >>> 24) != (toned[i] >>> 24)) alphaKept = false;
            double[] h = Tone.hsv(all[i]);
            if ((h[1] < 0.06 || h[2] < 0.04) && all[i] != toned[i]) greysKept = false;    // (the shader leaves them: no colour to turn)
        }
        ok(alphaKept, "see-through stays see-through (alpha untouched)");
        ok(greysKept, "greys (under 6% colour) and black keep their colour");
        int[] same = all.clone();
        Tone.recolour(same, Tone.stopsOn(topps, Collections.emptyList()));
        ok(Arrays.equals(same, all), "no colour set on: the pixels are untouched");

        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
