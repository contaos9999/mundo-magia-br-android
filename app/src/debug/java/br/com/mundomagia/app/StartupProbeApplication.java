
package br.com.mundomagia.app;

import android.app.Application;
import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.ContentValues;
import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.net.Uri;
import java.io.OutputStream;
import java.io.StringWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

public final class StartupProbeApplication
        extends Application {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);

        Thread.UncaughtExceptionHandler previous =
            Thread.getDefaultUncaughtExceptionHandler();

        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                save("Crash", sw.toString());
            } catch (Throwable ignored) {
            } finally {
                if (previous != null) {
                    previous.uncaughtException(t, e);
                } else {
                    android.os.Process.killProcess(
                        android.os.Process.myPid());
                }
            }
        });

        save("Start", "V3R_STARTUP_ATTACHED");
    }

    @Override
    public void onCreate() {
        super.onCreate();
        StringBuilder info = new StringBuilder(
            "V3R_APPLICATION_CREATED\n");

        if (Build.VERSION.SDK_INT >= 30) {
            try {
                ActivityManager am =
                    getSystemService(ActivityManager.class);

                for (ApplicationExitInfo e :
                    am.getHistoricalProcessExitReasons(
                        getPackageName(), 0, 8)) {
                    info.append("reason=").append(e.getReason())
                        .append(" status=").append(e.getStatus())
                        .append(" timestamp=").append(e.getTimestamp())
                        .append("\n");
                }
            } catch (Exception ignored) {
            }
        }

        save("History", info.toString());
    }

    private void save(String type, String value) {
        if (Build.VERSION.SDK_INT < 29) return;
        Uri uri = null;

        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME,
                "MMBR-V3R-" + type + "-" +
                System.currentTimeMillis() + ".txt");

            cv.put(MediaStore.MediaColumns.MIME_TYPE,
                "text/plain");

            cv.put(MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/");

            cv.put(MediaStore.MediaColumns.IS_PENDING, 1);

            uri = getContentResolver().insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);

            if (uri == null) return;

            try (OutputStream out =
                getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new java.io.IOException();
                out.write(value.getBytes(StandardCharsets.UTF_8));
            }

            cv.clear();
            cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
            getContentResolver().update(uri, cv, null, null);

        } catch (Throwable ignored) {
            try {
                if (uri != null)
                    getContentResolver().delete(uri, null, null);
            } catch (Throwable ignoredAgain) {}
        }
    }
}
