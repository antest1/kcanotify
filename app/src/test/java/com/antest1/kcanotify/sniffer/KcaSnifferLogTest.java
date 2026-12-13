package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class KcaSnifferLogTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    static final class FakeReporter implements KcaSnifferLog.Reporter {
        final List<String> logs = new ArrayList<>();
        final List<String> exceptions = new ArrayList<>();
        final java.util.Map<String, String> keys = new java.util.HashMap<>();

        @Override
        public void log(String message) {
            logs.add(message);
        }

        @Override
        public void recordException(Throwable t) {
            exceptions.add(t.getMessage());
        }

        @Override
        public void setKey(String key, String value) {
            keys.put(key, value);
        }
    }

    long now = 1_700_000_000_000L;
    FakeReporter reporter;
    File dir;

    KcaSnifferLog newLog() {
        KcaSnifferLog.Deps deps = new KcaSnifferLog.Deps();
        deps.io = Runnable::run;
        deps.reporter = reporter;
        deps.clock = () -> now;
        return new KcaSnifferLog(deps);
    }

    @Before
    public void setUp() throws IOException {
        reporter = new FakeReporter();
        dir = folder.newFolder("nobackup");
    }

    List<String> read(String name) throws IOException {
        File file = new File(dir, name + ".txt");
        return file.exists() ? Files.readAllLines(file.toPath(), StandardCharsets.UTF_8) : new ArrayList<>();
    }

    @Test
    public void anOldServiceDoesNotEndTheNextSession() {
        KcaSnifferLog log = newLog();
        long first = log.startSession(KcaSnifferLog.MODE_VPN);
        log.noteStopCause(KcaSnifferLog.CAUSE_USER_TOGGLE);
        log.endSession(first);
        org.junit.Assert.assertFalse(log.isSessionOpen());
        long second = log.startSession(KcaSnifferLog.MODE_VPN);
        org.junit.Assert.assertNotEquals(first, second);
        // the stop of the first service comes late
        log.endSession(first);
        org.junit.Assert.assertTrue(log.isSessionOpen());
        log.endSession(0);
        org.junit.Assert.assertTrue(log.isSessionOpen());
        log.endSession(second);
        org.junit.Assert.assertFalse(log.isSessionOpen());
    }

    @Test
    public void ringKeepsTheLatestEvents() {
        KcaSnifferLog log = newLog();
        for (int i = 0; i < KcaSnifferLog.RING_SIZE + 50; i++) {
            log.event(KcaSnifferLog.Level.INFO, "e" + i, "");
        }
        SnifferSnapshot s = log.snapshot();
        assertEquals(KcaSnifferLog.RING_SIZE, s.recent.size());
        assertEquals("e" + (KcaSnifferLog.RING_SIZE + 49), s.recent.get(0).code);
    }

    @Test
    public void importantLogKeepsWarningsAndSessionEvents() throws IOException {
        KcaSnifferLog log = newLog();
        log.init(dir, null);
        log.event(KcaSnifferLog.Level.INFO, "mitm_connected", "");
        log.event(KcaSnifferLog.Level.WARN, "vpn_revoked", "");
        log.event(KcaSnifferLog.Level.INFO, "first_api", "after=3s");
        assertEquals(3, read(KcaSnifferLog.FULL_LOG).size());
        List<String> important = read(KcaSnifferLog.IMPORTANT_LOG);
        assertEquals(2, important.size());
        assertTrue(important.get(0).contains(" W vpn_revoked"));
        assertTrue(important.get(1).contains(" I first_api after=3s"));
    }

    @Test
    public void logsRotate() throws IOException {
        KcaSnifferLog log = newLog();
        log.init(dir, null);
        StringBuilder detail = new StringBuilder();
        for (int i = 0; i < 100; i++) detail.append('x');
        for (int i = 0; i < 2000; i++) log.event(KcaSnifferLog.Level.INFO, "e", detail.toString());
        File full = new File(dir, KcaSnifferLog.FULL_LOG + ".txt");
        File old = new File(dir, KcaSnifferLog.FULL_LOG + ".1.txt");
        assertTrue(old.exists());
        assertTrue(full.length() <= KcaSnifferLog.FULL_LOG_MAX + 200);
        assertTrue(old.length() <= KcaSnifferLog.FULL_LOG_MAX + 200);
    }

    @Test
    public void repeatedWarningsFold() throws IOException {
        KcaSnifferLog log = newLog();
        log.init(dir, null);
        for (int i = 0; i < 300; i++) {
            log.eventWithText(KcaSnifferLog.Level.WARN, "mitm_tls_error", "", "handshake failed");
            now += 100;
        }
        assertEquals(1, read(KcaSnifferLog.FULL_LOG).size());
        log.event(KcaSnifferLog.Level.INFO, "mitm_running", "");
        List<String> lines = read(KcaSnifferLog.FULL_LOG);
        assertEquals(3, lines.size());
        assertTrue(lines.get(1).endsWith("mitm_tls_error ×299"));
    }

    @Test
    public void mixedFoldedWarningsKeepFolding() throws IOException {
        KcaSnifferLog log = newLog();
        log.init(dir, null);
        for (int i = 0; i < 50; i++) {
            log.event(KcaSnifferLog.Level.WARN, "mitm_tls_error", "");
            log.event(KcaSnifferLog.Level.WARN, "mitm_http_error", "");
            now += 100;
        }
        assertEquals(2, read(KcaSnifferLog.FULL_LOG).size());
        log.event(KcaSnifferLog.Level.INFO, "mitm_running", "");
        List<String> lines = read(KcaSnifferLog.FULL_LOG);
        assertEquals(5, lines.size());
        assertTrue(lines.get(2).endsWith("mitm_tls_error ×49"));
        assertTrue(lines.get(3).endsWith("mitm_http_error ×49"));
    }

    @Test
    public void foldedRepeatsAreWrittenEveryTenMinutes() throws IOException {
        KcaSnifferLog log = newLog();
        log.init(dir, null);
        log.event(KcaSnifferLog.Level.WARN, "mitm_tcp_error", "");
        now += 1000;
        log.event(KcaSnifferLog.Level.WARN, "mitm_tcp_error", "");
        log.tick();
        assertEquals(1, read(KcaSnifferLog.FULL_LOG).size());
        now += KcaSnifferLog.FOLD_FLUSH_MS;
        log.tick();
        assertEquals(2, read(KcaSnifferLog.FULL_LOG).size());
    }

    @Test
    public void errorsAreReportedOncePerCodeAndSession() {
        KcaSnifferLog log = newLog();
        log.startSession(KcaSnifferLog.MODE_MITM);
        log.event(KcaSnifferLog.Level.ERROR, "mitm_bad_header", "");
        log.event(KcaSnifferLog.Level.ERROR, "mitm_bad_header", "");
        log.event(KcaSnifferLog.Level.ERROR, "vpn_native_exit", "");
        assertEquals(2, reporter.exceptions.size());
        log.noteStopCause("mitm_bad_header");
        log.endSession();
        log.startSession(KcaSnifferLog.MODE_MITM);
        log.event(KcaSnifferLog.Level.ERROR, "mitm_bad_header", "");
        assertEquals(3, reporter.exceptions.size());
    }

    @Test
    public void crashlyticsGetsOnlyTheDetail() {
        KcaSnifferLog log = newLog();
        log.eventWithText(KcaSnifferLog.Level.WARN, "vpn_native_exit", "errno=5", "tun read 10.0.0.1");
        assertEquals("sniffer vpn_native_exit errno=5", reporter.logs.get(0));
        assertTrue(log.snapshot().recent.get(0).detail.endsWith("tun read [ip]"));
    }

    @Test
    public void sessionStartsAndEndsOnce() {
        KcaSnifferLog log = newLog();
        log.startSession(KcaSnifferLog.MODE_VPN);
        log.startSession(KcaSnifferLog.MODE_VPN);
        log.noteStopCause(KcaSnifferLog.CAUSE_USER_TOGGLE);
        log.noteStopCause("mitm_eof");
        assertFalse(log.endSession());
        log.endSession();
        int started = 0, stopped = 0;
        for (KcaSnifferLog.Entry e : log.snapshot().recent) {
            if (e.code.equals("vpn_started")) started++;
            if (e.code.equals("vpn_stopped")) {
                stopped++;
                assertEquals("cause=user_toggle", e.detail);
            }
        }
        assertEquals(1, started);
        assertEquals(1, stopped);
        SnifferSnapshot s = log.snapshot();
        assertFalse(s.sessionOpen);
        assertFalse(s.lastStopUnexpected);
        assertFalse(s.hasUnseenUnexpectedStop());
    }

    @Test
    public void unexpectedStopStaysUntilAcknowledged() {
        KcaSnifferLog log = newLog();
        log.startSession(KcaSnifferLog.MODE_MITM);
        log.noteStopCause("vpn_revoked");
        assertTrue(log.endSession());
        assertFalse(log.endSession());
        assertTrue(log.snapshot().hasUnseenUnexpectedStop());
        log.acknowledge();
        SnifferSnapshot s = log.snapshot();
        assertFalse(s.hasUnseenUnexpectedStop());
        assertEquals("vpn_revoked", s.lastStopCause);
    }

    @Test
    public void startingAgainClearsTheUnexpectedStop() {
        KcaSnifferLog log = newLog();
        log.startSession(KcaSnifferLog.MODE_MITM);
        log.noteStopCause("mitm_eof");
        log.endSession();
        log.startSession(KcaSnifferLog.MODE_MITM);
        assertFalse(log.snapshot().hasUnseenUnexpectedStop());
    }

    @Test
    public void deadTunnelIsTheCauseWhenNothingElseWasNoted() {
        KcaSnifferLog log = newLog();
        log.startSession(KcaSnifferLog.MODE_VPN);
        log.setTunnelDead("vpn_native_exit");
        assertTrue(log.snapshot().tunnelDead);
        log.endSession();
        assertEquals("vpn_native_exit", log.snapshot().lastStopCause);
    }

    @Test
    public void aStopAskedAfterTheTunnelDiedKeepsTheDeathAsTheCause() {
        KcaSnifferLog log = newLog();
        log.startSession(KcaSnifferLog.MODE_VPN);
        log.setTunnelDead("vpn_native_exit");
        // the main screen turns its toggle off when it comes back
        log.noteStopCause(KcaSnifferLog.CAUSE_USER_TOGGLE);
        log.endSession();
        SnifferSnapshot s = log.snapshot();
        assertEquals("vpn_native_exit", s.lastStopCause);
        assertTrue(s.lastStopUnexpected);
    }

    @Test
    public void aRevokeKnownAfterTheTunnelDiedIsTheCause() {
        KcaSnifferLog log = newLog();
        log.startSession(KcaSnifferLog.MODE_VPN);
        log.setTunnelDead("vpn_native_exit");
        log.noteStopCause(KcaSnifferLog.CAUSE_VPN_REVOKED);
        log.endSession();
        assertEquals("vpn_revoked", log.snapshot().lastStopCause);
    }

    @Test
    public void stateIsRestoredAndAnOpenSessionIsLost() {
        KcaSnifferLog first = newLog();
        first.init(dir, null);
        first.startSession(KcaSnifferLog.MODE_MITM);
        // the process is killed here

        KcaSnifferLog second = newLog();
        second.init(dir, () -> "10");
        SnifferSnapshot s = second.snapshot();
        assertEquals(KcaSnifferLog.CAUSE_SESSION_LOST, s.lastStopCause);
        assertFalse(s.hasUnseenUnexpectedStop());
        assertEquals(KcaSnifferLog.CAUSE_SESSION_LOST, s.recent.get(0).code);
        assertTrue(s.recent.get(0).detail.contains("exit=10"));

        // read once: the next start does not lose it again
        KcaSnifferLog third = newLog();
        third.init(dir, null);
        assertEquals(0, third.snapshot().recent.size());
    }

    @Test
    public void acknowledgementIsRestored() {
        KcaSnifferLog first = newLog();
        first.init(dir, null);
        first.startSession(KcaSnifferLog.MODE_MITM);
        first.noteStopCause("vpn_revoked");
        first.endSession();
        first.setLastNotifyTime(1234);

        KcaSnifferLog second = newLog();
        second.init(dir, null);
        assertTrue(second.snapshot().hasUnseenUnexpectedStop());
        assertEquals(1234, second.snapshot().lastNotifyTime);
        second.acknowledge();

        KcaSnifferLog third = newLog();
        third.init(dir, null);
        assertFalse(third.snapshot().hasUnseenUnexpectedStop());
        assertEquals("vpn_revoked", third.snapshot().lastStopCause);
    }

    @Test
    public void readsBothLogsMerged() {
        KcaSnifferLog log = newLog();
        log.init(dir, null);
        log.event(KcaSnifferLog.Level.INFO, "a", "");
        now += 10;
        log.event(KcaSnifferLog.Level.WARN, "b", "");
        now += 10;
        log.event(KcaSnifferLog.Level.INFO, "c", "");
        List<String> lines = log.readLogLines();
        assertEquals(3, lines.size());
        assertTrue(lines.get(0).endsWith(" a"));
        assertTrue(lines.get(1).endsWith(" b"));
        assertTrue(lines.get(2).endsWith(" c"));
    }

    @Test
    public void countersResetWithANewSession() {
        KcaSnifferLog log = newLog();
        log.startSession(KcaSnifferLog.MODE_VPN);
        log.count(KcaSnifferLog.Counter.RELOADS);
        log.count(KcaSnifferLog.Counter.RELOADS);
        assertEquals(2, log.snapshot().get(KcaSnifferLog.Counter.RELOADS));
        log.endSession();
        String summary = log.snapshot().recent.get(0).detail;
        assertTrue(summary, summary.contains("counters=reloads:2"));
        log.startSession(KcaSnifferLog.MODE_VPN);
        assertEquals(0, log.snapshot().get(KcaSnifferLog.Counter.RELOADS));
    }

    @Test
    public void mitmStagesAndReconnects() {
        KcaSnifferLog log = newLog();
        log.startSession(KcaSnifferLog.MODE_MITM);
        log.mitmStarting("1.2");
        log.setMitmStage(KcaSnifferLog.MitmStage.BIND);
        assertEquals(KcaSnifferLog.MitmStage.BIND, log.snapshot().mitmStage);
        log.mitmConnected();
        log.setMitmStage(KcaSnifferLog.MitmStage.CA_OK);
        log.setMitmStage(KcaSnifferLog.MitmStage.BIND);
        assertEquals(KcaSnifferLog.MitmStage.CA_OK, log.snapshot().mitmStage);
        now += 700;
        log.mitmRunning();
        assertEquals("1.2", reporter.keys.get("sniffer_mitm_addon"));
        assertEquals("running", reporter.keys.get("sniffer_mitm_stage"));

        // a reload starts the addon again: counted, not written
        log.mitmStarting("1.2");
        assertEquals(KcaSnifferLog.MitmStage.NONE, log.snapshot().mitmStage);
        log.mitmConnected();
        log.mitmRunning();
        int connected = 0, running = 0;
        for (KcaSnifferLog.Entry e : log.snapshot().recent) {
            if (e.code.equals("mitm_connected")) connected++;
            if (e.code.equals("mitm_running")) {
                running++;
                assertEquals("after=700ms", e.detail);
            }
        }
        assertEquals(1, connected);
        assertEquals(1, running);
        assertEquals(1, log.snapshot().get(KcaSnifferLog.Counter.MITM_RESTARTS));
    }

    @Test
    public void exceptionFrameIsTheCode() {
        KcaSnifferLog.SnifferException e = new KcaSnifferLog.SnifferException("vpn_revoked");
        assertEquals("vpn_revoked", e.getStackTrace()[0].getMethodName());
    }
}
