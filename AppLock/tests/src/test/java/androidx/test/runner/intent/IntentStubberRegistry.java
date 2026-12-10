// Minimal test-only stand-in for the androidx.test "monitor" library (hosted on Google Maven,
// which this build environment cannot reach). Robolectric only needs these entry points.
package androidx.test.runner.intent;

public final class IntentStubberRegistry {
    private static IntentStubber instance;
    public static boolean isLoaded() { return instance != null; }
    public static IntentStubber getInstance() { return instance; }
    public static void load(IntentStubber s) { instance = s; }
}
