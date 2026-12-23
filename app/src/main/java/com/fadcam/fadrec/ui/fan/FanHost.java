package com.fadcam.fadrec.ui.fan;

import com.fadcam.fadrec.ui.AnnotationView;

import java.util.List;

/** The widget behind the fan: what it is doing, and its controls. */
public interface FanHost {
    boolean drawing();
    boolean drawingsHidden();
    /** A take is running or paused. */
    boolean taking();
    boolean paused();
    /** The take is paused only because the fan is open; it goes on when the fan closes. */
    boolean heldByMenu();
    /** The tab may show the take's colours (a setting). */
    boolean tinted();
    boolean webcam();
    boolean visualiser();
    AnnotationView canvas();
    String takeTime();
    String pageText();
    String layerText();
    String projectName();
    String projectAbout();
    /** Other drawings, newest first. */
    List<String> recent(int most);

    /** Does what this control of the classic menu does (its id): one way of working behind both looks. */
    void press(int classicControl);
    /** Opens or closes the menu, with everything that goes with it (the take waits, and goes on). */
    void toggle();
    /** The pause the fan made becomes the person's own. */
    void keepPaused();
    void stopTake();
    void open(String drawing);
    void newDrawing();
    void smallBar();
}
