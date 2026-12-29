package com.antest1.kcanotify.sniffer;

import com.antest1.kcanotify.KcaUtils;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.Arrays;

/**
 * Reads a sniffed HTTP request or response: the parts the sniffer keeps, without counters or
 * the service, so the debug self-test can run it on sample data.
 */
public final class SnifferPacket {
    private static final String HTTP_HEADER_END = "\r\n\r\n";

    private SnifferPacket() {}

    public static final class Request {
        public final String uri;
        public final byte[] body;

        Request(String uri, byte[] body) {
            this.uri = uri;
            this.body = body;
        }

        /** The game API, or the version check: the requests the sniffer keeps for their response. */
        public boolean isKept() {
            return isKcVersion(uri) || isKcApi(uri);
        }

        public boolean isApi() {
            return isKcApi(uri);
        }
    }

    public static final class Response {
        /** Lower case, "(none)" without the header. */
        public final String contentType;
        public final boolean gzipped;
        /** The body of a text response as it came, still compressed; empty for the rest. */
        public final byte[] body;
        /** The Date header in epoch milliseconds, -1 without one. */
        public final long serverTime;

        Response(String contentType, boolean gzipped, byte[] body, long serverTime) {
            this.contentType = contentType;
            this.gzipped = gzipped;
            this.body = body;
            this.serverTime = serverTime;
        }

        /** Only text replies are game data; resources are not read. */
        public boolean isText() {
            return contentType.equals("text/plain");
        }
    }

    /** null without the end of the header, e.g. a later segment of the request. */
    public static Request parseRequest(byte[] data) {
        String text = new String(data);
        if (!text.contains(HTTP_HEADER_END)) return null;
        String[] headerBody = text.split(HTTP_HEADER_END, 2);
        String[] headers = headerBody[0].split("\r\n");
        String uri = apiUriPath(headers[0].split(" ")[1]);
        return new Request(uri, headerBody[1].getBytes());
    }

    /** null without the end of the header, e.g. a later segment, or an empty reply of the addon. */
    public static Response parseResponse(byte[] data) {
        String text = new String(data);
        if (!text.contains(HTTP_HEADER_END)) return null;
        String[] headerBody = text.split(HTTP_HEADER_END, 2);
        String[] headers = headerBody[0].split("\r\n");
        int bodyIndex = headerBody[0].length() + 4;

        String contentType = "(none)";
        boolean gzipped = false;
        long serverTime = -1;
        for (String line : headers) {
            String lower = line.toLowerCase();
            if (lower.startsWith("content-type")) {
                contentType = lower.replace("content-type:", "").trim();
            }
            if (lower.startsWith("content-encoding")) {
                gzipped = lower.contains("gzip");
            }
            if (lower.startsWith("date:")) {
                serverTime = KcaUtils.parseHttpDate(line.substring("date:".length()));
            }
        }
        byte[] body = new byte[]{};
        if (contentType.equals("text/plain")) {
            body = Arrays.copyOfRange(data, bodyIndex, data.length);
        }
        return new Response(contentType, gzipped, body, serverTime);
    }

    public static boolean isKcVersion(String uri) {
        return uri != null && (uri.contains("/kca/version") || uri.contains("/kcs2/version"));
    }

    public static boolean isKcApi(String uri) {
        return uri != null && uri.contains("/kcsapi/api_");
    }

    private static String apiUriPath(String uri) {
        if (uri.startsWith("http")) {
            try {
                return (new URL(uri)).getPath();
            } catch (MalformedURLException e) {
                return uri;
            }
        }
        return uri;
    }
}
