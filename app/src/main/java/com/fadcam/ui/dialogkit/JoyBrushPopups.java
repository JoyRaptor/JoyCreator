package com.fadcam.ui.dialogkit;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.fadcam.ui.faditor.StudioDialog;

import java.util.Arrays;

import cc.joycreator.joybrush.android.chrome.JbAsk;
import cc.joycreator.joybrush.android.chrome.JbNoteKind;
import cc.joycreator.joybrush.android.chrome.JbPopups;
import cc.joycreator.joybrush.android.chrome.JbShown;

/**
 * The app's side of the JoyBrush bridge (UI-DIALOGS step 7): JoyBrush's messages become {@link JoyBanner}s and its
 * questions become kit pop-ups ({@link JoyDialog}), with Joybot in the seat for the kind. Installed once at start-up.
 */
public final class JoyBrushPopups implements JbPopups.Host {

    private JoyBrushPopups() { }

    public static void install() {
        JbPopups.install(new JoyBrushPopups());
        // EVD-f / LIB-x1: a JoyBrush export filed into the Joy Creator folder gets the same notice as every room's export:
        // Watch (or Look) and Show in Library.
        cc.joycreator.joybrush.android.board.FolderExport.setNotice((a, words, rel) -> {
            com.fadcam.ui.library.ExportNotice.show(a, words, JoyBanner.Kind.EXPORTED, rel);
            return kotlin.Unit.INSTANCE;
        });
    }

    /** JoyBrush's kinds have the kit's names. */
    @NonNull
    static JoyBanner.Kind bannerKind(@NonNull JbNoteKind k) { return JoyBanner.Kind.valueOf(k.name()); }

    @NonNull
    static DialogKind dialogKind(@NonNull JbAsk.Kind k) { return DialogKind.valueOf(k.name()); }

    @Override
    public void note(@NonNull Context context, @NonNull CharSequence words, @NonNull JbNoteKind kind, boolean longer,
                     @Nullable CharSequence action, @Nullable Runnable onAction, float liftDp) {
        Activity a = JoyDialog.activity(context);
        if (a == null || a.isFinishing() || a.getWindow() == null || !a.getWindow().getDecorView().isAttachedToWindow()) {
            // No JoyBrush screen to put it on (a save finishing after the person left): the app's toast helper
            // finds whatever screen is showing, or uses a stock toast.
            JoyToast t = JoyToast.makeText(context, words, longer ? JoyToast.LENGTH_LONG : JoyToast.LENGTH_SHORT).kind(bannerKind(kind));
            if (action != null && onAction != null) t.action(action, onAction);
            t.show();
            return;
        }
        JoyBanner.show(a, words, bannerKind(kind), longer ? JoyBanner.LONG_MS : JoyBanner.SHORT_MS, action, onAction, liftDp);
    }

    @Override
    public void noteWhile(@NonNull Context context, @NonNull CharSequence words, @NonNull JbNoteKind kind, @NonNull CharSequence action,
                          @NonNull Runnable onAction, float liftDp, @NonNull kotlin.jvm.functions.Function0<Boolean> goesOn) {
        Activity a = JoyDialog.activity(context);
        if (a == null || a.isFinishing() || a.getWindow() == null || !a.getWindow().getDecorView().isAttachedToWindow()) return;
        JoyBanner.showWhile(a, words, bannerKind(kind), action, onAction, liftDp, goesOn::invoke);
    }

    @Override
    public void cancelNote() { JoyBanner.cancelShowing(); }

    @Nullable
    @Override
    public JbShown show(@NonNull Context context, @NonNull JbAsk ask) {
        Activity a = JoyDialog.activity(context);
        if (a == null || a.isFinishing()) return null;
        JoyDialogBuilder b = ask.getDanger() ? StudioDialog.danger(context) : StudioDialog.builder(context);
        b.kind(dialogKind(ask.getKind()));
        if (ask.getTitle() != null) b.setTitle(ask.getTitle());
        CharSequence words = ask.getMessage();          // already made plain by JbAsk.message (PlainWords)
        if (words != null) b.setMessage(words);
        if (ask.getView() != null) b.setView(ask.getView());
        CharSequence[] items = ask.getItems();
        if (items != null) {
            DialogInterface.OnClickListener pick = (d, i) -> { if (ask.getOnItem() != null) ask.getOnItem().invoke(i); };
            if (ask.getSingleChoice()) b.setSingleChoiceItems(Arrays.copyOf(items, items.length), ask.getChecked(), pick);
            else b.setItems(Arrays.copyOf(items, items.length), pick);
            Boolean[] ticks = ask.getTicks();
            if (ticks != null) b.setRowTicks(ticks);
            if (ask.getPictures() != null) {
                b.setRowPictures(new com.fadcam.ui.faditor.PartThumbs.Source() {
                    @Override public String key(int i) { return null; }
                    @Override public android.graphics.Bitmap load(int i) { return null; }
                    @Override public android.graphics.drawable.Drawable live(int i) { return ask.getPictures().invoke(i); }
                    @Override public boolean chosen(int i) { return ticks != null && i < ticks.length && Boolean.TRUE.equals(ticks[i]); }
                });
            }
        }
        if (ask.getPositive() != null) b.setPositiveButton(ask.getPositive(), null);
        if (ask.getNegative() != null) b.setNegativeButton(ask.getNegative(), (d, w) -> { if (ask.getOnNegative() != null) ask.getOnNegative().invoke(); });
        if (ask.getNeutral() != null) b.setNeutralButton(ask.getNeutral(), (d, w) -> { if (ask.getOnNeutral() != null) ask.getOnNeutral().invoke(); });
        b.setCancelable(ask.getCancelable());
        if (ask.getOnCancel() != null) b.setOnCancelListener(d -> ask.getOnCancel().invoke());
        if (ask.getOnDismiss() != null) b.setOnDismissListener(d -> ask.getOnDismiss().invoke());
        AlertDialog d = b.create();
        d.show();
        // The positive button decides whether the pop-up closes: a form with a wrong value stays open with its error.
        Button yes = d.getButton(DialogInterface.BUTTON_POSITIVE);
        if (yes != null) {
            yes.setOnClickListener(v -> {
                boolean close = ask.getOnPositive() == null || ask.getOnPositive().invoke();
                if (close) d.dismiss();
            });
        }
        return new JbShown(d, d::getButton);
    }
}
