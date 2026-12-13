package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class SnifferNotifierTest {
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
        // the session ended unexpectedly, and nobody looked at it yet
        s.lastStopCause = "mitm_eof";
        s.lastStopTime = NOW;
        s.lastStopUnexpected = true;
        s.acknowledged = false;
    }

    boolean should(boolean screenVisible) {
        return SnifferNotifier.shouldNotify(s, SnifferVerdict.of(s, env), screenVisible);
    }

    @Test
    public void anUnexpectedStopIsTold() {
        assertTrue(should(false));
        s.lastStopCause = "mitm_ca_missing";
        assertTrue(should(false));
        s.lastStopCause = "vpn_native_exit";
        assertTrue(should(false));
    }

    @Test
    public void aRevokeIsNotTold() {
        // the user turned the VPN off, or started another VPN app
        s.lastStopCause = "vpn_revoked";
        assertFalse(should(false));
    }

    @Test
    public void notWhileTheScreenShowsItOrOnceSeen() {
        assertFalse(should(true));
        s.acknowledged = true;
        assertFalse(should(false));
    }

    @Test
    public void aStopByTheUserIsNotTold() {
        s.lastStopCause = KcaSnifferLog.CAUSE_USER_TOGGLE;
        s.lastStopUnexpected = false;
        s.acknowledged = true;
        assertFalse(should(false));
    }

    @Test
    public void notTwiceWithinHalfAnHour() {
        s.lastNotifyTime = NOW - 29 * MIN;
        assertFalse(should(false));
        s.lastNotifyTime = NOW - 30 * MIN;
        assertTrue(should(false));
        // a clock set back does not block it for good
        s.lastNotifyTime = NOW + 60 * MIN;
        assertTrue(should(false));
    }

    @Test
    public void aDeadTunnelOfAnOpenSessionIsTold() {
        s.lastStopCause = null;
        s.lastStopUnexpected = false;
        s.acknowledged = true;
        s.sessionOpen = true;
        s.mode = KcaSnifferLog.MODE_VPN;
        env.httpsSetting = false;
        assertFalse(should(false));
        s.tunnelDead = true;
        assertTrue(should(false));
    }

    @Test
    public void notInPassiveMode() {
        env.passiveMode = true;
        assertFalse(should(false));
    }
}
