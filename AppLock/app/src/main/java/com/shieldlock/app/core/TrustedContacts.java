package com.shieldlock.app.core;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.telephony.SmsManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Trusted / emergency contacts. Automatic SMS alerts are OFF by default and are sent only when
 * the owner explicitly enabled them AND granted the SMS permission. Location is included only if
 * the owner also enabled that option and granted location permission. Rate-limited to one alert
 * every 10 minutes.
 */
public final class TrustedContacts {
    private TrustedContacts() {}

    public static final class Contact {
        public final String name, phone;
        Contact(String n, String p) { name = n; phone = p; }
    }

    public static List<Contact> all(Context c) {
        JSONArray a = Settings.st(c).getArray("contacts");
        List<Contact> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(new Contact(o.optString("name"), o.optString("phone")));
        }
        return out;
    }

    public static void add(Context c, String name, String phone) {
        JSONArray a = Settings.st(c).getArray("contacts");
        try {
            a.put(new JSONObject().put("name", name).put("phone", phone));
        } catch (Exception ignored) { }
        Settings.set(c, "contacts", a);
    }

    public static void remove(Context c, int index) {
        JSONArray a = Settings.st(c).getArray("contacts");
        a.remove(index);
        Settings.set(c, "contacts", a);
    }

    public static boolean canSendSms(Context c) {
        return c.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
                && c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY);
    }

    /** Returns the number of contacts messaged (0 if disabled, rate-limited or not permitted). */
    public static int alertIfEnabled(Context c, String message) {
        if (!Settings.bool(c, Settings.SMS_ALERTS, false) || !canSendSms(c)) return 0;
        long last = Settings.lng(c, "last_sms_alert", 0);
        if (System.currentTimeMillis() - last < 10 * 60 * 1000L) return 0;
        return send(c, message);
    }

    @SuppressWarnings("deprecation")
    static int send(Context c, String message) {
        List<Contact> list = all(c);
        if (list.isEmpty()) return 0;
        String text = "[ShieldLock] " + message;
        if (Settings.bool(c, Settings.SMS_INCLUDE_LOCATION, false)) {
            String loc = lastLocation(c);
            if (loc != null) text += " Last known location: " + loc;
        }
        int n = 0;
        try {
            SmsManager sms = SmsManager.getDefault();
            for (Contact ct : list) {
                sms.sendMultipartTextMessage(ct.phone, null, sms.divideMessage(text), null, null);
                n++;
            }
            Settings.set(c, "last_sms_alert", System.currentTimeMillis());
        } catch (RuntimeException ignored) {
        }
        return n;
    }

    /** Manual "send test / I need help" message, initiated by the owner. */
    public static int sendNow(Context c, String message) {
        if (!canSendSms(c)) return 0;
        return send(c, message);
    }

    public static String lastLocation(Context c) {
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        LocationManager lm = c.getSystemService(LocationManager.class);
        if (lm == null) return null;
        Location best = null;
        try {
            for (String p : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
        } catch (SecurityException e) {
            return null;
        }
        if (best == null) return null;
        return String.format(Locale.US, "https://maps.google.com/?q=%.5f,%.5f", best.getLatitude(), best.getLongitude());
    }
}
