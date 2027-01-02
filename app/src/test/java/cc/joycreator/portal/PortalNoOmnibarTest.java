package cc.joycreator.portal;

import static org.junit.Assert.assertNull;

import org.json.JSONObject;
import org.junit.Test;

/** Another phone's screen has no omnibar: news for one must not close the app. */
public class PortalNoOmnibarTest {
    @Test public void newsForAnOmnibarThatIsNotThereDoesNothing() throws Exception {
        JSONObject d = new JSONObject("{\"to\":\"aa\",\"do\":\"watch\",\"error\":\"That device cannot tell its windows.\",\"app\":\"a\",\"png\":\"\"}");
        for (String name : new String[]{"bar", "bar_icon", "bar_said", "bar_let_go"})
            assertNull(name, PortalOmniDesk.heard(null, name, d));
    }
}
