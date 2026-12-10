// Minimal test-only stand-in for the androidx.test "monitor" library (hosted on Google Maven,
// which this build environment cannot reach). Robolectric only needs these entry points.
package androidx.test.runner.lifecycle;

public enum Stage { PRE_ON_CREATE, CREATED, STARTED, RESUMED, PAUSED, STOPPED, RESTARTED, DESTROYED }
