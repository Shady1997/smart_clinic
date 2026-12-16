package com.smartclinic.platform;

/** Test access to package-private helpers. */
public final class PlatformAccess {
    private PlatformAccess() {}
    public static boolean evaluate(FeatureFlag f, String org) { return FeatureFlags.evaluate(f, org); }
}
