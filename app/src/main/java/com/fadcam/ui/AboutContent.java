package com.fadcam.ui;

/**
 * What About says about who to write to. Joy Creator has no contact address of its own yet (the owner picks one, see
 * tasks/OWNER_DECISIONS_20261127.md), and the old FadCam author's address must not stay behind, so the Contact
 * section is hidden until {@link #CONTACT_EMAIL} is filled. Pure Java so the harness checks it (AboutLeftoversTest).
 */
public final class AboutContent {
    /** The owner's contact address. Blank until he decides; fill it in with {@code tools/play/contact.py set} and Contact,
     *  "Report this reply" and the website all follow. */
    public static final String CONTACT_EMAIL = "";

    private AboutContent() { }

    public static boolean hasContact() { return hasContact(CONTACT_EMAIL); }

    public static boolean hasContact(String email) {
        if (email == null) return false;
        return email.trim().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    }

    public static String mailto(String email) { return "mailto:" + email.trim(); }
}
