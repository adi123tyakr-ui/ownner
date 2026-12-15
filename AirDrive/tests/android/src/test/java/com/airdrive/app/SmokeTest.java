package com.airdrive.app;

import static org.junit.Assert.*;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SmokeTest {
    static void collect(View v, List<View> click, StringBuilder text) {
        if (v.hasOnClickListeners() && v.getVisibility() == View.VISIBLE) click.add(v);
        if (v instanceof TextView) text.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collect(((ViewGroup) v).getChildAt(i), click, text);
    }

    static void settle() throws Exception {
        for (int i = 0; i < 10; i++) { Thread.sleep(30); Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); }
    }

    static String label(View v) { return v instanceof TextView ? ((TextView) v).getText().toString() : ""; }

    @After public void reset() { MainActivity.forceStorageOk = null; }

    @Test
    public void permissionScreen() throws Exception {
        MainActivity.forceStorageOk = false;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        settle();
        List<View> c = new ArrayList<>(); StringBuilder t = new StringBuilder();
        collect(a.getWindow().getDecorView(), c, t);
        assertTrue(t.toString().contains("Storage access needed"));
        for (View v : c) v.performClick();
    }

    @Test
    public void serverOnAndOff() throws Exception {
        MainActivity.forceStorageOk = true;
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        settle();
        StringBuilder t = new StringBuilder(); List<View> c = new ArrayList<>();
        collect(a.getWindow().getDecorView(), c, t);
        assertTrue(t.toString(), t.toString().contains("Server is OFF"));
        int n = c.size();
        for (int i = 0; i < n; i++) {
            c.clear(); collect(a.getWindow().getDecorView(), c, new StringBuilder());
            if (i >= c.size()) break;
            if (!label(c.get(i)).startsWith("Start")) c.get(i).performClick();
            settle();
        }

        ServiceController<ServerService> sc = Robolectric.buildService(ServerService.class).create().startCommand(0, 1);
        assertNotNull("server started: " + ServerService.error, ServerService.server);
        assertTrue(ServerService.server.isRunning());
        assertEquals(8, ServerService.password.length());
        a = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        settle();
        t = new StringBuilder(); c = new ArrayList<>();
        collect(a.getWindow().getDecorView(), c, t);
        assertTrue(t.toString(), t.toString().contains("Server is ON"));
        assertTrue(t.toString().contains("Password: " + ServerService.password));
        String oldPw = ServerService.password;
        n = c.size();
        for (int i = 0; i < n; i++) {
            c.clear(); collect(a.getWindow().getDecorView(), c, new StringBuilder());
            if (i >= c.size()) break;
            String l = label(c.get(i));
            if (l.startsWith("Stop") || l.startsWith("Share")) continue;
            c.get(i).performClick();
            settle();
        }
        assertNotEquals("new password applied", oldPw, ServerService.password);
        sc.destroy();
        assertNull(ServerService.server);
    }
}
