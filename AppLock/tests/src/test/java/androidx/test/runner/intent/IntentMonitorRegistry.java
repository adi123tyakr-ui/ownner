// Minimal test-only stand-in for the androidx.test "monitor" library (hosted on Google Maven,
// which this build environment cannot reach). Robolectric only needs these entry points.
package androidx.test.runner.intent;

public final class IntentMonitorRegistry {
    private static IntentMonitor instance;
    public static void registerInstance(IntentMonitor m) { instance = m; }
    public static IntentMonitor getInstance() { return instance; }
}
