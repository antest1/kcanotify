package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertEquals;

import org.junit.Before;
import org.junit.Test;

public class SnifferMainChipTest {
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

    int state() {
        return SnifferMainChip.stateOf(SnifferVerdict.of(s, env));
    }

    void running() {
        s.sessionOpen = true;
        s.sessionStart = NOW - 30 * MIN;
        s.mode = KcaSnifferLog.MODE_VPN;
    }

    @Test
    public void hiddenWhileOffOrPassive() {
        assertEquals(SnifferMainChip.HIDDEN, state());
        env.passiveMode = true;
        assertEquals(SnifferMainChip.HIDDEN, state());
    }

    @Test
    public void anUnseenUnexpectedStopNeedsALook() {
        s.lastStopCause = "vpn_revoked";
        s.lastStopUnexpected = true;
        s.acknowledged = false;
        assertEquals(SnifferMainChip.PROBLEM, state());
        s.acknowledged = true;
        assertEquals(SnifferMainChip.HIDDEN, state());
    }

    @Test
    public void runningIsWaitingUntilDataComes() {
        running();
        assertEquals(SnifferMainChip.WAITING, state());
        s.kcServerSeenTime = NOW - 5 * MIN;
        s.firstApiTime = NOW - 5 * MIN;
        s.lastDispatched = NOW - MIN;
        assertEquals(SnifferMainChip.OK, state());
    }

    @Test
    public void aServiceOffIsShownAndRedOnceTheGameIsOnline() {
        running();
        env.serviceOn = false;
        assertEquals(SnifferMainChip.SERVICE_OFF, state());
        s.kcServerSeenTime = NOW - MIN;
        s.lastGameTraffic = NOW - MIN;
        assertEquals(SnifferMainChip.SERVICE_OFF_PROBLEM, state());
    }
}
