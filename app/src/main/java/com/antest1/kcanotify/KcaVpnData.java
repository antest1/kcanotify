package com.antest1.kcanotify;


import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;

import com.antest1.kcanotify.sniffer.KcaHostPrefetch;
import com.antest1.kcanotify.sniffer.KcaSnifferLog;
import com.google.common.net.InetAddresses;
import com.google.gson.JsonObject;

import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.antest1.kcanotify.KcaConstants.KCA_API_VPN_DATA_ERROR;
import static com.antest1.kcanotify.KcaUtils.byteArrayToHex;
import static com.antest1.kcanotify.KcaUtils.getStringFromException;
import static com.antest1.kcanotify.KcaUtils.gzipdecompress;

public class KcaVpnData {
    private static final String kcHostPostfix = ".kancolle-server.com";
    public static Handler handler;

    public static final int REQUEST = 1;
    public static final int RESPONSE = 2;
    // a connection opened through the tunnel: counted, and in TLS mode sent to the addon on a match
    public static final int CONNECT = 3;

    private static final String HTTP_HEADER_END = "\r\n\r\n";

    // ooi-based connector ips
    private static String[] kcaExtServiceList = {
            "104.27.146.101",
            "104.27.147.101",
            "120.194.85.200",
            "104.31.72.227",
            "104.31.73.227",
            "125.46.39.225"
    };

    // also written by the address prefetch thread
    private static Set<String> prefixCheckList = ConcurrentHashMap.newKeySet();
    private static ExecutorService executorService = Executors.newSingleThreadExecutor();
    private static volatile Set<InetAddress> dnsServers = Collections.emptySet();
    // a request that gets no response (the network went away, the game closed) is dropped then
    private static final long REQUEST_EXPIRY_MS = 2 * 60 * 1000L;
    // requests waiting for their response, by the timestamp of the native code or the addon;
    // the tunnel and the addon threads add them, the main thread clears them
    private static final Map<Long, PendingRequest> pendingRequests = new ConcurrentHashMap<>();

    private static final class PendingRequest {
        final String uri;
        final byte[] body;
        final long time;

        PendingRequest(String uri, byte[] body, long time) {
            this.uri = uri;
            this.body = body;
            this.time = time;
        }
    }

    public static void setHandler(Handler h) {
        handler = h;
    }

    public static void initVpnDataQueue() {
        pendingRequests.clear();
    }

    public static void setExternalFilter(boolean use_ext) {
        if (use_ext) {
            try {
                String[] ooi_addresses = {"ooi.moe", "cn.kcwiki.org", "kancolle.su"};
                for (String ooi: ooi_addresses) {
                    String[] ooi_ip = KcaUtils.getIpAddress(ooi);
                    prefixCheckList.addAll(Arrays.asList(ooi_ip));
                }
            } catch (Exception e) {
                for (String ooi: kcaExtServiceList) {
                    String[] ooi_ip = KcaUtils.getIpAddress(ooi);
                    prefixCheckList.addAll(Arrays.asList(ooi_ip));
                }
            }
        }
        Log.e("KCA", prefixCheckList.toString());
    }

    // Called from native code
    public static void registerKcaServer(byte[] host, byte[] addr) {
        String hoststr = new String(host);
        String addrstr = new String(addr);
        Log.e("KCAD", "registerKcaServer "+ hoststr + ": " + addrstr + " - " + hoststr.contains(kcHostPostfix));
        if (hoststr.contains(kcHostPostfix)) {
            KcaSnifferLog log = KcaSnifferLog.get();
            // the game looks its server up again and again: only a new address counts
            if (prefixCheckList.add(addrstr)) log.count(KcaSnifferLog.Counter.DNS_REGISTERED);
            log.putLabel(addrstr, hoststr);
        }
    }

    // for the sniffer status: the game server addresses known so far
    public static int knownServerCount() {
        return prefixCheckList.size();
    }

    // an address of a game server from the prefetch; only IPv4, as the list is matched by prefix
    public static void registerPrefetched(String ip, String host) {
        if (!KcaHostPrefetch.isIpv4(ip)) return;
        prefixCheckList.add(ip);
        KcaSnifferLog.get().putLabel(ip, host);
    }

    // Called from native code
    public static int containsKcaServer(int type, byte[] source, byte[] target, byte[] head) {
        String saddrstr = new String(source);
        String taddrstr = new String(target);

        if (type == REQUEST) {
            if (prefixCheckList.contains(taddrstr)) {
                return 1;
            } else if (head != null) { // detect kcs host from request header (as backup)
                String headstr = (new String(head)).split(HTTP_HEADER_END)[0];
                if (headstr.contains("Host: ") && headstr.contains(kcHostPostfix + "\r\n")) {
                    Log.e("KCAD", "kcs detected: " + taddrstr);
                    prefixCheckList.add(taddrstr);
                    KcaSnifferLog log = KcaSnifferLog.get();
                    log.count(KcaSnifferLog.Counter.HOST_HEADER_DETECTED);
                    log.putLabel(taddrstr, getHostHeader(headstr));
                    return 1;
                }
            }
            for (String prefix: prefixCheckList) {
                if (taddrstr.startsWith(prefix)) return 1;
            }
        } else if (type == CONNECT) {
            boolean matched = matchesServer(taddrstr);
            try {
                if (matched || !isDnsServer(taddrstr)) KcaSnifferLog.get().connection(matched);
            } catch (RuntimeException e) {
                // an exception here would stay pending in the native code
                Log.w("KCAD", "connection count: " + e);
            }
            return matched ? 1 : 0;
        } else if (type == RESPONSE) {
            if (prefixCheckList.contains(saddrstr)) return 1;
            for (String prefix: prefixCheckList) {
                if (saddrstr.startsWith(prefix)) return 1;
            }
        }
        return 0;
    }

    // the DNS servers of the tunnel: the system checks them for Private DNS (DNS over TLS) through
    // the VPN even while the game is closed, so a connection to one is no traffic of the game app
    public static void setDnsServers(Collection<InetAddress> servers) {
        dnsServers = new HashSet<>(servers);
    }

    private static boolean isDnsServer(String addr) {
        Set<InetAddress> servers = dnsServers;
        if (servers.isEmpty()) return false;
        try {
            // parsed without a lookup; the native code gives a numeric address
            return servers.contains(InetAddresses.forString(addr));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean matchesServer(String addr) {
        if (prefixCheckList.contains(addr)) return true;
        for (String prefix: prefixCheckList) {
            if (addr.startsWith(prefix)) return true;
        }
        return false;
    }

    // Called from native code
    public static void getDataFromNative(byte[] data, int size, int type, byte[] source, byte[] target, int sport, int tport, long tstamp) {
        String requestUri = "";
        byte[] requestData = new byte[]{};
        byte[] responseData = new byte[]{};
        KcaSnifferLog log = KcaSnifferLog.get();

        try {
            if (source != null && target != null) {
                String saddrstr = new String(source);
                String taddrstr = new String(target);
                Log.d("KCAV", KcaUtils.format("getDataFromNative[%d] %s:%d => %s:%d (%d)", type, saddrstr, sport, taddrstr, tport, size));
            } else {
                Log.d("KCAV", KcaUtils.format("getDataFromNative[%d] %d MitM %d => %d (%d)", type, tstamp, sport, tport, size));
            }

            if (type == REQUEST) {
                log.request();
                requestData = data;
                String requestDataStr = new String(requestData);
                if (requestDataStr.contains(HTTP_HEADER_END)) {
                    String[] requestHeaderBody = requestDataStr.split(HTTP_HEADER_END, 2);
                    String[] requestHeaders = requestHeaderBody[0].split("\r\n");
                    requestUri = getApiUriPath(requestHeaders[0].split(" ")[1]);
                    if (checkKcVersion(requestUri) || checkKcApi(requestUri)) {
                        if (checkKcApi(requestUri)) log.apiRequest();
                        byte[] requestBody = requestHeaderBody[1].getBytes();
                        long now = SystemClock.elapsedRealtime();
                        expireRequests(log, now);
                        pendingRequests.put(tstamp, new PendingRequest(requestUri, requestBody, now));
                    }
                }
            } else if (type == RESPONSE) {
                log.count(KcaSnifferLog.Counter.RES_TOTAL);
                log.gameTraffic("response");
                responseData = data;
                String responseDataStr = new String(data);
                if (responseDataStr.contains(HTTP_HEADER_END)) {
                    String[] responseHeaderBody = responseDataStr.split(HTTP_HEADER_END, 2);
                    String[] responseHeaders = responseHeaderBody[0].split("\r\n");
                    int responseBodyIndex = responseHeaderBody[0].length() + 4;

                    String contentType = "(none)";
                    boolean isGzipped = false;
                    long serverTime = -1;
                    for (String line : responseHeaders) {
                        String lineLower = line.toLowerCase();
                        if (lineLower.startsWith("content-type")) {
                            contentType = lineLower.replace("content-type:", "").trim();
                        }
                        if (lineLower.startsWith("content-encoding")) {
                            isGzipped = lineLower.contains("gzip");
                        }
                        if (lineLower.startsWith("date:")) {
                            serverTime = KcaUtils.parseHttpDate(line.substring("date:".length()));
                        }
                    }

                    // use only text/plain api responses (do not process resources)
                    byte[] responseBody = new byte[]{};
                    if (contentType.equals("text/plain")) {
                        responseBody = Arrays.copyOfRange(data, responseBodyIndex, data.length);
                        if (responseBody.length > 0 && isGzipped) {
                            responseBody = decompressGzipData(responseBody);
                        }
                    }

                    PendingRequest pending = pendingRequests.get(tstamp);
                    if (pending == null) {
                        // resources are not kept as requests: count only the API-like responses
                        if (contentType.equals("text/plain")) log.count(KcaSnifferLog.Counter.RES_UNMATCHED);
                    } else {
                        requestUri = pending.uri;
                        Log.d("KCAV", KcaUtils.format("%d %s", tstamp, requestUri));
                        byte[] requestBody = pending.body;

                        if (checkKcVersion(requestUri) || checkKcApi(requestUri)) {
                            if (checkKcApi(requestUri) && !contentType.equals("text/plain")) {
                                log.count(KcaSnifferLog.Counter.RES_NOT_TEXT);
                            }
                            KcaHandler k = new KcaHandler(
                                    handler, requestUri, requestBody, responseBody, false)
                                    .fromSniffer().withServerTime(serverTime);
                            executorService.execute(k);
                            pendingRequests.remove(tstamp, pending);
                        }
                    }
                } else if (tstamp != 0 && pendingRequests.containsKey(tstamp)) {
                    // an API response of the addon without a header; resources come empty on
                    // purpose, and VPN mode gets the following segments of a response here
                    log.count(KcaSnifferLog.Counter.RES_EMPTY);
                }
            }
        } catch (Exception e) {
            log.count(KcaSnifferLog.Counter.PARSE_EXCEPTION);
            e.printStackTrace();
            String error_uri = KCA_API_VPN_DATA_ERROR;
            String empty_request = "";
            JsonObject error_data = new JsonObject();
            error_data.addProperty("error", getStringFromException(e));
            error_data.addProperty("uri", requestUri);
            error_data.addProperty("request", new String(requestData));
            String responseDataStr = byteArrayToHex(responseData);
            if (responseDataStr.length() > 240) {
                error_data.addProperty("response", responseDataStr.substring(0, 240));
            } else {
                error_data.addProperty("response", responseDataStr);
            }
            KcaHandler k = new KcaHandler(
                    handler, error_uri,
                    empty_request.getBytes(),error_data.toString().getBytes(), false).fromSniffer();
            executorService.execute(k);
            Log.e("KCA", getStringFromException(e));
        }
    }

    private static void expireRequests(KcaSnifferLog log, long now) {
        for (Map.Entry<Long, PendingRequest> e : pendingRequests.entrySet()) {
            if (now - e.getValue().time > REQUEST_EXPIRY_MS && pendingRequests.remove(e.getKey(), e.getValue())) {
                log.count(KcaSnifferLog.Counter.REQ_EXPIRED);
            }
        }
    }

    // the host of the "Host:" line, for the log label of the address
    private static String getHostHeader(String header) {
        for (String line : header.split("\r\n")) {
            if (line.startsWith("Host: ")) return line.substring(6).trim();
        }
        return null;
    }

    private static boolean checkKcVersion(String uri) {
        return uri != null && (uri.contains("/kca/version") || uri.contains("/kcs2/version"));
    }

    private static boolean checkKcApi(String uri) {
        return uri != null && uri.contains("/kcsapi/api_");
    }

    private static String getApiUriPath(String uri) {
        if (uri.startsWith("http")) {
            try {
                return (new URL(uri)).getPath();
            } catch (MalformedURLException e) {
                return uri;
            }
        } else {
            return uri;
        }
    }

    private static byte[] decompressGzipData(byte[] data) {
        try {
            return gzipdecompress(data);
        } catch (Exception e) {
            KcaSnifferLog.get().count(KcaSnifferLog.Counter.GZIP_FAILED);
            String hex = byteArrayToHex(data);
            if (hex.length() > 256) hex = hex.substring(0, 256);
            Log.e("KCA", "data: " + hex);
            Log.e("KCA", getStringFromException(e));
            return data;
        }
    }
}
