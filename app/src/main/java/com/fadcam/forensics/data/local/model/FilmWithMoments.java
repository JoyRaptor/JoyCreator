package com.fadcam.forensics.data.local.model;

/** A film that has moments: where it was last seen, and when it began. */
public class FilmWithMoments {
    public String uid;
    public String uri;
    /** What it measured when last looked at; a take still growing measured less. */
    public long bytes, ms;
    public long beganAt;
    /** How far into it something was still seen. */
    public long lastMs;
}
