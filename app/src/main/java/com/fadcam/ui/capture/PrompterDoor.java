package com.fadcam.ui.capture;

import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

/** The teleprompter's door: the word "Script" in Capture's line of words, or its sign on a picture that fills the screen. */
public final class PrompterDoor {
    private PrompterDoor() { }

    public static void paint(@NonNull TextView door, boolean open, boolean onPicture) {
        if (!onPicture) {
            CaptureSigns.word(door, 12);
            door.setText(R.string.capture_word_script);
            CaptureSigns.lit(door, open, true);
            return;
        }
        door.setTypeface(ResourcesCompat.getFont(door.getContext(), R.font.materialicons));
        door.setText("subject");
        door.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        door.setPadding(0, 0, 0, 0);
        door.setGravity(Gravity.CENTER);
        door.setShadowLayer(0, 0, 0, 0);
        door.setTextColor(Studio.INK);
        door.setBackground(open ? CaptureSigns.on(door.getContext()) : CaptureSigns.glass(door.getContext()));
    }
}
