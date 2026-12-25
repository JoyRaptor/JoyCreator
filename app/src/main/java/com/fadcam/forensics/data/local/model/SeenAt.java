package com.fadcam.forensics.data.local.model;

/** One moment as the activity summary counts it: what kind, when, how sure and where in the picture. */
public class SeenAt {
    public String uid;
    /** PERSON, VEHICLE, PET or OBJECT. */
    public String type;
    public long at;
    public float sure;
    /** The middle and the size of the place it had: "x,y,w,h", each 0..1. */
    public String box;
}
