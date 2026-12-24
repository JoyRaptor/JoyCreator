package com.fadcam.ui.faditor.links;

/** What a follower copies from what it follows. */
public class LinkProps {
    public boolean position = true, scale = true, rotation = true, opacity = false;
    /** Moves with it on the timeline too (a one-way time link). */
    public boolean time = true;
}
