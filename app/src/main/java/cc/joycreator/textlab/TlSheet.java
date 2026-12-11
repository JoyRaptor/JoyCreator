package cc.joycreator.textlab;

import android.app.Activity;
import android.content.DialogInterface;
import android.util.TypedValue;
import android.widget.Button;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyDialogBuilder;
import com.fadcam.ui.faditor.StudioDialog;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The room's small dialogs: a list of choices (a menu), a question with two or three answers, and a name to type.
 * They draw through the app-wide pop-up kit (UI-DIALOGS): the glass card with its tab, the slanted buttons and Joybot
 * in his seat for the kind. The method names stay, so TextLab's callers are unchanged.
 */
final class TlSheet {

    /** One row of a menu. */
    static final class Row {
        final String text, tip;
        final boolean on;
        final Runnable run;

        Row(String text, String tip, boolean on, Runnable run) {
            this.text = text;
            this.tip = tip;
            this.on = on;
            this.run = run;
        }
    }

    private TlSheet() {}

    static void menu(@NonNull Activity a, @NonNull String title, @NonNull List<Row> rows) {
        CharSequence[] labels = new CharSequence[rows.size()];
        int on = -1;
        for (int i = 0; i < rows.size(); i++) {
            labels[i] = rows.get(i).text;
            if (rows.get(i).on && on < 0) on = i;
        }
        JoyDialogBuilder b = StudioDialog.builder(a).kind(DialogKind.MENU);
        b.setTitle(title);
        if (on >= 0) {
            // A menu that shows what is chosen now: the chosen row cyan; a tap picks and closes, as before.
            b.kind(DialogKind.SETTING_LIST);
            b.setSingleChoiceItems(labels, on, (d, i) -> { d.dismiss(); rows.get(i).run.run(); });
        } else {
            b.setItems(labels, (d, i) -> rows.get(i).run.run());
        }
        b.show();
    }

    /** A question: {@code yes} on the main answer; Cancel does nothing. */
    static void ask(@NonNull Activity a, @NonNull String title, @NonNull String text, @NonNull String yesWord,
                    @NonNull Runnable yes, @Nullable String otherWord, @Nullable Runnable other) {
        boolean delete = yesWord.equals(a.getString(com.fadcam.R.string.textlab_delete));
        boolean revert = yesWord.equals(a.getString(com.fadcam.R.string.textlab_revert_go));
        JoyDialogBuilder b = delete ? StudioDialog.danger(a).kind(DialogKind.DELETE) : StudioDialog.builder(a).kind(DialogKind.YES_NO);
        if (delete) b.kind(DialogKind.DELETE);
        else if (revert) b.kind(DialogKind.RESET);
        b.setTitle(title);
        b.setMessage(text);
        b.setNegativeButton(com.fadcam.R.string.textlab_cancel, null);
        if (otherWord != null && other != null) b.setNeutralButton(otherWord, (d, w) -> other.run());
        b.setPositiveButton(yesWord, (d, w) -> yes.run());
        b.show();
    }

    /** A question that must be answered one way or the other: no Cancel, and taps outside or Back do nothing. */
    static void mustChoose(@NonNull Activity a, @NonNull String title, @NonNull String text, @NonNull String yesWord,
                           @NonNull Runnable yes, @NonNull String noWord, @NonNull Runnable no) {
        JoyDialogBuilder b = StudioDialog.builder(a).kind(DialogKind.YES_NO);
        b.setTitle(title);
        b.setMessage(text);
        b.setCancelable(false);
        b.setNegativeButton(noWord, (d, w) -> no.run());
        b.setPositiveButton(yesWord, (d, w) -> yes.run());
        b.show();
    }

    /** A name to type, starting as {@code start}. An empty name keeps the pop-up open. */
    static void name(@NonNull Activity a, @NonNull String title, @NonNull String start, @NonNull String yesWord,
                     @NonNull Consumer<String> done) {
        EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setText(start);
        e.setSelectAllOnFocus(true);
        AlertDialog d = StudioDialog.builder(a).kind(DialogKind.NAME)
                .setTitle(title)
                .setView(e)
                .setNegativeButton(com.fadcam.R.string.textlab_cancel, null)
                .setPositiveButton(yesWord, null)
                .create();
        d.show();
        Button go = d.getButton(DialogInterface.BUTTON_POSITIVE);
        if (go != null) {
            go.setOnClickListener(v -> {
                String n = e.getText().toString().trim();
                if (n.isEmpty()) return;
                d.dismiss();
                done.accept(n);
            });
        }
        e.requestFocus();
    }

    static int dp(Activity a, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.getResources().getDisplayMetrics());
    }

    @NonNull
    static List<Row> rows() {
        return new ArrayList<>();
    }
}
