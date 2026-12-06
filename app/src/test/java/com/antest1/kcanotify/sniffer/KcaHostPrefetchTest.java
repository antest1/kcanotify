package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class KcaHostPrefetchTest {
    static final List<String> HOSTS = Arrays.asList(
            "w01y.kancolle-server.com", "w02k.kancolle-server.com", "w03s.kancolle-server.com");

    long now = 1_700_000_000_000L;
    KcaSnifferLog log;
    final Map<String, String> registered = new ConcurrentHashMap<>();
    final Map<String, KcaHostPrefetch.Resolver> answers = new ConcurrentHashMap<>();
    final List<Runnable> rounds = new ArrayList<>();
    ExecutorService lookups;

    @Before
    public void setUp() {
        KcaSnifferLog.Deps deps = new KcaSnifferLog.Deps();
        deps.io = Runnable::run;
        deps.clock = () -> now;
        log = new KcaSnifferLog(deps);
        lookups = Executors.newCachedThreadPool();
    }

    KcaHostPrefetch prefetch(long waitMs) {
        return new KcaHostPrefetch(log,
                host -> {
                    KcaHostPrefetch.Resolver r = answers.get(host);
                    if (r == null) throw new java.net.UnknownHostException(host);
                    return r.resolve(host);
                },
                registered::put, rounds::add, lookups, () -> now, waitMs);
    }

    void runRounds() {
        List<Runnable> pending = new ArrayList<>(rounds);
        rounds.clear();
        for (Runnable r : pending) r.run();
    }

    KcaSnifferLog.Entry last() {
        return log.snapshot().recent.get(0);
    }

    @Test
    public void registersOnlyIpv4AddressesOfTheHostsThatAnswer() {
        answers.put(HOSTS.get(0), h -> Arrays.asList("203.104.209.7", "2001:db8::1"));
        answers.put(HOSTS.get(1), h -> Arrays.asList("", "1.2.3", "256.1.1.1", "203.104.209.23"));
        KcaHostPrefetch p = prefetch(1000);
        assertTrue(p.start(HOSTS, true));
        runRounds();

        assertEquals(2, registered.size());
        assertEquals(HOSTS.get(0), registered.get("203.104.209.7"));
        assertEquals(HOSTS.get(1), registered.get("203.104.209.23"));
        assertEquals("kc_hosts_prefetched", last().code);
        assertTrue(last().detail, last().detail.startsWith("hosts=2/3 ips=2 ms="));
        assertEquals(2, log.counter(KcaSnifferLog.Counter.PREFETCH_REGISTERED));
        assertEquals(1, log.counter(KcaSnifferLog.Counter.PREFETCH_FAILED_HOSTS));
        assertEquals(2, log.snapshot().prefetchHostsOk);
    }

    @Test
    public void allFailingIsAWarning() {
        KcaHostPrefetch p = prefetch(1000);
        p.start(HOSTS, true);
        runRounds();
        assertTrue(registered.isEmpty());
        assertEquals("kc_hosts_prefetch_failed", last().code);
        assertEquals(KcaSnifferLog.Level.WARN, last().level);
        assertEquals(0, log.snapshot().prefetchHostsOk);
        // a failure does not hold the next try back
        assertTrue(p.start(HOSTS, false));
        runRounds();
        // the repeats are folded
        int failures = 0;
        for (KcaSnifferLog.Entry e : log.snapshot().recent) {
            if (e.code.equals("kc_hosts_prefetch_failed")) failures++;
        }
        assertEquals(1, failures);
    }

    @Test
    public void aLateAnswerIsRegisteredAfterTheWait() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        answers.put(HOSTS.get(0), h -> Collections.singletonList("203.104.209.7"));
        answers.put(HOSTS.get(2), h -> {
            release.await();
            return Collections.singletonList("203.104.209.102");
        });
        KcaHostPrefetch p = prefetch(200);
        p.start(HOSTS, true);
        runRounds();
        assertTrue(last().detail, last().detail.startsWith("hosts=1/3 ips=1 "));
        assertFalse(registered.containsKey("203.104.209.102"));

        // a new round does not wait behind the hanging lookup
        assertTrue(p.start(HOSTS, true));
        release.countDown();
        lookups.shutdown();
        assertTrue(lookups.awaitTermination(5, TimeUnit.SECONDS));
        assertEquals(HOSTS.get(2), registered.get("203.104.209.102"));
    }

    @Test
    public void aReloadWaitsTenMinutesAfterASuccess() {
        answers.put(HOSTS.get(0), h -> Collections.singletonList("203.104.209.7"));
        KcaHostPrefetch p = prefetch(1000);
        assertTrue(p.start(HOSTS, false));
        runRounds();
        now += KcaHostPrefetch.MIN_INTERVAL_MS - 1;
        assertFalse(p.start(HOSTS, false));
        assertTrue(p.start(HOSTS, true));
        runRounds();
        now += KcaHostPrefetch.MIN_INTERVAL_MS;
        assertTrue(p.start(HOSTS, false));
    }

    @Test
    public void oneRoundAtATime() {
        KcaHostPrefetch p = prefetch(1000);
        assertTrue(p.start(HOSTS, true));
        assertFalse(p.start(HOSTS, true));
        runRounds();
        assertTrue(p.start(HOSTS, true));
        assertFalse(p.start(Collections.emptyList(), true));
    }

    @Test
    public void localAnswersAreNotRegistered() {
        answers.put(HOSTS.get(0), h -> Arrays.asList("127.0.0.1", "10.0.0.1", "192.168.0.5",
                "172.16.3.4", "169.254.1.1", "100.64.0.1", "0.0.0.0", "224.0.0.1"));
        answers.put(HOSTS.get(1), h -> Arrays.asList("172.32.0.1", "100.128.0.1", "203.104.209.7"));
        KcaHostPrefetch p = prefetch(1000);
        p.start(HOSTS, true);
        runRounds();
        assertEquals(3, registered.size());
        assertTrue(registered.containsKey("172.32.0.1"));
        assertTrue(registered.containsKey("100.128.0.1"));
        assertTrue(registered.containsKey("203.104.209.7"));
        assertTrue(last().detail, last().detail.startsWith("hosts=1/3 ips=3 "));
    }

    @Test
    public void ipv4Check() {
        assertTrue(KcaHostPrefetch.isIpv4("0.0.0.0"));
        assertTrue(KcaHostPrefetch.isIpv4("255.255.255.255"));
        assertFalse(KcaHostPrefetch.isIpv4(""));
        assertFalse(KcaHostPrefetch.isIpv4(null));
        assertFalse(KcaHostPrefetch.isIpv4("01.2.3.4"));
        assertFalse(KcaHostPrefetch.isIpv4("1.2.3.4 "));
        assertFalse(KcaHostPrefetch.isIpv4("::1"));
    }
}
