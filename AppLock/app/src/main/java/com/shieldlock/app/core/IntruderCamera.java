package com.shieldlock.app.core;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;

/**
 * Takes ONE front-camera photo after repeated failed unlocks. Runs only when the owner enabled
 * "Intruder photo" and granted the camera permission, and only while the lock screen (which shows
 * a visible "intruder photo is on" notice) is in the foreground. Android also shows its own
 * camera-in-use indicator. Photos are stored encrypted and never uploaded.
 */
public final class IntruderCamera {
    private IntruderCamera() {}

    public static boolean allowed(Context c) {
        return Settings.bool(c, Settings.INTRUDER_PHOTO, false)
                && c.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "intruders");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    public static File fileFor(Context c, String id) {
        if (!id.matches("[a-f0-9-]{36}")) throw new IllegalArgumentException("bad id");
        return new File(dir(c), id + ".enc");
    }

    public static InputStream open(Context c, String id) throws Exception {
        return CryptoCore.decryptStream(new java.io.FileInputStream(fileFor(c, id)), Keystore.wrapper(Keystore.VAULT_KEY));
    }

    public static void delete(Context c, String id) { //noinspection ResultOfMethodCallIgnored
        fileFor(c, id).delete();
    }

    public static void capture(final Context ctx, final String forPkg, final int attempts) {
        if (!allowed(ctx)) return;
        final Context c = ctx.getApplicationContext();
        final CameraManager cm = c.getSystemService(CameraManager.class);
        if (cm == null) return;
        final HandlerThread ht = new HandlerThread("intruder-cam");
        ht.start();
        final Handler h = new Handler(ht.getLooper());
        try {
            String front = null;
            for (String id : cm.getCameraIdList()) {
                Integer f = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
                if (f != null && f == CameraCharacteristics.LENS_FACING_FRONT) { front = id; break; }
            }
            if (front == null) { ht.quitSafely(); return; }
            final ImageReader reader = ImageReader.newInstance(640, 480, ImageFormat.JPEG, 2);
            final SurfaceTexture tex = new SurfaceTexture(0);
            tex.setDefaultBufferSize(640, 480);
            final Surface preview = new Surface(tex);
            final boolean[] saved = {false};
            reader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                @Override public void onImageAvailable(ImageReader r) {
                    Image img = r.acquireLatestImage();
                    if (img == null || saved[0]) { if (img != null) img.close(); return; }
                    saved[0] = true;
                    ByteBuffer buf = img.getPlanes()[0].getBuffer();
                    byte[] jpeg = new byte[buf.remaining()];
                    buf.get(jpeg);
                    img.close();
                    save(c, jpeg, forPkg, attempts);
                    Arrays.fill(jpeg, (byte) 0);
                }
            }, h);
            //noinspection MissingPermission
            cm.openCamera(front, new CameraDevice.StateCallback() {
                @Override public void onOpened(final CameraDevice cam) {
                    try {
                        cam.createCaptureSession(Arrays.asList(preview, reader.getSurface()), new CameraCaptureSession.StateCallback() {
                            @Override public void onConfigured(final CameraCaptureSession s) {
                                try {
                                    CaptureRequest.Builder pb = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                                    pb.addTarget(preview);
                                    s.setRepeatingRequest(pb.build(), null, h);
                                    // let auto-exposure settle before the still
                                    h.postDelayed(new Runnable() {
                                        @Override public void run() {
                                            try {
                                                CaptureRequest.Builder b = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
                                                b.addTarget(reader.getSurface());
                                                b.set(CaptureRequest.JPEG_ORIENTATION, 270);
                                                s.capture(b.build(), null, h);
                                            } catch (Exception e) {
                                                close(cam, ht);
                                            }
                                        }
                                    }, 700);
                                    h.postDelayed(new Runnable() {
                                        @Override public void run() { close(cam, ht); reader.close(); preview.release(); tex.release(); }
                                    }, 3000);
                                } catch (CameraAccessException | RuntimeException e) {
                                    close(cam, ht);
                                }
                            }

                            @Override public void onConfigureFailed(CameraCaptureSession s) { close(cam, ht); }
                        }, h);
                    } catch (CameraAccessException | RuntimeException e) {
                        close(cam, ht);
                    }
                }

                @Override public void onDisconnected(CameraDevice cam) { close(cam, ht); }

                @Override public void onError(CameraDevice cam, int error) { close(cam, ht); }
            }, h);
        } catch (CameraAccessException | SecurityException | IllegalArgumentException e) {
            ht.quitSafely();
        }
    }

    private static void close(CameraDevice cam, HandlerThread ht) {
        try { cam.close(); } catch (RuntimeException ignored) { }
        ht.quitSafely();
    }

    private static void save(Context c, byte[] jpeg, String pkg, int attempts) {
        String id = UUID.randomUUID().toString();
        try (FileOutputStream os = new FileOutputStream(fileFor(c, id))) {
            CryptoCore.encryptStream(new ByteArrayInputStream(jpeg), os, Keystore.wrapper(Keystore.VAULT_KEY));
            String where = pkg == null ? "ShieldLock" : AppLabels.label(c, pkg);
            EventLog.add(c, EventLog.INTRUDER_PHOTO, "Intruder photo taken on " + where + " after " + attempts + " wrong attempts", pkg, id);
        } catch (Exception ignored) {
        }
    }
}
