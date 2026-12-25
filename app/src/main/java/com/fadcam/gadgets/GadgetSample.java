package com.fadcam.gadgets;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.R;

/** One capture gadget as it is drawn on a film, by the film's own pen, with a reading that shows it at its best. */
@SuppressLint("ViewConstructor")
public final class GadgetSample extends View {

    /** The tests cannot take a sensor out of the emulator. */
    private static String lackingForTest;

    private final String gadget;
    private final GadgetPainter pen;
    private final RectF slot = new RectF();

    public GadgetSample(@NonNull Context c, @NonNull String gadget) {
        super(c);
        this.gadget = gadget;
        pen = new GadgetPainter(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Whether this phone has what the gadget reads. The sound meter needs only the microphone. */
    public static boolean canRun(@NonNull Context c, @NonNull String gadget) {
        if (gadget.equals(lackingForTest)) return false;
        GadgetSensors s = new GadgetSensors(c);
        switch (gadget) {
            case GadgetPrefs.COMPASS: return s.hasCompass();
            case GadgetPrefs.LEVEL: return s.hasLevel();
            case GadgetPrefs.METAL: return s.hasField();
            default: return true;
        }
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        slot.set(0, 0, getWidth(), getHeight());
        pen.scaleTo(getHeight());
        Context c = getContext();
        // Made anew each time: they ease towards a reading, and a picture that stands still has to be there at once.
        switch (gadget) {
            case GadgetPrefs.COMPASS:
                new CompassGadget().draw(canvas, slot, pen, 20f, true, "");
                break;
            case GadgetPrefs.LEVEL:
                new LevelGadget().draw(canvas, slot, pen, 0.6f, 9.7f, 1f, true, true, "",
                        c.getString(R.string.gadget_overlay_flat), c.getString(R.string.gadget_overlay_tilt));
                break;
            case GadgetPrefs.SOUND_METER:
                new SoundMeterGadget().draw(canvas, slot, pen, 62f, 10f, 0L, "", c.getString(R.string.gadget_overlay_db));
                break;
            default:
                new MetalGadget().draw(canvas, slot, pen, 48f, true, "", c.getString(R.string.gadget_overlay_ut));
                break;
        }
    }
}
