// Minimal test-only stand-in for the androidx.test "monitor" library (hosted on Google Maven,
// which this build environment cannot reach). Robolectric only needs these entry points.
package androidx.test.internal.runner.intent;

public final class IntentMonitorImpl implements androidx.test.runner.intent.IntentMonitor {
    public void signalIntent(android.content.Intent i) { }
}
