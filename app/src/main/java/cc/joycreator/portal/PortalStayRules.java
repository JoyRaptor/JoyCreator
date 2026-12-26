package cc.joycreator.portal;

/** When the engine must go on with nobody looking, and when the locks are worth their battery. No Android here. */
final class PortalStayRules {

    private PortalStayRules() { }

    /** The engine stops only when nobody uses it, nothing moves and "Stay connected" is not on. */
    static boolean stopEngine(int users, boolean busy, boolean staying) {
        return users <= 0 && !busy && !staying;
    }

    /** The engine rests while "Stay connected" keeps it and nobody looks. */
    static boolean rest(int users, boolean staying) {
        return staying && users <= 0;
    }
}
