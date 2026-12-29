package com.antest1.kcanotify.sniffer;

import android.content.Context;

import com.antest1.kcanotify.BuildConfig;
import com.antest1.kcanotify.KcaUtils;
import com.antest1.kcanotify.KcaVpnData;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/**
 * Looks up the addresses of the game servers when the sniffer starts in MITM mode, so the game
 * connections go to the addon even when the DNS queries of the game do not pass the tunnel
 * (private DNS). Only the addresses are looked up: nothing is sent to the game servers.
 */
public final class KcaHostPrefetch {
    public static final long WAIT_MS = 3000;
    /** A reload looks the addresses up again only this long after the last success. */
    public static final long MIN_INTERVAL_MS = 10 * 60 * 1000L;

    private static final Pattern IPV4 = Pattern.compile(
            "^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$");

    public interface Resolver {
        /** The IPv4 addresses of the host. */
        List<String> resolve(String host) throws Exception;
    }

    public interface Registrar {
        void register(String ip, String host);
    }

    private final KcaSnifferLog log;
    private final Resolver resolver;
    private final Registrar registrar;
    private final Executor runner;
    private final Executor lookups;
    private final LongSupplier clock;
    private final long waitMs;
    // one round at a time; a round ends after the wait even when lookups still hang
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile long lastSuccess = 0;

    public KcaHostPrefetch(KcaSnifferLog log, Resolver resolver, Registrar registrar,
                           Executor runner, Executor lookups, LongSupplier clock, long waitMs) {
        this.log = log;
        this.resolver = resolver;
        this.registrar = registrar;
        this.runner = runner;
        this.lookups = lookups;
        this.clock = clock;
        this.waitMs = waitMs;
    }

    public static boolean isIpv4(String text) {
        return text != null && IPV4.matcher(text).matches();
    }

    /**
     * An IPv4 address on the internet. A filtering or captive-portal DNS can answer with a local
     * address; the list is matched by prefix, so such an answer would catch other connections.
     */
    static boolean isPublicIpv4(String text) {
        if (!isIpv4(text)) return false;
        String[] parts = text.split("\\.");
        int a = Integer.parseInt(parts[0]);
        int b = Integer.parseInt(parts[1]);
        if (a == 0 || a == 10 || a == 127 || a >= 224) return false; // this, private, loopback, multicast
        if (a == 100 && b >= 64 && b < 128) return false; // shared (carrier NAT)
        if (a == 169 && b == 254) return false; // link-local
        if (a == 172 && b >= 16 && b < 32) return false; // private
        return !(a == 192 && b == 168); // private
    }

    /**
     * Starts a round in the background. Without force it is skipped when the last success is
     * recent. A round still running is not started twice. Returns whether a round started.
     */
    public boolean start(List<String> hosts, boolean force) {
        if (hosts.isEmpty()) return false;
        if (!force && lastSuccess != 0 && clock.getAsLong() - lastSuccess < MIN_INTERVAL_MS) return false;
        if (!running.compareAndSet(false, true)) return false;
        try {
            runner.execute(() -> {
                try {
                    runRound(hosts);
                } finally {
                    running.set(false);
                }
            });
        } catch (RuntimeException e) {
            running.set(false);
            return false;
        }
        return true;
    }

    private void runRound(List<String> hosts) {
        long start = clock.getAsLong();
        CountDownLatch done = new CountDownLatch(hosts.size());
        AtomicInteger hostsOk = new AtomicInteger();
        AtomicInteger ips = new AtomicInteger();
        // results that come after the wait are still registered, only not counted
        AtomicBoolean counting = new AtomicBoolean(true);
        for (String host : hosts) {
            lookups.execute(() -> {
                try {
                    int found = 0;
                    for (String ip : resolver.resolve(host)) {
                        if (!isPublicIpv4(ip)) continue;
                        registrar.register(ip, host);
                        found++;
                    }
                    if (found > 0 && counting.get()) {
                        hostsOk.incrementAndGet();
                        ips.addAndGet(found);
                    }
                } catch (Exception ignored) {
                    // counted as a failed host
                } finally {
                    done.countDown();
                }
            });
        }
        try {
            done.await(waitMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        counting.set(false);
        int ok = hostsOk.get();
        if (ok > 0) lastSuccess = clock.getAsLong();
        log.prefetchDone(ok, hosts.size(), ips.get(), clock.getAsLong() - start);
    }

    // ---- Android ----

    private static volatile KcaHostPrefetch instance;
    private static volatile List<String> hostList;

    public static KcaHostPrefetch get() {
        KcaHostPrefetch p = instance;
        if (p == null) {
            synchronized (KcaHostPrefetch.class) {
                if (instance == null) {
                    instance = new KcaHostPrefetch(KcaSnifferLog.get(), KcaHostPrefetch::resolveIpv4,
                            KcaVpnData::registerPrefetched, daemonPool("sniffer-prefetch"),
                            daemonPool("sniffer-lookup"), System::currentTimeMillis, WAIT_MS);
                }
                p = instance;
            }
        }
        return p;
    }

    /** Debug builds: a switch on the status screen to see prefetch_failed. */
    public static final String PREF_DEBUG_SKIP = "sniffer_debug_skip_prefetch";

    /** Looks up the hosts of kc_server_hosts.json. */
    public static boolean start(Context context, boolean force) {
        List<String> hosts = hosts(context);
        if (BuildConfig.DEBUG && KcaUtils.getBooleanPreferences(context, PREF_DEBUG_SKIP)) {
            KcaSnifferLog.get().prefetchDone(0, hosts.size(), 0, 0);
            return false;
        }
        return get().start(hosts, force);
    }

    private static List<String> hosts(Context context) {
        List<String> list = hostList;
        if (list != null) return list;
        List<String> result = new ArrayList<>();
        try (InputStream in = context.getApplicationContext().getAssets().open("kc_server_hosts.json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray rules = root.getAsJsonArray("rules");
            for (JsonElement e : rules) {
                JsonObject rule = e.getAsJsonObject();
                if ("HOST".equals(rule.get("type").getAsString())) result.add(rule.get("value").getAsString());
            }
        } catch (Exception e) {
            result.clear();
        }
        if (result.isEmpty()) {
            // a broken build: without the list the prefetch never runs
            KcaSnifferLog.get().event(KcaSnifferLog.Level.WARN, "kc_hosts_list_failed", "");
            // once per process: the asset does not change
            hostList = Collections.emptyList();
            return hostList;
        }
        list = Collections.unmodifiableList(result);
        hostList = list;
        return list;
    }

    private static List<String> resolveIpv4(String host) throws Exception {
        List<String> result = new ArrayList<>();
        for (InetAddress address : InetAddress.getAllByName(host)) {
            if (address instanceof Inet4Address) result.add(address.getHostAddress());
        }
        return result;
    }

    private static Executor daemonPool(String name) {
        return Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        });
    }
}
