package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.antest1.kcanotify.sniffer.KcaSnifferLog.Counter;

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SnifferReportTest {
    static final long NOW = 1_700_000_000_000L;
    static final long MIN = 60_000L;

    SnifferSnapshot s;
    SnifferVerdict.Env env;
    SnifferReport.Info info;

    @Before
    public void setUp() {
        s = new SnifferSnapshot();
        s.now = NOW;
        env = new SnifferVerdict.Env();
        env.serviceOn = true;
        env.officialApp = true;
        env.knownServers = 21;
        info = new SnifferReport.Info();
        info.appVersion = "3.2r2";
        info.android = "14";
        info.model = "SM-S918N";
        info.privateDns = "off";
        info.vpnPermission = true;
        info.addonVersion = "1.1";
        info.pageSize = 4096;
    }

    void count(Counter c, long n) {
        s.counters[c.ordinal()] = n;
    }

    List<String> lines() {
        // the item names are the keys, so the test reads the layout only
        String text = SnifferReport.summary(s, SnifferVerdict.of(s, env), env, info, key -> key);
        return Arrays.asList(text.split("\n"));
    }

    @Test
    public void mitmSummaryHasTheAddonLineAndTheDataPath() {
        s.sessionOpen = true;
        s.sessionStart = NOW - 3 * MIN;
        s.mode = KcaSnifferLog.MODE_MITM;
        s.mitmStage = KcaSnifferLog.MitmStage.RUNNING;
        s.kcServerSeenTime = NOW - 2 * MIN;
        s.prefetchHostsOk = 21;
        s.prefetchHostsTotal = 21;
        env.httpsSetting = true;
        env.serviceOn = false;
        count(Counter.RELOADS, 2);
        count(Counter.REQ_TOTAL, 18);
        count(Counter.RES_TOTAL, 64);
        count(Counter.DROPPED_SVC_GONE, 18);
        s.recent.add(new KcaSnifferLog.Entry(NOW - MIN, KcaSnifferLog.Level.INFO, "vpn_cmd", "", 1));
        s.recent.add(new KcaSnifferLog.Entry(NOW - MIN, KcaSnifferLog.Level.WARN, "no_api_after_server", "", 1));
        s.recent.add(new KcaSnifferLog.Entry(NOW - 2 * MIN, KcaSnifferLog.Level.INFO, "kc_server_seen", "", 1));
        s.recent.add(new KcaSnifferLog.Entry(NOW - 3 * MIN, KcaSnifferLog.Level.INFO, "vpn_started", "", 1));

        List<String> lines = lines();
        assertEquals("verdict svc_off · 3.2r2 · Android 14 · SM-S918N", lines.get(1));
        assertEquals("mode MITM · game official · private_dns off", lines.get(2));
        assertEquals("vpn_permission O · https O · service X", lines.get(3));
        assertEquals("addon 1.1 · connected O · running O · page 4K", lines.get(4));
        assertEquals("on_for 3m · reloads 2 · last_delivery none", lines.get(5));
        assertEquals("server O (21) · prefetch 21/21", lines.get(6));
        assertEquals("requests 18 · responses 64 · delivered 0 (undelivered svc_gone 18)", lines.get(7));
        // the commands are left out, and only the two newest are kept
        assertEquals("recent no_api_after_server " + KcaSnifferLog.formatClock(NOW - MIN)
                + " · kc_server_seen " + KcaSnifferLog.formatClock(NOW - 2 * MIN), lines.get(8));
        assertEquals(9, lines.size());
    }

    @Test
    public void vpnSummaryHasNoAddonLineButTheLastStop() {
        s.sessionOpen = true;
        s.sessionStart = NOW - 90 * MIN;
        s.mode = KcaSnifferLog.MODE_VPN;
        s.lastDispatched = NOW - MIN;
        s.lastStopCause = KcaSnifferLog.CAUSE_USER_TOGGLE;
        s.lastStopTime = NOW - 120 * MIN;
        s.lastStopDuration = 52 * MIN;
        info.privateDns = null;
        env.officialApp = false;

        List<String> lines = lines();
        assertEquals("mode VPN · game other · private_dns -", lines.get(2));
        for (String line : lines) assertFalse(line, line.startsWith("addon "));
        assertEquals("on_for 1h30m · reloads 0 · last_delivery " + KcaSnifferLog.formatClock(NOW - MIN), lines.get(4));
        assertEquals("server X (21) · prefetch -", lines.get(5));
        assertEquals("requests 0 · responses 0 · delivered 0", lines.get(6));
        assertEquals("recent -", lines.get(7));
        assertEquals("last_stop user_toggle " + KcaSnifferLog.formatClock(NOW - 120 * MIN) + " (52m)", lines.get(8));
    }

    @Test
    public void aClosedSessionWithHttpsOnStillShowsTheAddon() {
        env.httpsSetting = true;
        info.addonVersion = "";
        List<String> lines = lines();
        assertEquals("mode off · game official · private_dns off", lines.get(2));
        assertEquals("addon - · connected X · running X · page 4K", lines.get(4));
    }

    @Test
    public void theSubjectHasTheCodeAndTheVersion() {
        s.sessionOpen = true;
        s.mode = KcaSnifferLog.MODE_VPN;
        env.serviceOn = false;
        assertEquals("[Kcanotify] Sniffer inquiry · svc_off · 3.2r2",
                SnifferReport.subject("Sniffer inquiry", SnifferVerdict.of(s, env), "3.2r2"));
    }

    @Test
    public void onlyTheNewestSentLogsAreKept() {
        List<String> names = Arrays.asList(
                "sniffer_20261201_100000.txt", "sniffer_20261203_100000.txt", "other.txt",
                "sniffer_20261202_100000.txt", "sniffer_20261205_100000.txt", "sniffer_20261204_100000.txt",
                "sniffer_20261206_090000.txt", "sniffer_20261206_100000.txt");
        assertEquals(Arrays.asList("sniffer_20261202_100000.txt", "sniffer_20261201_100000.txt"),
                SnifferReport.filesToDelete(names, 5));
        assertTrue(SnifferReport.filesToDelete(names.subList(0, 3), 5).isEmpty());
        assertTrue(SnifferReport.fileName(NOW).matches("sniffer_\\d{8}_\\d{6}\\.txt"));
    }

    @Test
    public void theLogFileHasEverySectionInOrder() {
        count(Counter.REQ_TOTAL, 7);
        String text = SnifferReport.logFile("SUMMARY", Collections.singletonList("O check"), s,
                Arrays.asList("line 1", "line 2"), Collections.emptyList());
        assertTrue(text.startsWith("SUMMARY\n\n== checks ==\nO check\n"));
        int counters = text.indexOf("== counters ==");
        int log = text.indexOf("== log (oldest first) ==\nline 1\nline 2\n");
        int errors = text.indexOf("== recent sniffer errors ==\n-\n");
        assertTrue(counters > 0 && log > counters && errors > log);
        assertTrue(text.contains("\n" + Counter.REQ_TOTAL.key + " 7\n"));
    }
}
