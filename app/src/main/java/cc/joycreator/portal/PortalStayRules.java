package cc.joycreator.portal;

/** When the engine must go on with nobody looking, and when the locks are worth their battery. No Android here. */
final class PortalStayRules {

    private PortalStayRules() { }

    /** The engine stops only when nobody uses it, nothing moves and "Stay connected" is not on. */
    static boolean stopEngine(int users, boolean busy, boolean staying) {
        return users <= 0 && !busy && !staying;
    }
}
