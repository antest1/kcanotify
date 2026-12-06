package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.antest1.kcanotify.sniffer.KcaSnifferLog.Counter;
import com.antest1.kcanotify.sniffer.SnifferVerdict.Tone;

import org.junit.Before;
import org.junit.Test;

public class SnifferVerdictTest {
    static final long NOW = 1_700_000_000_000L;
    static final long MIN = 60_000L;

    SnifferSnapshot s;
    SnifferVerdict.Env env;

    @Before
    public void setUp() {
        s = new SnifferSnapshot();
        s.now = NOW;
        env = new SnifferVerdict.Env();
        env.serviceOn = true;
        env.knownServers = 3;
    }

    void running(String mode) {
        s.sessionOpen = true;
        s.sessionStart = NOW - 30 * MIN;
        s.mode = mode;
        env.httpsSetting = KcaSnifferLog.MODE_MITM.equals(mode);
    }

    void stopped(String cause, boolean unexpected, boolean acknowledged) {
        s.sessionOpen = false;
        s.lastStopCause = cause;
        s.lastStopUnexpected = unexpected;
        s.acknowledged = acknowledged;
    }

    void gameTraffic(long ago) {
        s.kcServerSeenTime = NOW - 20 * MIN;
        s.lastGameTraffic = NOW - ago;
        s.counters[Counter.CONN_TOTAL.ordinal()] = 10;
    }

    SnifferVerdict v() {
        return SnifferVerdict.of(s, env);
    }

    void assertVerdict(String code, Tone tone) {
        SnifferVerdict v = v();
        assertEquals(code, v.code);
        assertEquals(code, tone, v.tone);
    }

    // ---- off ----

    @Test
    public void passiveModeComesFirst() {
        env.passiveMode = true;
        stopped("vpn_revoked", true, false);
        assertVerdict(SnifferVerdict.PASSIVE, Tone.NEUTRAL);
        running(KcaSnifferLog.MODE_VPN);
        assertVerdict(SnifferVerdict.PASSIVE, Tone.NEUTRAL);
    }

    @Test
    public void unexpectedStopsByCause() {
        String[][] cases = {
                {"vpn_revoked", SnifferVerdict.REVOKED},
                {"mitm_ca_missing", SnifferVerdict.MITM_SETUP},
                {"mitm_bind_failed", SnifferVerdict.MITM_SETUP},
                {"mitm_eof", SnifferVerdict.MITM_STOPPED},
                {"mitm_disconnected", SnifferVerdict.MITM_STOPPED},
                {"mitm_start_timeout", SnifferVerdict.MITM_STOPPED},
                {"vpn_native_exit", SnifferVerdict.STOPPED_ERROR},
                {"unknown", SnifferVerdict.STOPPED_ERROR},
        };
        for (String[] c : cases) {
            stopped(c[0], true, false);
            SnifferVerdict v = v();
            assertEquals(c[0], c[1], v.code);
            assertEquals(Tone.PROBLEM, v.tone);
            assertTrue(v.unexpectedStop);
        }
    }

    @Test
    public void theStageOfAMitmStopIsInTheCode() {
        stopped("mitm_start_timeout", true, false);
        s.lastStopMitmStage = "bind";
        assertEquals("mitm_stopped/bind", v().fullCode());
        stopped("vpn_revoked", true, false);
        assertEquals("revoked", v().fullCode());
    }

    @Test
    public void aSeenStopOrAStopByTheUserIsOff() {
        stopped("vpn_revoked", true, true);
        assertVerdict(SnifferVerdict.OFF, Tone.NEUTRAL);
        assertFalse(v().unexpectedStop);
        stopped(KcaSnifferLog.CAUSE_USER_TOGGLE, false, true);
        assertVerdict(SnifferVerdict.OFF, Tone.NEUTRAL);
        stopped(KcaSnifferLog.CAUSE_SESSION_LOST, false, true);
        assertVerdict(SnifferVerdict.OFF, Tone.NEUTRAL);
        stopped(null, false, true);
        assertVerdict(SnifferVerdict.OFF, Tone.NEUTRAL);
    }

    // ---- on ----

    @Test
    public void aDeadTunnelIsAnErrorButNotAStop() {
        running(KcaSnifferLog.MODE_VPN);
        s.tunnelDead = true;
        env.serviceOn = false;
        assertVerdict(SnifferVerdict.STOPPED_ERROR, Tone.PROBLEM);
        assertFalse(v().unexpectedStop);
    }

    @Test
    public void serviceOffIsGreyUntilTheGameAppTalks() {
        running(KcaSnifferLog.MODE_MITM);
        env.serviceOn = false;
        env.httpsSetting = false; // also needs a restart: the service comes first
        assertVerdict(SnifferVerdict.SVC_OFF, Tone.NEUTRAL);
        s.counters[Counter.CONN_TOTAL.ordinal()] = 1;
        assertVerdict(SnifferVerdict.SVC_OFF, Tone.PROBLEM);
    }

    @Test
    public void aChangedHttpsSettingNeedsARestart() {
        running(KcaSnifferLog.MODE_VPN);
        env.httpsSetting = true;
        env.officialApp = true;
        assertVerdict(SnifferVerdict.NEEDS_RESTART, Tone.PROBLEM);
    }

    @Test
    public void theOfficialAppNeedsHttpsAtOnce() {
        running(KcaSnifferLog.MODE_VPN);
        env.officialApp = true;
        assertVerdict(SnifferVerdict.NEEDS_HTTPS, Tone.PROBLEM);
        s.firstApiTime = NOW - MIN;
        s.lastDispatched = NOW - MIN;
        gameTraffic(MIN);
        assertVerdict(SnifferVerdict.OK, Tone.OK);
    }

    @Test
    public void otherAppsNeedHttpsAfterTwoMinutesOfGameTraffic() {
        running(KcaSnifferLog.MODE_VPN);
        assertVerdict(SnifferVerdict.NO_SERVER, Tone.NEUTRAL);
        s.kcServerSeenTime = NOW - SnifferVerdict.NEEDS_HTTPS_MS + 1000;
        s.lastGameTraffic = NOW;
        assertVerdict(SnifferVerdict.WAITING, Tone.NEUTRAL);
        s.kcServerSeenTime = NOW - SnifferVerdict.NEEDS_HTTPS_MS;
        assertVerdict(SnifferVerdict.NEEDS_HTTPS, Tone.PROBLEM);
    }

    @Test
    public void prefetchFailedOnlyWithoutAnyKnownServer() {
        running(KcaSnifferLog.MODE_MITM);
        env.knownServers = 0;
        s.prefetchHostsOk = -1;
        assertVerdict(SnifferVerdict.NO_SERVER, Tone.NEUTRAL);
        s.prefetchHostsOk = 0;
        assertVerdict(SnifferVerdict.PREFETCH_FAILED, Tone.NEUTRAL);
        s.counters[Counter.CONN_TOTAL.ordinal()] = 4;
        assertVerdict(SnifferVerdict.PREFETCH_FAILED, Tone.PROBLEM);
        env.knownServers = 2;
        SnifferVerdict v = v();
        assertEquals(SnifferVerdict.NO_SERVER, v.code);
        assertTrue(v.appTrafficOnly);
    }

    @Test
    public void noDataLastsUntilItIsCleared() {
        running(KcaSnifferLog.MODE_MITM);
        gameTraffic(30 * MIN);
        s.lastDispatched = NOW - MIN;
        s.problemSince = NOW - 3 * MIN;
        assertVerdict(SnifferVerdict.NO_DATA, Tone.PROBLEM);
        s.problemSince = 0;
        assertVerdict(SnifferVerdict.OK, Tone.OK);
    }

    @Test
    public void okWaitingAndIdleFollowTheRecentTimes() {
        running(KcaSnifferLog.MODE_MITM);
        gameTraffic(MIN);
        assertVerdict(SnifferVerdict.WAITING, Tone.NEUTRAL);
        s.lastDispatched = NOW - SnifferVerdict.OK_MS + 1000;
        assertVerdict(SnifferVerdict.OK, Tone.OK);
        s.lastDispatched = NOW - SnifferVerdict.OK_MS;
        assertVerdict(SnifferVerdict.WAITING, Tone.NEUTRAL);
        gameTraffic(SnifferVerdict.WAITING_MS);
        assertVerdict(SnifferVerdict.IDLE, Tone.NEUTRAL);
    }

    @Test
    public void theUnseenStopComesFromTheLog() {
        KcaSnifferLog.Deps deps = new KcaSnifferLog.Deps();
        deps.io = Runnable::run;
        deps.clock = () -> NOW;
        KcaSnifferLog log = new KcaSnifferLog(deps);
        log.startSession(KcaSnifferLog.MODE_MITM);
        log.setMitmStage(KcaSnifferLog.MitmStage.BIND);
        log.noteStopCause(MitmStartWatch.CAUSE_MITM_START_TIMEOUT);
        log.endSession();
        SnifferVerdict v = SnifferVerdict.of(log.snapshot(), env);
        assertEquals("mitm_stopped/bind", v.fullCode());
        log.acknowledge();
        assertEquals(SnifferVerdict.OFF, SnifferVerdict.of(log.snapshot(), env).code);
    }
}
