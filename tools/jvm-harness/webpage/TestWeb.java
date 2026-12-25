package cc.joycreator.web;

import java.net.InetAddress;
import java.util.Arrays;

/** The real fetcher for a test in another package, allowed to one port on this computer. */
public final class TestWeb {
    private TestWeb() { }

    public static cc.joycreator.webpage.WebPageTestWeb at(int port) {
        SafeFetch f = new SafeFetch(() -> true, n -> Arrays.asList(InetAddress.getAllByName(n)), port);
        return f::get;
    }
}