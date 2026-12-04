import com.fadcam.vislab.model.LayerSwatch;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** PREVIEW-1: a VisLab layer row / saved part shows the colours it will actually draw with. */
public class LayerSwatchTest {
    static int fails = 0;
    static void check(String what, boolean ok) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) fails++; }
    static JsonObject J(String s) { return JsonParser.parseString(s).getAsJsonObject(); }

    public static void main(String[] a) {
        String[] scene = {"#112233", "#223344", "#334455", "#445566", "#556677"};
        int[] c = LayerSwatch.colours(J("{\"type\":\"spectrum\"}"), scene);
        check("a layer with no palette shows the look's five colours", c.length == 5 && c[0] == 0xFF112233 && c[4] == 0xFF556677);
        int[] own = LayerSwatch.colours(J("{\"type\":\"nebula\",\"palette\":[\"#ff0000\",\"#00ff00\"]}"), scene);
        check("a layer palette of its own wins", own[0] == 0xFFFF0000 && own[1] == 0xFF00FF00);
        check("a short palette repeats its last colour to five stops", own.length == 5 && own[4] == 0xFF00FF00);
        int[] none = LayerSwatch.colours(J("{\"type\":\"nebula\"}"), null);
        check("no palette anywhere gives a quiet grey strip, never nothing", none.length == 5 && none[0] == none[4] && none[0] != 0);
        int[] short3 = LayerSwatch.colours(J("{\"palette\":[\"#f00\",\"#0f0\",\"#00f\"]}"), scene);
        check("three-digit hex reads", short3[0] == 0xFFFF0000 && short3[2] == 0xFF0000FF);
        int[] bad = LayerSwatch.colours(J("{\"palette\":[\"nonsense\",\"#ffffff\"]}"), scene);
        check("an unreadable colour falls back to grey, the rest still show", bad[0] != 0 && bad[1] == 0xFFFFFFFF);
        check("own palette is told apart", LayerSwatch.hasOwn(J("{\"palette\":[\"#fff\"]}")) && !LayerSwatch.hasOwn(J("{}")));
        System.out.println(fails == 0 ? "PASS" : "FAILED " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
