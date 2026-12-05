package com.fadcam.forensics.ui.view;

import android.content.Context;
import android.content.res.ColorStateList;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.google.android.material.checkbox.MaterialCheckBox;

/**
 * The house tick box ({@link SheetKit#tickBox}) as a view a layout file can place: ON is a solid
 * cyan box with the tick knocked out, OFF a faint outline. Smart Detection's on/off settings use it
 * (owner rule, 11-21: a sliding switch is only for a choice between two equal options).
 */
public class DetectTickBox extends MaterialCheckBox {

    public DetectTickBox(@NonNull Context context) {
        this(context, null);
    }

    public DetectTickBox(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        SheetKit.styleCheckbox(this);
        int[][] states = {{android.R.attr.state_checked}, {}};
        int cut = ContextCompat.getColor(context, R.color.s_on_go);
        setButtonIconTintList(new ColorStateList(states, new int[]{cut, cut}));
    }
}
