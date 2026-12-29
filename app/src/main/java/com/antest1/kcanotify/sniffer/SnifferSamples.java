package com.antest1.kcanotify.sniffer;

import com.antest1.kcanotify.sniffer.KcaSnifferLog.Counter;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Made-up sniffer states for each verdict, for the preview in debug builds: the screen, the
 * summary, the chip and the notification texts can be checked without changing the real state.
 */
public final class SnifferSamples {
    private static final long MIN = 60_000L;

    public static final class Sample {
        public final String name;
        public final SnifferSnapshot snapshot;
        public final SnifferVerdict.Env env;

        Sample(String name, SnifferSnapshot snapshot, SnifferVerdict.Env env) {
            this.name = name;
            this.snapshot = snapshot;
            this.env = env;
        }

        public SnifferVerdict verdict() {
            return SnifferVerdict.of(snapshot, env);
        }
    }

    private SnifferSamples() {}

    public static List<Sample> all(long now) {
        List<Sample> list = new ArrayList<>();
        list.add(new Sample(SnifferVerdict.PASSIVE, off(now), env(e -> e.passiveMode = true)));
        list.add(new Sample(SnifferVerdict.REVOKED, stopped(now, "vpn_revoked", null), env(null)));
        list.add(new Sample(SnifferVerdict.MITM_SETUP, stopped(now, "mitm_ca_missing", null), env(null)));
        list.add(new Sample(SnifferVerdict.MITM_STOPPED + "/running", stopped(now, "mitm_eof", "running"), env(null)));
        list.add(new Sample(SnifferVerdict.MITM_STOPPED + "/bind",
                stopped(now, MitmStartWatch.CAUSE_MITM_START_TIMEOUT, "bind"), env(null)));
        list.add(new Sample(SnifferVerdict.STOPPED_ERROR, stopped(now, "vpn_native_exit", null), env(null)));
        SnifferSnapshot off = off(now);
        off.lastStopCause = KcaSnifferLog.CAUSE_USER_TOGGLE;
        off.lastStopTime = now - 30 * MIN;
        off.lastStopDuration = 52 * MIN;
        list.add(new Sample(SnifferVerdict.OFF, off, env(null)));

        SnifferSnapshot svcOff = traffic(running(now, true), now);
        list.add(new Sample(SnifferVerdict.SVC_OFF, svcOff, env(e -> e.serviceOn = false)));
        list.add(new Sample(SnifferVerdict.NEEDS_RESTART, running(now, false), env(null)));
        SnifferSnapshot vpn = running(now, false);
        list.add(new Sample(SnifferVerdict.NEEDS_HTTPS, vpn, env(e -> e.httpsSetting = false)));
        SnifferSnapshot prefetch = running(now, true);
        prefetch.prefetchHostsOk = 0;
        prefetch.counters[Counter.CONN_TOTAL.ordinal()] = 6;
        list.add(new Sample(SnifferVerdict.PREFETCH_FAILED, prefetch, env(e -> e.knownServers = 0)));
        list.add(new Sample(SnifferVerdict.NO_SERVER, running(now, true), env(null)));
        SnifferSnapshot appOnly = running(now, true);
        appOnly.counters[Counter.CONN_TOTAL.ordinal()] = 6;
        list.add(new Sample(SnifferVerdict.NO_SERVER + " (app traffic)", appOnly, env(null)));
        SnifferSnapshot noData = traffic(running(now, true), now);
        noData.problemSince = now - 5 * MIN;
        noData.counters[Counter.DROPPED_SVC_GONE.ordinal()] = 18;
        list.add(new Sample(SnifferVerdict.NO_DATA, noData, env(null)));
        SnifferSnapshot ok = delivered(traffic(running(now, true), now), now - MIN);
        list.add(new Sample(SnifferVerdict.OK, ok, env(null)));
        list.add(new Sample(SnifferVerdict.WAITING, traffic(running(now, true), now), env(null)));
        SnifferSnapshot idle = delivered(traffic(running(now, true), now - 40 * MIN), now - 40 * MIN);
        list.add(new Sample(SnifferVerdict.IDLE, idle, env(null)));
        return list;
    }

    private interface EnvChange {
        void apply(SnifferVerdict.Env env);
    }

    private static SnifferVerdict.Env env(EnvChange change) {
        SnifferVerdict.Env env = new SnifferVerdict.Env();
        env.serviceOn = true;
        env.httpsSetting = true;
        env.officialApp = true;
        env.knownServers = 21;
        if (change != null) change.apply(env);
        return env;
    }

    private static SnifferSnapshot off(long now) {
        SnifferSnapshot s = new SnifferSnapshot();
        s.now = now;
        return s;
    }

    private static SnifferSnapshot stopped(long now, String cause, String stage) {
        SnifferSnapshot s = off(now);
        s.lastStopCause = cause;
        s.lastStopTime = now - 2 * MIN;
        s.lastStopDuration = 25 * MIN;
        s.lastStopUnexpected = true;
        s.lastStopMitmStage = stage;
        s.acknowledged = false;
        return s;
    }

    private static SnifferSnapshot running(long now, boolean mitm) {
        SnifferSnapshot s = off(now);
        s.sessionOpen = true;
        s.sessionStart = now - 25 * MIN;
        s.mode = mitm ? KcaSnifferLog.MODE_MITM : KcaSnifferLog.MODE_VPN;
        if (mitm) {
            s.mitmStage = KcaSnifferLog.MitmStage.RUNNING;
            s.caState = KcaSnifferLog.CA_INSTALLED;
            s.prefetchHostsOk = 21;
            s.prefetchHostsTotal = 21;
        }
        return s;
    }

    private static SnifferSnapshot traffic(SnifferSnapshot s, long last) {
        s.kcServerSeenTime = s.sessionStart + MIN;
        s.lastGameTraffic = last;
        s.counters[Counter.CONN_TOTAL.ordinal()] = 12;
        s.counters[Counter.CONN_MATCHED.ordinal()] = 10;
        s.counters[Counter.REQ_TOTAL.ordinal()] = 18;
        s.counters[Counter.RES_TOTAL.ordinal()] = 64;
        return s;
    }

    private static SnifferSnapshot delivered(SnifferSnapshot s, long last) {
        s.firstApiTime = s.kcServerSeenTime + MIN;
        s.lastDispatched = last;
        s.counters[Counter.DISPATCHED.ordinal()] = 18;
        return s;
    }

    /**
     * Reads a made-up API request and its gzipped reply as the sniffer does, and tells what came
     * out, so a parse change can be checked on the device without the game.
     */
    public static String packetCheck() {
        String body = "svdata={\"api_result\":1,\"api_result_msg\":\"\u6210\u529f\"}";
        try {
            byte[] request = ("POST /kcsapi/api_port/port HTTP/1.1\r\nHost: example.invalid\r\n"
                    + "Content-Type: application/x-www-form-urlencoded\r\n\r\napi_verno=1&api_port=0")
                    .getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream gz = new ByteArrayOutputStream();
            try (GZIPOutputStream out = new GZIPOutputStream(gz)) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            ByteArrayOutputStream response = new ByteArrayOutputStream();
            response.write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Encoding: gzip\r\n"
                    + "Content-Length: " + gz.size() + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            response.write(gz.toByteArray());

            SnifferPacket.Request req = SnifferPacket.parseRequest(request);
            SnifferPacket.Response res = SnifferPacket.parseResponse(response.toByteArray());
            if (req == null || res == null) return "FAIL no header end: request=" + req + " response=" + res;
            String text = "";
            if (res.body.length > 0) {
                ByteArrayOutputStream plain = new ByteArrayOutputStream();
                try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(res.body))) {
                    byte[] buf = new byte[1024];
                    for (int n; (n = in.read(buf)) > 0; ) plain.write(buf, 0, n);
                }
                text = new String(plain.toByteArray(), StandardCharsets.UTF_8);
            }
            boolean ok = req.isApi() && req.isKept() && "/kcsapi/api_port/port".equals(req.uri)
                    && new String(req.body, StandardCharsets.UTF_8).equals("api_verno=1&api_port=0")
                    && res.isText() && res.gzipped && text.equals(body);
            return (ok ? "OK" : "FAIL")
                    + "\nrequest:  " + req.uri + " api=" + req.isApi() + " body=" + req.body.length + "B"
                    + "\nresponse: " + res.contentType + " gzip=" + res.gzipped + " body=" + res.body.length + "B"
                    + "\ndata:     " + text;
        } catch (IOException | RuntimeException e) {
            return "FAIL " + e;
        }
    }
}
