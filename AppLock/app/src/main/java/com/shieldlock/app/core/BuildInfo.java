package com.shieldlock.app.core;

/**
 * Build metadata. tools/build-apk.sh regenerates this file (in its build directory, not in the
 * source tree) with the real signing-certificate fingerprint so the app can detect repackaging.
 * When EXPECTED_CERT_SHA256 is empty (e.g. a Gradle build) the app falls back to
 * trust-on-first-use: it records the certificate seen at first launch.
 */
public final class BuildInfo {
    private BuildInfo() {}

    public static final String VERSION_NAME = "2.0.0";
    public static final int VERSION_CODE = 20;
    public static final String BUILD_TYPE = "gradle";
    public static final String BUILD_TIME = "";
    public static final String EXPECTED_CERT_SHA256 = "";
}
