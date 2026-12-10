package com.shieldlock.app.ui;

final class RuntimeEnvironmentHolder {
    static android.app.Application app() { return org.robolectric.RuntimeEnvironment.getApplication(); }
}
