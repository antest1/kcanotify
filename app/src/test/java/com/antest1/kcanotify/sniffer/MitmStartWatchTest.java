package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class MitmStartWatchTest {
    final List<Runnable> scheduled = new ArrayList<>();
    final List<Long> delays = new ArrayList<>();
    KcaSnifferLog log;
    MitmStartWatch watch;
    int stops;

    @Before
    public void setUp() {
        KcaSnifferLog.Deps deps = new KcaSnifferLog.Deps();
        deps.io = Runnable::run;
        deps.clock = () -> 1_700_000_000_000L;
        log = new KcaSnifferLog(deps);
        watch = new MitmStartWatch(log, (task, delay) -> {
            scheduled.add(task);
            delays.add(delay);
        });
        log.startSession(KcaSnifferLog.MODE_MITM);
        log.mitmStarting("1.2");
        log.setMitmStage(KcaSnifferLog.MitmStage.BIND);
    }

    @Test
    public void keepsRunningWhenTheProxyStarts() {
        watch.start(() -> stops++);
        assertEquals(MitmStartWatch.TIMEOUT_MS, (long) delays.get(0));
        log.mitmConnected();
        log.mitmRunning();
        scheduled.get(0).run();
        assertEquals(0, stops);
    }

    @Test
    public void stopsOnceWithoutTheProxy() {
        watch.start(() -> stops++);
        scheduled.get(0).run();
        assertEquals(1, stops);
        assertTrue(log.hasPendingStopCause());
        log.endSession();
        assertEquals(MitmStartWatch.CAUSE_MITM_START_TIMEOUT, log.snapshot().lastStopCause);
        assertTrue(log.snapshot().lastStopUnexpected);
        boolean found = false;
        for (KcaSnifferLog.Entry e : log.snapshot().recent) {
            if (e.code.equals(MitmStartWatch.CAUSE_MITM_START_TIMEOUT)) {
                found = true;
                assertEquals("stage=bind", e.detail);
            }
        }
        assertTrue(found);
    }

    @Test
    public void aReloadReplacesTheEarlierCheck() {
        watch.start(() -> stops++);
        // reload: the addon is started again
        log.mitmStarting("1.2");
        watch.start(() -> stops++);
        scheduled.get(0).run();
        assertEquals(0, stops);
        scheduled.get(1).run();
        assertEquals(1, stops);
    }

    @Test
    public void cancelAndStoppedSessionsDoNothing() {
        watch.start(() -> stops++);
        watch.cancel();
        scheduled.get(0).run();
        watch.start(() -> stops++);
        log.noteStopCause(KcaSnifferLog.CAUSE_USER_TOGGLE);
        log.endSession();
        scheduled.get(1).run();
        assertEquals(0, stops);
    }

    @Test
    public void vpnModeIsNotWatched() {
        watch.start(() -> stops++);
        log.setMode(KcaSnifferLog.MODE_VPN);
        scheduled.get(0).run();
        assertEquals(0, stops);
    }
}
