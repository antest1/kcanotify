package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class SnifferWatchTest {
    static final long START = 1_700_000_000_000L;

    long now = START;
    final List<Runnable> tasks = new ArrayList<>();
    int cancels;
    KcaSnifferLog log;

    @Before
    public void setUp() {
        KcaSnifferLog.Deps deps = new KcaSnifferLog.Deps();
        deps.io = Runnable::run;
        deps.clock = () -> now;
        deps.ticker = (period, task) -> {
            assertEquals(KcaSnifferLog.WATCH_PERIOD_MS, period);
            tasks.add(task);
            return () -> cancels++;
        };
        log = new KcaSnifferLog(deps);
    }

    private void advance(long millis) {
        now += millis;
        for (Runnable task : new ArrayList<>(tasks)) task.run();
    }

    private KcaSnifferLog.Entry find(String code) {
        for (KcaSnifferLog.Entry e : log.snapshot().recent) {
            if (e.code.equals(code)) return e;
        }
        return null;
    }

    private int countOf(String code) {
        int n = 0;
        for (KcaSnifferLog.Entry e : log.snapshot().recent) {
            if (e.code.equals(code)) n++;
        }
        return n;
    }

    @Test
    public void theWatchRunsOnlyInASession() {
        log.startSession(KcaSnifferLog.MODE_VPN);
        assertEquals(1, tasks.size());
        log.noteStopCause(KcaSnifferLog.CAUSE_USER_TOGGLE);
        log.endSession();
        assertEquals(1, cancels);
    }

    @Test
    public void firstServerAndFirstApiAreWrittenOnce() {
        log.startSession(KcaSnifferLog.MODE_VPN);
        now += 5_000;
        log.gameTraffic("request");
        log.apiRequest();
        now += 2_000;
        log.dispatched();
        log.gameTraffic("response");
        log.dispatched();

        assertEquals("via=request after=5s", find("kc_server_seen").detail);
        assertEquals("after=7s server_after=2s", find("first_api").detail);
        assertEquals(1, countOf("kc_server_seen"));
        assertEquals(1, countOf("first_api"));
        assertEquals(2, log.counter(KcaSnifferLog.Counter.DISPATCHED));
        assertEquals(0, log.snapshot().undeliveredSince);
    }

    @Test
    public void anApiWithoutDeliveryIsAProblemUntilDataComes() {
        log.startSession(KcaSnifferLog.MODE_VPN);
        log.gameTraffic("request");
        log.apiRequest();
        // the game keeps talking to its server
        advance(60_000);
        log.gameTraffic("request");
        advance(KcaSnifferLog.NO_DATA_MS - 61_000);
        assertNull(find("no_api_after_server"));

        advance(30_000);
        KcaSnifferLog.Entry problem = find("no_api_after_server");
        assertNotNull(problem);
        assertEquals(KcaSnifferLog.Level.WARN, problem.level);
        assertTrue(problem.detail.contains("req_api:1"));
        assertTrue(log.snapshot().problemSince != 0);

        // more requests while it lasts do not write it again
        log.apiRequest();
        advance(5 * 60_000);
        assertEquals(1, countOf("no_api_after_server"));

        log.dispatched();
        assertEquals("gap=5m", find("data_resumed").detail);
        assertEquals(0, log.snapshot().problemSince);
        assertEquals(1, log.snapshot().problemEpisodes);
    }

    @Test
    public void aRequestLeftWithoutTrafficAfterItIsNoProblem() {
        // the network went away, or the game was closed during a request
        log.startSession(KcaSnifferLog.MODE_VPN);
        log.gameTraffic("request");
        log.apiRequest();
        advance(10 * 60_000);
        assertNull(find("no_api_after_server"));
    }

    @Test
    public void aCutOffRequestIsForgottenBeforeTheGameComesBack() {
        log.startSession(KcaSnifferLog.MODE_VPN);
        log.gameTraffic("request");
        log.apiRequest();
        advance(30 * 60_000);
        assertEquals(0, log.snapshot().undeliveredSince);

        // the first request of the next visit is not late yet
        log.gameTraffic("request");
        log.apiRequest();
        long asked = now;
        now += 1_000;
        log.gameTraffic("response");
        advance(30_000);
        assertNull(find("no_api_after_server"));
        assertEquals(asked, log.snapshot().undeliveredSince);
    }

    @Test
    public void mitmGameConnectionsWithoutRequestsAreAProblem() {
        log.startSession(KcaSnifferLog.MODE_MITM);
        log.connection(false);
        log.connection(true);
        assertEquals("via=connect after=0s", find("kc_server_seen").detail);
        log.connection(true);
        advance(KcaSnifferLog.NO_DATA_MS);
        // two connections can be a preconnect
        assertNull(find("no_api_after_server"));
        log.connection(true);
        advance(30_000);
        assertTrue(find("no_api_after_server").detail.startsWith("via=conn "));
        assertEquals(3, log.counter(KcaSnifferLog.Counter.CONN_MATCHED));
        assertEquals(4, log.counter(KcaSnifferLog.Counter.CONN_TOTAL));
    }

    @Test
    public void aGameConnectionLongAgoDoesNotCountWithLaterOnes() {
        log.startSession(KcaSnifferLog.MODE_MITM);
        log.connection(true);
        advance(KcaSnifferLog.CONN_QUIET_MS);
        // the game is opened again; its requests are about to come
        log.connection(true);
        log.connection(true);
        advance(30_000);
        assertNull(find("no_api_after_server"));
    }

    @Test
    public void connectionsWithRequestsOrInVpnModeAreNoProblem() {
        log.startSession(KcaSnifferLog.MODE_MITM);
        for (int i = 0; i < 5; i++) log.connection(true);
        log.request();
        advance(KcaSnifferLog.NO_DATA_MS + 30_000);
        assertNull(find("no_api_after_server"));

        log.noteStopCause(KcaSnifferLog.CAUSE_USER_TOGGLE);
        log.endSession();
        log.startSession(KcaSnifferLog.MODE_VPN);
        for (int i = 0; i < 5; i++) log.connection(true);
        advance(KcaSnifferLog.NO_DATA_MS + 30_000);
        assertNull(find("no_api_after_server"));
    }

    @Test
    public void switchingToVpnModeDropsTheConnectionWatch() {
        log.startSession(KcaSnifferLog.MODE_MITM);
        for (int i = 0; i < 5; i++) log.connection(true);
        // a reload with HTTPS capture turned off keeps the session
        log.startSession(KcaSnifferLog.MODE_VPN);
        advance(KcaSnifferLog.NO_DATA_MS + 30_000);
        assertNull(find("no_api_after_server"));
    }

    @Test
    public void deliveredRequestsAreNoProblem() {
        log.startSession(KcaSnifferLog.MODE_MITM);
        for (int i = 0; i < 10; i++) {
            log.apiRequest();
            now += 20_000;
            log.dispatched();
            advance(30_000);
        }
        assertNull(find("no_api_after_server"));
        assertEquals(0, log.snapshot().problemEpisodes);
    }

    @Test
    public void theSessionSummaryHasTheDataPath() {
        log.startSession(KcaSnifferLog.MODE_VPN);
        now += 3_000;
        log.gameTraffic("connect");
        log.apiRequest();
        now += 1_000;
        log.dispatched();
        log.noteStopCause(KcaSnifferLog.CAUSE_USER_TOGGLE);
        log.endSession();
        String detail = find("session_end").detail;
        assertTrue(detail, detail.contains("server_seen=3s first_api=4s"));
        assertTrue(detail, detail.contains("problem_episodes=0"));
        assertTrue(detail, detail.contains("req_api:1,dispatched:1"));
    }

    @Test
    public void checkpointsComeHourlyOnlyWithGameTraffic() {
        log.startSession(KcaSnifferLog.MODE_VPN);
        // two days in 30-second steps; game traffic only on the first day
        for (int i = 0; i < 2 * 24 * 120; i++) {
            if (i < 24 * 120 && i % 4 == 0) {
                log.gameTraffic("request");
                log.apiRequest();
                log.dispatched();
            }
            advance(30_000);
        }
        int checkpoints = countOf("checkpoint");
        assertTrue("checkpoints: " + checkpoints, checkpoints >= 23 && checkpoints <= 24);
        KcaSnifferLog.Entry first = null;
        for (KcaSnifferLog.Entry e : log.snapshot().recent) {
            if (e.code.equals("checkpoint")) first = e;
        }
        assertNotNull(first);
        assertTrue(first.detail, first.detail.startsWith("1h0m req+30 disp+30 drop+0"));
        assertTrue(first.detail, first.detail.endsWith(" reloads+0"));
    }
}
