// Minimal test-only stand-in for the androidx.test "monitor" library (hosted on Google Maven,
// which this build environment cannot reach). Robolectric only needs these entry points.
package androidx.test.internal.runner.lifecycle;

import android.app.Activity;
import androidx.test.runner.lifecycle.Stage;
import java.util.WeakHashMap;

public final class ActivityLifecycleMonitorImpl implements androidx.test.runner.lifecycle.ActivityLifecycleMonitor {
    private final WeakHashMap<Activity, Stage> stages = new WeakHashMap<>();
    public void signalLifecycleChange(Stage s, Activity a) { stages.put(a, s); }
    @Override public Stage getLifecycleStageOf(Activity a) { return stages.get(a); }
}
