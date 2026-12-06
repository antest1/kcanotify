package com.antest1.kcanotify.sniffer;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * The one result the status screen, the main chip and the notification show: the first match
 * from the top of the list. The codes do not change between languages, so a screenshot in any
 * language tells the developer the same thing.
 */
public final class SnifferVerdict {
    public enum Tone { OK, NEUTRAL, PROBLEM }

    // the sniffer is off
    public static final String PASSIVE = "passive";
    public static final String REVOKED = "revoked";
    public static final String MITM_SETUP = "mitm_setup";
    public static final String MITM_STOPPED = "mitm_stopped";
    public static final String STOPPED_ERROR = "stopped_error";
    public static final String OFF = "off";
    // the sniffer is on
    public static final String SVC_OFF = "svc_off";
    public static final String NEEDS_RESTART = "needs_restart";
    public static final String NEEDS_HTTPS = "needs_https";
    public static final String PREFETCH_FAILED = "prefetch_failed";
    public static final String NO_SERVER = "no_server";
    public static final String NO_DATA = "no_data";
    public static final String OK = "ok";
    public static final String WAITING = "waiting";
    public static final String IDLE = "idle";

    /** Data delivered within this time is "ok". */
    public static final long OK_MS = 10 * 60 * 1000L;
    /** Game traffic within this time is "waiting" for data. */
    public static final long WAITING_MS = 2 * 60 * 1000L;
    /** Without HTTPS capture, a game other than the official app gets this long before needs_https. */
    public static final long NEEDS_HTTPS_MS = 2 * 60 * 1000L;

    private static final Set<String> MITM_SETUP_CAUSES = new HashSet<>(Arrays.asList(
            "mitm_ca_missing", "mitm_bind_failed"));
    private static final Set<String> MITM_STOPPED_CAUSES = new HashSet<>(Arrays.asList(
            "mitm_eof", "mitm_disconnected", MitmStartWatch.CAUSE_MITM_START_TIMEOUT));

    /** What the snapshot does not hold: settings and system state, read by the caller. */
    public static final class Env {
        public boolean passiveMode;
        public boolean serviceOn;
        /** The HTTPS capture setting; the running tunnel may have started with the other one. */
        public boolean httpsSetting;
        public boolean officialApp;
        /** Game server addresses known to the sniffer, from DNS, the Host header or the prefetch. */
        public int knownServers;
    }

    public final String code;
    public final Tone tone;
    /** mitm_stopped: the addon stage when it stopped, e.g. "bind"; otherwise null. */
    public final String stage;
    /** no_server: the game app connects, but not to a known game server. */
    public final boolean appTrafficOnly;
    /** The sniffer stopped unexpectedly and the user has not seen it: notified, red until seen. */
    public final boolean unexpectedStop;

    private SnifferVerdict(String code, Tone tone, String stage, boolean appTrafficOnly, boolean unexpectedStop) {
        this.code = code;
        this.tone = tone;
        this.stage = stage;
        this.appTrafficOnly = appTrafficOnly;
        this.unexpectedStop = unexpectedStop;
    }

    private static SnifferVerdict of(String code, Tone tone) {
        return new SnifferVerdict(code, tone, null, false, false);
    }

    private static SnifferVerdict stopped(String code, String stage) {
        return new SnifferVerdict(code, Tone.PROBLEM, stage, false, true);
    }

    /** The code with the stage, as written in the summary: "mitm_stopped/bind". */
    public String fullCode() {
        return stage == null ? code : code + "/" + stage;
    }

    public static SnifferVerdict of(SnifferSnapshot s, Env env) {
        if (env.passiveMode) return of(PASSIVE, Tone.NEUTRAL);
        if (!s.sessionOpen) return offVerdict(s);

        long now = s.now;
        boolean mitm = KcaSnifferLog.MODE_MITM.equals(s.mode);
        // the game app's own connections, to any server
        boolean appTraffic = s.get(KcaSnifferLog.Counter.CONN_TOTAL) > 0;
        boolean gameTraffic = s.kcServerSeenTime != 0;

        if (s.tunnelDead) return of(STOPPED_ERROR, Tone.PROBLEM);
        if (!env.serviceOn) return of(SVC_OFF, gameTraffic || appTraffic ? Tone.PROBLEM : Tone.NEUTRAL);
        if (mitm != env.httpsSetting) return of(NEEDS_RESTART, Tone.PROBLEM);
        if (!mitm && s.firstApiTime == 0 && (env.officialApp
                || (gameTraffic && now - s.kcServerSeenTime >= NEEDS_HTTPS_MS))) {
            return of(NEEDS_HTTPS, Tone.PROBLEM);
        }
        if (mitm && env.knownServers == 0 && s.prefetchHostsOk == 0) {
            return of(PREFETCH_FAILED, appTraffic ? Tone.PROBLEM : Tone.NEUTRAL);
        }
        if (!gameTraffic) return new SnifferVerdict(NO_SERVER, Tone.NEUTRAL, null, appTraffic, false);
        if (s.problemSince != 0) return of(NO_DATA, Tone.PROBLEM);
        if (s.lastDispatched != 0 && now - s.lastDispatched < OK_MS) return of(OK, Tone.OK);
        if (s.lastGameTraffic != 0 && now - s.lastGameTraffic < WAITING_MS) return of(WAITING, Tone.NEUTRAL);
        return of(IDLE, Tone.NEUTRAL);
    }

    private static SnifferVerdict offVerdict(SnifferSnapshot s) {
        if (s.hasUnseenUnexpectedStop()) {
            String cause = s.lastStopCause == null ? "" : s.lastStopCause;
            if (cause.equals("vpn_revoked")) return stopped(REVOKED, null);
            if (MITM_SETUP_CAUSES.contains(cause)) return stopped(MITM_SETUP, null);
            if (MITM_STOPPED_CAUSES.contains(cause)) return stopped(MITM_STOPPED, s.lastStopMitmStage);
            return stopped(STOPPED_ERROR, null);
        }
        return of(OFF, Tone.NEUTRAL);
    }
}
