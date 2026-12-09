package com.fadcam.ui.dialogkit;

import android.content.DialogInterface;
import android.view.View;

import androidx.annotation.Nullable;

/** Everything a builder was told, for {@link JoyDialog} to draw. Plain fields: it lives for one pop-up. */
final class DialogSpec {
    @Nullable CharSequence eyebrow, title, message;
    @Nullable CharSequence positive, negative, neutral;
    @Nullable DialogInterface.OnClickListener onPositive, onNegative, onNeutral;
    @Nullable View view;
    int viewRes;
    boolean cancelable = true;
    /** Draw the bare X even with a neutral button beside the go button (no Cancel): an export sheet's Send to Studio. */
    boolean closeX;
    /** Built by a danger builder: the positive action loses something. */
    boolean danger;
    /** The neutral button is the one that loses something. */
    boolean dangerNeutral;
    @Nullable DialogKind kind;
    /** List or menu rows (setItems / setSingleChoiceItems / setMultiChoiceItems), drawn by {@link KitList}. */
    @Nullable CharSequence[] items;
    /** {@link KitList#NONE} (a menu), {@link KitList#SINGLE} or {@link KitList#MULTI}. */
    int choice;
    int checked = -1;
    @Nullable boolean[] checkedItems;
    /** A menu's on/off rows: null for a plain row, else its tick box's state (a tap still picks and closes). */
    @Nullable Boolean[] ticks;
    @Nullable DialogInterface.OnClickListener onItem;
    @Nullable DialogInterface.OnMultiChoiceClickListener onMulti;
}
