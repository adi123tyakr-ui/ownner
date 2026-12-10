// Minimal test-only stand-in for the androidx.test "monitor" library (hosted on Google Maven,
// which this build environment cannot reach). Robolectric only needs these entry points.
package androidx.test.platform.app;

import android.app.Instrumentation;
import android.os.Bundle;

public final class InstrumentationRegistry {
    private static Instrumentation instr;
    private static Bundle args = new Bundle();
    public static void registerInstance(Instrumentation i, Bundle b) { instr = i; args = b == null ? new Bundle() : b; }
    public static Instrumentation getInstrumentation() { return instr; }
    public static Bundle getArguments() { return args; }
}
