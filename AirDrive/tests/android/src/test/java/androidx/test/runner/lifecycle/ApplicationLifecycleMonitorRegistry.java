// Minimal test-only stand-in for the androidx.test "monitor" library (hosted on Google Maven,
// which this build environment cannot reach). Robolectric only needs these entry points.
package androidx.test.runner.lifecycle;

public final class ApplicationLifecycleMonitorRegistry {
    private static ApplicationLifecycleMonitor instance;
    public static void registerInstance(ApplicationLifecycleMonitor m) { instance = m; }
    public static ApplicationLifecycleMonitor getInstance() { return instance; }
}
