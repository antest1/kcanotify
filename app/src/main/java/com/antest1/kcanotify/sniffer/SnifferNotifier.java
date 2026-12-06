package com.antest1.kcanotify.sniffer;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.TaskStackBuilder;
import androidx.core.content.ContextCompat;

import com.antest1.kcanotify.KcaConstants;
import com.antest1.kcanotify.KcaUtils;
import com.antest1.kcanotify.LocaleUtils;
import com.antest1.kcanotify.MainActivity;
import com.antest1.kcanotify.R;
import com.antest1.kcanotify.activity.SnifferStatusActivity;

/**
 * Tells about an unexpected sniffer stop, so a user in the game knows without opening the app.
 * Only the stops for now: a wrong alert does the most harm, and the other problems show on the
 * main chip and the status screen. A revoke is not told: the user turned the VPN off, or
 * started another VPN app.
 */
public final class SnifferNotifier {
    public static final String CHANNEL_ID = "kca_sniffer_status_channel";
    public static final long MIN_INTERVAL_MS = 30 * 60_000L;
    public static final int NOTIFICATION_ID = KcaUtils.getNotificationId(KcaConstants.NOTI_SNIFFER, 0);

    /** Set by the status screen while it is visible: it shows the stop by itself. */
    public static volatile boolean statusScreenVisible = false;

    private SnifferNotifier() {}

    /** The verdicts that are told, after a stop the user did not ask for. */
    public static boolean isNotified(SnifferVerdict v) {
        switch (v.code) {
            case SnifferVerdict.MITM_SETUP:
            case SnifferVerdict.MITM_STOPPED:
            case SnifferVerdict.STOPPED_ERROR:
                return true;
            default:
                return false;
        }
    }

    public static boolean shouldNotify(SnifferSnapshot s, SnifferVerdict v, boolean screenVisible) {
        // a stop, or a tunnel that died while the session is still open
        boolean stopped = s.hasUnseenUnexpectedStop() || (s.sessionOpen && s.tunnelDead);
        if (screenVisible || !stopped || !isNotified(v)) return false;
        return s.lastNotifyTime == 0 || s.now - s.lastNotifyTime >= MIN_INTERVAL_MS
                || s.now < s.lastNotifyTime;
    }

    /**
     * After a session ended unexpectedly, or its tunnel died. Quietly does nothing without the
     * notification permission. The time of the last one is cleared when the sniffer starts again.
     */
    public static void onUnexpectedStop(Context context) {
        try {
            KcaSnifferLog log = KcaSnifferLog.get();
            SnifferSnapshot s = log.snapshot();
            SnifferVerdict v = SnifferVerdict.of(s, SnifferEnv.read(context));
            if (!shouldNotify(s, v, statusScreenVisible) || !canNotify(context)) return;
            notify(context, v);
            log.setLastNotifyTime(s.now);
        } catch (RuntimeException e) {
            // a notification is not worth a crash of the service
        }
    }

    public static void cancel(Context context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID);
    }

    private static boolean canNotify(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    private static void notify(Context base, SnifferVerdict v) {
        // the VPN service is not a BaseService: take the app language from here
        Context context = LocaleUtils.getLocalizedContext(base);
        NotificationManager manager = (NotificationManager) base.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // heads-up without a sound; the importance cannot be changed after it is made
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    context.getString(R.string.sniffer_noti_channel), NotificationManager.IMPORTANCE_HIGH);
            channel.setSound(null, null);
            channel.enableVibration(false);
            manager.createNotificationChannel(channel);
        }

        // back from the status screen goes to the main screen, also when the game is in front
        PendingIntent open = TaskStackBuilder.create(base)
                .addNextIntent(new Intent(base, MainActivity.class))
                .addNextIntent(new Intent(base, SnifferStatusActivity.class))
                .getPendingIntent(0, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String reason = reasonText(context, v);
        String tap = context.getString(R.string.sniffer_noti_tap);
        NotificationCompat.Builder builder = KcaUtils.createBuilder(base, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_stat_notify_0)
                .setContentTitle(context.getString(R.string.sniffer_noti_title))
                .setContentText(reason)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(reason + "\n" + tap))
                // quiet by the channel; setSilent would also keep it from popping up
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true);
        manager.notify(NOTIFICATION_ID, builder.build());
    }

    /** Also shown in the verdict preview of debug builds. */
    public static String reasonText(Context context, SnifferVerdict v) {
        switch (v.code) {
            case SnifferVerdict.MITM_SETUP:
                return context.getString(R.string.sniffer_noti_mitm_setup, context.getString(R.string.tls_decryption));
            case SnifferVerdict.MITM_STOPPED:
                return context.getString(R.string.sniffer_noti_mitm_stopped);
            default:
                return context.getString(R.string.sniffer_noti_stopped_error);
        }
    }
}
