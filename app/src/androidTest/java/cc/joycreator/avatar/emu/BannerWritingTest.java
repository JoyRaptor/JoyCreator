package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.text.Layout;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.joyfolder.DocText;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.library.DocEditActivity;

import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Collections;

/**
 * A message on the screen itself, no sheet open, while someone types there: it keeps off the line being written, in the
 * document editor (where it says that very line was not saved), in Joybot's chat and in TitleScreen, and it moves once at
 * most. On a small phone. Pictures: files/avatar-emu/banner-writing.
 */
@RunWith(AndroidJUnit4.class)
public class BannerWritingTest extends MessageChecks {
    private String was;

    @After public void usualLetters() {
        JoyFolderHome.debugAway = false;
        if (was != null) Emu.shell(was.isEmpty() || was.equals("null") ? "settings delete system font_scale" : "settings put system font_scale " + was);
    }

    private void smallPhone() {
        Emu.turn();
        out = Emu.dir("banner-writing");
        was = String.valueOf(Emu.shell("settings get system font_scale")).trim();
        Emu.shell("wm size 720x1280");
        Emu.shell("wm density 320");
        stay(true);
        screenKeyboard();
    }

    @Test public void aDocumentKeepsTheLineBeingWritten() throws Exception {
        AvatarSendToStudioTest.chooseFolder(app, Emu.dir("banner-writing"), log);      // (before the screen gets small: its button must be on it)
        smallPhone();
        for (String size : new String[] {"1.0", "2.0"}) step("document " + size, () -> document(size));
        Assert.assertEquals(log.toString(), 0, fails);
    }

    @Test public void joybotsChatKeepsItsInput() throws Exception {
        smallPhone();
        step("chat 1.0", this::chat);
        Assert.assertEquals(log.toString(), 0, fails);
    }

    @Test public void titleScreenKeepsItsWords() throws Exception {
        smallPhone();
        for (String size : new String[] {"1.0", "2.0"}) step("title " + size, () -> title(size));
        Assert.assertEquals(log.toString(), 0, fails);
    }

    private void document(String size) throws Exception {
        letters(size);
        String[] rel = {null};
        JoyFolderHome.io().submit(() -> {
            JoyFolder jf = folder();
            rel[0] = DocText.create(jf, jf.prepareDir(Placement.What.NEW_WORK, null, null, null), "TEST message over writing", null);
            jf.saveIndex();
            return null;
        }).get();
        DocEditActivity[] room = {null};
        after(() -> {                                                          // (it saves as it closes: closed first, then the file goes)
            JoyFolderHome.debugAway = false;
            if (room[0] != null) ui(() -> { room[0].finish(); return null; });
            Emu.sleep(1500);
            folderDone();
            bin(Collections.singletonList(rel[0]));
        });
        DocEditActivity d = open(DocEditActivity.class, DocEditActivity.intent(app, rel[0]));
        room[0] = d;
        EditText page = (EditText) get(d, "words");
        reach("the document open", () -> page.isEnabled());
        keys(d, page, true);

        // a page written down to the keyboard, and the folder goes away: what the editor itself says then
        StringBuilder many = new StringBuilder("A line of the story");
        for (int i = 2; i <= 40; i++) many.append("\nLine ").append(i).append(" of the story");
        ui(() -> { page.setText(many); page.setSelection(page.length()); return null; });
        Emu.sleep(1200);
        JoyFolderHome.debugAway = true;
        ui(() -> { page.append("s"); return null; });
        message(app.getString(R.string.doc_edit_save_failed));
        settled();
        shot(size + "-document-not-saved");
        clear(size + ", the page full, not saved", line(page));

        // it stays put while the writing goes on
        Rect stood = card();
        for (int i = 0; i < 3; i++) {
            ui(() -> { page.append("\nand on"); return null; });
            Emu.sleep(500);
        }
        check(card().equals(stood), size + ": three more lines move it no more (" + stood + ", " + card() + ")");
        JoyFolderHome.debugAway = false;
        keys(d, page, false);
        settled();
        check(card().top <= stood.top + 4, size + ": the keyboard closed, it stays where it is (" + stood + ", " + card() + ")");

        // the writing comes down to a message that stands at the bottom: to the other side, once
        ui(() -> { page.setText("The first line"); page.setSelection(page.length()); return null; });
        keys(d, page, true);
        hush();
        String clash = app.getString(R.string.doc_edit_two_changed);
        ui(() -> { JoyToast.error(d, clash, JoyToast.LENGTH_LONG).show(); return null; });
        message(clash);
        settled();
        shot(size + "-document-first-line");
        clear(size + ", the first line", line(page));
        int moves = 0;
        Rect at = card();
        for (int i = 0; i < 24; i++) {
            ui(() -> { page.append("\nand on"); return null; });
            Emu.sleep(450);
            Rect now = card();
            if (Math.abs(now.top - at.top) > 4) moves++;
            at = now;
        }
        settled();
        shot(size + "-document-written-down");
        clear(size + ", written down to the keyboard", line(page));
        check(moves <= 1, size + ": it moved " + moves + " time(s) in 24 lines, once at most");

        // nobody types: where it always stood
        keys(d, page, false);
        hush();
        ui(() -> { JoyToast.error(d, clash, JoyToast.LENGTH_LONG).show(); return null; });
        message(clash);
        settled();
        int tall = ui(() -> d.getWindow().getDecorView().getHeight());
        check(card().top > tall / 3 && card().bottom > tall * 3 / 4, size + ": with nobody typing it stands at the bottom, as ever (" + card() + " of " + tall + ")");
        shot(size + "-document-nobody-types");
        // it was up before the keyboard came, over the line
        ui(() -> { page.setSelection(page.length()); return null; });
        keys(d, page, true);
        settled();
        shot(size + "-document-keyboard-came");
        clear(size + ", the keyboard came after it", line(page));
        keys(d, page, false);
        hush();
    }

    private void chat() throws Exception {
        letters("1.0");
        ChatAssistantActivity c = open(ChatAssistantActivity.class, new Intent().putExtra(ChatAssistantActivity.EXTRA_ROOM, "LIBRARY"));
        after(() -> ui(() -> { c.finish(); return null; }));
        Emu.sleep(2500);
        Object pane = get(c, "pane");
        StringBuilder answer = new StringBuilder("TEST answer.");
        for (int i = 1; i <= 24; i++) answer.append(" This is sentence ").append(i).append(" of a long answer.");
        ui(() -> { say(pane, "addUserMessage", "TEST question"); say(pane, "addBotMessage", answer.toString()); return null; });
        Emu.sleep(2000);
        EditText in = ui(() -> c.findViewById(R.id.chat_input));
        View bar = ui(() -> c.findViewById(R.id.chat_input_bar)), row = ui(() -> c.findViewById(R.id.chat_row));
        keys(c, in, true);
        ui(() -> { say(pane, "scrollToBottom"); in.append("And then"); return null; });
        Emu.sleep(1500);
        shot("chat-typing");
        ui(() -> { JoyToast.selectFirst(c, R.string.chat_still_working, JoyToast.LENGTH_SHORT).show(); return null; });
        message(app.getString(R.string.chat_still_working));
        settled();
        shot("chat-still-working");
        clear("chat", rect(bar));
        float dp = ui(() -> c.getResources().getDisplayMetrics().density);
        Rect newest = rect(row);
        newest.top -= Math.round(60 * dp);
        check(!Rect.intersects(card(), newest), "chat: nor over his ideas and the newest lines of his answer (" + card() + ", " + newest + ")");
        Rect stood = card();
        for (int i = 0; i < 3; i++) {
            ui(() -> { in.append("\nand on"); return null; });
            Emu.sleep(500);
        }
        shot("chat-four-lines");
        check(card().equals(stood), "chat: a taller input moves it no more (" + stood + ", " + card() + ")");
        clear("chat, four lines", rect(bar));
        hush();
    }

    private void title(String size) throws Exception {
        letters(size);
        cc.joycreator.textlab.TextLabActivity t = open(cc.joycreator.textlab.TextLabActivity.class, new Intent()
                .putExtra(cc.joycreator.textlab.TextLabActivity.EXTRA_WORDS, "TEST"));
        after(() -> ui(() -> { t.finish(); return null; }));
        EditText box = (EditText) get(t, "wordsBox");
        reach("the words box", () -> box.isShown() && box.getHeight() > 0);
        Emu.sleep(2500);
        keys(t, box, true);
        // (the emulator once drew this room's film for 50 seconds, and the message's own time ran out behind it: then it is said again)
        for (int left = 2; ; left--) {
            ui(() -> { JoyToast.warn(t, R.string.textlab_letters_missed, JoyToast.LENGTH_LONG).show(); return null; });
            try {
                message(app.getString(R.string.textlab_letters_missed));
                settled();
                break;
            } catch (NotReached e) {
                if (left == 0 || messages() > 0) throw e;
            }
        }
        shot(size + "-title-letters-missed");
        Rect c = card(), b = rect(box);
        // told, not judged: whether this room ever had the fault
        float dp = ui(() -> t.getResources().getDisplayMetrics().density);
        int low = keyboardTop() - Math.round(24 * dp);
        check(true, size + ", title: (the box stands at " + b + "; a message at the bottom would reach from about " + (low - c.height()) + " to " + low
                + (b.bottom > low - c.height() && b.top < low ? ": OVER THE BOX)" : ": clear of the box)"));
        // On a screen this small the keyboard leaves the box no height at all: then there is nothing of it to lie on.
        if (b.isEmpty()) check(true, size + ", title: the keyboard leaves the words box no height, so nothing was tested");
        else clear(size + ", title", b);
        hush();
    }

    private void letters(String size) {
        Emu.shell("settings put system font_scale " + size);
        Emu.sleep(3000);
    }

    /** The message is off {@code writing}, in front of the keyboard and on the screen. */
    private void clear(String what, Rect writing) throws Exception {
        Rect c = card();
        int keys = keyboardTop();
        boolean off = !Rect.intersects(c, writing);
        check(off, what + ": it is not over what is being written: message " + c + ", writing " + writing + (off ? "" : " OVER IT"));
        check(c.top >= 0 && keys > 0 && c.bottom <= keys + 4, what + ": it is all to be seen; the keyboard starts at " + keys);
        View b = JoyBanner.showing();
        TextView t = ui(() -> (TextView) find(b, v -> v instanceof TextView));
        boolean whole = ui(() -> t.getLayout().getEllipsisCount(Math.min(t.getLayout().getLineCount(), t.getMaxLines()) - 1) == 0);
        // (in the largest letters its words give way to the line, as over a sheet)
        check(whole || ui(() -> t.getResources().getConfiguration().fontScale) > 1.5f, what + ": every word of it is there (" + (whole ? "whole" : "CUT") + ")");
    }

    /** The line the cursor is in, on the screen. */
    private static Rect line(EditText e) throws Exception {
        return ui(() -> {
            int[] at = new int[2];
            e.getLocationOnScreen(at);
            Layout l = e.getLayout();
            int n = l.getLineForOffset(Math.max(0, e.getSelectionEnd())), y = at[1] + e.getTotalPaddingTop() - e.getScrollY();
            return new Rect(at[0], y + l.getLineTop(n), at[0] + e.getWidth(), y + l.getLineBottom(n));
        });
    }

    private void keys(Activity on, EditText field, boolean up) throws Exception {
        // (Android drops the wish while the screen is still coming up in its new letters, so it is asked again)
        for (int i = 0; i < 5 && keyboardTop() > 0 != up; i++) {
            until(PATIENCE / 3, field::hasWindowFocus);
            ui(() -> {
                InputMethodManager m = on.getSystemService(InputMethodManager.class);
                field.requestFocus();
                return up ? m.showSoftInput(field, 0) : m.hideSoftInputFromWindow(field.getWindowToken(), 0);
            });
            until(PATIENCE / 5, () -> keyboardTop() > 0 == up);
        }
        reach("the keyboard " + (up ? "up" : "closed") + " (" + ui(() -> "the field " + field.getWidth() + "x" + field.getHeight() + ", focus " + field.isFocused()
                + ", its window's " + field.hasWindowFocus()) + ")", () -> keyboardTop() > 0 == up);
        Emu.sleep(1200);
    }

    /** By its exact name: listing the screen's methods needs a class Android 11 does not have. */
    private static void say(Object pane, String how, String... words) throws Exception {
        Class<?>[] of = new Class<?>[words.length];
        java.util.Arrays.fill(of, String.class);
        java.lang.reflect.Method m = pane.getClass().getDeclaredMethod(how, of);
        m.setAccessible(true);
        m.invoke(pane, (Object[]) words);
    }
}