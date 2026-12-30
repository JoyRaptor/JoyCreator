package com.fadcam.ui.faditor.model;
/** Harness stub: a text overlay is an IMAGE when it carries an imageUri; its rig is the app's own class. */
public class TextOverlayItem {
    private final boolean image;
    public TextOverlayItem(boolean image) { this.image = image; }
    public boolean isImage() { return image; }
    public com.fadcam.ui.faditor.puppet.PuppetRig puppet;
    public com.fadcam.ui.faditor.puppet.PuppetRig getPuppet() { return puppet; }
}
