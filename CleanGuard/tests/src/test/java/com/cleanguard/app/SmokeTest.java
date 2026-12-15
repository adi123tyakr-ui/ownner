package com.cleanguard.app;

import static org.junit.Assert.*;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = "../AndroidManifest.xml")
public class SmokeTest {
    static void clickables(View v, List<View> out) {
        if (v.hasOnClickListeners() && v.getVisibility() == View.VISIBLE) out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) clickables(((ViewGroup) v).getChildAt(i), out);
    }

    static void settle() throws Exception {
        for (int i = 0; i < 20; i++) { Thread.sleep(40); Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); }
    }

    @Test
    public void everyScreenOpensWithoutCrashing() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().visible().get();
        settle();
        int visited = 0;
        for (int tab = 0; tab < 4; tab++) {
            List<View> navs = new ArrayList<>();
            clickables(a.getWindow().getDecorView(), navs);
            // click the tab (the bottom bar children are the last 4 clickables)
            View nav = navs.get(navs.size() - 4 + tab);
            nav.performClick();
            settle();
            List<View> items = new ArrayList<>();
            clickables(a.getWindow().getDecorView(), items);
            int n = items.size() - 4;
            for (int i = 0; i < n; i++) {
                // re-read, because screens rebuild
                List<View> cur = new ArrayList<>();
                clickables(a.getWindow().getDecorView(), cur);
                if (cur.size() - 4 <= i) break;
                cur.get(i + (cur.size() > items.size() ? 0 : 0)).performClick();
                settle();
                visited++;
                a.onBackPressed();
                settle();
            }
        }
        assertTrue("visited " + visited, visited > 20);
    }

    @Test
    public void pureLogic() {
        int[] l = new int[1];
        assertEquals(Finding.HIGH, LinkCheck.check("http://paypal-secure-login.xyz/verify", l).isEmpty() ? -1 : l[0]);
        assertTrue(Defs.publicHost("https://raw.githubusercontent.com/x/y"));
        assertFalse(Defs.publicHost("https://192.168.1.5/x"));
        assertFalse(Defs.publicHost("https://localhost/x"));
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Util.sha256("abc".getBytes()));
    }
}
