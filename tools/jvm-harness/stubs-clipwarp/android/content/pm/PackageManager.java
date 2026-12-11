package android.content.pm;

/** Harness stub (HYG5-b, run-bundle.sh): ProjectBundle reads the app version; here there is none. */
public class PackageManager {
    public static class NameNotFoundException extends Exception {}
    public PackageInfo getPackageInfo(String packageName, int flags) throws NameNotFoundException { throw new NameNotFoundException(); }
}
