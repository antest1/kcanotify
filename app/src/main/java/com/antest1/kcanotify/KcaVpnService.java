package com.antest1.kcanotify;


import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.net.ConnectivityManager;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Message;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import androidx.preference.PreferenceManager;
import android.text.TextUtils;
import android.util.Log;
import android.os.Process;
import android.util.Pair;

import com.antest1.kcanotify.remote_capture.MitmReceiver;
import com.antest1.kcanotify.sniffer.KcaHostPrefetch;
import com.antest1.kcanotify.sniffer.KcaSnifferLog;
import com.antest1.kcanotify.sniffer.MitmStartWatch;
import com.antest1.kcanotify.sniffer.SnifferNotifier;
import com.antest1.kcanotify.sniffer.SnifferSnapshot;
import com.antest1.kcanotify.sniffer.SnifferText;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.math.BigInteger;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;

import eu.faircode.netguard.IPUtil;
import eu.faircode.netguard.Util;

import static com.antest1.kcanotify.KcaConstants.DMMLOGIN_PACKAGE_NAME;
import static com.antest1.kcanotify.KcaConstants.GOTO_PACKAGE_NAME;
import static com.antest1.kcanotify.KcaConstants.KC_PACKAGE_NAME;
import static com.antest1.kcanotify.KcaConstants.KC_WV_PACKAGE_NAME;
import static com.antest1.kcanotify.KcaConstants.PREF_PACKAGE_ALLOW;
import static com.antest1.kcanotify.KcaConstants.PREF_USE_TLS_DECRYPTION;
import static com.antest1.kcanotify.KcaConstants.VPN_STOP_REASON;

public class KcaVpnService extends VpnService implements SharedPreferences.OnSharedPreferenceChangeListener {
    private final static String TAG = "KCAV";

    Resources resources;

    private static Object jni_lock = new Object();
    private static long jni_context = 0;
    private Thread tunnelThread = null;
    private KcaVpnService.Builder last_builder = null;
    private MitmReceiver mMitmReceiver;
    private static ParcelFileDescriptor vpn = null;

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String s) {

    }

    private enum State {none, waiting, enforcing, stats}

    private State state = State.none;

    private native long jni_init(int sdk);

    private native void jni_start(long context, int loglevel);

    private native void jni_run(long context, int tun, boolean fwd53, int rcode, boolean use_tls);

    private native void jni_stop(long context);

    private native void jni_clear(long context);

    private native int jni_get_mtu();

    private native void jni_socks5(String addr, int port, String username, String password);

    private native void jni_done(long context);

    private volatile Looper commandLooper;
    private volatile Looper logLooper;
    private volatile Looper statsLooper;
    private volatile CommandHandler commandHandler;

    private static final int MSG_SERVICE_INTENT = 0;

    public static final String EXTRA_COMMAND = "Command";
    private static final String EXTRA_REASON = "Reason";
    private static final String EXTRA_STOP_CAUSE = "StopCause";

    // stop causes for the diagnostics log
    public static final String CAUSE_MITM_EOF = "mitm_eof";
    public static final String CAUSE_MITM_BAD_HEADER = "mitm_bad_header";
    public static final String CAUSE_MITM_CA_MISSING = "mitm_ca_missing";
    public static final String CAUSE_MITM_DISCONNECTED = "mitm_disconnected";
    public static final String CAUSE_MITM_BIND_FAILED = "mitm_bind_failed";
    public static final String CAUSE_VPN_REVOKED = KcaSnifferLog.CAUSE_VPN_REVOKED;
    private static final String CAUSE_NATIVE_EXIT = "vpn_native_exit";

    private final KcaSnifferLog snifferLog = KcaSnifferLog.get();
    // the session this service started
    private volatile long snifferSessionId = 0;
    private final MitmStartWatch mitmStartWatch = new MitmStartWatch(snifferLog,
            (task, delay) -> KcaSnifferLog.watchExecutor().schedule(task, delay, java.util.concurrent.TimeUnit.MILLISECONDS));
    // why the last establish() gave no tunnel, for the log
    private String lastEstablishError = null;
    // the cause of the stop asked last, for a stop command that is lost with the service
    private volatile String askedStopCause = null;
    private volatile int lastStartId = -1;
    // the death of the tunnel was told: the end of its session is not told again, and the
    // toggle is left to the user, who may be turning the sniffer on again
    private volatile boolean deathTold = false;
    // onRevoke comes within this time after a revoke closed the tunnel
    private static final long REVOKE_WAIT_MS = 2000;

    // thrown after the cause is already in the log
    private static final class SnifferStartException extends IllegalStateException {
        SnifferStartException(String message) {
            super(message);
        }
    }

    private static volatile PowerManager.WakeLock wlInstance = null;
    public static boolean is_on = false;

    private boolean registeredInteractiveState = false;
    private boolean phone_state = false;
    private boolean last_interactive = false;
    private static final String ACTION_SCREEN_OFF_DELAYED = "com.antest1.kcanotify.SCREEN_OFF_DELAYED";
    private static List<String> KC_PACKAGES = Arrays.asList(KC_PACKAGE_NAME, KC_WV_PACKAGE_NAME, GOTO_PACKAGE_NAME);

    private static String mitmUsername = "";
    private static String mitmPassword = "";

    public enum Command {run, start, reload, stop, stats, set, householding, watchdog}

    public static boolean checkOn() {
        return is_on;
    }

    /*
    synchronized private static PowerManager.WakeLock getLock(Context context) {
        if (wlInstance == null) {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            wlInstance = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, context.getString(R.string.app_name) + " wakelock");
            wlInstance.setReferenceCounted(true);
        }
        return wlInstance;
    }
    */
    private final class CommandHandler extends Handler {
        public int queue = 0;

        public CommandHandler(Looper looper) {
            super(looper);
        }

        public void queue(Intent intent) {
            synchronized (this) {
                queue++;
                //reportQueueSize();
            }
            Message msg = commandHandler.obtainMessage();
            msg.obj = intent;
            msg.what = MSG_SERVICE_INTENT;
            commandHandler.sendMessage(msg);
        }

        @Override
        public void handleMessage(Message msg) {
            try {
                switch (msg.what) {
                    case MSG_SERVICE_INTENT:
                        handleIntent((Intent) msg.obj);
                        break;
                    default:
                        Log.e(TAG, "Unknown command message=" + msg.what);
                }
            } catch (Throwable ex) {
                Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
            } finally {
                synchronized (this) {
                    queue--;
                    //reportQueueSize();
                }
                /*
                try {
                    PowerManager.WakeLock wl = getLock(KcaVpnService.this);
                    if (wl.isHeld())
                        wl.release();
                    else
                        Log.w(TAG, "Wakelock under-locked");
                    Log.i(TAG, "Messages=" + hasMessages(0) + " wakelock=" + wlInstance.isHeld());
                } catch (Throwable ex) {
                    Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
                }
                */
            }
        }

        @SuppressLint("UnspecifiedRegisterReceiverFlag")
        private void handleIntent(Intent intent) {
            final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(KcaVpnService.this);

            Command cmd = (Command) intent.getSerializableExtra(EXTRA_COMMAND);
            String reason = intent.getStringExtra(EXTRA_REASON);
            Log.e(TAG, cmd.toString() + " " + reason);
            // sent before the sniffer was turned off: not to start it again, and when it came
            // after the stop it kept the service from stopping
            if (cmd == Command.reload && !prefs.getBoolean("enabled", false)) {
                if (vpn == null) stopSelf(lastStartId);
                return;
            }
            // reloads come with every screen on and off: counted only
            if (cmd == Command.reload) {
                snifferLog.count(KcaSnifferLog.Counter.RELOADS);
            } else {
                snifferLog.event(KcaSnifferLog.Level.INFO, "vpn_cmd", cmd + " reason="
                        + (reason == null ? "sticky" : reason.replace(' ', '_')));
            }

            if (prefs.getBoolean("screen_on", true)) {
                Log.i(TAG, "Started listening for interactive state changes");
                if (prefs.getBoolean("screen_on", true)) {
                    last_interactive = Util.isInteractive(KcaVpnService.this);
                    IntentFilter ifInteractive = new IntentFilter();
                    ifInteractive.addAction(Intent.ACTION_SCREEN_ON);
                    ifInteractive.addAction(Intent.ACTION_SCREEN_OFF);
                    ifInteractive.addAction(ACTION_SCREEN_OFF_DELAYED);
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        registerReceiver(interactiveStateReceiver, ifInteractive, RECEIVER_NOT_EXPORTED);
                    } else {
                        registerReceiver(interactiveStateReceiver, ifInteractive);
                    }
                    registeredInteractiveState = true;
                }
            } else {
                Log.i(TAG, "Stopped listening for interactive state changes");
                if (registeredInteractiveState) {
                    unregisterReceiver(interactiveStateReceiver);
                    registeredInteractiveState = false;
                }
            }

            try {
                switch (cmd) {
                    case start:
                        start();
                        is_on = true;
                        break;

                    case reload:
                        reload();
                        is_on = true;
                        break;

                    case stop:
                        // a stop asked while a start was still running: the session is open now
                        String cause = intent.getStringExtra(EXTRA_STOP_CAUSE);
                        if (cause != null) snifferLog.noteStopCause(cause);
                        stop();
                        is_on = false;
                        break;


                    default:
                        Log.e(TAG, "Unknown command=" + cmd);
                }

            } catch (Throwable ex) {
                Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
                // the failure itself is already an ERROR when its cause was logged
                snifferLog.event(ex instanceof SnifferStartException ? KcaSnifferLog.Level.INFO : KcaSnifferLog.Level.ERROR,
                        "vpn_cmd_failed", cmd + " error=" + ex.getClass().getSimpleName());
                // a reload can fail before it touches a running tunnel
                if (cmd == Command.reload && tunnelThread == null) {
                    snifferLog.setTunnelDead("vpn_cmd_failed");
                    onTunnelDead();
                }

                if (cmd == Command.start || cmd == Command.reload) {
                    if (VpnService.prepare(KcaVpnService.this) == null) {
                        Log.w(TAG, "VPN not prepared connected=");
                        // Retried on connectivity change
                    } else {
                        //
                        prefs.edit().putBoolean("enabled", false).apply();
                    }
                } else {
                    Log.w(TAG, ex.toString());
                }
            }
        }

        private void start() {
            if (vpn != null && tunnelThread == null) {
                // the tunnel stopped by itself (native exit, failed reload): set it up again
                Log.w(TAG, "Restarting a stopped tunnel");
                // turned on again: a new stop is told even soon after the last one; a reload
                // keeps the limit, so a flapping network does not notify over and over
                snifferLog.setLastNotifyTime(0);
                stopNative(vpn);
                // stopNative clears the sessions only with a running thread
                jni_clear(jni_context);
                stopVPN(vpn);
                vpn = null;
            }
            if (vpn == null) {
                last_builder = getBuilder();
                vpn = startVPN(last_builder);
                if (vpn == null) {
                    snifferLog.event(KcaSnifferLog.Level.ERROR, "vpn_establish_failed", "error=" + lastEstablishError);
                    snifferLog.setTunnelDead("vpn_establish_failed");
                    onTunnelDead();
                    throw new SnifferStartException("Failed");
                }

                startNative(vpn);
            } else {
                Log.e("KCA", "vpn is not null");
            }
        }

        private void reload() {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(KcaVpnService.this);

            KcaVpnService.Builder builder = getBuilder();

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) {
                last_builder = builder;
                Log.i(TAG, "Legacy restart");

                if (vpn != null) {
                    stopNative(vpn);
                    stopVPN(vpn);
                    vpn = null;
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException ignored) {
                    }
                }
                vpn = startVPN(last_builder);

            } else {
                if (vpn != null && builder.equals(last_builder)) {
                    Log.i(TAG, "Native restart");
                    stopNative(vpn);

                } else {
                    last_builder = builder;
                    Log.i(TAG, "VPN restart");

                    // Attempt seamless handover
                    ParcelFileDescriptor prev = vpn;
                    vpn = startVPN(builder);

                    if (prev != null && vpn == null) {
                        Log.w(TAG, "Handover failed");
                        snifferLog.event(KcaSnifferLog.Level.WARN, "vpn_handover_retry", "error=" + lastEstablishError);
                        stopNative(prev);
                        stopVPN(prev);
                        prev = null;
                        try {
                            Thread.sleep(3000);
                        } catch (InterruptedException ignored) {
                        }
                        vpn = startVPN(last_builder);
                        if (vpn == null) {
                            snifferLog.event(KcaSnifferLog.Level.ERROR, "vpn_handover_failed", "error=" + lastEstablishError);
                            snifferLog.setTunnelDead("vpn_handover_failed");
                            onTunnelDead();
                            throw new SnifferStartException("Handover failed");
                        }
                    }

                    if (prev != null) {
                        stopNative(prev);
                        stopVPN(prev);
                    }
                }
            }
            if (vpn == null) {
                snifferLog.event(KcaSnifferLog.Level.ERROR, "vpn_establish_failed", "error=" + lastEstablishError);
                snifferLog.setTunnelDead("vpn_establish_failed");
                throw new SnifferStartException("Failed");
            }

            startNative(vpn);
        }

        private void stop() {
            mitmStartWatch.cancel();
            if (vpn != null) {
                stopNative(vpn);
                stopVPN(vpn);
                vpn = null;
                unprepare();
            }
            endSnifferSession();
        }
    }

    @Override
    public void onCreate() {
        jni_init(Build.VERSION.SDK_INT);
        //boolean allow_ext = KcaUtils.getBooleanPreferences(getApplicationContext(), PREF_ALLOW_EXTFILTER);
        //KcaVpnData.setExternalFilter(allow_ext);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);

        if (jni_context != 0) {
            Log.w(TAG, "Create with context=" + jni_context);
            jni_stop(jni_context);
            synchronized (jni_lock) {
                jni_done(jni_context);
                jni_context = 0;
            }
        }

        // Native init
        jni_context = jni_init(Build.VERSION.SDK_INT);
        prefs.registerOnSharedPreferenceChangeListener(this);
        super.onCreate();

        HandlerThread commandThread = new HandlerThread(getString(R.string.app_name) + " command");
        commandThread.start();
        commandLooper = commandThread.getLooper();
        commandHandler = new CommandHandler(commandLooper);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.e(TAG, "Received " + intent);

        //getLock(this).acquire();

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        boolean enabled = prefs.getBoolean("enabled", false);

        lastStartId = startId;
        if (intent != null && intent.hasExtra(EXTRA_REASON)) {
            String reason = intent.getStringExtra(EXTRA_REASON);
            // unless a start was asked after this stop: its command would be lost with the service
            if (reason.equals(VPN_STOP_REASON)) stopSelf(startId);
        }

        if (intent == null) {
            Log.i(TAG, "Restart");

            // Recreate intent
            intent = new Intent(this, KcaVpnService.class);
            intent.putExtra(EXTRA_COMMAND, enabled ? Command.start : Command.stop);
        }

        Command cmd = (Command) intent.getSerializableExtra(EXTRA_COMMAND);
        if (cmd == null) {
            intent.putExtra(EXTRA_COMMAND, enabled ? Command.start : Command.stop);
            cmd = (Command) intent.getSerializableExtra(EXTRA_COMMAND);
        }
        Log.e("KCA", cmd.toString());
        askedStopCause = cmd == Command.stop ? intent.getStringExtra(EXTRA_STOP_CAUSE) : null;
        String reason = intent.getStringExtra(EXTRA_REASON);
        Log.i(TAG, "Start intent=" + intent + " command=" + cmd + " reason=" + reason +
                " vpn=" + (vpn != null) + " user=" + (Process.myUid() / 100000));

        commandHandler.queue(intent);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        synchronized (this) {
            Log.i(TAG, "Destroy");
            commandLooper.quit();

            for (Command command : Command.values())
                commandHandler.removeMessages(command.ordinal());

            // Registered in command loop
            if (registeredInteractiveState) {
                unregisterReceiver(interactiveStateReceiver);
                registeredInteractiveState = false;
            }

            try {
                if (vpn != null) {
                    stopNative(vpn);
                    stopVPN(vpn);
                    vpn = null;
                    unprepare();
                }
            } catch (Throwable ex) {
                Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
            }
            // the stop command may not run once the looper quits: the toggle follows the service
            mitmStartWatch.cancel();
            String cause = askedStopCause;
            if (cause != null) snifferLog.noteStopCause(cause);
            endSnifferSession();
            is_on = false;

            Log.i(TAG, "Destroy context=" + jni_context);
            synchronized (jni_lock) {
                jni_done(jni_context);
                jni_context = 0;
            }

            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
            prefs.unregisterOnSharedPreferenceChangeListener(this);
        }

        super.onDestroy();
    }

    @Override
    public void onRevoke() {
        Log.i(TAG, "Revoke");
        // another VPN app started, or the user turned the VPN off in the system settings
        snifferLog.noteStopCause(CAUSE_VPN_REVOKED);
        snifferLog.event(KcaSnifferLog.Level.WARN, CAUSE_VPN_REVOKED, "");
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        prefs.edit().putBoolean("enabled", false).apply();
        is_on = false;
        super.onRevoke();
    }

    // an unexpected stop turns the toggle off and is told; a stop by the user already did,
    // and so did the death of the tunnel that a later stop only clears up
    private void endSnifferSession() {
        if (!snifferLog.endSession(snifferSessionId) || deathTold) return;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        prefs.edit().putBoolean("enabled", false).apply();
        SnifferNotifier.onUnexpectedStop(this);
    }

    private Builder getBuilder() {
        SharedPreferences prefs = getSharedPreferences("pref", Context.MODE_PRIVATE);
        boolean subnet = prefs.getBoolean("subnet", false);
        boolean tethering = prefs.getBoolean("tethering", false);
        boolean lan = prefs.getBoolean("lan", false);
        boolean ip6 = prefs.getBoolean("ip6", true);
        boolean filter = prefs.getBoolean("filter", false);
        boolean system = prefs.getBoolean("manage_system", false);

        boolean socks5_enable = prefs.getBoolean("socks5_enable", false);
        boolean socks5_allapps = prefs.getBoolean("socks5_allapps", false);
        boolean tls_enable = prefs.getBoolean(PREF_USE_TLS_DECRYPTION, false);

        JsonArray allowed_apps = JsonParser.parseString(KcaUtils.getStringPreferences(
                getApplicationContext(), PREF_PACKAGE_ALLOW)).getAsJsonArray();

        // Build VPN service
        Builder builder = new Builder();
        builder.setSession(getString(R.string.app_vpn_name));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            builder.setMetered(Util.isMeteredNetwork(this));

        try {
            if (tls_enable || !(socks5_enable && socks5_allapps)) {
                for (String pkg: KC_PACKAGES) {
                    builder.addAllowedApplication(pkg);
                }
                for (JsonElement pkg: allowed_apps) {
                    builder.addAllowedApplication(pkg.getAsString());
                }
                if (!tls_enable && socks5_enable) {
                    builder.addAllowedApplication(DMMLOGIN_PACKAGE_NAME);
                }
            }
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
        }

        // VPN address
        String vpn4 = prefs.getString("vpn4", "10.1.10.1");
        Log.i(TAG, "vpn4=" + vpn4);
        builder.addAddress(vpn4, 32);

        // DNS address
        //if (filter)
        List<InetAddress> tunnelDns = new ArrayList<>();
        for (InetAddress dns : getDns(KcaVpnService.this)) {
            if (ip6 || dns instanceof Inet4Address) {
                Log.i(TAG, "dns=" + dns);
                builder.addDnsServer(dns);
                tunnelDns.add(dns);
            }
        }
        KcaVpnData.setDnsServers(tunnelDns);

        // Subnet routing
        List<IPUtil.CIDR> listExclude = new ArrayList<>();
        if (subnet) {
            // Exclude IP ranges
            listExclude.add(new IPUtil.CIDR("127.0.0.0", 8)); // localhost

            if (tethering) {
                // USB tethering 192.168.42.x
                // Wi-Fi tethering 192.168.43.x
                listExclude.add(new IPUtil.CIDR("192.168.42.0", 23));
                // Wi-Fi direct 192.168.49.x
                listExclude.add(new IPUtil.CIDR("192.168.49.0", 24));
            }

            if (lan) {
                try {
                    Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
                    while (nis.hasMoreElements()) {
                        NetworkInterface ni = nis.nextElement();
                        if (ni != null && ni.isUp() && !ni.isLoopback() &&
                                ni.getName() != null && !ni.getName().startsWith("tun"))
                            for (InterfaceAddress ia : ni.getInterfaceAddresses())
                                if (ia.getAddress() instanceof Inet4Address) {
                                    IPUtil.CIDR local = new IPUtil.CIDR(ia.getAddress(), ia.getNetworkPrefixLength());
                                    Log.i(TAG, "Excluding " + ni.getName() + " " + local);
                                    listExclude.add(local);
                                }
                    }
                } catch (SocketException ex) {
                    Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
                }
            }

            Configuration config = getResources().getConfiguration();
            // T-Mobile Wi-Fi calling
            if (config.mcc == 310 && (config.mnc == 160 ||
                    config.mnc == 200 ||
                    config.mnc == 210 ||
                    config.mnc == 220 ||
                    config.mnc == 230 ||
                    config.mnc == 240 ||
                    config.mnc == 250 ||
                    config.mnc == 260 ||
                    config.mnc == 270 ||
                    config.mnc == 310 ||
                    config.mnc == 490 ||
                    config.mnc == 660 ||
                    config.mnc == 800)) {
                listExclude.add(new IPUtil.CIDR("66.94.2.0", 24));
                listExclude.add(new IPUtil.CIDR("66.94.6.0", 23));
                listExclude.add(new IPUtil.CIDR("66.94.8.0", 22));
                listExclude.add(new IPUtil.CIDR("208.54.0.0", 16));
            }
            listExclude.add(new IPUtil.CIDR("224.0.0.0", 3)); // broadcast
        }

        String addresses = prefs.getString("bypass_address", "");
        if (!addresses.equals("")) {
            for (String cidr : addresses.split(",")) {
                String[] cidr_split = cidr.trim().split("/");
                listExclude.add(new IPUtil.CIDR(cidr_split[0], Integer.parseInt(cidr_split[1])));
            }
        }
        Collections.sort(listExclude);

        try {
            InetAddress start = InetAddress.getByName("0.0.0.0");
            for (IPUtil.CIDR exclude : listExclude) {
                Log.i(TAG, "Exclude " + exclude.getStart().getHostAddress() + "..." + exclude.getEnd().getHostAddress());
                for (IPUtil.CIDR include : IPUtil.toCIDR(start, IPUtil.minus1(exclude.getStart())))
                    try {
                        builder.addRoute(include.address, include.prefix);
                    } catch (Throwable ex) {
                        Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
                    }
                start = IPUtil.plus1(exclude.getEnd());
            }
            String end = (lan ? "255.255.255.254" : "255.255.255.255");
            for (IPUtil.CIDR include : IPUtil.toCIDR("224.0.0.0", end))
                try {
                    builder.addRoute(include.address, include.prefix);
                } catch (Throwable ex) {
                    Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
                }
        } catch (UnknownHostException ex) {
            Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
        }
        builder.addRoute("0.0.0.0", 0);

        Log.i(TAG, "IPv6=" + ip6);
        if (ip6)
            builder.addRoute("2000::", 3); // unicast

        // MTU
        int mtu = jni_get_mtu();
        Log.i(TAG, "MTU=" + mtu);
        builder.setMtu(mtu);

        return builder;
    }

    public static List<InetAddress> getDns(Context context) {
        List<InetAddress> listDns = new ArrayList<>();
        List<String> sysDns = Util.getDefaultDNS(context);

        // Get custom DNS servers
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        boolean ip6 = prefs.getBoolean("ip6", true);
        boolean filter = prefs.getBoolean("filter", false);
        String vpnDns1 = prefs.getString("dns", null);
        String vpnDns2 = prefs.getString("dns2", null);
        Log.i(TAG, "DNS system=" + TextUtils.join(",", sysDns) + " config=" + vpnDns1 + "," + vpnDns2);

        if (vpnDns1 != null)
            try {
                InetAddress dns = InetAddress.getByName(vpnDns1);
                if (!(dns.isLoopbackAddress() || dns.isAnyLocalAddress()) &&
                        (ip6 || dns instanceof Inet4Address))
                    listDns.add(dns);
            } catch (Throwable ignored) {
            }

        if (vpnDns2 != null)
            try {
                InetAddress dns = InetAddress.getByName(vpnDns2);
                if (!(dns.isLoopbackAddress() || dns.isAnyLocalAddress()) &&
                        (ip6 || dns instanceof Inet4Address))
                    listDns.add(dns);
            } catch (Throwable ex) {
                Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
            }

        if (listDns.size() == 2)
            return listDns;

        for (String def_dns : sysDns)
            try {
                InetAddress ddns = InetAddress.getByName(def_dns);
                if (!listDns.contains(ddns) &&
                        !(ddns.isLoopbackAddress() || ddns.isAnyLocalAddress()) &&
                        (ip6 || ddns instanceof Inet4Address))
                    listDns.add(ddns);
            } catch (Throwable ex) {
                Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
            }

        // Remove local DNS servers when not routing LAN
        int count = listDns.size();
        boolean lan = prefs.getBoolean("lan", false);
        boolean use_hosts = prefs.getBoolean("use_hosts", false);
        if (lan && use_hosts && filter)
            try {
                List<Pair<InetAddress, Integer>> subnets = new ArrayList<>();
                subnets.add(new Pair<>(InetAddress.getByName("10.0.0.0"), 8));
                subnets.add(new Pair<>(InetAddress.getByName("172.16.0.0"), 12));
                subnets.add(new Pair<>(InetAddress.getByName("192.168.0.0"), 16));

                for (Pair<InetAddress, Integer> subnet : subnets) {
                    InetAddress hostAddress = subnet.first;
                    BigInteger host = new BigInteger(1, hostAddress.getAddress());

                    int prefix = subnet.second;
                    BigInteger mask = BigInteger.valueOf(-1).shiftLeft(hostAddress.getAddress().length * 8 - prefix);

                    for (InetAddress dns : new ArrayList<>(listDns))
                        if (hostAddress.getAddress().length == dns.getAddress().length) {
                            BigInteger ip = new BigInteger(1, dns.getAddress());

                            if (host.and(mask).equals(ip.and(mask))) {
                                Log.i(TAG, "Local DNS server host=" + hostAddress + "/" + prefix + " dns=" + dns);
                                listDns.remove(dns);
                            }
                        }
                }
            } catch (Throwable ex) {
                Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
            }

        // Always set DNS servers
        if (listDns.size() == 0 || listDns.size() < count)
            try {
                listDns.add(InetAddress.getByName("8.8.8.8"));
                listDns.add(InetAddress.getByName("8.8.4.4"));
                if (ip6) {
                    listDns.add(InetAddress.getByName("2001:4860:4860::8888"));
                    listDns.add(InetAddress.getByName("2001:4860:4860::8844"));
                }
            } catch (Throwable ex) {
                Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
            }

        Log.i(TAG, "Get DNS=" + TextUtils.join(",", listDns));

        return listDns;
    }


    private ParcelFileDescriptor startVPN(Builder builder) throws SecurityException {
        try {
            ParcelFileDescriptor pfd = builder.establish();
            // null when the app is not prepared, or another VPN took over
            lastEstablishError = pfd == null ? "null" : null;
            return pfd;
        } catch (SecurityException ex) {
            lastEstablishError = ex.getClass().getSimpleName();
            throw ex;
        } catch (Throwable ex) {
            lastEstablishError = ex.getClass().getSimpleName();
            Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
            return null;
        }
    }

    private void startMitmReceiver() {
        mitmUsername = KcaUtils.genRandomString(8);
        mitmPassword = KcaUtils.genRandomString(8);
        mMitmReceiver = new MitmReceiver(this, mitmUsername + ":" + mitmPassword);
        try {
            if (mMitmReceiver.start()) {
                // without the proxy the game cannot connect: stop instead of keeping it blocked
                mitmStartWatch.start(() -> stop(VPN_STOP_REASON, MitmStartWatch.CAUSE_MITM_START_TIMEOUT, this));
            } else {
                stop(VPN_STOP_REASON, CAUSE_MITM_BIND_FAILED, this);
            }
        } catch (IOException e) {
            e.printStackTrace();
            stop(VPN_STOP_REASON, CAUSE_MITM_BIND_FAILED, this);
        }
    }

    private void startNative(ParcelFileDescriptor vpn) {
        // Prepare rules
        int prio = Log.ERROR; // Log.WARN;
        int rcode = 3;

        SharedPreferences prefs = getSharedPreferences("pref", Context.MODE_PRIVATE);
        boolean socks5_enable = prefs.getBoolean("socks5_enable", false);
        boolean tls_enabled = prefs.getBoolean(PREF_USE_TLS_DECRYPTION, false);
        // a new session, or the same one in the mode of the current setting
        long sessionId = snifferLog.startSession(tls_enabled ? KcaSnifferLog.MODE_MITM : KcaSnifferLog.MODE_VPN);
        boolean newSession = sessionId != snifferSessionId;
        snifferSessionId = sessionId;
        // the sniffer is on again: a new stop is told even soon after the last one
        if (newSession) {
            SnifferNotifier.cancel(this);
            snifferLog.setLastNotifyTime(0);
            deathTold = false;
        }
        // game server addresses for the addon, in case the game's DNS queries skip the tunnel;
        // in the background, and on a reload only when the last one is old
        if (tls_enabled) KcaHostPrefetch.start(this, newSession);
        if (tls_enabled) startMitmReceiver();

        int port = 0;
        String addr, username, password;

        if (tls_enabled) {
            addr = "127.0.0.1";
            username = mitmUsername;
            password = mitmPassword;
            port = MitmReceiver.TLS_DECRYPTION_PROXY_PORT;
        } else {
            addr = prefs.getString("socks5_address", "");
            username = prefs.getString("socks5_name", "");
            password = prefs.getString("socks5_pass", "");
            String portNum = prefs.getString("socks5_port", "0");
            if (!portNum.equals(""))
                port = Integer.parseInt(portNum);
        }

        if ((socks5_enable || tls_enabled) && !(addr.equals("") || port == 0)) {
            // the credentials stay out of logcat
            Log.i(TAG, String.format("Proxy enabled, with address %s and port %d, auth %s", addr, port,
                    username.isEmpty() && password.isEmpty() ? "off" : "on"));
            // Resolve proxy address
            try {
                addr = InetAddress.getByName(addr).getHostAddress();
                Log.i(TAG, "Proxy resolved: " + addr);
            } catch (UnknownHostException e) {
                Log.w(TAG, "Unknown proxy hostname: " + addr);
            }
            jni_socks5(addr, port, username, password);
        } else {
            Log.i(TAG, "Proxy    disabled");
            jni_socks5("", 0, "", "");
        }

        if (tunnelThread == null) {
            Log.i(TAG, "Starting tunnel thread context=" + jni_context);
            jni_start(jni_context, prio);

            tunnelThread = new Thread(() -> {
                Log.i(TAG, "Running tunnel context=" + jni_context);
                jni_run(jni_context, vpn.getFd(), true, rcode, tls_enabled);
                Log.i(TAG, "Tunnel exited");
                tunnelThread = null;
            });
            //tunnelThread.setPriority(Thread.MAX_PRIORITY);
            tunnelThread.start();
            // the tunnel runs again in the same session: the stop notification is out of date
            if (snifferLog.setTunnelAlive()) {
                SnifferNotifier.cancel(this);
                deathTold = false;
            }

            Log.i(TAG, "Started tunnel thread");
        }
    }

    private void stopVPN(ParcelFileDescriptor pfd) {
        Log.i(TAG, "Stopping");
        try {
            pfd.close();
        } catch (IOException ex) {
            Log.e(TAG, ex.toString() + "\n" + Log.getStackTraceString(ex));
        }
    }

    private void stopNative(ParcelFileDescriptor vpn) {
        Log.i(TAG, "Stop native");

        if (tunnelThread != null) {
            Log.i(TAG, "Stopping tunnel thread");

            jni_stop(jni_context);

            Thread thread = tunnelThread;
            while (thread != null && thread.isAlive()) {
                try {
                    Log.i(TAG, "Joining tunnel thread context=" + jni_context);
                    thread.join();
                } catch (InterruptedException ignored) {
                    Log.i(TAG, "Joined tunnel interrupted");
                }
                thread = tunnelThread;
            }
            tunnelThread = null;

            jni_clear(jni_context);

            Log.i(TAG, "Stopped tunnel thread");
        }

        if(mMitmReceiver != null) {
            try {
                mMitmReceiver.stop();
            } catch (IOException e) {
                e.printStackTrace();
            }
            mMitmReceiver = null;
        }
    }

    private void unprepare() {

    }

    // Called from native code
    private void nativeExit(String reason) {
        Log.w(TAG, "Native exit reason=" + reason);
        if (reason != null) {
            Log.e(TAG, reason);
            snifferLog.setTunnelDead(CAUSE_NATIVE_EXIT);
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
            prefs.edit().putBoolean("enabled", false).apply();

            // a revoke closes the tunnel before onRevoke comes: wait for it before this is told
            // as a failure. Asking the system whether the VPN is still ours would take it back
            // from the app that got it
            long session = snifferSessionId;
            new Handler(Looper.getMainLooper()).postDelayed(() -> onNativeExit(reason, session), REVOKE_WAIT_MS);
        }
    }

    private void onNativeExit(String reason, long session) {
        SnifferSnapshot s = snifferLog.snapshot();
        boolean open = snifferLog.isSessionOpen(session);
        // after a revoke or a stop the loop exits as a result: not a failure of its own
        boolean failure = open ? !snifferLog.hasPendingStopCause() : CAUSE_NATIVE_EXIT.equals(s.lastStopCause);
        snifferLog.eventWithText(failure ? KcaSnifferLog.Level.ERROR : KcaSnifferLog.Level.WARN,
                "vpn_native_exit", "nums=" + SnifferText.numbersOnly(reason), reason);
        // not when a reload has the tunnel running again
        if (open && s.tunnelDead) onTunnelDead();
    }

    // the tunnel died in the background while the session stays open: told like a stop,
    // except after a revoke or a stop on purpose, whose session end tells or skips it;
    // without an open session (a start that failed) an older stop is not told again
    private void onTunnelDead() {
        if (snifferLog.isSessionOpen() && !snifferLog.hasPendingStopCause()) {
            deathTold = true;
            SnifferNotifier.onUnexpectedStop(this);
        }
    }

    // Called from native code
    private void nativeError(int error, String message) {
        Log.w(TAG, "Native error " + error + ": " + message);
    }

    // Called from native code
    @TargetApi(Build.VERSION_CODES.Q)
    private int getUidQ(int version, int protocol, String saddr, int sport, String daddr, int dport) {
        if (protocol != 6 /* TCP */ && protocol != 17 /* UDP */)
            return Process.INVALID_UID;

        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm == null)
            return Process.INVALID_UID;

        InetSocketAddress local = new InetSocketAddress(saddr, sport);
        InetSocketAddress remote = new InetSocketAddress(daddr, dport);

        Log.i(TAG, "Get uid local=" + local + " remote=" + remote);
        int uid = cm.getConnectionOwnerUid(protocol, local, remote);
        Log.i(TAG, "Get uid=" + uid);
        return uid;
    }

    private boolean isSupported(int protocol) {
        return (protocol == 1 /* ICMPv4 */ ||
                protocol == 59 /* ICMPv6 */ ||
                protocol == 6 /* TCP */ ||
                protocol == 17 /* UDP */);
    }

    private BroadcastReceiver interactiveStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            Log.i(TAG, "Received " + intent);
            Util.logExtras(intent);

            // Check if rules needs to be reloaded

            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(KcaVpnService.this);
            int delay = Integer.parseInt(prefs.getString("screen_delay", "0"));
            boolean interactive = Intent.ACTION_SCREEN_ON.equals(intent.getAction());

            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            PendingIntent pi = PendingIntent.getBroadcast(context, 0, new Intent(ACTION_SCREEN_OFF_DELAYED),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.cancel(pi);

            if (interactive || delay == 0) {
                last_interactive = interactive;
                reload("interactive state changed", KcaVpnService.this);
            } else {
                if (ACTION_SCREEN_OFF_DELAYED.equals(intent.getAction())) {
                    last_interactive = interactive;
                    reload("interactive state changed", KcaVpnService.this);
                } else {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M)
                        am.set(AlarmManager.RTC_WAKEUP, new Date().getTime() + delay * 60 * 1000L, pi);
                    else
                        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, new Date().getTime() + delay * 60 * 1000L, pi);
                }
            }
        }
    };

    private final BroadcastReceiver idleStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            Log.i(TAG, "Received " + intent);
            Util.logExtras(intent);

            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            Log.i(TAG, "device idle=" + pm.isDeviceIdleMode());

            // Reload rules when coming from idle mode
            if (!pm.isDeviceIdleMode())
                reload("idle state changed", KcaVpnService.this);
        }
    };

    private final BroadcastReceiver connectivityChangedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Filter VPN connectivity changes
            int networkType = intent.getIntExtra(ConnectivityManager.EXTRA_NETWORK_TYPE, ConnectivityManager.TYPE_DUMMY);
            if (networkType == ConnectivityManager.TYPE_VPN)
                return;

            // Reload rules
            Log.i(TAG, "Received " + intent);
            Util.logExtras(intent);
            reload("connectivity changed", KcaVpnService.this);
        }
    };

    public static void start(String reason, Context context) {
        Intent intent = new Intent(context, KcaVpnService.class);
        intent.putExtra(EXTRA_COMMAND, Command.start);
        intent.putExtra(EXTRA_REASON, reason);
        context.startService(intent);
    }

    public static void stop(String reason, Context context) {
        stop(reason, null, context);
    }

    /** Stops the sniffer; the cause goes to the diagnostics log (user_toggle, mitm_eof, ...). */
    public static void stop(String reason, String cause, Context context) {
        Intent intent = new Intent(context, KcaVpnService.class);
        intent.putExtra(EXTRA_COMMAND, Command.stop);
        intent.putExtra(EXTRA_REASON, reason);
        if (cause != null) intent.putExtra(EXTRA_STOP_CAUSE, cause);
        if (context instanceof KcaVpnService) {
            // called from inside the running service (e.g. MitmReceiver): startService() throws
            // while the app is in background, so handle the command as onStartCommand would
            KcaVpnService service = (KcaVpnService) context;
            if (cause != null) KcaSnifferLog.get().noteStopCause(cause);
            if (VPN_STOP_REASON.equals(reason)) service.stopSelf(service.lastStartId);
            service.commandHandler.queue(intent);
        } else {
            context.startService(intent);
            // noted once the command is on its way: a refused stop leaves no cause behind
            if (cause != null) KcaSnifferLog.get().noteStopCause(cause);
        }
    }

    public static void reload(String reason, Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        if (prefs.getBoolean("enabled", false)) {
            Intent intent = new Intent(context, KcaVpnService.class);
            intent.putExtra(EXTRA_COMMAND, Command.reload);
            intent.putExtra(EXTRA_REASON, reason);
            context.startService(intent);
        }
    }

    static {
        System.loadLibrary("netguard");
    }
}
