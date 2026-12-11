package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;

/**
 * AVA-q3: a card's section titles fold, as the pilot's (al-cards.js cards.fold). On Topps's left arm (Set up): "Carried by", one of
 * the pilot's seldom-used sections, starts folded with a chevron and its contents hidden; a tap on its title opens it; it stays
 * open when the card is built again (another part, then the arm again); a short section has no fold.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarCardFoldsTest {
    private AvatarRoomActivity room;
    private final StringBuilder log = new StringBuilder("folds\n");

    @Test
    public void sectionTitlesFoldAsThePilots() throws Exception {
        File out = Emu.dir("card-folds");
        Emu.watchMainThread();
        Emu.turn();
        ActivityScenario.launch(AvatarRoomActivity.class);
        try {
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(4000);
            Emu.closeFirstRunDoor(room);
            ui(() -> call("selectStage", 0));
            Emu.sleep(800);
            String arm = idOfRole("armL"), head = idOfRole("head");
            assertTrue("Topps has a left arm and a head", arm != null && head != null);
            ui(() -> { if (!arm.equals(get("inHand"))) room.inHand(arm); });
            Emu.sleep(2000);
            StringBuilder problems = new StringBuilder();

            TextView carried = section("Carried by");
            assertTrue("the arm's card has Carried by:\n" + log, carried != null);
            String s0 = state(carried);
            log.append("Carried by at first: ").append(s0).append('\n');
            if (!s0.startsWith("folded")) problems.append("Carried by does not start folded (").append(s0).append(")\n");
            Emu.save(Emu.screen(), new File(out, "1-arm-folded.png"));
            ui(carried::performClick);
            Emu.sleep(800);
            String s1 = state(carried);
            log.append("after a tap: ").append(s1).append('\n');
            if (!s1.startsWith("open")) problems.append("a tap on Carried by did not open it (").append(s1).append(")\n");

            ui(() -> room.inHand(head));                                    // another card, then the arm's again
            Emu.sleep(1500);
            ui(() -> room.inHand(arm));
            Emu.sleep(2000);
            TextView again = section("Carried by");
            String s2 = again == null ? "missing" : state(again);
            log.append("the arm again: ").append(s2).append('\n');
            if (!s2.startsWith("open")) problems.append("Carried by did not stay open (").append(s2).append(")\n");
            Emu.save(Emu.screen(), new File(out, "2-arm-open-kept.png"));

            int plain = 0;
            for (TextView t : sections()) if (state(t).startsWith("plain")) plain++;
            log.append("titles with no fold: ").append(plain).append('\n');
            if (plain == 0) problems.append("every title folds; a short section should simply be there\n");

            Log.i(Emu.TAG, "FOLDS\n" + log);
            assertTrue(problems + "\n" + log, problems.length() == 0);
        } finally {
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    /** "plain", or "open"/"folded" with whether its first view is shown and the chevron is there. */
    private String state(TextView lab) {
        String[] r = new String[1];
        ui(() -> {
            Object body = lab.getTag(com.fadcam.R.id.avatar_fold_body);
            if (body == null) { r[0] = "plain"; return; }
            boolean open = !Boolean.FALSE.equals(lab.getTag(com.fadcam.R.id.avatar_fold_open));
            View first = ((List<?>) body).isEmpty() ? null : (View) ((List<?>) body).get(0);
            boolean chevron = lab.getCompoundDrawablesRelative()[0] != null;
            r[0] = (open ? "open" : "folded") + (first == null ? "" : first.getVisibility() == View.VISIBLE ? ", contents shown" : ", contents hidden")
                    + (chevron ? ", chevron" : ", NO chevron");
            if (open != (first != null && first.getVisibility() == View.VISIBLE) || !chevron) r[0] = "wrong: " + r[0];
        });
        return r[0];
    }

    private TextView section(String title) {
        for (TextView t : sections()) if (String.valueOf(t.getText()).trim().equalsIgnoreCase(title)) return t;
        return null;
    }

    @SuppressWarnings("unchecked")
    private List<TextView> sections() {
        List<TextView>[] r = new List[1];
        ui(() -> {
            try {
                Object parts = get("parts");
                Method m = parts.getClass().getDeclaredMethod("sections");
                m.setAccessible(true);
                r[0] = (List<TextView>) m.invoke(parts);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            StringBuilder b = new StringBuilder("titles:");
            for (TextView t : r[0]) b.append(" [").append(t.getText()).append(']');
            log.append(b).append('\n');
        });
        return r[0];
    }

    private String idOfRole(String role) {
        CharacterDoc doc = (CharacterDoc) get("character");
        List<String> found = new ArrayList<>();
        ui(() -> doc.walk((n, d, p) -> {
            if (role.equals(n.role) && found.isEmpty()) found.add(n.id);
        }));
        return found.isEmpty() ? null : found.get(0);
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private Object get(String name) {
        try {
            for (Class<?> c = room.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(room);
                } catch (NoSuchFieldException ignored) {
                }
            }
            throw new NoSuchFieldException(name);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void call(String name, Object... args) {
        try {
            for (Method m : AvatarRoomActivity.class.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    m.invoke(room, args);
                    return;
                }
            }
            throw new NoSuchMethodException(name);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
