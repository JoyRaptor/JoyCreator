package com.fadcam.fadrec.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

import com.fadcam.fadrec.ui.annotation.AnnotationState;
import com.fadcam.fadrec.ui.annotation.objects.AnnotationObject;

/**
 * What the floating recorder and its Fan ask of the surface that is drawn on (FLD-f step 2). They know this list and nothing of the
 * surface behind it, so another one can stand in its place. Today's is {@link AnnotationView}; {@code AnnotationService.newCanvas()}
 * is the one place that chooses.
 */
public abstract class ScreenCanvas extends View {
    /** Makes a surface. */
    public interface Maker { ScreenCanvas make(Context context); }

    /** Another surface than today's, for a test build that tries one. Null, as it always is in the app itself: today's. */
    @androidx.annotation.VisibleForTesting @androidx.annotation.Nullable public static volatile Maker other;

    protected ScreenCanvas(Context context) { super(context); }
    protected ScreenCanvas(Context context, AttributeSet attrs) { super(context, attrs); }

    // The drawing: its pages, layers and what is on them, and the colour and width in hand.
    public abstract void setState(AnnotationState state);
    public abstract AnnotationState getState();
    /** Somebody else changed the drawing: tell the listener. */
    public abstract void notifyStateChanged();
    /** Somebody else changed the drawing: draw it again. */
    public abstract void redraw();
    /** Both of the above. */
    public abstract void notifyStateChangedWithRedraw();
    /** Drawings out of sight, all but pinned layers. */
    public abstract void setCanvasHidden(boolean hidden);

    // What the finger does.
    public abstract void setPenMode();
    public abstract void setEraserMode();
    public abstract void setSelectionMode(boolean enabled);
    public abstract boolean isSelectionMode();

    // What it draws with.
    public abstract void setColor(int color);
    public abstract void setStrokeWidth(int width);

    // Taking back.
    public abstract void undo();
    public abstract void redo();
    public abstract boolean canUndo();
    public abstract boolean canRedo();
    public abstract int getUndoCount();
    public abstract int getRedoCount();
    public abstract void clearAll();

    // The page in front.
    public abstract void setBlackboardMode(boolean enabled);
    public abstract boolean isBlackboardMode();
    public abstract void setWhiteboardMode(boolean enabled);
    public abstract boolean isWhiteboardMode();
    public abstract void switchToPage(int pageIndex);
    public abstract void addPage(String name);
    public abstract void addLayer(String name);

    // Words and shapes under the finger.
    public abstract void setSnapGuidesEnabled(boolean enabled);
    public abstract boolean isSnapGuidesEnabled();
    public abstract AnnotationObject getSelectedObject();
    public abstract void setSelectedObject(AnnotationObject object);

    // Who wants to know.
    public abstract void setOnStateChangeListener(AnnotationView.OnStateChangeListener listener);
    public abstract void setOnSelectionModeChangeListener(AnnotationView.OnSelectionModeChangeListener listener);
    public abstract void setOnTextEditRequestListener(AnnotationView.OnTextEditRequestListener listener);
}
