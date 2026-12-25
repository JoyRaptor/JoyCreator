package cc.joycreator.web;

/** A release has no way in for a test's own server, and nothing here to switch on. The debug build has its own WebDoor. */
final class WebDoor {

    private WebDoor() { }

    static int standInPort() { return -1; }
}
