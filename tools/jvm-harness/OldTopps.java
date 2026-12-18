import cc.joycreator.avatar.file.ToppsUpgrade;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * TOPPS-1: the Topps the app shipped until 12-18 (the pilot's 11-19 Topps), rebuilt from the shipped one and
 * assets/avatar/topps.previous.json. The pilot's golden files and numbers were made from him, so the parity tests
 * (CharacterSolverTest, StancesTest) keep comparing the phone's maths with the pilot's on him.
 */
final class OldTopps {
    private OldTopps() {}

    static JSONObject json() throws Exception {
        JSONObject shipped = new JSONObject(read("app/src/main/assets/avatar/topps.character.json"));
        return ToppsUpgrade.previous(shipped, new JSONObject(read("app/src/main/assets/avatar/topps.previous.json")));
    }

    static String text() throws Exception {
        return json().toString();
    }

    private static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }
}
