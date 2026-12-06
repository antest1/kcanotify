package com.antest1.kcanotify.sniffer;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;
import android.util.Log;

import com.google.firebase.crashlytics.FirebaseCrashlytics;

import java.util.List;
import java.util.concurrent.Executors;

/** The Android side of {@link KcaSnifferLog}: logcat, Crashlytics and the files folder. */
final class AndroidDeps {
    private static final String TAG = "KcaSniffer";

    private AndroidDeps() {}

    static KcaSnifferLog.Deps create() {
        KcaSnifferLog.Deps deps = new KcaSnifferLog.Deps();
        deps.io = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "sniffer-log");
            t.setDaemon(true);
            return t;
        });
        deps.sink = (level, message) -> {
            switch (level) {
                case ERROR:
                    Log.e(TAG, message);
                    break;
                case WARN:
                    Log.w(TAG, message);
                    break;
                default:
                    Log.i(TAG, message);
            }
        };
        deps.ticker = (period, task) -> {
            java.util.concurrent.ScheduledFuture<?> future = KcaSnifferLog.watchExecutor().scheduleWithFixedDelay(() -> {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    Log.e(TAG, "watch: " + e);
                }
            }, period, period, java.util.concurrent.TimeUnit.MILLISECONDS);
            return () -> future.cancel(false);
        };
        deps.reporter = new KcaSnifferLog.Reporter() {
            @Override
            public void log(String message) {
                FirebaseCrashlytics.getInstance().log(message);
            }

            @Override
            public void recordException(Throwable t) {
                FirebaseCrashlytics.getInstance().recordException(t);
            }

            @Override
            public void setKey(String key, String value) {
                FirebaseCrashlytics.getInstance().setCustomKey(key, value);
            }
        };
        return deps;
    }

    /** The reason the last process of the app ended, from API 30. */
    static String lastExitReason(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null;
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            List<ApplicationExitInfo> infos = am.getHistoricalProcessExitReasons(context.getPackageName(), 0, 1);
            if (infos.isEmpty()) return null;
            return String.valueOf(infos.get(0).getReason());
        } catch (RuntimeException e) {
            return null;
        }
    }
}
