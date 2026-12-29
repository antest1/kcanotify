package com.antest1.kcanotify.sniffer;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.function.LongSupplier;

/**
 * One place for the sniffer's state changes and errors.
 * <p>
 * Events go to logcat, a ring buffer in memory, two log files on the device (all events, and the
 * important ones kept longer), and Crashlytics (breadcrumbs, and ERROR events as non-fatal reports
 * once per code and session). The files never leave the device unless the user sends them.
 * <p>
 * Callers run on the tunnel, command, MITM, binder and main threads, and the VPN service joins
 * the tunnel thread while it holds its lock: nothing here waits for the service, the main thread
 * or the file writer.
 */
public final class KcaSnifferLog {
    public enum Level { INFO, WARN, ERROR }

    public static final String MODE_OFF = "off";
    public static final String MODE_VPN = "vpn";
    public static final String MODE_MITM = "mitm";
    public static final String MODE_PASSIVE = "passive";

    // stop causes the user asked for; any other cause is an unexpected stop
    public static final String CAUSE_USER_TOGGLE = "user_toggle";
    public static final String CAUSE_AUTOMATION = "automation";
    public static final String CAUSE_PASSIVE_MODE = "sniffer_mode_passive";
    public static final String CAUSE_VPN_REVOKED = "vpn_revoked";
    public static final String CAUSE_UNKNOWN = "unknown";
    public static final String CAUSE_SESSION_LOST = "session_lost";
    private static final Set<String> EXPECTED_CAUSES = new HashSet<>(Arrays.asList(
            CAUSE_USER_TOGGLE, CAUSE_AUTOMATION, CAUSE_PASSIVE_MODE));

    static final int RING_SIZE = 200;
    static final long FULL_LOG_MAX = 64 * 1024;
    static final long IMPORTANT_LOG_MAX = 32 * 1024;
    static final long FOLD_FLUSH_MS = 10 * 60 * 1000L;
    static final long WATCH_PERIOD_MS = 30 * 1000L;
    /** An API request with nothing delivered to the service for this long is a problem. */
    public static final long NO_DATA_MS = 2 * 60 * 1000L;
    static final long CHECKPOINT_MS = 60 * 60 * 1000L;
    // game connections without a request that make a problem; a preconnect opens one or two
    static final int CONN_WITHOUT_REQUEST = 3;
    // game connections this far apart are not of one visit of the game
    static final long CONN_QUIET_MS = 10 * 60 * 1000L;

    static final String FULL_LOG = "sniffer_log";
    static final String IMPORTANT_LOG = "sniffer_important";
    static final String STATE_FILE = "sniffer_state.json";

    // always kept in the important log, apart from WARN and ERROR
    private static final Set<String> IMPORTANT_CODES = new HashSet<>(Arrays.asList(
            "vpn_started", "vpn_stopped", "session_lost", "session_end", "checkpoint",
            "kc_server_seen", "first_api", "kc_hosts_prefetched"));
    // repeated WARN events written once, then as "×N"
    private static final Set<String> FOLDED_CODES = new HashSet<>(Arrays.asList(
            "mitm_tls_error", "mitm_http_error", "mitm_tcp_error", "mitm_addon_log",
            // every reload tries again while the network is down
            "kc_hosts_prefetch_failed"));

    /** Counted without a log line each time; reset when a session starts. */
    public enum Counter {
        RELOADS("reloads"),
        MITM_RESTARTS("mitm_restarts"),
        MITM_TLS_ERRORS("mitm_tls_err"),
        MITM_HTTP_ERRORS("mitm_http_err"),
        MITM_TCP_ERRORS("mitm_tcp_err"),
        MITM_TRUNCATED("mitm_trunc"),
        DNS_REGISTERED("dns_registered"),
        HOST_HEADER_DETECTED("host_header_detected"),
        REQ_TOTAL("req_total"),
        REQ_API("req_api"),
        /** Requests dropped after waiting too long for their response. */
        REQ_EXPIRED("req_expired"),
        RES_TOTAL("res_total"),
        RES_EMPTY("res_empty"),
        RES_UNMATCHED("res_unmatched"),
        RES_NOT_TEXT("res_not_text"),
        GZIP_FAILED("gzip_failed"),
        PARSE_EXCEPTION("parse_exception"),
        SENT_TO_HANDLER("sent_to_handler"),
        DISPATCHED("dispatched"),
        DROPPED_NO_HANDLER("dropped_no_handler"),
        DROPPED_SVC_GONE("dropped_svc_gone"),
        DROPPED_SVC_OFF("dropped_svc_off"),
        PASSIVE_RECEIVED("passive_received"),
        PASSIVE_CURSOR_NULL("passive_cursor_null"),
        CONN_TOTAL("conn_total"),
        CONN_MATCHED("conn_matched"),
        PREFETCH_REGISTERED("prefetch_registered"),
        PREFETCH_FAILED_HOSTS("prefetch_failed_hosts");

        public final String key;

        Counter(String key) {
            this.key = key;
        }
    }

    /** How far the HTTPS capture addon got since the tunnel was set up. */
    public enum MitmStage {
        NONE("none"), BIND("bind"), CONNECTED("connected"), CA_OK("ca_ok"),
        PROXY_REQUESTED("proxy_requested"), RUNNING("running");

        public final String key;

        MitmStage(String key) {
            this.key = key;
        }
    }

    public static final String CA_INSTALLED = "installed";
    public static final String CA_MISSING = "missing";
    public static final String CA_SKIPPED = "skipped";

    public interface Sink {
        void logcat(Level level, String message);
    }

    public interface Reporter {
        void log(String message);

        void recordException(Throwable t);

        void setKey(String key, String value);
    }

    /** Runs a task at a fixed period; the returned action cancels it. */
    public interface Ticker {
        Runnable every(long periodMs, Runnable task);
    }

    public static final class Deps {
        public Executor io;
        public Sink sink;
        public Reporter reporter;
        public LongSupplier clock;
        public Ticker ticker;
    }

    public static final class Entry {
        public final long time;
        public final Level level;
        public final String code;
        public final String detail;
        public final long session;

        Entry(long time, Level level, String code, String detail, long session) {
            this.time = time;
            this.level = level;
            this.code = code;
            this.detail = detail;
            this.session = session;
        }
    }

    /** Reported as a non-fatal; its only frame is the event code, so each code is its own issue. */
    public static final class SnifferException extends Exception {
        public SnifferException(String code) {
            super(code);
            setStackTrace(new StackTraceElement[]{new StackTraceElement("Sniffer", code, "sniffer", 0)});
        }
    }

    private static volatile KcaSnifferLog instance;
    private static volatile java.util.concurrent.ScheduledExecutorService watchExecutor;

    /** One thread for the sniffer's timed checks; the tasks only read state and post commands. */
    public static java.util.concurrent.ScheduledExecutorService watchExecutor() {
        java.util.concurrent.ScheduledExecutorService e = watchExecutor;
        if (e == null) {
            synchronized (KcaSnifferLog.class) {
                if (watchExecutor == null) {
                    watchExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
                        Thread t = new Thread(r, "sniffer-watch");
                        t.setDaemon(true);
                        return t;
                    });
                }
                e = watchExecutor;
            }
        }
        return e;
    }

    public static KcaSnifferLog get() {
        KcaSnifferLog log = instance;
        if (log == null) {
            synchronized (KcaSnifferLog.class) {
                if (instance == null) instance = new KcaSnifferLog(AndroidDeps.create());
                log = instance;
            }
        }
        return log;
    }

    private final Executor io;
    private final Sink sink;
    private final Reporter reporter;
    private final LongSupplier clock;
    private final Ticker ticker;
    private final Gson gson = new Gson();
    private final Object lock = new Object();

    private final ArrayDeque<Entry> ring = new ArrayDeque<>();
    private final Map<String, Fold> folds = new LinkedHashMap<>();
    private final Set<String> reportedCodes = new HashSet<>();
    private final Map<String, String> labels = new ConcurrentHashMap<>();
    private final AtomicLongArray counters = new AtomicLongArray(Counter.values().length);
    private volatile File dir;

    // session state, guarded by lock
    private long sessionId = 0;
    // also read without the lock on the packet path
    private volatile boolean sessionOpen = false;
    private long sessionStart = 0;
    private String mode = MODE_OFF;
    private boolean tunnelDead = false;
    private String tunnelDeadCause = null;
    private String pendingStopCause = null;
    private String lastStopCause = null;
    private long lastStopTime = 0;
    private long lastStopDuration = 0;
    private boolean lastStopUnexpected = false;
    // how far the addon got when the last session ended
    private String lastStopMitmStage = null;
    private boolean acknowledged = true;
    private long lastNotifyTime = 0;

    // HTTPS capture addon, guarded by lock
    private MitmStage mitmStage = MitmStage.NONE;
    private long mitmStartTime = 0;
    private long mitmRunningTime = 0;
    private String caState = null;
    private String mitmAddonVersion = null;
    private boolean mitmConnectedLogged = false;
    private boolean mitmRunningLogged = false;

    // data path, written per packet without the lock; the first-time events take the lock
    private volatile long lastDispatched = 0;
    private volatile long undeliveredSince = 0;
    private volatile long lastGameTraffic = 0;
    private volatile long kcServerSeenTime = 0;
    private volatile long firstApiTime = 0;
    private volatile long problemSince = 0;
    private volatile long lastPassiveTime = 0;
    private volatile long connPendingSince = 0;
    private long connPendingLast = 0;
    private int connPendingCount = 0;
    private int prefetchHostsOk = -1;
    private int prefetchHostsTotal = 0;
    private int problemEpisodes = 0;
    private long lastCheckpointTime = 0;
    private long[] checkpointBase = new long[Counter.values().length];
    private Runnable watchCancel = null;

    public KcaSnifferLog(Deps deps) {
        io = deps.io != null ? deps.io : Executors.newSingleThreadExecutor();
        sink = deps.sink;
        reporter = deps.reporter;
        clock = deps.clock != null ? deps.clock : System::currentTimeMillis;
        ticker = deps.ticker;
    }

    private static final class Fold {
        final Level level;
        long start;
        int count;

        Fold(Level level, long start) {
            this.level = level;
            this.start = start;
        }
    }

    // ---- setup ----

    /**
     * Sets the folder of the log files and restores the state of the last run. A session that was
     * open without a stop was cut off (process killed, reboot): it is written as session_lost.
     */
    public static void init(android.content.Context context) {
        android.content.Context app = context.getApplicationContext();
        get().init(app.getNoBackupFilesDir(), () -> AndroidDeps.lastExitReason(app));
    }

    public void init(File folder, java.util.function.Supplier<String> exitReason) {
        synchronized (lock) {
            if (dir != null) return;
            dir = folder;
            JsonObject state = readState();
            if (state == null) return;
            lastStopCause = getString(state, "last_stop_cause");
            lastStopTime = getLong(state, "last_stop_time");
            lastStopDuration = getLong(state, "last_stop_duration");
            lastStopUnexpected = getBoolean(state, "last_stop_unexpected");
            lastStopMitmStage = getString(state, "last_stop_mitm_stage");
            acknowledged = !state.has("acknowledged") || state.get("acknowledged").getAsBoolean();
            lastNotifyTime = getLong(state, "last_notify_time");
            if (getBoolean(state, "session_open") && !sessionOpen) {
                long start = getLong(state, "session_start");
                lastStopCause = CAUSE_SESSION_LOST;
                lastStopTime = clock.getAsLong();
                lastStopDuration = 0;
                // a reboot or a killed process: shown in grey, not as an unexpected stop
                lastStopUnexpected = false;
                lastStopMitmStage = null;
                acknowledged = true;
                String reason = exitReason != null ? exitReason.get() : null;
                String detail = "since=" + formatTime(start)
                        + (reason != null && !reason.isEmpty() ? " exit=" + reason : "");
                addEntry(Level.WARN, CAUSE_SESSION_LOST, detail, null);
                writeState();
            }
        }
    }

    public boolean isInitialized() {
        return dir != null;
    }

    // ---- events ----

    public void event(Level level, String code, String detail) {
        synchronized (lock) {
            addEntry(level, code, detail == null ? "" : detail, null);
        }
    }

    /**
     * An event with free-form text from outside (addon, native code). The text goes through the
     * filter into the on-device log; Crashlytics gets only the code and the detail.
     */
    public void eventWithText(Level level, String code, String detail, String text) {
        synchronized (lock) {
            addEntry(level, code, detail == null ? "" : detail, sanitize(text));
        }
    }

    public void count(Counter c) {
        counters.incrementAndGet(c.ordinal());
    }

    public void add(Counter c, long n) {
        counters.addAndGet(c.ordinal(), n);
    }

    public long counter(Counter c) {
        return counters.get(c.ordinal());
    }

    public String sanitize(String text) {
        return SnifferText.sanitize(text, labels);
    }

    /** Game server addresses are written as their host labels (w05o) in the log. */
    public void putLabel(String ip, String host) {
        String label = SnifferText.hostLabel(host);
        if (ip != null && label != null) labels.put(ip, label);
    }

    private void addEntry(Level level, String code, String detail, String text) {
        long now = clock.getAsLong();
        String fullDetail = text == null || text.isEmpty() ? detail
                : (detail.isEmpty() ? text : detail + " " + text);

        if (level == Level.WARN && FOLDED_CODES.contains(code)) {
            Fold fold = folds.get(code);
            if (fold != null && now - fold.start < FOLD_FLUSH_MS) {
                fold.count++;
                return;
            }
            // other folded codes keep folding: TLS and HTTP errors often come mixed
            if (fold != null) flushFold(code, fold, now);
            folds.put(code, new Fold(level, now));
        } else {
            flushFolds(now, true);
        }
        write(new Entry(now, level, code, fullDetail, sessionId), detail);
    }

    /** Writes "code ×N" for the folded repeats; forced when an event that is not folded comes. */
    private void flushFolds(long now, boolean force) {
        if (folds.isEmpty()) return;
        List<String> done = new ArrayList<>();
        for (Map.Entry<String, Fold> e : folds.entrySet()) {
            Fold fold = e.getValue();
            if (!force && now - fold.start < FOLD_FLUSH_MS) continue;
            done.add(e.getKey());
        }
        for (String code : done) flushFold(code, folds.get(code), now);
    }

    private void flushFold(String code, Fold fold, long now) {
        folds.remove(code);
        if (fold.count > 0) {
            write(new Entry(now, fold.level, code, "×" + fold.count, sessionId), "repeat=" + fold.count);
        }
    }

    /** Called from the periodic check, so a long run of repeats is still written every 10 minutes. */
    public void tick() {
        synchronized (lock) {
            flushFolds(clock.getAsLong(), false);
        }
    }

    private void write(Entry entry, String crashDetail) {
        ring.addLast(entry);
        while (ring.size() > RING_SIZE) ring.removeFirst();

        String line = formatLine(entry);
        if (sink != null) sink.logcat(entry.level, line);

        boolean important = entry.level != Level.INFO || IMPORTANT_CODES.contains(entry.code);
        File folder = dir;
        if (folder != null) {
            io.execute(() -> {
                appendLine(folder, FULL_LOG, FULL_LOG_MAX, line);
                if (important) appendLine(folder, IMPORTANT_LOG, IMPORTANT_LOG_MAX, line);
            });
        }

        if (reporter != null) {
            try {
                reporter.log("sniffer " + entry.code + (crashDetail.isEmpty() ? "" : " " + crashDetail));
                if (entry.level == Level.ERROR && reportedCodes.add(entry.code)) {
                    reporter.recordException(new SnifferException(entry.code));
                }
            } catch (RuntimeException ignored) {
                // Crashlytics is not set up (e.g. tests)
            }
        }
    }

    // ---- session ----

    /** The tunnel was set up anew: a session runs until the sniffer stops. Returns its id. */
    public long startSession(String newMode) {
        synchronized (lock) {
            if (sessionOpen) {
                setModeLocked(newMode);
                return sessionId;
            }
            sessionId++;
            sessionOpen = true;
            sessionStart = clock.getAsLong();
            mode = newMode;
            tunnelDead = false;
            tunnelDeadCause = null;
            pendingStopCause = null;
            reportedCodes.clear();
            for (int i = 0; i < counters.length(); i++) counters.set(i, 0);
            mitmConnectedLogged = false;
            mitmRunningLogged = false;
            mitmStage = MitmStage.NONE;
            lastDispatched = 0;
            undeliveredSince = 0;
            lastGameTraffic = 0;
            kcServerSeenTime = 0;
            firstApiTime = 0;
            problemSince = 0;
            problemEpisodes = 0;
            connPendingSince = 0;
            connPendingCount = 0;
            lastCheckpointTime = sessionStart;
            checkpointBase = new long[counters.length()];
            if (ticker != null) watchCancel = ticker.every(WATCH_PERIOD_MS, this::checkWatch);
            acknowledged = true;
            addEntry(Level.INFO, "vpn_started", "mode=" + newMode, null);
            setKey("sniffer_mode", newMode);
            setKey("sniffer_state", "running");
            writeState();
            return sessionId;
        }
    }

    /** The mode follows the HTTPS capture setting, which is read on every native start. */
    public void setMode(String newMode) {
        synchronized (lock) {
            setModeLocked(newMode);
        }
    }

    private void setModeLocked(String newMode) {
        if (newMode.equals(mode)) return;
        mode = newMode;
        // the connection watch is for MITM mode only
        connPendingSince = 0;
        connPendingCount = 0;
        setKey("sniffer_mode", newMode);
        if (sessionOpen) writeState();
    }

    /** The tunnel stopped while the sniffer is still on. The next native start clears it. */
    public void setTunnelDead(String cause) {
        synchronized (lock) {
            if (!sessionOpen) return;
            tunnelDead = true;
            if (tunnelDeadCause == null) tunnelDeadCause = cause;
            setKey("sniffer_state", "dead");
        }
    }

    /** true when a dead tunnel of the open session runs again. */
    public boolean setTunnelAlive() {
        synchronized (lock) {
            if (!sessionOpen || !tunnelDead) return false;
            tunnelDead = false;
            tunnelDeadCause = null;
            setKey("sniffer_state", "running");
            return true;
        }
    }

    /**
     * Keeps the cause of a stop that is about to happen; the first one noted wins. A stop asked
     * after the tunnel died only clears it up, so the death stays the cause, except for the
     * revoke that closed the tunnel and is known a moment later.
     */
    public void noteStopCause(String cause) {
        synchronized (lock) {
            if (!sessionOpen || pendingStopCause != null) return;
            if (tunnelDead && !CAUSE_VPN_REVOKED.equals(cause)) return;
            pendingStopCause = cause;
        }
    }

    /**
     * Ends the session of the given id only: a service that is going away must not end the
     * session the next service has already started.
     */
    public boolean endSession(long id) {
        synchronized (lock) {
            if (!sessionOpen || id != sessionId) return false;
            return endSession();
        }
    }

    /** Ends the session; calling it again does nothing. True when it ended unexpectedly. */
    public boolean endSession() {
        synchronized (lock) {
            if (!sessionOpen) return false;
            long now = clock.getAsLong();
            String cause = pendingStopCause != null ? pendingStopCause
                    : tunnelDeadCause != null ? tunnelDeadCause : CAUSE_UNKNOWN;
            boolean unexpected = !EXPECTED_CAUSES.contains(cause);
            long duration = now - sessionStart;
            addEntry(unexpected ? Level.WARN : Level.INFO, "vpn_stopped", "cause=" + cause, null);
            addEntry(Level.INFO, "session_end", sessionSummaryLocked(cause, duration), null);
            sessionOpen = false;
            lastStopCause = cause;
            lastStopTime = now;
            lastStopDuration = duration;
            lastStopUnexpected = unexpected;
            lastStopMitmStage = MODE_MITM.equals(mode) ? mitmStage.key : null;
            acknowledged = !unexpected;
            tunnelDead = false;
            tunnelDeadCause = null;
            pendingStopCause = null;
            mode = MODE_OFF;
            mitmStage = MitmStage.NONE;
            problemSince = 0;
            undeliveredSince = 0;
            connPendingSince = 0;
            if (watchCancel != null) {
                watchCancel.run();
                watchCancel = null;
            }
            setKey("sniffer_state", "stopped");
            setKey("sniffer_mode", MODE_OFF);
            writeState();
            return unexpected;
        }
    }

    String sessionSummaryLocked(String cause, long duration) {
        return "cause=" + cause + " duration=" + formatDuration(duration)
                + " server_seen=" + sinceStart(kcServerSeenTime)
                + " first_api=" + sinceStart(firstApiTime)
                + " last_disp=" + (lastDispatched == 0 ? "-" : formatClock(lastDispatched))
                + " problem_episodes=" + problemEpisodes
                + " counters=" + countersText();
    }

    private String sinceStart(long time) {
        return time == 0 ? "-" : ((time - sessionStart) / 1000) + "s";
    }

    /** The counters that are not zero, like "reloads:3,req_api:120". */
    public String countersText() {
        StringBuilder sb = new StringBuilder();
        for (Counter c : Counter.values()) {
            long v = counters.get(c.ordinal());
            if (v == 0) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(c.key).append(':').append(v);
        }
        return sb.length() == 0 ? "-" : sb.toString();
    }

    /** A stop cause is already noted, e.g. the VPN was revoked and the native loop exits next. */
    public boolean hasPendingStopCause() {
        synchronized (lock) {
            return pendingStopCause != null;
        }
    }

    /** The user opened the status screen: an unexpected stop is no longer shown in red. */
    public void acknowledge() {
        synchronized (lock) {
            if (acknowledged) return;
            acknowledged = true;
            writeState();
        }
    }

    public void setLastNotifyTime(long time) {
        synchronized (lock) {
            lastNotifyTime = time;
            writeState();
        }
    }

    public boolean isSessionOpen() {
        synchronized (lock) {
            return sessionOpen;
        }
    }

    /** The session of the given id is still open. */
    public boolean isSessionOpen(long id) {
        synchronized (lock) {
            return sessionOpen && id == sessionId;
        }
    }

    // ---- HTTPS capture addon ----

    /** The tunnel starts in MITM mode and binds the addon: the stages count from here again. */
    public void mitmStarting(String addonVersion) {
        synchronized (lock) {
            mitmStage = MitmStage.NONE;
            mitmStartTime = clock.getAsLong();
            mitmAddonVersion = addonVersion;
            setKey("sniffer_mitm_addon", addonVersion == null || addonVersion.isEmpty() ? "none" : addonVersion);
            setKey("sniffer_mitm_stage", mitmStage.key);
        }
    }

    public void setMitmStage(MitmStage stage) {
        synchronized (lock) {
            if (stage.ordinal() <= mitmStage.ordinal()) return;
            mitmStage = stage;
            setKey("sniffer_mitm_stage", stage.key);
        }
    }

    /** Connected to the addon; it reconnects on every reload, so only the first is written. */
    public void mitmConnected() {
        synchronized (lock) {
            if (mitmStage.ordinal() < MitmStage.CONNECTED.ordinal()) {
                mitmStage = MitmStage.CONNECTED;
                setKey("sniffer_mitm_stage", mitmStage.key);
            }
            if (!mitmConnectedLogged) {
                mitmConnectedLogged = true;
                addEntry(Level.INFO, "mitm_connected", "", null);
            } else {
                count(Counter.MITM_RESTARTS);
            }
        }
    }

    public void mitmRunning() {
        synchronized (lock) {
            long now = clock.getAsLong();
            mitmStage = MitmStage.RUNNING;
            mitmRunningTime = now;
            setKey("sniffer_mitm_stage", mitmStage.key);
            if (!mitmRunningLogged) {
                mitmRunningLogged = true;
                addEntry(Level.INFO, "mitm_running", "after=" + (now - mitmStartTime) + "ms", null);
            }
        }
    }

    /** The certificate check when the proxy starts: installed, missing or skipped. */
    public void setCaState(String state) {
        synchronized (lock) {
            caState = state;
        }
    }

    // ---- data path ----

    /** Game traffic was seen: a connection to a game server, or a request or response of one. */
    public void gameTraffic(String via) {
        long now = clock.getAsLong();
        lastGameTraffic = now;
        if (kcServerSeenTime != 0 || !sessionOpen) return;
        synchronized (lock) {
            if (!sessionOpen || kcServerSeenTime != 0) return;
            kcServerSeenTime = now;
            addEntry(Level.INFO, "kc_server_seen", "via=" + via + " after=" + ((now - sessionStart) / 1000) + "s", null);
        }
    }

    /**
     * A connection opened through the tunnel. In MITM mode, game connections that bring no request
     * for a while mean the addon does not pass them on.
     */
    public void connection(boolean matched) {
        count(Counter.CONN_TOTAL);
        if (!matched) return;
        count(Counter.CONN_MATCHED);
        gameTraffic("connect");
        if (!sessionOpen) return;
        synchronized (lock) {
            if (!MODE_MITM.equals(mode)) return;
            long now = clock.getAsLong();
            if (connPendingSince == 0) {
                connPendingSince = now;
                connPendingCount = 0;
            }
            connPendingLast = now;
            connPendingCount++;
        }
    }

    /** A request of a game server reached the app. */
    public void request() {
        count(Counter.REQ_TOTAL);
        connPendingSince = 0;
        gameTraffic("request");
    }

    /** The end of a round of the address prefetch (see {@link KcaHostPrefetch}). */
    public void prefetchDone(int hostsOk, int hostsTotal, int ips, long millis) {
        add(Counter.PREFETCH_REGISTERED, ips);
        add(Counter.PREFETCH_FAILED_HOSTS, hostsTotal - hostsOk);
        synchronized (lock) {
            prefetchHostsOk = hostsOk;
            prefetchHostsTotal = hostsTotal;
            if (hostsOk > 0) {
                addEntry(Level.INFO, "kc_hosts_prefetched",
                        "hosts=" + hostsOk + "/" + hostsTotal + " ips=" + ips + " ms=" + millis, null);
            } else {
                addEntry(Level.WARN, "kc_hosts_prefetch_failed", "hosts=0/" + hostsTotal + " ms=" + millis, null);
            }
        }
    }

    /** A game API request; it counts as undelivered until the service gets something. */
    public void apiRequest() {
        count(Counter.REQ_API);
        if (undeliveredSince == 0) undeliveredSince = clock.getAsLong();
    }

    /** The service took a packet of the sniffer in. */
    public void dispatched() {
        count(Counter.DISPATCHED);
        long now = clock.getAsLong();
        lastDispatched = now;
        undeliveredSince = 0;
        if (!sessionOpen || (firstApiTime != 0 && problemSince == 0)) return;
        synchronized (lock) {
            if (!sessionOpen) return;
            if (firstApiTime == 0) {
                firstApiTime = now;
                addEntry(Level.INFO, "first_api", "after=" + ((now - sessionStart) / 1000) + "s"
                        + " server_after=" + (kcServerSeenTime == 0 ? "-" : ((now - kcServerSeenTime) / 1000) + "s"), null);
            }
            if (problemSince != 0) {
                addEntry(Level.INFO, "data_resumed", "gap=" + formatDuration(now - problemSince), null);
                problemSince = 0;
            }
        }
    }

    public void passiveReceived() {
        count(Counter.PASSIVE_RECEIVED);
        lastPassiveTime = clock.getAsLong();
    }

    /**
     * Runs every 30 seconds in a session: writes folded repeats, finds a stop of the game data,
     * and writes an hourly summary while there is game traffic.
     */
    public void checkWatch() {
        synchronized (lock) {
            long now = clock.getAsLong();
            flushFolds(now, false);
            if (!sessionOpen) return;
            // the packet path writes these without the lock: each is read once
            long undelivered = undeliveredSince;
            long traffic = lastGameTraffic;
            long connPending = connPendingSince;
            if (undelivered != 0 && now - undelivered >= NO_DATA_MS) {
                if (traffic > undelivered) {
                    // only while the game still talks to its server
                    if (problemSince == 0) startProblemLocked(now, "api");
                } else {
                    // cut off by a network loss, a closed game or a suspended device: no response
                    // comes and it is no problem. Forgotten, so the next visit of the game starts anew
                    undeliveredSince = 0;
                }
            }
            if (connPending != 0 && now - connPending >= NO_DATA_MS) {
                if (connPendingCount >= CONN_WITHOUT_REQUEST) {
                    if (problemSince == 0) {
                        startProblemLocked(now, "conn");
                        connPendingSince = 0;
                    }
                } else if (now - connPendingLast >= CONN_QUIET_MS) {
                    // too few and none for long: the game went away, the next ones count anew
                    connPendingSince = 0;
                }
            }
            if (now - lastCheckpointTime >= CHECKPOINT_MS) {
                if (lastGameTraffic > lastCheckpointTime) {
                    addEntry(Level.INFO, "checkpoint", checkpointTextLocked(now), null);
                }
                lastCheckpointTime = now;
                for (int i = 0; i < counters.length(); i++) checkpointBase[i] = counters.get(i);
            }
        }
    }

    private void startProblemLocked(long now, String via) {
        problemSince = now;
        problemEpisodes++;
        addEntry(Level.WARN, "no_api_after_server", "via=" + via + " counters=" + countersText(), null);
    }

    private String checkpointTextLocked(long now) {
        long dropped = 0;
        for (Counter c : new Counter[]{Counter.DROPPED_NO_HANDLER, Counter.DROPPED_SVC_GONE, Counter.DROPPED_SVC_OFF}) {
            dropped += counters.get(c.ordinal()) - checkpointBase[c.ordinal()];
        }
        return formatDuration(now - lastCheckpointTime)
                + " req+" + delta(Counter.REQ_API)
                + " disp+" + delta(Counter.DISPATCHED)
                + " drop+" + dropped
                + " last_disp=" + (lastDispatched == 0 ? "-" : formatClock(lastDispatched))
                + " reloads+" + delta(Counter.RELOADS);
    }

    private long delta(Counter c) {
        return counters.get(c.ordinal()) - checkpointBase[c.ordinal()];
    }

    // ---- snapshot ----

    public SnifferSnapshot snapshot() {
        synchronized (lock) {
            SnifferSnapshot s = new SnifferSnapshot();
            s.now = clock.getAsLong();
            s.sessionOpen = sessionOpen;
            s.sessionId = sessionId;
            s.sessionStart = sessionStart;
            s.mode = mode;
            s.tunnelDead = tunnelDead;
            s.tunnelDeadCause = tunnelDeadCause;
            s.lastStopCause = lastStopCause;
            s.lastStopTime = lastStopTime;
            s.lastStopDuration = lastStopDuration;
            s.lastStopUnexpected = lastStopUnexpected;
            s.lastStopMitmStage = lastStopMitmStage;
            s.acknowledged = acknowledged;
            s.lastNotifyTime = lastNotifyTime;
            s.mitmStage = mitmStage;
            s.mitmStartTime = mitmStartTime;
            s.mitmRunningTime = mitmRunningTime;
            s.caState = caState;
            s.mitmAddonVersion = mitmAddonVersion;
            s.lastDispatched = lastDispatched;
            s.undeliveredSince = undeliveredSince;
            s.lastGameTraffic = lastGameTraffic;
            s.kcServerSeenTime = kcServerSeenTime;
            s.firstApiTime = firstApiTime;
            s.problemSince = problemSince;
            s.problemEpisodes = problemEpisodes;
            s.lastPassiveTime = lastPassiveTime;
            s.prefetchHostsOk = prefetchHostsOk;
            s.prefetchHostsTotal = prefetchHostsTotal;
            s.counters = new long[counters.length()];
            for (int i = 0; i < counters.length(); i++) s.counters[i] = counters.get(i);
            s.recent = new ArrayList<>(ring);
            Collections.reverse(s.recent);
            return s;
        }
    }

    // ---- files ----

    private static void appendLine(File folder, String name, long max, String line) {
        try {
            File file = new File(folder, name + ".txt");
            if (file.length() > max) {
                File old = new File(folder, name + ".1.txt");
                //noinspection ResultOfMethodCallIgnored
                old.delete();
                //noinspection ResultOfMethodCallIgnored
                file.renameTo(old);
            }
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException ignored) {
            // the log is only for diagnostics
        }
    }

    /**
     * Both logs merged by time, without the lines the important log repeats. Runs file reads:
     * call it off the main thread.
     */
    public List<String> readLogLines() {
        File folder = dir;
        if (folder == null) return new ArrayList<>();
        // after the pending writes
        Object done = new Object();
        final boolean[] finished = {false};
        io.execute(() -> {
            synchronized (done) {
                finished[0] = true;
                done.notifyAll();
            }
        });
        synchronized (done) {
            long until = System.currentTimeMillis() + 2000;
            while (!finished[0] && System.currentTimeMillis() < until) {
                try {
                    done.wait(200);
                } catch (InterruptedException e) {
                    break;
                }
            }
        }
        Set<String> lines = new LinkedHashSet<>();
        for (String name : new String[]{IMPORTANT_LOG + ".1", IMPORTANT_LOG, FULL_LOG + ".1", FULL_LOG}) {
            File file = new File(folder, name + ".txt");
            if (!file.exists()) continue;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(file), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) lines.add(line);
            } catch (IOException ignored) {
            }
        }
        List<String> sorted = new ArrayList<>(lines);
        // lines start with the time; the sort keeps the order of lines with the same time
        sorted.sort((a, b) -> a.substring(0, Math.min(23, a.length()))
                .compareTo(b.substring(0, Math.min(23, b.length()))));
        return sorted;
    }

    public void clearLogs() {
        synchronized (lock) {
            ring.clear();
            folds.clear();
        }
        File folder = dir;
        if (folder == null) return;
        io.execute(() -> {
            for (String name : new String[]{IMPORTANT_LOG + ".1", IMPORTANT_LOG, FULL_LOG + ".1", FULL_LOG}) {
                //noinspection ResultOfMethodCallIgnored
                new File(folder, name + ".txt").delete();
            }
        });
    }

    private JsonObject readState() {
        File file = new File(dir, STATE_FILE);
        if (!file.exists()) return null;
        try {
            return JsonParser.parseString(readText(file)).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private void writeState() {
        File folder = dir;
        if (folder == null) return;
        JsonObject state = new JsonObject();
        state.addProperty("session_open", sessionOpen);
        state.addProperty("session_start", sessionStart);
        state.addProperty("session_mode", mode);
        if (lastStopCause != null) state.addProperty("last_stop_cause", lastStopCause);
        state.addProperty("last_stop_time", lastStopTime);
        state.addProperty("last_stop_duration", lastStopDuration);
        state.addProperty("last_stop_unexpected", lastStopUnexpected);
        if (lastStopMitmStage != null) state.addProperty("last_stop_mitm_stage", lastStopMitmStage);
        state.addProperty("acknowledged", acknowledged);
        state.addProperty("last_notify_time", lastNotifyTime);
        String text = gson.toJson(state);
        io.execute(() -> {
            File tmp = new File(folder, STATE_FILE + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                return;
            }
            File file = new File(folder, STATE_FILE);
            // the rename replaces the file on Android; the delete is for systems where it cannot
            if (!tmp.renameTo(file)) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                //noinspection ResultOfMethodCallIgnored
                tmp.renameTo(file);
            }
        });
    }

    // java.nio.file is not there before API 26
    private static String readText(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String getString(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : null;
    }

    private static long getLong(JsonObject o, String key) {
        try {
            return o.has(key) ? o.get(key).getAsLong() : 0;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static boolean getBoolean(JsonObject o, String key) {
        try {
            return o.has(key) && o.get(key).getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ---- helpers ----

    private void setKey(String key, String value) {
        if (reporter == null) return;
        try {
            reporter.setKey(key, value);
        } catch (RuntimeException ignored) {
        }
    }

    void setCrashlyticsKey(String key, String value) {
        setKey(key, value);
    }

    static String formatLine(Entry e) {
        return formatTime(e.time) + " " + e.level.name().charAt(0) + " " + e.code
                + (e.detail.isEmpty() ? "" : " " + e.detail);
    }

    public static String formatTime(long time) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date(time));
    }

    public static String formatClock(long time) {
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(time));
    }

    public static String formatDuration(long millis) {
        long minutes = Math.max(0, millis) / 60000;
        if (minutes < 60) return minutes + "m";
        long hours = minutes / 60;
        return hours + "h" + (minutes % 60) + "m";
    }
}
