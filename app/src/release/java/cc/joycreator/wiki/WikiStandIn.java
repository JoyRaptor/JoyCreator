package cc.joycreator.wiki;

import android.content.Context;

/** A release has no recorded answers and nothing to switch them on with. The debug build has its own WikiStandIn. */
final class WikiStandIn {

    private WikiStandIn() { }

    static WikiNet net(Context c) { return null; }
}
