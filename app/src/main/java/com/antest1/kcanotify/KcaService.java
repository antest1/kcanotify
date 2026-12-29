package com.antest1.kcanotify;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.ForegroundServiceStartNotAllowedException;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.PowerManager;
import android.os.StrictMode;
import android.os.SystemClock;
import android.os.Vibrator;
import android.service.notification.StatusBarNotification;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceManager;
import android.provider.Settings;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import android.util.Log;
import android.widget.Toast;

import com.antest1.kcanotify.sniffer.KcaSnifferLog;
import com.antest1.kcanotify.sniffer.SnifferNotifier;
import com.google.firebase.crashlytics.FirebaseCrashlytics;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSyntaxException;
import java.io.UnsupportedEncodingException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static androidx.core.app.NotificationManagerCompat.IMPORTANCE_DEFAULT;
import static androidx.core.app.NotificationManagerCompat.IMPORTANCE_HIGH;
import static android.widget.Toast.makeText;
import static com.antest1.kcanotify.KcaAlarmService.DELETE_ACTION;
import static com.antest1.kcanotify.KcaApiData.*;
import static com.antest1.kcanotify.KcaConstants.*;
import static com.antest1.kcanotify.KcaFleetViewService.REFRESH_FLEETVIEW_ACTION;
import static com.antest1.kcanotify.KcaQuestViewService.REFRESH_QUESTVIEW_ACTION;
import static com.antest1.kcanotify.KcaTimerWidget.WIDGET_DATA_UPDATE;
import static com.antest1.kcanotify.KcaUtils.createBuilder;
import static com.antest1.kcanotify.KcaUtils.doVibrate;
import static com.antest1.kcanotify.KcaUtils.getBooleanPreferences;
import static com.antest1.kcanotify.KcaUtils.getId;
import static com.antest1.kcanotify.KcaUtils.getNotificationId;
import static com.antest1.kcanotify.KcaUtils.getStringFromException;
import static com.antest1.kcanotify.KcaUtils.getStringPreferences;
import static com.antest1.kcanotify.KcaUtils.joinStr;
import static com.antest1.kcanotify.KcaUtils.setPreferences;
import static com.antest1.kcanotify.KcaUtils.showDataLoadErrorToast;
import static com.antest1.kcanotify.KcaViewButtonService.REMOVE_FAIRY_ACTION;
import static com.antest1.kcanotify.KcaViewButtonService.RETURN_FAIRY_ACTION;

public class KcaService extends BaseService {
    public static final String KCASERVICE_START = "kcaservice_start";
    public static final String KCASERVICE_STOP = "kcaservice_stop";

    public static final String SERVICE_CHANNEL_ID = "kcaservice_noti_channel_";
    public static final String SERVICE_CHANNEL_ID_OLD = "noti_service_channel";
    public static final String SERVICE_CHANNEL_NAME = "Kcanotify Service";
    public static final String SERVICE_STATUS_CHANNEL_ID = "kcaservice_status_channel";
    public static final String SERVICE_STATUS_CHANNEL_NAME = "Kcanotify Service Status";
    private static final String CRASHLYTICS_KEY_PACKET_API = "packet_api";
    private static final long SLOW_PACKET_MILLIS = 200;
    // sent when the user clears the service notification
    private static final String ACTION_SERVICE_NOTI_CLEARED = "com.antest1.kcanotify.SERVICE_NOTI_CLEARED";
    private static final long SERVICE_NOTI_REPOST_DELAY_MILLIS = 500;
    // writes responses as received off the main thread, in the order they came
    private static final ExecutorService responseWriter = Executors.newSingleThreadExecutor();
    private boolean foregroundStartBlocked = false;
    // whether this instance handled START: a STOP sent while the service is off creates one that never ran
    private boolean startHandled = false;

    public static boolean isInitState = false;
    public static boolean isFirstState;
    public static boolean restartFlag = false;
    // when a started service was turned off in this process (elapsedRealtime), or -1 if none has been on
    private static long stoppedAt = -1;
    private static final long RESTART_GAP_MS = 3 * 60 * 1000L;

    public static boolean isServiceOn = false;
    public static boolean isPortAccessed = false;
    public static boolean isAkashiTimerNotiWait = true;
    public static int heavyDamagedMode = 0;

    public static int checkKdockId = -1;
    public static int checkLargeFlag = -1;
    public static int checkHighSpeed = -1;

    public static boolean kaisouProcessFlag = false;
    public static String currentNodeInfo = "";
    public static boolean isInBattle;
    public static boolean isCombined;

    KcaDBHelper dbHelper;
    KcaQuestTracker questTracker;
    KcaDropLogger dropLogger;
    KcaResourceLogger resourceLogger;
    KcaPacketLogger packetLogger;
    KcaPoiDBAPI poiApiClient;
    KcaKcrdbAPI kcrdbApiClient;

    KcaDeckInfo deckInfoCalc;
    KcaForegroundCheck foregroundCheck;

    AlarmManager alarmManager;
    AudioManager mAudioManager;
    Vibrator vibrator = null;
    MediaPlayer mediaPlayer;
    NotificationManager notifiManager;

    Runnable timer;
    int notificationTimeCounter;

    private String notifyTitle = "";
    private String notifyContent = "";
    private NotificationCompat.Builder notifyBuilder;
    private String postedNotifyTitle = null;
    private String postedNotifyContent = null;
    // notifyBuilder is only touched on the main thread; timer ticks are posted here
    private final Handler notificationUpdateHandler = new Handler(Looper.getMainLooper());
    private final Runnable serviceNotificationReposter = this::repostServiceNotification;
    private BroadcastReceiver serviceNotificationClearedReceiver;

    kcaServiceHandler handler;
    kcaNotificationHandler nHandler;
    LocalBroadcastManager broadcaster;
    ScheduledExecutorService timeScheduler = null;
    private BroadcastReceiver receiver;

    String kcaFirstDeckInfo;
    boolean api_start2_init = false;
    Gson gson = new GsonBuilder().setLenient().create();

    public static boolean getServiceStatus() {
        return isServiceOn;
    }

    private void createServiceChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel;
            if (getBooleanPreferences(getApplicationContext(), PREF_KCA_SET_PRIORITY)) {
                channel = new NotificationChannel(getServiceChannelId(), SERVICE_CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH);
            } else {
                channel = new NotificationChannel(getServiceChannelId(), SERVICE_CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT);
            }
            channel.enableVibration(false);
            channel.setSound(null, null);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
            notifiManager.deleteNotificationChannel(SERVICE_CHANNEL_ID_OLD);
            notifiManager.createNotificationChannel(channel);
        }
    }

    private String getServiceChannelId() {
        boolean priority = getBooleanPreferences(getApplicationContext(), PREF_KCA_SET_PRIORITY);
        return SERVICE_CHANNEL_ID.concat(String.valueOf(priority));
    }

    void runTimer() {
        if (timeScheduler == null || timeScheduler.isShutdown()) {
            if (isMissionTimerViewEnabled() || isAkashiTimerNotiEnabled()) {
                timeScheduler = Executors.newSingleThreadScheduledExecutor();
                timeScheduler.scheduleAtFixedRate(timer, 0, 1, TimeUnit.SECONDS);
            }
        }
    }

    void stopTimer() {
        if (timeScheduler != null) {
            timeScheduler.shutdown();
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            if (KCASERVICE_START.equals(intent.getAction())) {
                if (BuildConfig.DEBUG) {
                    // list disk access on the main thread in logcat
                    StrictMode.setThreadPolicy(new StrictMode.ThreadPolicy.Builder()
                            .detectDiskReads().detectDiskWrites().penaltyLog().build());
                }
                // the first start in the process asks for a game restart to load the user data;
                // turning the service off and on keeps the state of the earlier one instead,
                // unless it was off long enough to miss changes in the game
                if (stoppedAt < 0 || SystemClock.elapsedRealtime() - stoppedAt > RESTART_GAP_MS) {
                    restartFlag = true;
                }
                startHandled = true;
                isServiceOn = true;
                isFirstState = true;
                SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
                prefs.edit().putBoolean(PREF_SVC_ENABLED, true).apply();

                dbHelper = new KcaDBHelper(getApplicationContext(), null, KCANOTIFY_DB_VERSION);
                questTracker = new KcaQuestTracker(getApplicationContext(), null, KCANOTIFY_QTDB_VERSION);
                dropLogger = new KcaDropLogger(getApplicationContext(), null, KCANOTIFY_DROPLOG_VERSION);
                resourceLogger = new KcaResourceLogger(getApplicationContext(), null, KCANOTIFY_RESOURCELOG_VERSION);
                packetLogger = new KcaPacketLogger(getApplicationContext(), null, KCANOTIFY_PACKETLOG_VERSION);
                deckInfoCalc = new KcaDeckInfo(getBaseContext());
                KcaApiData.setDBHelper(dbHelper);

                // game data (about 2MB, read on this thread) is read only when it is not in memory yet,
                // since every update applies it there too; KcaDeckInfo above has done this already
                KcaUtils.setDefaultGameData(getApplicationContext(), dbHelper);

                AssetManager assetManager = getResources().getAssets();
                int loadMapEdgeInfoResult = loadMapEdgeInfoFromStorage(getApplicationContext());
                if (loadMapEdgeInfoResult != 1) {
                    Toast.makeText(this, "Error loading Map Edge Info", Toast.LENGTH_LONG).show();
                }

                int loadSubMapInfoResult = loadSubMapInfoFromStorage(getApplicationContext());
                if (loadSubMapInfoResult != 1) {
                    Toast.makeText(this, "Error loading Map Sub Info", Toast.LENGTH_LONG).show();
                }

                int loadShipFilterDataResult = loadShipFilterDataFromStorage(getApplicationContext());
                if (loadShipFilterDataResult != 1) {
                    Toast.makeText(this, "Error loading Ship Filter Data Info", Toast.LENGTH_LONG).show();
                }

                int loadExpShipInfoResult = loadShipExpInfoFromAssets(assetManager);
                if (loadExpShipInfoResult != 1) {
                    Toast.makeText(this, "Error loading Exp Ship Info", Toast.LENGTH_LONG).show();
                }

                loadSimpleExpeditionInfoFromStorage(getApplicationContext());
                loadShipInitEquipCountFromStorage(getApplicationContext());
                loadQuestTrackDataFromStorage(getApplicationContext());
                dbHelper.initExpScore();

                showDataLoadErrorToast(getApplicationContext(), getString(R.string.download_check_error));

                mediaPlayer = new MediaPlayer();
                mediaPlayer.setOnCompletionListener(mp -> {
                    mp.stop();
                    mp.reset();
                });
                vibrator = KcaUtils.getVibrator(this);

                alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
                mAudioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                notifiManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                createServiceChannel();
                notifiManager.cancel(getNotificationId(NOTI_SERVICE_STATUS, 0));

                handler = new kcaServiceHandler(this);
                nHandler = new kcaNotificationHandler(this);
                broadcaster = LocalBroadcastManager.getInstance(this);

                String kc_app = getStringPreferences(getApplicationContext(), PREF_KC_PACKAGE);
                int sniffer_mode = Integer.parseInt(getStringPreferences(getApplicationContext(), PREF_SNIFFER_MODE));
                Log.e("KCA-S", String.valueOf(sniffer_mode));

                KcaVpnData.initVpnDataQueue();
                if (kc_app.equals(KC_PACKAGE_NAME) || sniffer_mode == SNIFFER_ACTIVE) {
                    KcaVpnData.setHandler(handler);
                } else if (sniffer_mode == SNIFFER_PASSIVE) {
                    KcaReceiver.setHandler(handler);
                } else {
                    stopSelf();
                }

                // the setting is checked when sending, so turning it on applies without a restart
                poiApiClient = new KcaPoiDBAPI(handler);
                kcrdbApiClient = new KcaKcrdbAPI();

                KcaBattle.setHandler(nHandler);
                KcaApiData.setHandler(nHandler);
                KcaAlarmService.setHandler(nHandler);
                MainActivity.setHandler(nHandler);
                MainPreferenceFragment.setHandler(nHandler);
                KcaFairySelectActivity.setHandler(nHandler);
                KcaViewButtonService.setHandler(nHandler);
                KcaAkashiRepairInfo.initAkashiTimer();
                KcaNosakiInfo.initNosakiTimer();

                if (sniffer_mode == SNIFFER_PASSIVE) {
                    receiver = new KcaReceiver();
                    IntentFilter filter = new IntentFilter();
                    filter.addAction(GOTO_BROADCAST_ACTION);
                    filter.addAction(BROADCAST_ACTION);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
                    } else {
                        registerReceiver(receiver, filter);
                    }
                }

                notifyBuilder = createBuilder(this, getServiceChannelId());
                notifyTitle = KcaUtils.format(getString(R.string.kca_init_title), getString(R.string.app_name));
                notifyContent = getString(R.string.kca_init_content);

                kcaFirstDeckInfo = getString(R.string.kca_init_content);
                initViewNotificationBuilder(notifyTitle, notifyContent);
                postedNotifyTitle = null;
                postedNotifyContent = null;
                registerServiceNotificationClearedReceiver();

                KcaMoraleInfo.initMoraleValue(Integer.parseInt(
                        getStringPreferences(getApplicationContext(), PREF_KCA_MORALE_MIN)));

                Handler toForegroundHandler = new Handler(getMainLooper());
                toForegroundHandler.removeCallbacksAndMessages(null);
                toForegroundHandler.postDelayed(this::startForegroundOrStop, 24);

                if (getBooleanPreferences(getApplicationContext(), PREF_FAIRY_AUTOHIDE)) {
                    foregroundCheck = new KcaForegroundCheck(this);
                    foregroundCheck.command(KcaForegroundCheck.FAIRY_FORECHECK_ON);
                }

                notificationTimeCounter = -1;
                timer = () -> {
                    if (isMissionTimerViewEnabled()) {
                        notificationUpdateHandler.post(this::onNotificationTimerTick);
                    }
                    if (KcaAkashiRepairInfo.getAkashiTimerValue() > 0) {
                        int second = KcaAkashiRepairInfo.getAkashiElapsedTimeInSecond();
                        if (second >= AKASHI_TIMER_20MIN && isAkashiTimerNotiWait) {
                            isAkashiTimerNotiWait = false;
                        }
                    }
                };
                processExpeditionInfo(true);
                runTimer();

            } else if (KCASERVICE_STOP.equals(intent.getAction())) {
                shutdownService();
                stopSelfResult(startId);
            }
        }
        return START_REDELIVER_INTENT;
    }

    private void shutdownService() {
        if (dbHelper != null) dbHelper.close();
        stopService(new Intent(this, KcaBattleViewService.class));
        stopService(new Intent(this, KcaQuestViewService.class));
        stopService(new Intent(this, KcaFleetViewService.class));
        stopService(new Intent(this, KcaAkashiViewService.class));
        stopService(new Intent(this, KcaMapHpPopupService.class));
        stopService(new Intent(this, KcaConstructPopupService.class));
        stopService(new Intent(this, KcaDevelopPopupService.class));
        stopService(new Intent(this, KcaLandAirBasePopupService.class));
        stopService(new Intent(this, KcaViewButtonService.class));
        stopService(new Intent(this, KcaExpeditionCheckViewService.class));
        stopService(new Intent(this, KcaCustomToastService.class));
        stopService(new Intent(this, KcaFleetCheckPopupService.class));
        stopService(new Intent(this, KcaDockingPopupService.class));
        setServiceDown();
        KcaAlarmService.clearAlarmCount();
    }

    private void startForegroundOrStop() {
        try {
            ServiceCompat.startForeground(this, getNotificationId(NOTI_FRONT, 1), notifyBuilder.build(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } catch (IllegalStateException e) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                    || !(e instanceof ForegroundServiceStartNotAllowedException)) throw e;
            // The system restarted this service in background (START_REDELIVER_INTENT), where
            // Android 12+ does not let it become a foreground service. Stop cleanly and let the
            // user restart it from a notification instead of crashing.
            Log.w("KCA", "startForeground not allowed: " + e.getMessage());
            FirebaseCrashlytics.getInstance().recordException(e);
            foregroundStartBlocked = true;
            PreferenceManager.getDefaultSharedPreferences(this).edit()
                    .putBoolean(PREF_SVC_ENABLED, false).apply();
            shutdownService();
            stopSelf();
        }
    }

    // Shown after the service is destroyed, since onDestroy cancels all notifications
    private void showServiceStoppedNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(SERVICE_STATUS_CHANNEL_ID,
                    SERVICE_STATUS_CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT);
            channel.setSound(null, null);
            channel.enableVibration(false);
            notifiManager.createNotificationChannel(channel);
        }

        Intent restartIntent = new Intent(this, MainActivity.class)
                .setAction(MainActivity.ACTION_RESTART_SERVICE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent restartPendingIntent = PendingIntent.getActivity(this, 0, restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title = KcaUtils.format(getString(R.string.svc_stopped_title), getString(R.string.app_name));
        String text = getString(R.string.svc_stopped_text);
        NotificationCompat.Builder builder = createBuilder(this, SERVICE_STATUS_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_stat_notify_0)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(restartPendingIntent)
                .setAutoCancel(true)
                .addAction(new NotificationCompat.Action(0,
                        getString(R.string.svc_stopped_action_restart), restartPendingIntent));

        // battery optimization exemption also lets the service restart in background
        if (!KcaUtils.isIgnoringBatteryOptimizations(this)) {
            Intent batteryIntent = KcaUtils.getBatteryOptimizationSettingsIntent(this);
            batteryIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent batteryPendingIntent = PendingIntent.getActivity(this, 1, batteryIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            text = text.concat("\n").concat(getString(R.string.svc_stopped_battery_hint));
            builder.addAction(new NotificationCompat.Action(0,
                    getString(R.string.svc_stopped_action_battery), batteryPendingIntent));
        }
        builder.setStyle(new NotificationCompat.BigTextStyle().bigText(text));
        notifiManager.notify(getNotificationId(NOTI_SERVICE_STATUS, 0), builder.build());
    }

    public void setServiceDown() {
        isPortAccessed = false;
        stopTimer();
        notificationUpdateHandler.removeCallbacksAndMessages(null);
        stopForeground(STOP_FOREGROUND_REMOVE);

        // the sniffer and the receiver no longer hand data to a stopped service
        if (KcaVpnData.handler == handler) KcaVpnData.setHandler(null);
        if (KcaReceiver.handler == handler) KcaReceiver.setHandler(null);
        handler = null;
        nHandler = null;

        if (mediaPlayer != null) {
            // release() can block on the audio service binder, so keep it off the main thread
            final MediaPlayer player = mediaPlayer;
            mediaPlayer = null;
            player.setOnCompletionListener(null);
            new Thread(player::release).start();
        }

        isServiceOn = false;
    }

    public void onDestroy() {
        if (receiver != null) unregisterReceiver(receiver);
        receiver = null;
        if (serviceNotificationClearedReceiver != null) unregisterReceiver(serviceNotificationClearedReceiver);
        serviceNotificationClearedReceiver = null;
        if (foregroundCheck != null) foregroundCheck.exit();
        foregroundCheck = null;
        if (notifiManager != null) {
            // all but the sniffer's notice, which is about the VPN service and outlives this one
            try {
                for (StatusBarNotification n : notifiManager.getActiveNotifications()) {
                    if (n.getId() != SnifferNotifier.NOTIFICATION_ID) notifiManager.cancel(n.getTag(), n.getId());
                }
            } catch (RuntimeException e) {
                notifiManager.cancelAll();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                notifiManager.deleteNotificationChannel(getServiceChannelId());
            }
            if (foregroundStartBlocked) showServiceStoppedNotification();
        }
        notifiManager = null;
        if (startHandled) stoppedAt = SystemClock.elapsedRealtime();
        super.onDestroy();
    }

    // Android 14 lets the user swipe the service notification away, and One UI 7 also removes it
    // with "Clear all". The service keeps running, so show it again; it only comes back by itself
    // when its text changes.
    private void registerServiceNotificationClearedReceiver() {
        if (serviceNotificationClearedReceiver != null) return;
        serviceNotificationClearedReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                notificationUpdateHandler.removeCallbacks(serviceNotificationReposter);
                // posting it again during the clear animation can get it cleared along
                notificationUpdateHandler.postDelayed(serviceNotificationReposter, SERVICE_NOTI_REPOST_DELAY_MILLIS);
            }
        };
        ContextCompat.registerReceiver(this, serviceNotificationClearedReceiver,
                new IntentFilter(ACTION_SERVICE_NOTI_CLEARED), ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    private void repostServiceNotification() {
        if (!isServiceOn || notifiManager == null || notifyBuilder == null) return;
        updateNotification(false);
    }

    private void initViewNotificationBuilder(String title, String content) {
        Intent aIntent = new Intent(KcaService.this, MainActivity.class);
        PendingIntent pendingIntent;
        pendingIntent = PendingIntent.getActivity(KcaService.this, 0, aIntent,
                PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        // only sent when the user clears it, not when the service removes it
        PendingIntent clearedPendingIntent = PendingIntent.getBroadcast(KcaService.this, 0,
                new Intent(ACTION_SERVICE_NOTI_CLEARED).setPackage(getPackageName()),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        int type = KcaAlarmService.getAlarmCount() > 0 ? 1 : 0;
        String fairyId = "noti_icon_".concat(getStringPreferences(getApplicationContext(), PREF_FAIRY_ICON));
        int viewBitmapSmallId = getId("ic_stat_notify_".concat(String.valueOf(type)), R.mipmap.class);
        Bitmap viewBitmap = KcaUtils.getFairyImageFromStorage(getApplicationContext(), fairyId, dbHelper);

        notifyBuilder.setContentTitle(title)
                .setSmallIcon(viewBitmapSmallId)
                .setLargeIcon(viewBitmap)
                .setTicker(title)
                .setContentIntent(pendingIntent)
                .setDeleteIntent(clearedPendingIntent)
                .setOnlyAlertOnce(true)
                .setContentText(content)
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText(content))
                .setOngoing(true).setAutoCancel(false);

        if (getBooleanPreferences(getApplicationContext(), PREF_KCA_SET_PRIORITY)) {
            notifyBuilder.setPriority(IMPORTANCE_HIGH);
        } else {
            notifyBuilder.setPriority(IMPORTANCE_DEFAULT);
        }
    }

    private void updateViewNotificationBuilder(String title, String content2) {
        Intent aIntent = new Intent(KcaService.this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(KcaService.this, 0, aIntent,
                PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        notifyBuilder.setContentTitle(title)
                .setTicker(title)
                .setContentIntent(pendingIntent)
                .setContentText(content2)
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText(content2));
    }

    private void updateExpViewNotification() {
        int viewType = getExpeditionType();
        notifyContent = "";
        if (isMissionTimerViewEnabled()) {
            if (!KcaExpedition2.isMissionExist()) {
                if (isFirstState) notifyContent = KcaUtils.format("%s %s", getString(R.string.app_name), getString(R.string.app_version));
                else notifyContent = notifyContent.concat(getString(R.string.kca_view_noexpedition));
            } else {
                List<String> kcaExpStrList = new ArrayList<>();
                for (int i = 1; i < 4; i++) {
                    String str = KcaExpedition2.getTimeInfoStr(i, viewType);
                    if (!str.isEmpty()) {
                        kcaExpStrList.add(str);
                    }
                }
                if (viewType == 1) {
                    int value = (notificationTimeCounter / 2) % (kcaExpStrList.size());
                    String countStr = KcaUtils.format(" (%d/%d)", value+1, kcaExpStrList.size());
                    notifyContent = kcaExpStrList.get(value).concat(countStr);
                } else {
                    notifyContent = joinStr(kcaExpStrList, " / ");
                }
            }
            if (notifyContent.trim().isEmpty()) {
                notifyContent = notifyContent.concat(getString(R.string.kca_view_noexpedition));
            }
        } else {
            notifyContent = KcaUtils.format("%s %s", getString(R.string.app_name), getString(R.string.app_version));
        }

        String nodeString = "";
        if (!currentNodeInfo.isEmpty()) {
            nodeString = KcaUtils.format("[%s]", currentNodeInfo.replaceAll("[()]", "").replaceAll("\\s", "/"));
        }

        switch (heavyDamagedMode) {
            case HD_DAMECON:
                notifyTitle = KcaUtils.format(getString(R.string.kca_view_hdmg_damecon_format), getString(R.string.app_name), nodeString).trim();
                break;
            case HD_DANGER:
                notifyTitle = KcaUtils.format(getString(R.string.kca_view_hdmg_format), getString(R.string.app_name), nodeString).trim();
                break;
            default:
                notifyTitle = KcaUtils.format(getString(R.string.kca_view_normal_format), getString(R.string.app_name), nodeString).trim();
                break;
        }
        updateNotification(true);
    }

    private void onNotificationTimerTick() {
        if (!isServiceOn || notifiManager == null || notifyBuilder == null) return;
        notificationTimeCounter += 1;
        if (notificationTimeCounter == 120) {
            notificationTimeCounter = 0;
        }
        // no one sees the notification text while the screen is off
        PowerManager powerManager = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (powerManager != null && !powerManager.isInteractive()) return;
        updateExpViewNotification();
    }

    private void updateNotification(boolean change_content) {
        if (change_content) {
            // avoid re-posting unchanged content: frequent updates of the same notification
            // make SystemUI fail to inflate it on Android 8-11 ("Bad notification posted")
            if (notifyTitle.equals(postedNotifyTitle) && notifyContent.equals(postedNotifyContent)) return;
            updateViewNotificationBuilder(notifyTitle, notifyContent);
            postedNotifyTitle = notifyTitle;
            postedNotifyContent = notifyContent;
        }
        notifiManager.notify(getNotificationId(NOTI_FRONT, 1), notifyBuilder.build());
    }

    private void setExpeditionAlarm(int idx, int mission_no, String deck_name, long arrive_time, boolean cancel_flag, boolean ca_flag, Intent aIntent) {
        if (!getReturnFlag(mission_no) && !cancel_flag) return;

        JsonObject expeditionAlarmData = new JsonObject();
        expeditionAlarmData.addProperty("type", KcaAlarmService.TYPE_EXPEDITION);
        expeditionAlarmData.addProperty("idx", idx);
        expeditionAlarmData.addProperty("mission_no", mission_no);
        expeditionAlarmData.addProperty("kantai_name", deck_name);
        expeditionAlarmData.addProperty("cancel_flag", cancel_flag);
        expeditionAlarmData.addProperty("ca_flag", ca_flag);
        if (ca_flag) idx = idx | KcaAlarmService.EXP_CANCEL_FLAG;

        aIntent.putExtra("data", expeditionAlarmData.toString());
        PendingIntent pendingIntent = PendingIntent.getService(
                getApplicationContext(),
                getNotificationId(NOTI_EXP, idx),
                aIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        setAlarm(arrive_time, pendingIntent, getNotificationId(NOTI_EXP, idx), true);
    }

    private void setDockingAlarm(int dockId, int shipId, long complete_time, Intent aIntent) {
        int shipKcId = -1;
        JsonObject shipData = KcaApiData.getUserShipDataById(shipId, "ship_id");
        if (shipData != null) shipKcId = shipData.get("ship_id").getAsInt();

        JsonObject dockingAlarmData = new JsonObject();
        dockingAlarmData.addProperty("type", KcaAlarmService.TYPE_DOCKING);
        dockingAlarmData.addProperty("dock_id", dockId);
        dockingAlarmData.addProperty("ship_id", shipKcId);

        aIntent.putExtra("data", dockingAlarmData.toString());
        PendingIntent pendingIntent = PendingIntent.getService(
                getApplicationContext(),
                getNotificationId(NOTI_DOCK, dockId),
                aIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        setAlarm(complete_time, pendingIntent, getNotificationId(NOTI_DOCK, dockId), true);
    }

    private void setMoraleAlarm(int deckId, String deck_name, long complete_time, Intent aIntent) {
        JsonObject moraleAlarmData = new JsonObject();
        moraleAlarmData.addProperty("type", KcaAlarmService.TYPE_MORALE);
        moraleAlarmData.addProperty("kantai_name", deck_name);
        moraleAlarmData.addProperty("idx", deckId);

        aIntent.putExtra("data", moraleAlarmData.toString());
        PendingIntent pendingIntent = PendingIntent.getService(
                getApplicationContext(),
                getNotificationId(NOTI_MORALE, deckId),
                aIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        setAlarm(complete_time, pendingIntent, getNotificationId(NOTI_DOCK, deckId), false);
    }

    private void setAkashiAlarm(Intent aIntent) {
        JsonObject akashiAlarmData = new JsonObject();
        akashiAlarmData.addProperty("type", KcaAlarmService.TYPE_AKASHI);
        aIntent.putExtra("data", akashiAlarmData.toString());
        PendingIntent pendingIntent = PendingIntent.getService(
                getApplicationContext(),
                getNotificationId(NOTI_AKASHI, 0),
                aIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        long complete_time = KcaAkashiRepairInfo.getAkashiRepairTime();
        if (complete_time > 0 && hasAkashiRepairTarget()) setAlarm(complete_time, pendingIntent, getNotificationId(NOTI_AKASHI, 0), false);
    }

    // checked with the fleets as they are when the alarm is set; without fleet data the alarm is kept
    private boolean hasAkashiRepairTarget() {
        JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
        return portdeckdata == null || deckInfoCalc.hasAkashiRepairTarget(portdeckdata);
    }

    private void setNosakiAlarm(Intent aIntent) {
        JsonObject nosakiAlarmData = new JsonObject();
        nosakiAlarmData.addProperty("type", KcaAlarmService.TYPE_NOSAKI);
        aIntent.putExtra("data", nosakiAlarmData.toString());
        PendingIntent pendingIntent = PendingIntent.getService(
                getApplicationContext(),
                getNotificationId(NOTI_NOSAKI, 0),
                aIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        long gain_time = KcaNosakiInfo.getNosakiGainTime();
        if (gain_time > 0 && hasNosakiGainTarget()) setAlarm(gain_time, pendingIntent, getNotificationId(NOTI_NOSAKI, 0), false);
    }

    // checked with the fleets as they are when the alarm is set; without fleet data the alarm is kept
    private boolean hasNosakiGainTarget() {
        JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
        return portdeckdata == null || deckInfoCalc.hasNosakiGainTarget(portdeckdata);
    }

    private void toastInfo() {
        if (KcaFleetCheckPopupService.isActive()) {
            Intent qintent = new Intent(getBaseContext(), KcaFleetCheckPopupService.class);
            qintent.setAction(KcaFleetCheckPopupService.FCHK_SHOW_ACTION);
            startService(qintent);
        }
    }

    private static class kcaServiceHandler extends Handler {
        private final WeakReference<KcaService> mService;

        kcaServiceHandler(KcaService service) {
            super(Looper.getMainLooper());
            mService = new WeakReference<>(service);
        }

        @Override
        public void handleMessage(@NonNull Message msg) {
            KcaService service = mService.get();
            if (service == null) {
                if (msg.getData().getBoolean("sniffer")) {
                    KcaSnifferLog.get().count(KcaSnifferLog.Counter.DROPPED_SVC_GONE);
                }
                return;
            }

            // an ANR happens while a packet is handled: keep its API in the report, and log slow ones
            String api = getApiPath(msg.getData().getString("url"));
            FirebaseCrashlytics crashlytics = FirebaseCrashlytics.getInstance();
            crashlytics.setCustomKey(CRASHLYTICS_KEY_PACKET_API, api);
            long startTime = SystemClock.uptimeMillis();
            long startWriteNanos = KcaDBHelper.getMainThreadWriteNanos();
            try {
                service.handleServiceMessage(msg);
            } finally {
                crashlytics.setCustomKey(CRASHLYTICS_KEY_PACKET_API, "");
                long time = SystemClock.uptimeMillis() - startTime;
                if (time >= SLOW_PACKET_MILLIS) {
                    long writeTime = TimeUnit.NANOSECONDS.toMillis(KcaDBHelper.getMainThreadWriteNanos() - startWriteNanos);
                    String message = KcaUtils.format("slow packet %s: %dms (db write %dms)", api, time, writeTime);
                    crashlytics.log(message);
                    Log.w("KCA", message);
                }
            }
        }

        // only the path of the API, without the host, parameters or body, so no game data goes to Crashlytics
        private static String getApiPath(String url) {
            if (url == null) return "";
            String path = Uri.parse(url).getPath();
            return path != null ? path : "";
        }
    }

    public void handleServiceMessage(Message msg) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
        boolean fromSniffer = msg.getData().getBoolean("sniffer");
        if (!prefs.getBoolean(PREF_SVC_ENABLED, false)) {
            if (fromSniffer) KcaSnifferLog.get().count(KcaSnifferLog.Counter.DROPPED_SVC_OFF);
            return;
        }
        String url = msg.getData().getString("url");
        if (url == null || url.isEmpty()) return;
        if (fromSniffer && !url.equals(KCA_API_VPN_DATA_ERROR)) {
            KcaSnifferLog.get().dispatched();
        }

        byte[] raw = msg.getData().getByteArray("data");
        if (raw == null) return;

        final JsonObject jsonDataObj;
        String request = msg.getData().getString("request");
        boolean dev_flag = msg.getData().getBoolean("dev_flag");
        long response_time = msg.getData().getLong("response_time", -1);

        try {
            // failed in KcaHandler: record it like a response that cannot be handled
            if (msg.obj instanceof Exception) throw (Exception) msg.obj;
            // parsed in KcaHandler, off the main thread
            jsonDataObj = msg.obj instanceof JsonObject ? (JsonObject) msg.obj : KcaHandler.parseResponse(raw);
            if (url.equals(KCA_API_RESOURCE_URL)) {
                dbHelper.recordErrorLog(ERROR_TYPE_VPN, KCA_API_RESOURCE_URL, "", "", request);
                return;
            }
            if (getBooleanPreferences(getApplicationContext(), PREF_PACKET_LOG)) {
                // the response as received, written off the main thread
                KcaPacketLogger logger = packetLogger;
                int offset = KcaHandler.getJsonOffset(raw);
                writeResponseInBackground("packet_log", () -> logger.log(url, request,
                        new String(raw, offset, raw.length - offset, StandardCharsets.UTF_8)));
            }

            if (poiApiClient != null) poiApiClient.setDevFlag(dev_flag);
            if (kcrdbApiClient != null) {
                kcrdbApiClient.setDevFlag(dev_flag);
                kcrdbApiClient.setResponseTime(response_time);
            }

            if (url.equals(KCA_API_VPN_DATA_ERROR)) { // VPN Data Dump Send
                String api_url = jsonDataObj.get("uri").getAsString();
                String api_request = jsonDataObj.get("request").getAsString();
                String api_response = jsonDataObj.get("response").getAsString();
                String api_error = jsonDataObj.get("error").getAsString();

                List<String> filtered_resquest_list = new ArrayList<>();
                try {
                    String[] requestData = api_request.split("&");
                    for (String item : requestData) {
                        String decodedData = KcaUtils.decodeUrlParam(item);
                        if (!decodedData.startsWith("api_token")) {
                            filtered_resquest_list.add(item);
                        }
                    }
                    api_request = joinStr(filtered_resquest_list, "&");
                } catch (UnsupportedEncodingException e1) {
                    e1.printStackTrace();
                }

                showCustomToast(getString(R.string.service_failed_msg), Toast.LENGTH_SHORT, ContextCompat.getColor(getApplicationContext(), R.color.colorPrimaryDark));
                dbHelper.recordErrorLog(ERROR_TYPE_VPN, api_url, api_request, api_response, api_error);
                return;
            }

            if (url.startsWith(KCS_VERSION_A) || url.startsWith(KCS_VERSION)) {
                isPortAccessed = false;
                isInBattle = false;
                api_start2_init = false;
                KcaFleetViewService.setReadyFlag(false);

                if (Settings.canDrawOverlays(getApplicationContext())) {
                    startService(new Intent(this, KcaViewButtonService.class));
                    startService(new Intent(this, KcaQuestViewService.class));
                    sendQuestCompletionInfo();
                }
                return;
            }

            if (url.startsWith(API_WORLD_GET_WORLDINFO)) {
                showCustomToast(getString(R.string.kca_toast_server_select), Toast.LENGTH_LONG,
                        ContextCompat.getColor(getApplicationContext(), R.color.colorPrimaryDark));
                return;
            }

            if (url.startsWith(API_WORLD_GET_ID)) {
                return;
            }

            if (url.startsWith(API_START2_OPTIONS)) {
                return;
            }

            if (url.startsWith(API_REQ_MEMBER_GET_INCENTIVE)) {
                return;
            }

            if (url.equals(API_START2) || url.equals(API_START2_NEW)) {
                if (jsonDataObj.has("api_data")) {
                    // the response as received, so it is not written back to text from the parsed object
                    Context context = getApplicationContext();
                    int offset = KcaHandler.getJsonOffset(raw);
                    writeResponseInBackground("game_data", () -> KcaGameDataStore.save(context, raw, offset));
                    //Toast.makeText(this, "Load Kancolle Data", Toast.LENGTH_LONG).show();
                    // the game does not tell the data version; KcaGameDataChecker syncs it with the server
                    KcaApiData.getKcGameData(jsonDataObj.getAsJsonObject("api_data"));
                }
                return;
            }

            if (url.startsWith(API_GET_MEMBER_REQUIRED_INFO)) {
                //Log.e("KCA", "Load Item Data");
                isInitState = true;
                if (jsonDataObj.has("api_data")) {
                    //dbHelper.putValue(DB_KEY_USEREQUIP, jsonDataObj.getAsJsonObject("api_data").getAsJsonArray("api_slot_item").toString());
                    JsonObject requiredInfoApiData = jsonDataObj.getAsJsonObject("api_data");
                    if (requiredInfoApiData.has("api_useitem")) {
                        dbHelper.putValue(DB_KEY_USEITEMS, requiredInfoApiData.getAsJsonArray("api_useitem").toString());
                    } else {
                        dbHelper.putValue(DB_KEY_USEITEMS, new JsonArray().toString());
                    }
                    dbHelper.putValue(DB_KEY_KDOCKDATA, requiredInfoApiData.getAsJsonArray("api_kdock").toString());
                    JsonArray slotitem_data = requiredInfoApiData.getAsJsonArray("api_slot_item");
                    int size2 = KcaApiData.putSlotItemDataToDB(slotitem_data);
                    Log.e("KCA", "Total Items: " + size2);
                    if (size2 > 0) restartFlag = false;
                }
                return;
            }

            if (url.startsWith(API_GET_MEMBER_USEITEM)) {
                if (jsonDataObj.has("api_data")) {
                    dbHelper.putValue(DB_KEY_USEITEMS, jsonDataObj.getAsJsonArray("api_data").toString());
                } else {
                    dbHelper.putValue(DB_KEY_USEITEMS, new JsonArray().toString());
                }
            }

            if (url.startsWith(API_GET_MEMBER_DECK)) {
                //Log.e("KCA", "Expedition Handler Called");
                if (jsonDataObj.has("api_data")) {
                    dbHelper.putValue(DB_KEY_DECKPORT, jsonDataObj.getAsJsonArray("api_data").toString());
                    processExpeditionInfo();
                }
            }

            if (url.startsWith(API_GET_MEMBER_NDOCK)) {
                if (jsonDataObj.has("api_data")) {
                    JsonArray api_data = jsonDataObj.getAsJsonArray("api_data");
                    KcaDocking.setDockData(api_data);
                    dbHelper.putValue(DB_KEY_NDOCKDATA, api_data.toString());
                }
            }

            if (url.startsWith(API_REQ_MISSION_RESULT)) {
                int deck_id = -1;
                String[] requestData = request.split("&");
                for (String item : requestData) {
                    String decodedData = KcaUtils.decodeUrlParam(item);
                    if (decodedData.startsWith("api_deck_id")) {
                        deck_id = Integer.parseInt(decodedData.replace("api_deck_id=", "")) - 1;
                        break;
                    }
                }
                int nid = getNotificationId(NOTI_EXP, deck_id);
                Intent deleteIntent = new Intent(this, KcaAlarmService.class).setAction(DELETE_ACTION.concat(String.valueOf(nid)));
                startService(deleteIntent);
                notifiManager.cancel(nid);
                if (jsonDataObj.has("api_data")) {
                    JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                    if (api_data.has("api_clear_result") && api_data.get("api_clear_result").getAsInt() > 0) {
                        questTracker.updateIdCountTracker("402");
                        questTracker.updateIdCountTracker("403");
                        questTracker.updateIdCountTracker("404");

                        String api_name = api_data.get("api_quest_name").getAsString();
                        int api_no = KcaApiData.getExpeditionNoByName(api_name);
                        switch (api_no) {
                            case 3: // 경계임무 (3)
                                questTracker.updateIdCountTracker("426", 0);
                                break;
                            case 4: // 대잠경계임무 (4)
                                questTracker.updateIdCountTracker("426", 1);
                                questTracker.updateIdCountTracker("428", 0);
                                break;
                            case 5: // 해상호위 (5)
                                questTracker.updateIdCountTracker("424");
                                questTracker.updateIdCountTracker("426", 2);
                                break;
                            case 10: // 강행정찰임무 (10)
                                questTracker.updateIdCountTracker("426", 3);
                                break;
                            case 37: // 도쿄급행 (37, 38)
                            case 38:
                                questTracker.updateIdCountTracker("410");
                                questTracker.updateIdCountTracker("411");
                                break;
                            case 101: // 해협경계 (A2)
                                questTracker.updateIdCountTracker("428", 1);
                                break;
                            case 102: // 장시간대잠 (A3)
                                questTracker.updateIdCountTracker("428", 2);
                                break;
                            default:
                                break;
                        }
                        updateQuestView();
                    }
                    if (api_data.has("api_get_exp")) {
                        dbHelper.updateExpScore(api_data.get("api_get_exp").getAsInt());
                    }
                }
            }

            if (url.startsWith(API_REQ_HOKYU_CHARGE)) {
                questTracker.updateIdCountTracker("504");
                updateQuestView();
            }

            if (url.startsWith(API_GET_MEMBER_RECORD)) {
                if (jsonDataObj.has("api_data")) {
                    JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                    JsonArray slotitem = api_data.getAsJsonArray("api_slotitem");
                    restartFlag = (slotitem.get(0).getAsInt() != dbHelper.getItemCount());
                }
                return;
            }

            if (url.startsWith(API_PORT)) {
                isPortAccessed = true;
                isFirstState = false;
                stopService(new Intent(this, KcaBattleViewService.class));
                startService(new Intent(this, KcaViewButtonService.class)
                        .setAction(KcaViewButtonService.DEACTIVATE_BATTLEVIEW_ACTION));
                startService(new Intent(this, KcaViewButtonService.class)
                        .setAction(KcaViewButtonService.RESET_FAIRY_STATUS_ACTION));

                if (jsonDataObj.has("api_data")) {
                    JsonObject reqPortApiData = jsonDataObj.getAsJsonObject("api_data");
                    if (reqPortApiData.has("api_basic")) {
                        JsonObject prev_basic = dbHelper.getJsonObjectValue(DB_KEY_BASICIFNO);
                        JsonObject current_basic = reqPortApiData.getAsJsonObject("api_basic");
                        if (prev_basic != null && isInitState) {
                            long prev_ts = prev_basic.get("api_starttime").getAsLong();
                            long current_ts = current_basic.get("api_starttime").getAsLong();
                            if (current_ts - prev_ts < 43200000L) { // in 12h
                                int prev_exp = prev_basic.get("api_experience").getAsInt();
                                int current_exp = current_basic.get("api_experience").getAsInt();
                                int diff = current_exp - prev_exp;
                                if (diff >= 0) dbHelper.updateExpScore(current_exp - prev_exp, true);
                            }
                        }
                        isInitState = false;
                    }
                    KcaApiData.getPortData(reqPortApiData);
                    if (reqPortApiData.has("api_deck_port")) {
                        dbHelper.putValue(DB_KEY_DECKPORT,
                                reqPortApiData.getAsJsonArray("api_deck_port").toString());
                    }
                    if (reqPortApiData.has("api_ship")) {
                        dbHelper.putValue(DB_KEY_SHIPIFNO, KcaJson.toJson(reqPortApiData.get("api_ship")));
                    }
                    if (reqPortApiData.has("api_ndock")) {
                        dbHelper.putValue(DB_KEY_NDOCKDATA, reqPortApiData.getAsJsonArray("api_ndock").toString());
                        JsonArray nDockData = reqPortApiData.getAsJsonArray("api_ndock");
                        KcaDocking.setDockData(nDockData);
                        processDockingInfo();
                    }

                    if (reqPortApiData.has("api_material")) {
                        JsonArray material_data = reqPortApiData.getAsJsonArray("api_material");
                        dbHelper.putValue(DB_KEY_MATERIALS, material_data.toString());
                        recordResourceLog(material_data, true);
                    }
                }
            }

            if (url.startsWith(API_REQ_MAP_START) || url.startsWith(API_REQ_MAP_NEXT)) {
                if (jsonDataObj.has("api_data") && isBattleNodeEnabled()) {
                    JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                    int currentMapArea = api_data.get("api_maparea_id").getAsInt();
                    int currentMapNo = api_data.get("api_mapinfo_no").getAsInt();
                    int currentNode = api_data.get("api_no").getAsInt();
                    String currentNodeAlphabet = KcaApiData.getCurrentNodeAlphabet(currentMapArea, currentMapNo, currentNode);
                    int api_event_kind = api_data.get("api_event_kind").getAsInt();
                    int api_event_id = api_data.get("api_event_id").getAsInt();
                    int api_color_no = api_data.get("api_color_no").getAsInt();
                    currentNodeInfo = KcaApiData.getNodeFullInfo(this, currentNodeAlphabet, api_event_id, api_event_kind, api_color_no, false);
                    showCustomToast(currentNodeInfo, Toast.LENGTH_LONG, getNodeColor(getApplicationContext(), api_event_id, api_event_kind, api_color_no));
                }
            }

            if (url.startsWith(API_GET_MEMBER_SLOT_ITEM)) {
                if (jsonDataObj.has("api_data")) {
                    JsonArray api_data = jsonDataObj.get("api_data").getAsJsonArray();
                    KcaApiData.putSlotItemDataToDB(api_data);
                    restartFlag = false;
                }
            }

            if (url.equals(API_GET_MEMBER_MATERIAL)) {
                if (jsonDataObj.has("api_data")) {
                    JsonArray api_data = jsonDataObj.get("api_data").getAsJsonArray();
                    dbHelper.putValue(DB_KEY_MATERIALS, api_data.toString());
                    recordResourceLog(api_data, true);
                }
                return;
            }

            if (!API_QUEST_REQS.contains(url) && !url.equals(API_GET_MEMBER_MATERIAL) && KcaQuestViewService.getQuestMode()) {
                startService(new Intent(this, KcaViewButtonService.class)
                        .setAction(KcaViewButtonService.DEACTIVATE_QUESTVIEW_ACTION));
                KcaQuestViewService.setQuestMode(false);
                startService(new Intent(this, KcaQuestViewService.class)
                        .setAction(KcaQuestViewService.CLOSE_QUESTVIEW_ACTION));
                updateQuestView();
            }

            if (url.startsWith(API_GET_MEMBER_QUESTLIST)) {
                startService(new Intent(this, KcaViewButtonService.class)
                        .setAction(KcaViewButtonService.ACTIVATE_QUESTVIEW_ACTION));
                KcaQuestViewService.setQuestMode(true);
                int api_tab_id = -1;
                String[] requestData = request.split("&");
                for (String item : requestData) {
                    String decodedData = KcaUtils.decodeUrlParam(item);
                    if (decodedData.startsWith("api_tab_id")) {
                        api_tab_id = Integer.parseInt(decodedData.replace("api_tab_id=", ""));
                        break;
                    }
                }
                if (Settings.canDrawOverlays(getApplicationContext())
                        && jsonDataObj.has("api_data")) {
                    JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                    KcaQuestViewService.setApiData(api_data);
                    startService(new Intent(getBaseContext(), KcaQuestViewService.class)
                            .setAction(REFRESH_QUESTVIEW_ACTION).putExtra("tab_id", api_tab_id));
                }
                if (isKcrdbEnabled() && jsonDataObj != null && jsonDataObj.has("api_data")) {
                    JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                    if (api_data.has("api_list") && api_data.get("api_list").isJsonArray()) {
                        kcrdbApiClient.sendQuestList(api_tab_id, api_data.getAsJsonArray("api_list"));
                    }
                }
                sendQuestCompletionInfo();
                return;
            }

            if (url.startsWith(API_REQ_QUEST_CLEARITEMGET)) {
                int quest_id = 0;
                String[] requestData = request.split("&");
                for (String item : requestData) {
                    String decodedData = KcaUtils.decodeUrlParam(item);
                    if (decodedData.startsWith("api_quest_id")) {
                        quest_id = Integer.parseInt(decodedData.replace("api_quest_id=", ""));
                        break;
                    }
                }
                Log.e("KCA", "clear " + quest_id);
                dbHelper.removeQuest(quest_id);
                questTracker.removeQuestTrack(quest_id, true);
                if (quest_id == 212 || quest_id == 218) questTracker.clearApDupFlag();
                if (isKcrdbEnabled() && jsonDataObj != null && jsonDataObj.has("api_data")) {
                    kcrdbApiClient.sendQuestItem(request, jsonDataObj.getAsJsonObject("api_data"));
                }
                sendQuestCompletionInfo();
                return;
            }

            // Game Data Dependent Tasks
            if (restartFlag) {
                showCustomToast(getString(R.string.kca_toast_restart_at_kcanotify), Toast.LENGTH_LONG, ContextCompat.getColor(getApplicationContext(), R.color.colorPrimaryDark));
            }
            else if (!checkDataLoadTriggered()) {
                showCustomToast(getString(R.string.kca_toast_get_data_at_settings), Toast.LENGTH_LONG, ContextCompat.getColor(getApplicationContext(), R.color.colorPrimaryDark));
                //new retrieveApiStartData().execute("", "down", "");
            }
            else {
                if (url.startsWith(API_PORT)) {
                    KcaFleetViewService.setReadyFlag(true);
                    heavyDamagedMode = HD_NONE;
                    currentNodeInfo = "";
                    KcaBattle.currentFleet = -1;
                    KcaApiData.resetShipCountInBattle();
                    KcaApiData.resetItemCountInBattle();
                    Log.e("KCA", "Port Handler Called");
                    if (jsonDataObj.has("api_data")) {
                        JsonObject reqPortApiData = jsonDataObj.getAsJsonObject("api_data");
                        KcaApiData.getPortData(reqPortApiData);

                        if (reqPortApiData.has("api_combined_flag")) {
                            int combined_flag = reqPortApiData.get("api_combined_flag").getAsInt();
                            isCombined = (combined_flag > 0);
                            KcaBattle.isCombined = isCombined;
                            KcaBattle.cleanEscapeList();
                        }

                        //Log.e("KCA", "Total Ships: " + String.valueOf(size));
                        if (reqPortApiData.has("api_deck_port")) {
                            processExpeditionInfo();
                            JsonArray portdeckdata = reqPortApiData.getAsJsonArray("api_deck_port");

                            // Update APF presence/timer before morale so the prediction uses the
                            // current APF gain and the phase of the shared 15-minute timer.
                            JsonArray nosaki_flagship_deck = deckInfoCalc.checkNosakiFlagship(portdeckdata);
                            updateTimerOnPortVisit(
                                    !nosaki_flagship_deck.isEmpty(),
                                    KcaNosakiInfo.getNosakiTimerValue() < 0,
                                    KcaNosakiInfo.isNosakiTimerOver(),
                                    () -> {
                                        KcaNosakiInfo.setNosakiTimer();
                                        processNosakiTimerInfo();
                                    },
                                    () -> {
                                        KcaNosakiInfo.initNosakiTimer();
                                        processNosakiTimerInfo();
                                    });
                            KcaNosakiInfo.setNosakiData(nosaki_flagship_deck);
                            stopNosakiTimerWithoutEffect(portdeckdata, nosaki_flagship_deck, false);

                            KcaMoraleInfo.setDeckCount(portdeckdata.size());
                            for (int i = 0; i < portdeckdata.size(); i++) {
                                boolean result = setMoraleValueForDeck(i, portdeckdata, isInBattle, false);
                                processMoraleInfo(i, portdeckdata, result);
                            }

                            JsonArray akashi_flagship_deck = deckInfoCalc.checkAkashiFlagship(portdeckdata);
                            updateTimerOnPortVisit(
                                    !akashi_flagship_deck.isEmpty(),
                                    KcaAkashiRepairInfo.getAkashiTimerValue() < 0,
                                    KcaAkashiRepairInfo.getAkashiElapsedTimeInSecond() >= AKASHI_TIMER_20MIN,
                                    () -> {
                                        KcaAkashiRepairInfo.setAkashiTimer();
                                        processAkashiTimerInfo();
                                        isAkashiTimerNotiWait = true;
                                    },
                                    () -> {
                                        KcaAkashiRepairInfo.initAkashiTimer();
                                        processAkashiTimerInfo();
                                        isAkashiTimerNotiWait = false;
                                    });
                            KcaAkashiRepairInfo.setAkashiData(akashi_flagship_deck);
                            stopAkashiTimerWithoutEffect(portdeckdata, akashi_flagship_deck, false);

                            updateFleetView();
                        }
                    }
                    runTimer();
                    updateFleetView();
                    isInBattle = false;
                }

                if (url.startsWith(API_REQ_MAP_SELECT_EVENTMAP_RANK)) {
                    String[] requestData = request.split("&");
                    int mapno = 0;
                    int rank = 0;
                    for (String item : requestData) {
                        String decodedData = KcaUtils.decodeUrlParam(item);
                        if (decodedData.startsWith("api_map_no")) {
                            mapno = Integer.parseInt(decodedData.replace("api_map_no=", ""));
                            break;
                        } else if (decodedData.startsWith("api_rank")) {
                            rank = Integer.parseInt(decodedData.replace("api_rank=", ""));
                            break;
                        }
                    }
                    KcaApiData.setEventMapDifficulty(mapno, rank);
                    if (KcaMapHpPopupService.isActive()) {
                        Intent qintent = new Intent(this, KcaMapHpPopupService.class);
                        qintent.setAction(KcaMapHpPopupService.MAPHP_RESET_ACTION);
                        startService(qintent);
                    }
                }

                if (url.startsWith(API_GET_MEMBER_MAPINFO) || url.startsWith(API_GET_MEMBER_MISSION)) {
                    if (url.startsWith(API_GET_MEMBER_MAPINFO) && jsonDataObj.has("api_data")) {
                        JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                        JsonArray api_map_info = api_data.getAsJsonArray("api_map_info");
                        dbHelper.putValue(DB_KEY_APIMAPINFO, api_map_info.toString());
                        if (KcaMapHpPopupService.isActive()) {
                            Intent qintent = new Intent(getBaseContext(), KcaMapHpPopupService.class);
                            qintent.setAction(KcaMapHpPopupService.MAPHP_SHOW_ACTION);
                            startService(qintent);
                        }
                        int eventMapCount = 0;
                        for (JsonElement map : api_map_info) {
                            JsonObject mapData = map.getAsJsonObject();
                            if (mapData.has("api_eventmap")) {
                                eventMapCount += 1;
                                JsonObject eventData = mapData.getAsJsonObject("api_eventmap");
                                if (eventData.has("api_selected_rank"))
                                    KcaApiData.setEventMapDifficulty(eventMapCount, eventData.get("api_selected_rank").getAsInt());
                            }
                        }

                        if (api_data.has("api_air_base") && api_data.get("api_air_base").isJsonArray()) {
                            JsonArray api_airbase_info = api_data.getAsJsonArray("api_air_base");
                            dbHelper.putValue(DB_KEY_LABSIFNO, api_airbase_info.toString());
                            updateAirbasePopupInfo();
                        } else {
                            JsonArray api_airbase_info = new JsonArray();
                            dbHelper.putValue(DB_KEY_LABSIFNO, api_airbase_info.toString());
                            updateAirbasePopupInfo();
                        }
                    }

                    // Notification Part
                    String message = "";
                    boolean isHeavyDamagedFlag = false;
                    boolean isNotSuppliedFlag = false;
                    JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
                    if (isCurrentPortDeckDataReady()) {
                        for (int i = 0; i < portdeckdata.size(); i++) {
                            if (url.startsWith(API_GET_MEMBER_MISSION) && i == 0) continue;
                            if (deckInfoCalc.checkNotSuppliedExist(portdeckdata, i)) {
                                isNotSuppliedFlag = true;
                                message = message.concat(KcaUtils.format(getString(R.string.not_supplied), i + 1)).concat("\n");
                            }
                        }

                        if (url.startsWith(API_GET_MEMBER_MAPINFO)) {
                            for (int i = 0; i < portdeckdata.size(); i++) {
                                int checkvalue = deckInfoCalc.checkHeavyDamageExist(portdeckdata, i);
                                switch (checkvalue) {
                                    case HD_DAMECON:
                                    case HD_DANGER:
                                        isHeavyDamagedFlag = true;
                                        if (checkvalue == HD_DANGER) {
                                            message = message.concat(KcaUtils.format("[#%d] %s", i + 1, getString(R.string.heavy_damaged))).concat("\n");
                                        } else if (checkvalue == HD_DAMECON) {
                                            message = message.concat(KcaUtils.format("[#%d] %s", i + 1, getString(R.string.heavy_damaged_damecon))).concat("\n");
                                        }
                                        break;
                                    default:
                                        break;
                                }
                            }
                        }

                        if (!message.isEmpty()) {
                            boolean hcondition = (isHeavyDamagedFlag && isHDVibrateEnabled());
                            boolean ncondition = (isNotSuppliedFlag && isNSVibrateEnabled());
                            if (hcondition || ncondition) {
                                String soundKind = getStringPreferences(getApplicationContext(), PREF_KCA_NOTI_SOUND_KIND);
                                if (soundKind.equals(NOTI_SOUND_KIND_NORMAL) || soundKind.equals(NOTI_SOUND_KIND_MIXED)) {
                                    if (mAudioManager.getRingerMode() == AudioManager.RINGER_MODE_NORMAL) {
                                        Uri notificationUri = KcaUtils.getUriFromContent(
                                                Uri.parse(getStringPreferences(getApplicationContext(), PREF_KCA_NOTI_RINGTONE)));
                                        Log.e("KCA", getStringPreferences(getApplicationContext(), PREF_KCA_NOTI_RINGTONE));
                                        KcaUtils.playNotificationSound(mediaPlayer, getApplicationContext(), notificationUri);
                                    }
                                }
                                doVibrate(vibrator, 1000);
                            }

                            int toastColor;
                            if (hcondition) toastColor = R.color.colorHeavyDmgStatePanel;
                            else toastColor = R.color.colorWarningPanel;
                            showCustomToast(message.trim(), Toast.LENGTH_LONG, ContextCompat.getColor(getApplicationContext(), toastColor));
                        }
                    }
                }

                if (url.startsWith(API_GET_MEMBER_MAPINFO) || url.startsWith(API_GET_MEMBER_PRACTICE)) {
                    if (Settings.canDrawOverlays(getApplicationContext())) {
                        Intent qintent = new Intent(this, KcaBattleViewService.class);
                        startService(qintent);
                    }
                }

                if (API_BATTLE_REQS.contains(url) && isCurrentPortDeckDataReady()) {
                    if (jsonDataObj.has("api_data")) {
                        JsonObject battleApiData = jsonDataObj.getAsJsonObject("api_data");
                        if (url.equals(API_REQ_MAP_START) || url.equals(API_REQ_PRACTICE_BATTLE)) {
                            JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
                            isInBattle = true;

                            int deck_id = -1;
                            String[] requestData = request.split("&");
                            for (String item : requestData) {
                                String decodedData = KcaUtils.decodeUrlParam(item);
                                if (decodedData.startsWith("api_deck_id")) {
                                    deck_id = Integer.parseInt(decodedData.replace("api_deck_id=", "")) - 1;
                                    break;
                                }
                            }
                            if (deck_id != -1) {
                                KcaBattle.currentFleet = deck_id;
                            }

                            int checkvalue;
                            JsonObject api_data = new JsonObject();
                            JsonArray api_deck_data = new JsonArray();
                            JsonArray api_ship_data = new JsonArray();

                            if (deck_id == 0 && isCombined) {
                                JsonObject first = portdeckdata.get(0).getAsJsonObject();
                                JsonObject second = portdeckdata.get(1).getAsJsonObject();

                                api_deck_data.add(first);
                                JsonArray firstShipInfo = first.getAsJsonArray("api_ship");
                                for (JsonElement e : firstShipInfo) {
                                    int ship_id = e.getAsInt();
                                    if (ship_id != -1)
                                        api_ship_data.add(KcaApiData.getUserShipDataById(ship_id, "all"));
                                }
                                api_deck_data.add(second);
                                JsonArray secondShipInfo = second.getAsJsonArray("api_ship");
                                for (JsonElement e : secondShipInfo) {
                                    int ship_id = e.getAsInt();
                                    if (ship_id != -1)
                                        api_ship_data.add(KcaApiData.getUserShipDataById(ship_id, "all"));
                                }

                                KcaBattle.checkhdmgflag = deckInfoCalc.getHeavyDmgCheckStatus(api_deck_data, 0);
                                KcaBattle.checkhdmgcbflag = deckInfoCalc.getHeavyDmgCheckStatus(api_deck_data, 1);
                                KcaBattle.dameconflag = deckInfoCalc.getDameconStatus(api_deck_data, 0);
                                KcaBattle.dameconcbflag = deckInfoCalc.getDameconStatus(api_deck_data, 1);

                                int firstHeavyDamaged = deckInfoCalc.checkHeavyDamageExist(portdeckdata, 0);
                                int secondHeavyDamaged = 0;
                                if (portdeckdata.size() >= 2) {
                                    secondHeavyDamaged = deckInfoCalc.checkHeavyDamageExist(portdeckdata, 1);
                                }
                                checkvalue = Math.max(firstHeavyDamaged, secondHeavyDamaged);
                            } else {
                                JsonObject fleet = portdeckdata.get(deck_id).getAsJsonObject();
                                checkvalue = deckInfoCalc.checkHeavyDamageExist(portdeckdata, deck_id);
                                api_deck_data.add(fleet);
                                JsonArray firstShipInfo = fleet.getAsJsonArray("api_ship");
                                for (JsonElement e : firstShipInfo) {
                                    int ship_id = e.getAsInt();
                                    if (ship_id != -1)
                                        api_ship_data.add(KcaApiData.getUserShipDataById(ship_id, "all"));
                                }
                                KcaBattle.checkhdmgflag = deckInfoCalc.getHeavyDmgCheckStatus(api_deck_data, 0);
                                KcaBattle.dameconflag = deckInfoCalc.getDameconStatus(api_deck_data, 0);
                            }
                            api_data.add("api_deck_data", api_deck_data);
                            api_data.add("api_ship_data", api_ship_data);
                            KcaBattle.setDeckPortData(api_data);
                            KcaBattle.setStartHeavyDamageExist(checkvalue);

                            if (isBattleViewEnabled() &&Settings.canDrawOverlays(getApplicationContext())) {
                                startService(new Intent(this, KcaViewButtonService.class)
                                        .setAction(KcaViewButtonService.ACTIVATE_BATTLEVIEW_ACTION));
                                startService(new Intent(this, KcaBattleViewService.class));
                            }
                        }
                        KcaBattle.processData(dbHelper, url, battleApiData);
                    } else if (url.equals(API_REQ_COMBINED_GOBACKPORT) || url.equals(API_REQ_SORTIE_GOBACKPORT)) {
                        KcaBattle.processData(dbHelper, url, null);
                    }
                    updateFleetView();
                }

                if (url.startsWith(API_GET_MEMBER_SHIP_DECK) && isCurrentPortDeckDataReady()) {
                    if (jsonDataObj.has("api_data")) {
                        JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                        JsonArray api_deck_data = (JsonArray) api_data.get("api_deck_data");
                        KcaApiData.updatePortDataOnBattle(api_data);
                        for (int i = 0; i < api_deck_data.size(); i++) {
                            if (i == 0) {
                                KcaBattle.dameconflag = deckInfoCalc.getDameconStatus(api_deck_data, 0);
                            } else if (i == 1) {
                                KcaBattle.dameconcbflag = deckInfoCalc.getDameconStatus(api_deck_data, 1);
                            }
                        }
                        KcaBattle.setDeckPortData(api_data);
                        updateFleetView();
                    }
                }

                if (url.startsWith(API_REQ_MISSION_RETURN)) {
                    //Log.e("KCA", "Expedition Handler Called");
                    if (jsonDataObj.has("api_data")) {
                        JsonObject reqGetMemberDeckApiData = jsonDataObj.getAsJsonObject("api_data");
                        cancelExpeditionInfo(reqGetMemberDeckApiData);
                    }
                }

                if (url.startsWith(API_REQ_MEMBER_GET_PRACTICE_ENEMYINFO)) {
                    if (jsonDataObj.has("api_data")) {
                        JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                        KcaBattle.currentEnemyDeckName = api_data.get("api_deckname").getAsString();
                    }
                }

                if (url.startsWith(API_REQ_HOKYU_CHARGE)) {
                    if (jsonDataObj.has("api_data")) {
                        JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                        KcaApiData.updateSuppliedUserShip(api_data.getAsJsonArray("api_ship"));
                        // supply is one of the conditions of the APF morale gain
                        JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
                        if (portdeckdata != null) {
                            KcaNosakiInfo.setNosakiData(deckInfoCalc.checkNosakiFlagship(portdeckdata));
                        }
                    }
                }

                if (url.startsWith(API_GET_MEMBER_NDOCK)) {
                    processDockingInfo();
                    updateFleetView();
                }

                if (url.startsWith(API_REQ_NYUKYO_SPEEDCHAGNE)) {
                    int ndock_id = -1;
                    String[] requestData = request.split("&");
                    for (String requestDatum : requestData) {
                        String decodedData = KcaUtils.decodeUrlParam(requestDatum);
                        if (decodedData.startsWith("api_ndock_id")) {
                            ndock_id = Integer.parseInt(decodedData.replace("api_ndock_id=", "")) - 1;
                            break;
                        }
                    }
                    if (ndock_id != -1) processDockingSpeedup(ndock_id);
                    updateFleetView();
                }

                if (url.startsWith(API_REQ_NYUKYO_START)) {
                    questTracker.updateIdCountTracker("503");
                    updateQuestView();

                    int ship_id = -1;
                    int highspeed = -1;
                    String[] requestData = request.split("&");
                    for (String item : requestData) {
                        String decodedData = KcaUtils.decodeUrlParam(item);
                        if (decodedData.startsWith("api_ship_id")) {
                            ship_id = Integer.parseInt(decodedData.replace("api_ship_id=", ""));
                        } else if (decodedData.startsWith("api_highspeed")) {
                            highspeed = Integer.parseInt(decodedData.replace("api_highspeed=", ""));
                        }
                    }
                    KcaApiData.updateShipMorale(ship_id);
                    JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
                    int check_in_deck = deckInfoCalc.checkShipInDeck(portdeckdata, ship_id);
                    if (check_in_deck != -1) {
                        boolean result = setMoraleValueForDeck(check_in_deck, portdeckdata, false, false);
                        processMoraleInfo(check_in_deck, portdeckdata, result);
                    }
                    if (highspeed > 0) KcaApiData.updateShipHpFull(ship_id);
                    updateFleetView();
                }

                if (url.startsWith(API_REQ_AIR_CORPS_SETPLANE)) {
                    int target_area_id = 0;
                    int target_base_id = 0;
                    String[] requestData = request.split("&");
                    for (String item : requestData) {
                        String decodedData = KcaUtils.decodeUrlParam(item);
                        if (decodedData.startsWith("api_area_id")) {
                            target_area_id = Integer.parseInt(decodedData.replace("api_area_id=", ""));
                        } else if (decodedData.startsWith("api_base_id")) {
                            target_base_id = Integer.parseInt(decodedData.replace("api_base_id=", ""));
                        }
                    }

                    JsonObject distance_data = new JsonObject();
                    JsonArray api_plane_info = new JsonArray();
                    if (jsonDataObj.has("api_data")) {
                        JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                        api_plane_info = api_data.getAsJsonArray("api_plane_info");
                        distance_data = api_data.getAsJsonObject("api_distance");
                    }

                    JsonArray airbase_data = dbHelper.getJsonArrayValue(DB_KEY_LABSIFNO);

                    if (airbase_data != null) {
                        for (int i = 0; i < airbase_data.size(); i++) {
                            JsonObject airbase_item = airbase_data.get(i).getAsJsonObject();
                            int area_id = airbase_item.get("api_area_id").getAsInt();
                            int rid = airbase_item.get("api_rid").getAsInt();
                            if (area_id == target_area_id && rid == target_base_id) {
                                airbase_item.add("api_distance", distance_data);
                                JsonArray airbase_plane_info = airbase_item.getAsJsonArray("api_plane_info");
                                for (int j = 0; j < api_plane_info.size(); j++) {
                                    JsonObject plane_item = api_plane_info.get(j).getAsJsonObject();
                                    int plane_item_id = plane_item.get("api_squadron_id").getAsInt();
                                    for (int k = 0; k < airbase_plane_info.size(); k++) {
                                        JsonObject target_plane_item = airbase_plane_info.get(k).getAsJsonObject();
                                        if (target_plane_item.get("api_squadron_id").getAsInt() == plane_item_id) {
                                            airbase_plane_info.set(k, plane_item);
                                            break;
                                        }
                                    }
                                }
                                break;
                            }
                        }
                        dbHelper.putValue(DB_KEY_LABSIFNO, airbase_data.toString());
                        updateAirbasePopupInfo();
                    }
                }

                if (url.startsWith(API_REQ_AIR_CORPS_CHANGENAME)) {
                    int target_area_id = 0;
                    int target_base_id = 0;
                    String new_name = "";
                    String[] requestData = request.split("&");
                    for (String item : requestData) {
                        String decodedData = KcaUtils.decodeUrlParam(item);
                        if (decodedData.startsWith("api_area_id")) {
                            target_area_id = Integer.parseInt(decodedData.replace("api_area_id=", ""));
                        } else if (decodedData.startsWith("api_base_id")) {
                            target_base_id = Integer.parseInt(decodedData.replace("api_base_id=", ""));
                        } else if (decodedData.startsWith("api_name")) {
                            new_name = decodedData.replace("api_name=", "");
                        }
                    }

                    JsonArray airbase_data = dbHelper.getJsonArrayValue(DB_KEY_LABSIFNO);
                    if (airbase_data != null) {
                        for (int i = 0; i < airbase_data.size(); i++) {
                            JsonObject airbase_item = airbase_data.get(i).getAsJsonObject();
                            int area_id = airbase_item.get("api_area_id").getAsInt();
                            int rid = airbase_item.get("api_rid").getAsInt();
                            if (area_id == target_area_id && rid == target_base_id) {
                                airbase_item.addProperty("api_name", new_name);
                                break;
                            }
                        }
                        dbHelper.putValue(DB_KEY_LABSIFNO, airbase_data.toString());
                        updateAirbasePopupInfo();
                    }
                }

                if (url.startsWith(API_REQ_AIR_CORPS_SETACTION)) {
                    int target_area_id = 0;
                    String target_base_id = "";
                    String new_action_kind = "";
                    String[] requestData = request.split("&");
                    for (String item : requestData) {
                        String decodedData = KcaUtils.decodeUrlParam(item);
                        if (decodedData.startsWith("api_area_id")) {
                            target_area_id = Integer.parseInt(decodedData.replace("api_area_id=", ""));
                        } else if (decodedData.startsWith("api_base_id")) {
                            target_base_id = decodedData.replace("api_base_id=", "");
                        } else if (decodedData.startsWith("api_action_kind")) {
                            new_action_kind = decodedData.replace("api_action_kind=", "");
                        }
                    }
                    String[] target_base_list = target_base_id.split(",");
                    String[] new_action_list = new_action_kind.split(",");

                    JsonArray airbase_data = dbHelper.getJsonArrayValue(DB_KEY_LABSIFNO);
                    if (airbase_data != null) {
                        for (int i = 0; i < airbase_data.size(); i++) {
                            JsonObject airbase_item = airbase_data.get(i).getAsJsonObject();
                            int area_id = airbase_item.get("api_area_id").getAsInt();
                            int rid = airbase_item.get("api_rid").getAsInt();
                            for (int j = 0; j < target_base_list.length; j++) {
                                int target_base = Integer.parseInt(target_base_list[j]);
                                if (area_id == target_area_id && rid == target_base) {
                                    airbase_item.addProperty("api_action_kind", Integer.parseInt(new_action_list[j]));
                                    break;
                                }
                            }
                        }
                        dbHelper.putValue(DB_KEY_LABSIFNO, airbase_data.toString());
                        updateAirbasePopupInfo();
                    }
                }

                if (url.startsWith(API_REQ_AIR_CORPS_SUPPLY)) {
                    int target_area_id = 0;
                    int target_base_id = 0;
                    String[] requestData = request.split("&");
                    for (String item : requestData) {
                        String decodedData = KcaUtils.decodeUrlParam(item);
                        if (decodedData.startsWith("api_area_id")) {
                            target_area_id = Integer.parseInt(decodedData.replace("api_area_id=", ""));
                        } else if (decodedData.startsWith("api_base_id")) {
                            target_base_id = Integer.parseInt(decodedData.replace("api_base_id=", ""));
                        }
                    }

                    JsonArray api_plane_info = new JsonArray();
                    if (jsonDataObj.has("api_data")) {
                        JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                        api_plane_info = api_data.getAsJsonArray("api_plane_info");
                    }

                    JsonArray airbase_data = dbHelper.getJsonArrayValue(DB_KEY_LABSIFNO);
                    if (airbase_data != null) {
                        for (int i = 0; i < airbase_data.size(); i++) {
                            JsonObject airbase_item = airbase_data.get(i).getAsJsonObject();
                            int area_id = airbase_item.get("api_area_id").getAsInt();
                            int rid = airbase_item.get("api_rid").getAsInt();
                            if (area_id == target_area_id && rid == target_base_id) {
                                JsonArray airbase_plane_info = airbase_item.getAsJsonArray("api_plane_info");
                                for (int j = 0; j < api_plane_info.size(); j++) {
                                    JsonObject plane_item = api_plane_info.get(j).getAsJsonObject();
                                    int plane_item_id = plane_item.get("api_squadron_id").getAsInt();
                                    for (int k = 0; k < airbase_plane_info.size(); k++) {
                                        JsonObject target_plane_item = airbase_plane_info.get(k).getAsJsonObject();
                                        if (target_plane_item.get("api_squadron_id").getAsInt() == plane_item_id) {
                                            airbase_plane_info.set(k, plane_item);
                                            break;
                                        }
                                    }
                                }
                                break;
                            }
                        }
                        dbHelper.putValue(DB_KEY_LABSIFNO, airbase_data.toString());
                        updateAirbasePopupInfo();
                    }
                }

                if (url.startsWith(API_REQ_AIR_CORPS_EXPANDBASE)) {
                    JsonObject api_base_info = new JsonObject();
                    if (jsonDataObj.has("api_data")) {
                        api_base_info = jsonDataObj.getAsJsonObject("api_data");
                    }

                    JsonArray airbase_data = dbHelper.getJsonArrayValue(DB_KEY_LABSIFNO);
                    if (airbase_data != null) {
                        airbase_data.add(api_base_info);
                        dbHelper.putValue(DB_KEY_LABSIFNO, airbase_data.toString());
                        updateAirbasePopupInfo();
                    }
                }

                if (isCurrentPortDeckDataReady()) {
                    if (url.startsWith(API_REQ_KOUSYOU_CREATEITEM)) {
                        String[] requestData = request.split("&");
                        int[] materials = {0, 0, 0, 0};
                        JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
                        int flagship = deckInfoCalc.getKcShipList(portdeckdata, 0)[0];
                        for (String item : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(item);
                            if (decodedData.startsWith("api_item1")) {
                                materials[0] = Integer.parseInt(decodedData.replace("api_item1=", ""));
                            }
                            if (decodedData.startsWith("api_item2")) {
                                materials[1] = Integer.parseInt(decodedData.replace("api_item2=", ""));
                            }
                            if (decodedData.startsWith("api_item3")) {
                                materials[2] = Integer.parseInt(decodedData.replace("api_item3=", ""));
                            }
                            if (decodedData.startsWith("api_item4")) {
                                materials[3] = Integer.parseInt(decodedData.replace("api_item4=", ""));
                            }
                        }

                        if (jsonDataObj.has("api_data")) {
                            JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");

                            // int itemKcId = KcaApiData.updateSlotItemData(api_data);
                            JsonArray devInfo = KcaApiData.updateDevelopItemData(api_data);

                            for (int i = 0; i < devInfo.size(); i++) {
                                questTracker.updateIdCountTracker("605");
                                questTracker.updateIdCountTracker("607");
                                JsonObject dev_instance = devInfo.get(i).getAsJsonObject();
                                boolean createFlag = dev_instance.get("api_id").getAsInt() > 0;
                                int itemKcId = dev_instance.get("api_slotitem_id").getAsInt();
                                int itemFailKcId = 0;
                                if (isPoiDBEnabled() && poiApiClient != null) {
                                    poiApiClient.sendEquipDevData(Arrays.toString(materials),
                                            flagship, createFlag ? itemKcId : itemFailKcId,
                                            getAdmiralLevel(), createFlag);
                                }
                            }
                            updateQuestView();

                            JsonArray material_data = api_data.getAsJsonArray("api_material");
                            recordResourceLog(material_data, false);

                            JsonObject shipData = KcaApiData.getKcShipDataById(flagship, "name");
                            String shipname = shipData.get("name").getAsString();

                            SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                            String timetext = dateFormat.format(new Date());

                            JsonObject equipdevdata = new JsonObject();
                            equipdevdata.addProperty("flagship", shipname);
                            equipdevdata.addProperty("flagship_id", flagship);
                            equipdevdata.addProperty("time", timetext);
                            equipdevdata.add("items", new JsonArray());

                            for (int i = 0; i < devInfo.size(); i++) {
                                String itemname;
                                int itemtype;
                                String itemcount = "";

                                JsonObject dev_instance = devInfo.get(i).getAsJsonObject();
                                int itemKcId = dev_instance.get("api_slotitem_id").getAsInt();
                                boolean createFlag = dev_instance.get("api_id").getAsInt() > 0;
                                if (createFlag) {
                                    JsonObject itemData = KcaApiData.getKcItemStatusById(itemKcId, "name,type");
                                    itemname = itemData.get("name").getAsString();
                                    itemtype = itemData.get("type").getAsJsonArray().get(3).getAsInt();
                                    itemcount = KcaUtils.format("(%d)", KcaApiData.getItemCountByKcId(itemKcId));
                                } else {
                                    itemname = "item_fail";
                                    itemtype = 999;
                                }
                                dev_instance.addProperty("name", itemname);
                                dev_instance.addProperty("type", itemtype);
                                dev_instance.addProperty("count", itemcount);
                                equipdevdata.getAsJsonArray("items").add(dev_instance);
                            }
                            dbHelper.putValue(DB_KEY_LATESTDEV, equipdevdata.toString());

                            if (KcaDevelopPopupService.isActive()) {
                                Intent qintent = new Intent(getBaseContext(), KcaDevelopPopupService.class);
                                qintent.setAction(KcaDevelopPopupService.DEV_DATA_ACTION);
                                qintent.putExtra("data", equipdevdata.toString());
                                startService(qintent);
                            }
                        }
                    }

                    if (url.startsWith(API_REQ_KOUSYOU_DESTROYITEM)) {
                        String[] requestData = request.split("&");
                        for (String param : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(param);
                            if (decodedData.startsWith("api_slotitem_ids")) {
                                String itemlist = decodedData.replace("api_slotitem_ids=", "");
                                String[] itemlist_array = itemlist.split(",");
                                for (String item : itemlist_array) {
                                    JsonObject status = getUserItemStatusById(Integer.parseInt(item), "lv,alv", "id,type");
                                    if (status != null && status.has("id")) {
                                        int item_id = status.get("id").getAsInt();
                                        switch (item_id) {
                                            case 19: // Type 96 Fighter
                                                questTracker.updateIdCountTracker("678", 0);
                                            case 20: // Type 0 Model 21
                                                questTracker.updateIdCountTracker("678", 1);
                                            case 3: // 10cm Twin High-angle Gun Mount
                                                questTracker.updateIdCountTracker("686", 0);
                                            case 121: // Type 94 Anti-Aircraft Fire Director
                                                questTracker.updateIdCountTracker("686", 1);
                                            case 4: // 14cm Single Gun Mount
                                                questTracker.updateIdCountTracker("653", 0);
                                            default:
                                                break;
                                        }
                                    }
                                    if (status != null && status.has("type")) {
                                        switch (status.getAsJsonArray("type").get(2).getAsInt()) {
                                            case T2_GUN_SMALL:
                                                questTracker.updateIdCountTracker("673");
                                                break;
                                            case T2_GUN_MEDIUM:
                                                questTracker.updateIdCountTracker("676", 0);
                                                break;
                                            case T2_SUB_GUN:
                                                questTracker.updateIdCountTracker("676", 1);
                                                break;
                                            case T2_TORPEDO:
                                                questTracker.updateIdCountTracker("677", 2);
                                                break;
                                            case T2_FIGHTER:
                                                questTracker.updateIdCountTracker("675", 0);
                                                questTracker.updateIdCountTracker("688", 0);
                                                break;
                                            case T2_BOMBER:
                                                questTracker.updateIdCountTracker("688", 1);
                                                break;
                                            case T2_TORPEDO_BOMBER:
                                                questTracker.updateIdCountTracker("688", 2);
                                                break;
                                            case T2_SEA_SCOUT:
                                                questTracker.updateIdCountTracker("677", 1);
                                                questTracker.updateIdCountTracker("688", 3);
                                                break;
                                            case T2_MACHINE_GUN:
                                                questTracker.updateIdCountTracker("638");
                                                questTracker.updateIdCountTracker("674");
                                                questTracker.updateIdCountTracker("675", 1);
                                                questTracker.updateIdCountTracker("680", 0);
                                                break;
                                            case T2_RADAR_SMALL:
                                            case T2_RADAR_LARGE:
                                            case T2_RADER_LARGE_II:
                                                questTracker.updateIdCountTracker("680", 1);
                                                break;
                                            case T2_GUN_LARGE:
                                            case T2_GUN_LARGE_II:
                                                questTracker.updateIdCountTracker("663");
                                                questTracker.updateIdCountTracker("677", 0);
                                                break;
                                            case T2_DRUM_CAN:
                                                questTracker.updateIdCountTracker("676", 2);
                                                break;
                                            default:
                                                break;
                                        }
                                    }
                                }
                                KcaApiData.removeSlotItemData(itemlist);
                                break;
                            }
                        }
                        questTracker.updateIdCountTracker("613");
                        updateQuestView();
                        updateFleetView();
                    }

                    if (url.equals(API_REQ_KOUSYOU_CREATESHIP)) {
                        String[] requestData = request.split("&");
                        for (String item : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(item);
                            if (decodedData.startsWith("api_kdock_id=")) {
                                checkKdockId = Integer.parseInt(decodedData.replace("api_kdock_id=", "")) - 1;
                            } else if (decodedData.startsWith("api_highspeed=")) {
                                checkHighSpeed = Integer.parseInt(decodedData.replace("api_highspeed=", ""));
                            } else if (decodedData.startsWith("api_large_flag=")) {
                                checkLargeFlag = Integer.parseInt(decodedData.replace("api_large_flag=", ""));
                            }
                        }
                        questTracker.updateIdCountTracker("606");
                        questTracker.updateIdCountTracker("608");
                        updateQuestView();
                    }

                    if (url.equals(API_REQ_KOUSYOU_CREATESHIP_SPEEDCHANGE)) {
                        int kdockid = -1;
                        String[] requestData = request.split("&");
                        for (String item : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(item);
                            if (decodedData.startsWith("api_kdock_id=")) {
                                kdockid = Integer.parseInt(decodedData.replace("api_kdock_id=", "")) - 1;
                                break;
                            }
                        }
                        Log.e("KCA-S", "" + kdockid);
                        if (kdockid > -1) {
                            JsonArray kdata = dbHelper.getJsonArrayValue(DB_KEY_KDOCKDATA);
                            if (kdata != null) {
                                JsonObject item = kdata.get(kdockid).getAsJsonObject();
                                item.addProperty("api_complete_time", 0);
                                kdata.set(kdockid, item);
                            }
                            dbHelper.putValue(DB_KEY_KDOCKDATA, kdata.toString());
                        }
                    }

                    if (url.startsWith(API_REQ_KOUSYOU_GETSHIP)) {
                        if (jsonDataObj.has("api_data")) {
                            JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                            KcaApiData.addUserShip(api_data);
                            JsonArray api_kdock = api_data.getAsJsonArray("api_kdock");
                            dbHelper.putValue(DB_KEY_KDOCKDATA, api_kdock.toString());
                        }
                    }

                    if (url.startsWith(API_REQ_KAISOU_SLOTSET)) {
                        kaisouProcessFlag = true;
                    }

                    if (url.startsWith(API_REQ_KAISOU_SLOTSET_EX)) {
                        kaisouProcessFlag = true;
                    }

                    if (url.startsWith(API_REQ_KAISOU_UNSLOTSET_ALL)) {
                        kaisouProcessFlag = true;
                    }

                    if (url.startsWith(API_GET_MEMBER_KDOCK)) {
                        Log.e("KCA", String.valueOf(checkKdockId));
                        if (jsonDataObj.has("api_data")) {
                            JsonArray api_data = jsonDataObj.getAsJsonArray("api_data");
                            dbHelper.putValue(DB_KEY_KDOCKDATA, api_data.toString());
                            if (checkKdockId != -1) {
                                JsonObject api_kdock_item = api_data.get(checkKdockId).getAsJsonObject();
                                JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
                                int flagship = deckInfoCalc.getKcShipList(portdeckdata, 0)[0];
                                int[] materials = {0, 0, 0, 0, 0};
                                for (int i = 0; i < materials.length; i++) {
                                    materials[i] = api_kdock_item.get(KcaUtils.format("api_item%d", i + 1)).getAsInt();
                                }
                                int created_ship_id = api_kdock_item.get("api_created_ship_id").getAsInt();
                                if (isPoiDBEnabled() && poiApiClient != null) {
                                    poiApiClient.sendShipDevData(Arrays.toString(materials),
                                            checkKdockId, flagship, created_ship_id,
                                            checkHighSpeed, getAdmiralLevel(), checkLargeFlag);
                                }

                                checkKdockId = -1;
                                checkLargeFlag = -1;
                                checkHighSpeed = -1;
                            }
                        }
                    }

                    if (url.startsWith(API_REQ_KOUSYOU_DESTROYSHIP)) {
                        String targetShip = "";
                        int slotDestFlag = 0;
                        String[] requestData = request.split("&");
                        for (String item : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(item);
                            if (decodedData.startsWith("api_ship_id")) {
                                targetShip = decodedData.replace("api_ship_id=", "");
                            } else if (decodedData.startsWith("api_slot_dest_flag")) {
                                slotDestFlag = Integer.parseInt(decodedData.replace("api_slot_dest_flag=", ""));
                            }
                        }
                        KcaApiData.deleteUserShip(targetShip, slotDestFlag);
                        String[] targetShipList = targetShip.split(",");

                        JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
                        for (int i = 0; i < portdeckdata.size(); i++) {
                            JsonObject deckData = portdeckdata.get(i).getAsJsonObject();
                            JsonArray deckShipData = deckData.get("api_ship").getAsJsonArray();
                            for (int j = 0; j < deckShipData.size(); j++) {
                                for (String ship : targetShipList) {
                                    if (ship.equals(String.valueOf(deckShipData.get(j).getAsInt()))) {
                                        deckShipData.set(j, new JsonPrimitive(-1));
                                        deckData.add("api_ship", deckShipData);
                                        portdeckdata.set(i, deckData);
                                    }
                                }
                            }
                        }
                        dbHelper.putValue(DB_KEY_DECKPORT, portdeckdata.toString());
                        for (int i = 0; i < targetShipList.length; i++) {
                            questTracker.updateIdCountTracker("609");
                        }
                        updateQuestView();
                        updateFleetView();
                    }

                    if (url.startsWith(API_REQ_HENSEI_CHANGE)) {
                        String[] requestData = request.split("&");
                        int deckIdx = -1;
                        int shipIdx = -1;
                        int shipId = -3;

                        int originalDeckIdx = -1;
                        int originalShipIdx = -1;

                        boolean in_change = false;
                        for (String item : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(item);
                            if (decodedData.startsWith("api_ship_idx=")) {
                                shipIdx = Integer.parseInt(decodedData.replace("api_ship_idx=", ""));
                            } else if (decodedData.startsWith("api_ship_id=")) {
                                shipId = Integer.parseInt(decodedData.replace("api_ship_id=", ""));
                            } else if (decodedData.startsWith("api_id=")) {
                                deckIdx = Integer.parseInt(decodedData.replace("api_id=", "")) - 1;
                            }
                        }
                        if (deckIdx != -1) {
                            JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
                            // taken out by hand: whether she was there, whatever her state
                            JsonArray nosaki_before = deckInfoCalc.checkNosakiInFleet(portdeckdata);
                            JsonArray akashi_before = deckInfoCalc.checkAkashiInFleet(portdeckdata);
                            JsonObject targetDeckIdxData = portdeckdata.get(deckIdx).getAsJsonObject();
                            JsonArray targetDeckIdxShipIdata = targetDeckIdxData.get("api_ship").getAsJsonArray();

                            if (shipId == -2) {
                                in_change = true;
                                for (int i = 1; i < targetDeckIdxShipIdata.size(); i++) {
                                    targetDeckIdxShipIdata.set(i, new JsonPrimitive(-1));
                                }
                            } else if (shipId == -1) { // remove ship
                                in_change = true;
                                targetDeckIdxShipIdata.remove(shipIdx);
                                targetDeckIdxShipIdata.add(new JsonPrimitive(-1));
                            } else { // add ship
                                // check whether target ship is in deck
                                for (int i = 0; i < portdeckdata.size(); i++) {
                                    JsonArray deckData = portdeckdata.get(i).getAsJsonObject().get("api_ship").getAsJsonArray();
                                    for (int j = 0; j < deckData.size(); j++) {
                                        if (shipId == deckData.get(j).getAsInt()) {
                                            originalDeckIdx = i;
                                            originalShipIdx = j;
                                            break;
                                        }
                                    }
                                }
                                if (originalDeckIdx != -1) { // if in deck
                                    JsonObject sourceDeckIdxData = portdeckdata.get(originalDeckIdx).getAsJsonObject();
                                    JsonArray sourceDeckIdxShipIdata = sourceDeckIdxData.get("api_ship").getAsJsonArray();
                                    JsonElement replacement = targetDeckIdxShipIdata.get(shipIdx);
                                    if (replacement.getAsInt() != -1) {
                                        sourceDeckIdxShipIdata.set(originalShipIdx, replacement);
                                    } else {
                                        sourceDeckIdxShipIdata.remove(originalShipIdx);
                                        sourceDeckIdxShipIdata.add(new JsonPrimitive(-1));
                                        sourceDeckIdxData.add("api_ship", sourceDeckIdxShipIdata);
                                        portdeckdata.set(originalDeckIdx, sourceDeckIdxData);
                                    }
                                }
                                targetDeckIdxShipIdata.set(shipIdx, new JsonPrimitive(shipId)); // replace
                            }
                            targetDeckIdxData.add("api_ship", targetDeckIdxShipIdata);
                            portdeckdata.set(deckIdx, targetDeckIdxData);
                            dbHelper.putValue(DB_KEY_DECKPORT, portdeckdata.toString());

                            // Update APF presence/timer before morale so predictions use the
                            // current gain and the reset (if any) 15-minute timer phase.
                            JsonArray nosaki_after = deckInfoCalc.checkNosakiFlagship(portdeckdata);
                            KcaNosakiInfo.setNosakiData(nosaki_after);

                            // like the repair timer, a fleet change resets the timer when the changed fleet has an APF;
                            // taking her out stops it when no fleet has one any more.
                            // "Remove All but Flagship" does neither, like a preset
                            if (shipId != -2) {
                                if (containsDeck(nosaki_after, deckIdx, originalDeckIdx)) {
                                    KcaNosakiInfo.setNosakiTimer();
                                    processNosakiTimerInfo();
                                } else {
                                    stopNosakiTimerWithoutEffect(portdeckdata, nosaki_after,
                                            containsDeck(nosaki_before, deckIdx, originalDeckIdx));
                                }
                            }

                            for (int i = 0; i < portdeckdata.size(); i++) {
                                boolean result = setMoraleValueForDeck(i, portdeckdata, false, in_change);
                                processMoraleInfo(i, portdeckdata, result);
                            }

                            JsonArray akashi_after = deckInfoCalc.checkAkashiFlagship(portdeckdata);
                            KcaAkashiRepairInfo.setAkashiData(akashi_after);

                            // taking the repair ship out stops the timer when no fleet can repair any more
                            if (containsDeck(akashi_after, deckIdx, originalDeckIdx)) {
                                KcaAkashiRepairInfo.setAkashiTimer();
                                processAkashiTimerInfo();
                                isAkashiTimerNotiWait = true;
                            } else {
                                stopAkashiTimerWithoutEffect(portdeckdata, akashi_after,
                                        containsDeck(akashi_before, deckIdx, originalDeckIdx));
                            }
                        }
                        updateFleetView();
                    }

                    if (url.startsWith(API_REQ_HENSEI_PRESET) && isCurrentPortDeckDataReady()) {
                        String[] requestData = request.split("&");
                        int deckIdx = -1;
                        for (String item : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(item);
                            if (decodedData.startsWith("api_deck_id=")) {
                                deckIdx = Integer.parseInt(decodedData.replace("api_deck_id=", "")) - 1;
                                break;
                            }
                        }
                        if (deckIdx != -1) {
                            if (jsonDataObj.has("api_data")) {
                                boolean is_same = true;
                                JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
                                JsonArray before_ship_list = portdeckdata.get(deckIdx).getAsJsonObject().getAsJsonArray("api_ship");

                                JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                                JsonArray after_ship_list = api_data.getAsJsonArray("api_ship");
                                for (int i = 0; i < after_ship_list.size(); i++) {
                                    if (!before_ship_list.contains(after_ship_list.get(i))) {
                                        is_same = false;
                                        break;
                                    }
                                }
                                portdeckdata.set(deckIdx, api_data);
                                dbHelper.putValue(DB_KEY_DECKPORT, portdeckdata.toString());
                                // a preset neither resets nor stops a running timer, whatever ships it brings in or takes out;
                                // it only starts a stopped one when it puts an effective repair ship or APF in
                                JsonArray nosaki_after = deckInfoCalc.checkNosakiFlagship(portdeckdata);
                                KcaNosakiInfo.setNosakiData(nosaki_after);
                                if (KcaNosakiInfo.getNosakiTimerValue() < 0 && containsDeck(nosaki_after, deckIdx, -1)) {
                                    KcaNosakiInfo.setNosakiTimer();
                                    processNosakiTimerInfo();
                                }
                                JsonArray akashi_after = deckInfoCalc.checkAkashiFlagship(portdeckdata);
                                KcaAkashiRepairInfo.setAkashiData(akashi_after);
                                if (KcaAkashiRepairInfo.getAkashiTimerValue() < 0 && containsDeck(akashi_after, deckIdx, -1)) {
                                    KcaAkashiRepairInfo.setAkashiTimer();
                                    processAkashiTimerInfo();
                                    isAkashiTimerNotiWait = true;
                                }
                                boolean result = setMoraleValueForDeck(deckIdx, portdeckdata, false, is_same);
                                processMoraleInfo(deckIdx, portdeckdata, result);
                            }
                        }
                        updateFleetView();

                    }

                    if (url.startsWith(API_REQ_HENSEI_COMBINED)) {
                        if (jsonDataObj.has("api_data")) {
                            JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                            int api_combined = api_data.get("api_combined").getAsInt();
                            isCombined = (api_combined > 0);
                            KcaBattle.isCombined = api_combined > 0;
                        }
                        Log.e("KCA", "Combined: " + isCombined);
                        updateFleetView();
                    }

                    if (url.startsWith(API_REQ_MEMBER_ITEMUSE_COND)) {
                        String[] requestData = request.split("&");
                        int deckIdx = -1;
                        for (String item : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(item);
                            if (decodedData.startsWith("api_deck_id=")) {
                                deckIdx = Integer.parseInt(decodedData.replace("api_deck_id=", "")) - 1;
                                break;
                            }
                        }
                        KcaMoraleInfo.setItemUseDeck(deckIdx);
                        updateFleetView();
                    }

                    if (url.startsWith(API_GET_MEMBER_SHIP2)) {
                        if (jsonDataObj.has("api_data")) {
                            JsonArray api_data = jsonDataObj.getAsJsonArray("api_data");
                            JsonArray api_data_deck = jsonDataObj.getAsJsonArray("api_data_deck");
                            KcaApiData.updateUserShipData(api_data);
                            dbHelper.putValue(DB_KEY_DECKPORT, api_data_deck.toString());
                            KcaNosakiInfo.setNosakiData(deckInfoCalc.checkNosakiFlagship(api_data_deck));

                            int itemuse_deck = KcaMoraleInfo.getItemUseDeckAndReset();
                            if (itemuse_deck >= 0) {
                                boolean result = setMoraleValueForDeck(itemuse_deck, api_data_deck, false, false);
                                processMoraleInfo(itemuse_deck, api_data_deck, result);
                            }
                        }
                        updateFleetView();
                    }

                    if (url.startsWith(API_GET_MEMBER_SHIP3)) {
                        String[] requestData = request.split("&");
                        int userShipId = -1;
                        for (String item : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(item);
                            if (decodedData.startsWith("api_shipid=")) {
                                userShipId = Integer.parseInt(decodedData.replace("api_shipid=", ""));
                                break;
                            }
                        }
                        if (userShipId != -1) {
                            if (jsonDataObj.has("api_data")) {
                                JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                                JsonArray api_deck_data = api_data.get("api_deck_data").getAsJsonArray();
                                dbHelper.putValue(DB_KEY_DECKPORT, api_deck_data.toString());
                                KcaApiData.updateUserShip(api_data.get("api_ship_data").getAsJsonArray().get(0).getAsJsonObject());
                                KcaNosakiInfo.setNosakiData(deckInfoCalc.checkNosakiFlagship(api_deck_data));
                                // equipment changes do not restart anchorage repair, but repair facilities change its reach and speed,
                                // and taking them all off a repair ship that has no built-in ones stops it
                                JsonArray akashi_flagship_deck = deckInfoCalc.checkAkashiFlagship(api_deck_data);
                                KcaAkashiRepairInfo.setAkashiData(akashi_flagship_deck);
                                stopAkashiTimerWithoutEffect(api_deck_data, akashi_flagship_deck, false);
                            }
                        }
                        if (kaisouProcessFlag) {
                            toastInfo();
                            kaisouProcessFlag = false;
                            updateFleetView();
                        }
                    }

                    if (url.startsWith(API_REQ_KAISOU_SLOT_EXCHANGE)) {
                        String[] requestData = request.split("&");
                        int userShipId = -1;
                        for (String item : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(item);
                            if (decodedData.startsWith("api_id=")) {
                                userShipId = Integer.parseInt(decodedData.replace("api_id=", ""));
                                break;
                            }
                        }
                        if (userShipId != -1 && jsonDataObj.has("api_data")) {
                            JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                            if (api_data.has("api_ship_data")) {
                                JsonObject ship_data = api_data.getAsJsonObject("api_ship_data");
                                KcaApiData.updateUserShipSlot(userShipId, ship_data);
                            }
                        }
                        updateFleetView();
                        //toastInfo();
                    }

                    if (url.startsWith(API_REQ_KAISOU_SLOT_DEPRIVE)) {
                        if (jsonDataObj.has("api_data")) {
                            JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                            JsonObject api_ship_data = api_data.get("api_ship_data").getAsJsonObject();
                            KcaApiData.updateUserShip(api_ship_data.get("api_set_ship").getAsJsonObject());
                            KcaApiData.updateUserShip(api_ship_data.get("api_unset_ship").getAsJsonObject());
                        }
                        updateFleetView();
                        //toastInfo();
                    }

                    if (url.startsWith(API_REQ_KAISOU_POWERUP)) {
                        String[] requestData = request.split("&");
                        int targetId = -1;
                        String itemIds = "";
                        int slotDestFlag = -1;
                        for (String item : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(item);
                            if (decodedData.startsWith("api_id=")) {
                                targetId = Integer.parseInt(decodedData.replace("api_id=", ""));
                            }
                            if (decodedData.startsWith("api_id_items=")) {
                                itemIds = decodedData.replace("api_id_items=", "");
                            }
                            if (decodedData.startsWith("api_slot_dest_flag=")) {
                                slotDestFlag = Integer.parseInt(decodedData.replace("api_slot_dest_flag=", ""));
                            }
                        }
                        if (jsonDataObj.has("api_data")) {
                            JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                            dbHelper.putValue(DB_KEY_DECKPORT, api_data.getAsJsonArray("api_deck").toString());
                            updateUserShip(api_data.getAsJsonObject("api_ship"));
                            KcaApiData.deleteUserShip(itemIds, slotDestFlag);
                            if (api_data.has("api_powerup_flag") && api_data.get("api_powerup_flag").getAsInt() == 1) {
                                questTracker.updateIdCountTracker("702");
                                questTracker.updateIdCountTracker("703");
                                updateQuestView();
                            }
                        }

                        updateFleetView();
                    }

                    if (isKcrdbEnabled() && (url.equals(API_REQ_KOUSYOU_REMODEL_SLOTLIST)
                            || url.equals(API_REQ_KOUSYOU_REMODEL_SLOTLIST_DETAIL)
                            || url.equals(API_REQ_KOUSYOU_REMODEL_SLOT_RECOVER))) {
                        sendRemodelDataToKcrdb(url, request, jsonDataObj);
                    }

                    if (url.equals(API_REQ_KOUSYOU_REMOEL_SLOT)) {
                        questTracker.updateIdCountTracker("619");
                        questTracker.updateIdCountTracker("1166");
                        questTracker.updateIdCountTracker("1167");
                        updateQuestView();

                        JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
                        int[] kcShipData = deckInfoCalc.getKcShipList(portdeckdata, 0);
                        int flagship = kcShipData[0];
                        int assistant = kcShipData[1];

                        String[] requestData = request.split("&");
                        int certainFlag = 0;
                        int itemId = 0;
                        int recipeId = 0;
                        for (String item : requestData) {
                            String decodedData = KcaUtils.decodeUrlParam(item);
                            if (decodedData.startsWith("api_certain_flag=")) {
                                certainFlag = Integer.parseInt(decodedData.replace("api_certain_flag=", ""));
                            }
                            if (decodedData.startsWith("api_slot_id=")) {
                                itemId = Integer.parseInt(decodedData.replace("api_slot_id=", ""));
                            }
                            if (decodedData.startsWith("api_id=")) {
                                recipeId = Integer.parseInt(decodedData.replace("api_id=", ""));
                            }
                        }

                        if (isKcrdbEnabled() && jsonDataObj != null && jsonDataObj.has("api_data")) {
                            kcrdbApiClient.sendRemodelSlot(flagship, assistant, recipeId, certainFlag,
                                    jsonDataObj.getAsJsonObject("api_data"));
                        }

                        JsonObject itemData = KcaApiData.getUserItemStatusById(itemId, "slotitem_id,level", "");
                        if (itemData != null) {
                            if (jsonDataObj.has("api_data")) {
                                JsonObject api_data = jsonDataObj.getAsJsonObject("api_data");
                                int api_remodel_flag = api_data.get("api_remodel_flag").getAsInt();
                                if (certainFlag == 1 || api_remodel_flag == 1) {
                                    JsonObject api_after_slot = api_data.get("api_after_slot").getAsJsonObject();
                                    JsonArray api_slot_item = new JsonArray();
                                    api_slot_item.add(api_after_slot);
                                    for (int i = 0; i < api_slot_item.size(); i++) {
                                        JsonObject item = api_slot_item.get(i).getAsJsonObject();
                                        dbHelper.putItemValue(item.get("api_id").getAsInt(), item.toString());
                                    }
                                }
                                JsonElement use_slot_id = api_data.get("api_use_slot_id");
                                List<String> use_slot_id_list = new ArrayList<>();
                                if (use_slot_id != null) {
                                    for (JsonElement id : use_slot_id.getAsJsonArray()) {
                                        use_slot_id_list.add(id.getAsString());
                                    }
                                    KcaApiData.removeSlotItemData(joinStr(use_slot_id_list, ","));
                                }
                            }
                        }
                    }
                }
            }

            if (API_WIDGET_TU_REQS.contains(url)) {
                Intent widgetUpdateIndent = new Intent(getApplicationContext(), KcaTimerWidget.class);
                widgetUpdateIndent.setAction(WIDGET_DATA_UPDATE);
                sendBroadcast(widgetUpdateIndent);
            }
            sendQuestCompletionInfo();
        } catch (Exception e) {
            e.printStackTrace();
            String api_request = "";
            List<String> filtered_resquest_list = new ArrayList<>();
            try {
                String[] requestData = request.split("&");
                for (String item : requestData) {
                    String decodedData = KcaUtils.decodeUrlParam(item);
                    if (!decodedData.startsWith("api_token")) {
                        filtered_resquest_list.add(item);
                    }
                }
                api_request = joinStr(filtered_resquest_list, "&");
            } catch (UnsupportedEncodingException e1) {
                e1.printStackTrace();
            }

            String process_data = new String(raw);
            if (url.contains(API_PORT)) {
                process_data = "PORT DATA OMITTED";
            }
            dbHelper.recordErrorLog(ERROR_TYPE_SERVICE, url, api_request, process_data, getStringFromException(e));
        }
    }

    private static class kcaNotificationHandler extends Handler {
        private final WeakReference<KcaService> mService;

        kcaNotificationHandler(KcaService service) {
            super(Looper.getMainLooper());
            mService = new WeakReference<>(service);
        }

        @Override
        public void handleMessage(@NonNull Message msg) {
            KcaService service = mService.get();
            if (service != null) {
                service.handleNotificationMessage(msg);
            }
        }
    }

    @SuppressLint({"RestrictedApi", "DiscouragedApi"})
    public void handleNotificationMessage(Message msg) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
        String url = msg.getData().getString("url");
        String data = msg.getData().getString("data");

        if (!prefs.getBoolean(PREF_SVC_ENABLED, false) || url == null || url.isEmpty()) {
            Log.e("KCA", "url: " + url);
            return;
        }

        JsonObject jsonDataObj = null;
        try {
            if (data != null && !data.isEmpty()) {
                jsonDataObj = gson.fromJson(data, JsonObject.class);
            }

            if (url.startsWith(KCA_API_DATA_LOADED)) {
                if (jsonDataObj != null && jsonDataObj.has("ship")) {
                    Log.e("KCA", KcaUtils.format("Ship: %d", jsonDataObj.get("ship").getAsInt()));
                    Log.e("KCA", KcaUtils.format("Item: %d", jsonDataObj.get("item").getAsInt()));
                    restartFlag = false;
                }
                updateFleetView();
            }

            if (url.startsWith(KCA_API_FAIRY_RETURN)) {
                startService(new Intent(this, KcaViewButtonService.class)
                        .setAction(KcaViewButtonService.RETURN_FAIRY_ACTION));
            }

            if (url.startsWith(KCA_API_FAIRY_HIDDEN)) {
                Intent returnIntent = new Intent(this, KcaViewButtonService.class)
                        .setAction(RETURN_FAIRY_ACTION);
                Intent removeIntent = new Intent(this, KcaViewButtonService.class)
                        .setAction(REMOVE_FAIRY_ACTION);
                PendingIntent returnPendingIntent = PendingIntent.getService(getApplicationContext(), 0,
                        returnIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                PendingIntent removePendingIntent = PendingIntent.getService(getApplicationContext(), 0,
                        removeIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

                notifyBuilder.addAction(new NotificationCompat.Action(0, getString(R.string.fairy_hidden_notification_action_return), returnPendingIntent))
                        .addAction(new NotificationCompat.Action(0, getString(R.string.fairy_hidden_notification_action_remove), removePendingIntent));
            }

            if (url.startsWith(KCA_API_FAIRY_CHECKED)) {
                notifyBuilder.mActions.clear();
                updateNotification(false);
            }

            if (url.startsWith(KCA_API_PREF_FAIRY_CHANGED)) {
                String fairyId = "noti_icon_".concat(getStringPreferences(getApplicationContext(), PREF_FAIRY_ICON));
                Bitmap viewBitmap = KcaUtils.getFairyImageFromStorage(getApplicationContext(), fairyId, dbHelper);
                if (viewBitmap != null) notifyBuilder.setLargeIcon(viewBitmap);
                updateNotification(false);
                startService(new Intent(this, KcaViewButtonService.class)
                        .setAction(KcaViewButtonService.FAIRY_CHANGE));
            }

            if (url.equals(KCA_API_PREF_CHANGE_ON_ACTION)) {
                if (foregroundCheck == null) {
                    foregroundCheck = new KcaForegroundCheck(this);
                    foregroundCheck.command(KcaForegroundCheck.FAIRY_FORECHECK_ON);
                }
            }
            if (url.equals(KCA_API_PREF_CHANGE_OFF_ACTION)) {
                if (foregroundCheck != null) {
                    foregroundCheck.command(KcaForegroundCheck.FAIRY_FORECHECK_OFF);
                    foregroundCheck = null;
                }
            }

            if (url.startsWith(KCA_API_PREF_NOTICOUNT_CHANGED)) {
                int count = KcaAlarmService.getAlarmCount();
                if (count > 0) {
                    notifyBuilder.setSmallIcon(R.mipmap.ic_stat_notify_1);
                } else {
                    notifyBuilder.setSmallIcon(R.mipmap.ic_stat_notify_0);
                }
                updateNotification(false);
            }

            if (url.startsWith(KCA_API_PREF_LANGUAGE_CHANGED)) {
                updateExpViewNotification();
            }

            if (url.startsWith(KCA_API_PREF_ALARMDELAY_CHANGED)) {
                processExpeditionInfo(true);
                processDockingInfo(true);

                updateExpViewNotification();
            }

            if (url.startsWith(KCA_API_PREF_MORALE_CHANGED)) {
                reprocessMoraleInfo();
            }

            if (url.startsWith(KCA_API_PREF_PRIORITY_CHANGED)) {
                if (getPriority()) {
                    notifyBuilder.setPriority(IMPORTANCE_HIGH);
                } else {
                    notifyBuilder.setPriority(IMPORTANCE_DEFAULT);
                }
                updateNotification(false);
            }

            // if (url.startsWith(KCA_API_NOTI_EXP_FIN)) { } // Currently Nothing
            // if (url.startsWith(KCA_API_NOTI_DOCK_FIN)) { } // Currently Nothing

            if (url.startsWith(KCA_API_NOTI_BATTLE_INFO)) {
                if (jsonDataObj != null) {
                    String api_url = jsonDataObj.get("api_url").getAsString();
                    JsonObject battleInfoData = dbHelper.getJsonObjectValue(DB_KEY_BATTLEINFO);
                    if (battleInfoData.has("is_result")) {
                        JsonArray deck_data = battleInfoData.getAsJsonObject("deck_port").getAsJsonArray("api_deck_data");
                        if (battleInfoData.has("api_f_afterhps")) {
                            JsonObject main_fleet = deck_data.get(0).getAsJsonObject();
                            JsonArray api_ship = main_fleet.getAsJsonArray("api_ship");
                            JsonArray api_f_afterhps = battleInfoData.getAsJsonArray("api_f_afterhps");
                            for (int i = 0; i < api_ship.size(); i++) {
                                int ship_id = api_ship.get(i).getAsInt();
                                if (ship_id != -1) {
                                    int now_hp = api_f_afterhps.get(i).getAsInt();
                                    KcaApiData.updateShipHpOnBattle(ship_id, now_hp);
                                }
                            }
                        }

                        if (battleInfoData.has("api_f_afterhps_combined") &&
                                battleInfoData.get("api_f_afterhps_combined") != null) {
                            JsonObject combined_fleet = deck_data.get(1).getAsJsonObject();
                            JsonArray api_ship = combined_fleet.getAsJsonArray("api_ship");
                            JsonArray api_f_afterhps_combined = battleInfoData.getAsJsonArray("api_f_afterhps_combined");
                            for (int i = 0; i < api_ship.size(); i++) {
                                int ship_id = api_ship.get(i).getAsInt();
                                if (ship_id != -1) {
                                    int now_hp = api_f_afterhps_combined.get(i).getAsInt();
                                    KcaApiData.updateShipHpOnBattle(ship_id, now_hp);
                                }
                            }
                        }
                        updateFleetView();

                        if (api_url.startsWith(API_REQ_SORTIE_BATTLE_RESULT) || api_url.startsWith(API_REQ_COMBINED_BATTLERESULT)) {
                            JsonObject questTrackData = dbHelper.getJsonObjectValue(DB_KEY_QTRACKINFO);
                            questTracker.updateBattleTracker(questTrackData);
                            updateQuestView();
                        } else if (api_url.startsWith(API_REQ_PRACTICE_BATTLE_RESULT)) {
                            JsonObject questTrackData = dbHelper.getJsonObjectValue(DB_KEY_QTRACKINFO);
                            questTracker.updateQuestTracker(questTrackData);
                            updateQuestView();
                        }
                    }
                }
                Intent intent = new Intent(KCA_MSG_BATTLE_INFO);
                broadcaster.sendBroadcast(intent);
            }

            if (url.startsWith(KCA_API_NOTI_BATTLE_NODE)) {
                // Reference: https://github.com/andanteyk/ElectronicObserver/blob/1052a7b177a62a5838b23387ff35283618f688dd/ElectronicObserver/Other/Information/apilist.txt
                if (jsonDataObj != null && jsonDataObj.has("api_maparea_id")) {
                    JsonObject questTrackData = dbHelper.getJsonObjectValue(DB_KEY_QTRACKINFO);
                    questTracker.updateNodeTracker(questTrackData);
                }

                Intent intent = new Intent(KCA_MSG_BATTLE_NODE);
                broadcaster.sendBroadcast(intent);
            }

            if (url.startsWith(KCA_API_NOTI_BATTLE_DROPINFO)) {
                if (jsonDataObj != null) {
                    int world = jsonDataObj.get("world").getAsInt();
                    int map = jsonDataObj.get("map").getAsInt();
                    int node = jsonDataObj.get("node").getAsInt();
                    String rank = jsonDataObj.get("rank").getAsString();
                    int maprank = jsonDataObj.get("maprank").getAsInt();
                    JsonObject enemy = jsonDataObj.getAsJsonObject("enemy");
                    boolean isboss = jsonDataObj.get("isboss").getAsBoolean();
                    String quest_name = jsonDataObj.get("quest_name").getAsString();
                    String enemy_name = jsonDataObj.get("enemy_name").getAsString();
                    int result = jsonDataObj.get("result").getAsInt();

                    if (isPoiDBEnabled() && poiApiClient != null) {
                        poiApiClient.sendShipDropData(result, world * 10 + map, quest_name,
                                node, enemy_name, rank, isboss, getAdmiralLevel(), maprank, enemy);
                    }
                    if (isKcrdbEnabled()) {
                        kcrdbApiClient.sendEventReward(world, map, maprank, jsonDataObj);
                    }
                    recordDropLog(jsonDataObj, !KcaApiData.checkUserPortEnough());
                    if (result > 0) {
                        KcaApiData.addShipCountInBattle();
                        KcaApiData.addItemCountInBattle(result);
                    }
                }
            }

            if (url.startsWith(KCA_API_NOTI_HEAVY_DMG)) {
                if (jsonDataObj != null) {
                    heavyDamagedMode = jsonDataObj.get("data").getAsInt();
                    if (heavyDamagedMode != HD_NONE) {
                        if (isHDVibrateEnabled()) {
                            String soundKind = getStringPreferences(getApplicationContext(), PREF_KCA_NOTI_SOUND_KIND);
                            if (soundKind.equals(NOTI_SOUND_KIND_NORMAL) || soundKind.equals(NOTI_SOUND_KIND_MIXED)) {
                                if (mAudioManager.getRingerMode() == AudioManager.RINGER_MODE_NORMAL) {
                                    Uri notificationUri = KcaUtils.getUriFromContent(
                                            Uri.parse(getStringPreferences(getApplicationContext(), PREF_KCA_NOTI_RINGTONE)));
                                    Log.e("KCA", getStringPreferences(getApplicationContext(), PREF_KCA_NOTI_RINGTONE));
                                    KcaUtils.playNotificationSound(mediaPlayer, getApplicationContext(), notificationUri);
                                }
                            }
                            doVibrate(vibrator, 1500);
                        }
                    }

                    if (heavyDamagedMode == HD_DANGER) {
                        showCustomToast(getString(R.string.heavy_damaged), Toast.LENGTH_LONG, ContextCompat.getColor(this, R.color.colorHeavyDmgStatePanel));
                        Intent intent = new Intent(KCA_MSG_BATTLE_HDMG);
                        intent.putExtra(KCA_MSG_DATA, "1");
                        broadcaster.sendBroadcast(intent);
                    } else {
                        if (heavyDamagedMode == HD_DAMECON) {
                            showCustomToast(getString(R.string.heavy_damaged_damecon), Toast.LENGTH_LONG, ContextCompat.getColor(this, R.color.colorHeavyDmgStatePanel));
                        }
                        Intent intent = new Intent(KCA_MSG_BATTLE_HDMG);
                        intent.putExtra(KCA_MSG_DATA, "0");
                        broadcaster.sendBroadcast(intent);
                    }
                }
            }

            if (url.startsWith(KCA_API_PREF_CN_CHANGED)) {
                updateFleetView();
            }

            if (url.startsWith(KCA_API_PREF_EXPVIEW_CHANGED)) {
                if (isMissionTimerViewEnabled()) {
                    timeScheduler = Executors.newSingleThreadScheduledExecutor();
                    timeScheduler.scheduleAtFixedRate(timer, 0, 1, TimeUnit.SECONDS);
                } else {
                    if (timeScheduler != null) timeScheduler.shutdown();
                    timeScheduler = null;
                }
            }

            if (url.startsWith(KCA_API_PREF_FAIRYSIZE_CHANGED)) {
                startService(new Intent(this, KcaViewButtonService.class)
                        .setAction(KcaViewButtonService.FAIRY_SIZE_CHANGE));
            }

            if (url.startsWith(KCA_API_PREF_FAIRYALPHA_CHANGED)) {
                startService(new Intent(this, KcaViewButtonService.class)
                        .setAction(KcaViewButtonService.FAIRY_ALPHA_CHANGE));
            }

            if (url.startsWith(KCA_API_PROCESS_BATTLE_FAILED)) {
                if (jsonDataObj != null) {
                    String api_data = jsonDataObj.get("api_data").getAsString();
                    String api_url = jsonDataObj.get("api_url").getAsString();
                    String api_node = jsonDataObj.get("api_node").getAsString();
                    String api_error = jsonDataObj.get("api_error").getAsString();
                    showCustomToast(getString(R.string.process_battle_failed_msg), Toast.LENGTH_SHORT, ContextCompat.getColor(this, R.color.colorPrimaryDark));
                    dbHelper.recordErrorLog(ERROR_TYPE_BATTLE, api_url, api_node, api_data, api_error);
                }
            }

            sendQuestCompletionInfo();
        } catch (JsonSyntaxException e) {
            e.printStackTrace();
            makeText(getApplicationContext(), data, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            e.printStackTrace();
            showCustomToast(getString(R.string.service_failed_msg), Toast.LENGTH_SHORT, ContextCompat.getColor(this, R.color.colorPrimaryDark));
            dbHelper.recordErrorLog(ERROR_TYPE_NOTI, url, "notification", data, getStringFromException(e));
        }
    }

    private void sendQuestCompletionInfo() {
        boolean quest_completed_exist = questTracker.check_quest_completed();
        Intent intent = new Intent(KCA_MSG_QUEST_COMPLETE);
        String response = "0";
        if (quest_completed_exist) response = "1";
        intent.putExtra(KCA_MSG_DATA, response);
        broadcaster.sendBroadcast(intent);
    }

    private int getExpeditionType() {
        return Integer.parseInt(getStringPreferences(getApplicationContext(), PREF_KCA_EXP_TYPE));
    }

    private boolean isPoiDBEnabled() {
        return getBooleanPreferences(getApplicationContext(), PREF_POIDB_API_USE);
    }

    // Akashi improvement list, details and star removal; the improvement itself is sent with its handling
    private void sendRemodelDataToKcrdb(String url, String request, JsonObject jsonDataObj) {
        try {
            if (jsonDataObj == null || !jsonDataObj.has("api_data")) return;
            JsonElement api_data = jsonDataObj.get("api_data");
            int[] kcShipData = deckInfoCalc.getKcShipList(dbHelper.getJsonArrayValue(DB_KEY_DECKPORT), 0);
            int flagship = kcShipData[0];
            int helper = kcShipData[1];

            if (url.equals(API_REQ_KOUSYOU_REMODEL_SLOTLIST)) {
                if (api_data.isJsonArray()) {
                    kcrdbApiClient.sendRemodelSlotlist(flagship, helper, api_data.getAsJsonArray());
                }
                return;
            }

            int recipeId = 0, menuId = 0, itemId = 0, devNum = 0;
            for (String item : request.split("&")) {
                String[] param = KcaUtils.decodeUrlParam(item).split("=", 2);
                if (param.length < 2) continue;
                switch (param[0]) {
                    case "api_id": recipeId = Integer.parseInt(param[1]); break;
                    case "api_menu_id": menuId = Integer.parseInt(param[1]); break;
                    case "api_slot_id": itemId = Integer.parseInt(param[1]); break;
                    case "api_dev_num": devNum = Integer.parseInt(param[1]); break;
                }
            }
            // the item before the request: Kcanotify does not change it on these two
            JsonObject itemData = KcaApiData.getUserItemStatusById(itemId, "slotitem_id,level", "");
            if (itemData == null || !itemData.has("slotitem_id") || !api_data.isJsonObject()) return;
            int slotMasterId = itemData.get("slotitem_id").getAsInt();
            int slotLevel = itemData.has("level") ? itemData.get("level").getAsInt() : 0;

            if (url.equals(API_REQ_KOUSYOU_REMODEL_SLOTLIST_DETAIL)) {
                kcrdbApiClient.sendRemodelSlotlistDetail(flagship, helper, recipeId,
                        slotMasterId, slotLevel, api_data.getAsJsonObject());
            } else if (url.equals(API_REQ_KOUSYOU_REMODEL_SLOT_RECOVER)) {
                kcrdbApiClient.sendRemodelSlotRecover(flagship, helper, menuId,
                        slotMasterId, slotLevel, devNum, api_data.getAsJsonObject());
            }
        } catch (Exception e) {
            Log.w("KCA", "kcrdb remodel data: " + e.getClass().getSimpleName());
        }
    }

    private boolean isKcrdbEnabled() {
        return kcrdbApiClient != null && getBooleanPreferences(getApplicationContext(), PREF_KCRDB_API_USE);
    }

    private boolean isDropLogEnable() {
        return getBooleanPreferences(getApplicationContext(), PREF_KCA_ACTIVATE_DROPLOG);
    }

    private boolean isResourceLogEnable() {
        return getBooleanPreferences(getApplicationContext(), PREF_KCA_ACTIVATE_DROPLOG);
    }


    private boolean isBattleViewEnabled() {
        return getBooleanPreferences(getApplicationContext(), PREF_KCA_BATTLEVIEW_USE);
    }

    private boolean isBattleNodeEnabled() {
        return getBooleanPreferences(getApplicationContext(), PREF_KCA_BATTLENODE_USE);
    }

    private boolean isMissionTimerViewEnabled() {
        return getBooleanPreferences(getApplicationContext(), PREF_KCA_EXP_VIEW);
    }

    private boolean isAkashiTimerNotiEnabled() {
        return getBooleanPreferences(getApplicationContext(), PREF_KCA_NOTI_AKASHI);
    }

    private boolean getPriority() {
        return getBooleanPreferences(getApplicationContext(), PREF_KCA_SET_PRIORITY);
    }

    private boolean isHDVibrateEnabled() {
        return getBooleanPreferences(getApplicationContext(), PREF_KCA_NOTI_V_HD);
    }

    private boolean isNSVibrateEnabled() {
        return getBooleanPreferences(getApplicationContext(), PREF_KCA_NOTI_V_NS);
    }

    private void processExpeditionInfo() {
        processExpeditionInfo(false);
    }

    private void processExpeditionInfo(boolean reset_flag) {
        JsonArray data = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
        if (data == null) return;
        //Log.e("KCA", "processExpeditionInfo Called");
        int mission_no;
        long arrive_time;
        String deck_name;
        for (int i = 1; i < data.size(); i++) {
            JsonObject deck = (JsonObject) data.get(i);
            deck_name = deck.get("api_name").getAsString();
            JsonArray apiMission = (JsonArray) deck.get("api_mission");
            if (apiMission.get(0).getAsInt() == 1) {
                mission_no = apiMission.get(1).getAsInt();
                arrive_time = apiMission.get(2).getAsLong();
            } else {
                mission_no = -1;
                arrive_time = -1;
            }

            Intent aIntent = new Intent(getApplicationContext(), KcaAlarmService.class);
            if (KcaExpedition2.isInMission(i)) {
                boolean isNotIdenticalMission = (arrive_time != KcaExpedition2.getArriveTime(i));
                if (isNotIdenticalMission || reset_flag) {
                    PendingIntent pendingIntent = PendingIntent.getService(
                            getApplicationContext(),
                            getNotificationId(NOTI_EXP, i),
                            new Intent(getApplicationContext(), KcaAlarmService.class),
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                    );
                    pendingIntent.cancel();
                    alarmManager.cancel(pendingIntent);
                    KcaExpedition2.clearMissionData(i);
                    if (mission_no != -1) {
                        KcaExpedition2.setMissionData(i, deck_name, mission_no, arrive_time);
                        setExpeditionAlarm(i, mission_no, deck_name, arrive_time, false, false, aIntent);
                    }
                }
            } else if (mission_no != -1) {
                KcaExpedition2.setMissionData(i, deck_name, mission_no, arrive_time);
                setExpeditionAlarm(i, mission_no, deck_name, arrive_time, false, false, aIntent);
            }
        }
    }

    private void cancelExpeditionInfo(JsonObject data) {
        JsonArray canceled_info = (JsonArray) data.get("api_mission");
        int canceled_mission_no = canceled_info.get(1).getAsInt();
        long arrive_time = canceled_info.get(2).getAsLong();
        int idx = KcaExpedition2.getIdxByMissionNo(canceled_mission_no);
        if (idx != -1) {
            KcaExpedition2.cancel(idx, arrive_time);
            Intent aIntent = new Intent(getApplicationContext(), KcaAlarmService.class);
            String kantai_name = KcaExpedition2.getDeckName(idx);
            setExpeditionAlarm(idx, canceled_mission_no, kantai_name, -1, true, false, aIntent);
            setExpeditionAlarm(idx, canceled_mission_no, kantai_name, arrive_time, false, true, aIntent);
        }
    }

    private void processDockingInfo() {
        processDockingInfo(false);
    }

    private void processDockingInfo(boolean reset_flag) {
        int dockId, shipId, state;
        long completeTime;
        JsonArray data = KcaDocking.getDockData();
        if (data == null) return;

        for (int i = 0; i < data.size(); i++) {
            JsonObject ndockData = data.get(i).getAsJsonObject();
            state = ndockData.get("api_state").getAsInt();
            int nid = getNotificationId(NOTI_DOCK, i);
            Intent deleteIntent = new Intent(this, KcaAlarmService.class).setAction(DELETE_ACTION.concat(String.valueOf(nid)));
            startService(deleteIntent);

            if (state != -1) {
                dockId = ndockData.get("api_id").getAsInt() - 1;
                shipId = ndockData.get("api_ship_id").getAsInt();
                completeTime = ndockData.get("api_complete_time").getAsLong();
                Intent aIntent = new Intent(getApplicationContext(), KcaAlarmService.class);
                if (KcaDocking.getCompleteTime(dockId) != -1) {
                    if (KcaDocking.getShipId(dockId) != shipId || reset_flag) {
                        PendingIntent pendingIntent = PendingIntent.getService(
                                getApplicationContext(),
                                getNotificationId(NOTI_DOCK, dockId),
                                new Intent(getApplicationContext(), KcaAlarmService.class),
                                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                        );
                        pendingIntent.cancel();
                        alarmManager.cancel(pendingIntent);
                        if (shipId != 0) setDockingAlarm(dockId, shipId, completeTime, aIntent);
                        KcaDocking.setShipId(dockId, shipId);
                    }
                    KcaDocking.setCompleteTime(dockId, completeTime);
                } else {
                    if (state == 1) {
                        setDockingAlarm(dockId, shipId, completeTime, aIntent);
                        KcaDocking.setShipId(dockId, shipId);
                        KcaDocking.setCompleteTime(dockId, completeTime);
                    }
                }
            }
        }
    }

    private void processDockingSpeedup(int dockId) {
        KcaApiData.updateShipHpFull(KcaDocking.getShipId(dockId));
        KcaDocking.setShipId(dockId, 0);
        KcaDocking.setCompleteTime(dockId, -1);
        PendingIntent pendingIntent = PendingIntent.getService(
                getApplicationContext(),
                getNotificationId(NOTI_DOCK, dockId),
                new Intent(getApplicationContext(), KcaAlarmService.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        pendingIntent.cancel();
        alarmManager.cancel(pendingIntent);
    }

    // Recomputes morale alarms after the morale threshold changes. The existing alarm may
    // correspond to the previous (lower) threshold, so force every deck to reschedule.
    private void reprocessMoraleInfo() {
        JsonArray portdeckdata = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
        if (portdeckdata == null) return;
        KcaNosakiInfo.setNosakiData(deckInfoCalc.checkNosakiFlagship(portdeckdata));
        KcaMoraleInfo.setDeckCount(portdeckdata.size());
        for (int i = 0; i < portdeckdata.size(); i++) {
            boolean result = setMoraleValueForDeck(i, portdeckdata, true, false);
            processMoraleInfo(i, portdeckdata, result);
        }
        updateFleetView();
    }

    // Feeds the APF-aware minimum and passive gain into the morale predictor.
    // KcaMoraleInfo detects gain/tick changes, so no extra snapshot is needed.
    private boolean setMoraleValueForDeck(int deckIdx, JsonArray portdeckdata, boolean flag, boolean cflag) {
        int apfGain = KcaNosakiInfo.getNosakiMoraleGain(deckIdx);
        long apfNextTick = apfGain > 0 ? KcaNosakiInfo.getNextNosakiTickTime() : -1;
        // The APF never receives her own passive gain, but still recovers naturally to 49.
        boolean excludeApf = KcaMoraleInfo.min_morale > KcaMoraleInfo.NATURAL_MORALE_CAP;
        int minMorale = deckInfoCalc.checkMinimumMorale(portdeckdata, deckIdx, excludeApf);
        return KcaMoraleInfo.setMoraleValue(deckIdx, minMorale, apfGain, apfNextTick, flag, cflag);
    }

    private boolean containsDeck(JsonArray deckList, int deckId, int otherDeckId) {
        for (JsonElement item : deckList) {
            int id = item.getAsJsonObject().get("id").getAsInt();
            if (id == deckId || id == otherDeckId) return true;
        }
        return false;
    }

    private void processMoraleInfo(int idx, JsonArray deckportdata, boolean set_alarm) {
        if (KcaBattle.currentFleet == idx) return;

        JsonObject deck = (JsonObject) deckportdata.get(idx);
        String deck_name = deck.get("api_name").getAsString();
        long morale_time = KcaMoraleInfo.getMoraleCompleteTime(idx);
        Intent aIntent = new Intent(getApplicationContext(), KcaAlarmService.class);
        int nid = getNotificationId(NOTI_MORALE, idx);
        if (morale_time < 0) {
            Intent deleteIntent = new Intent(this, KcaAlarmService.class).setAction(DELETE_ACTION.concat(String.valueOf(nid)));
            startService(deleteIntent);

            PendingIntent pendingIntent = PendingIntent.getService(
                    getApplicationContext(),
                    nid,
                    new Intent(getApplicationContext(), KcaAlarmService.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            pendingIntent.cancel();
            alarmManager.cancel(pendingIntent);
        } else if (set_alarm) {
            setMoraleAlarm(idx, deck_name, morale_time, aIntent);
        }
    }

    // Shared port-visit timer handling for Akashi Repair and Nosaki Passive Morale Gain.
    // Starts the timer when the target ship is present and the timer is uninitialized or
    // already completed, and clears it when no target ship is present and it has completed.
    // Returns true when the timer state was changed.
    private void updateTimerOnPortVisit(boolean hasTarget, boolean isInit, boolean isOver,
                                        Runnable onStart, Runnable onClear) {
        if (hasTarget ? (isInit || isOver) : (!isInit && isOver)) {
            (hasTarget ? onStart : onClear).run();
        }
    }

    // Stops the timer when no fleet has a repair ship that can repair, and either she was taken out
    // of the changed fleet by hand or one is left that cannot (anchorage repair is invalid then).
    // Presets do not stop it; the timer is left to the port visit.
    private void stopAkashiTimerWithoutEffect(JsonArray portdeckdata, JsonArray akashi_flagship_deck, boolean takenOut) {
        if (KcaAkashiRepairInfo.getAkashiTimerValue() < 0 || !akashi_flagship_deck.isEmpty()) return;
        if (takenOut || !deckInfoCalc.checkAkashiInFleet(portdeckdata).isEmpty()) {
            KcaAkashiRepairInfo.initAkashiTimer();
            processAkashiTimerInfo();
            isAkashiTimerNotiWait = false;
        }
    }

    // Same as the repair timer, with an APF that does not meet the conditions of the morale gain.
    private void stopNosakiTimerWithoutEffect(JsonArray portdeckdata, JsonArray nosaki_flagship_deck, boolean takenOut) {
        if (KcaNosakiInfo.getNosakiTimerValue() < 0 || !nosaki_flagship_deck.isEmpty()) return;
        if (takenOut || !deckInfoCalc.checkNosakiInFleet(portdeckdata).isEmpty()) {
            KcaNosakiInfo.initNosakiTimer();
            processNosakiTimerInfo();
        }
    }

    private void processAkashiTimerInfo() {
        int nid = getNotificationId(NOTI_AKASHI, 0);
        PendingIntent pendingIntent = PendingIntent.getService(
                getApplicationContext(),
                nid,
                new Intent(getApplicationContext(), KcaAlarmService.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        pendingIntent.cancel();
        alarmManager.cancel(pendingIntent);
        Intent aIntent = new Intent(getApplicationContext(), KcaAlarmService.class);
        notifiManager.cancel(nid);
        setAkashiAlarm(aIntent);
    }

    // replaces the port food supply alarm after the Nosaki timer starts again or stops
    private void processNosakiTimerInfo() {
        int nid = getNotificationId(NOTI_NOSAKI, 0);
        PendingIntent pendingIntent = PendingIntent.getService(
                getApplicationContext(),
                nid,
                new Intent(getApplicationContext(), KcaAlarmService.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        pendingIntent.cancel();
        alarmManager.cancel(pendingIntent);
        Intent aIntent = new Intent(getApplicationContext(), KcaAlarmService.class);
        notifiManager.cancel(nid);
        setNosakiAlarm(aIntent);
    }

    private boolean isCurrentPortDeckDataReady() {
        JsonArray data = dbHelper.getJsonArrayValue(DB_KEY_DECKPORT);
        if (data == null) {
            showCustomToast(getString(R.string.kca_toast_restart_at_kcanotify), Toast.LENGTH_LONG, ContextCompat.getColor(this, R.color.colorPrimaryDark));
            Log.e("KCA", KcaUtils.format("currentPortDeckData is null"));
            return false;
        } else {
            return true;
        }
    }

    private void setAlarm(long time, PendingIntent alarmIntent, int code, boolean delay) {
        if (time == -1) {
            time = System.currentTimeMillis();
        } else if (delay) {
            time = time - KcaAlarmService.ALARM_DELAY;
            if (time < System.currentTimeMillis()) return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.set(android.app.AlarmManager.RTC_WAKEUP, time, alarmIntent);
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, alarmIntent);
        }
        Log.e("KCA", "Alarm set to: " + time + " " + code);
    }

    public void updateQuestView() {
        startService(new Intent(getBaseContext(), KcaQuestViewService.class)
                .setAction(REFRESH_QUESTVIEW_ACTION));
    }

    public void updateFleetView() {
        startService(new Intent(getBaseContext(), KcaFleetViewService.class)
                .setAction(REFRESH_FLEETVIEW_ACTION));
    }

    public void updateAirbasePopupInfo() {
        if (KcaLandAirBasePopupService.isActive()) {
            Intent qintent = new Intent(getBaseContext(), KcaLandAirBasePopupService.class);
            qintent.setAction(KcaLandAirBasePopupService.LAB_DATA_ACTION);
            startService(qintent);
        }
    }

    // an exception that leaves a task ends the process with the executor thread,
    // so a failed write goes to the error log instead
    private void writeResponseInBackground(String name, Runnable task) {
        KcaDBHelper helper = dbHelper;
        responseWriter.execute(() -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                Log.w("KCA", name + ": " + e);
                try {
                    if (helper != null) {
                        helper.recordErrorLog(ERROR_TYPE_SERVICE, name, "", "", getStringFromException(e));
                    }
                } catch (RuntimeException ignored) {
                    // the DB cannot be written at all
                }
            }
        });
    }

    public void recordDropLog(JsonObject data, boolean port_full) {
        if (isDropLogEnable()) {
            dropLogger.recordDropLog(data, port_full);
        }
    }

    public void recordResourceLog(JsonArray material_data, boolean is_object) {
        if (isResourceLogEnable()) {
            resourceLogger.recordResourceLog(material_data, is_object);
        }
    }

    public void showCustomToast(String body, int duration, int color) {
        KcaUtils.showCustomToast(this, body, duration, color);
    }
}