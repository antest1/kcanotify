package com.antest1.kcanotify.sniffer;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Filters for text that goes into the sniffer diagnostics log.
 * Free-form text (addon messages, native exit reasons) can hold tokens, addresses and host names,
 * so it goes through {@link #sanitize} before it is stored, and only digits leave the device.
 */
public final class SnifferText {
    public static final int MAX_LENGTH = 200;
    public static final String KC_HOST_POSTFIX = ".kancolle-server.com";

    // the name as it is or URL-encoded, in a query (= or %3D) or in JSON (":")
    private static final Pattern TOKEN = Pattern.compile(
            "(?i)(api(?:_|%5F)token)(\\s*(?:=|%3D)\\s*|[\"']?\\s*:\\s*[\"']?)[^&\\s\"',}]*");
    private static final Pattern KC_HOST = Pattern.compile("(?i)([A-Za-z0-9-]+)\\.kancolle-server\\.com");
    private static final Pattern IPV4 = Pattern.compile("(?<!\\d|\\d\\.)(?:\\d{1,3}\\.){3}\\d{1,3}(?!\\d|\\.\\d)");
    private static final Pattern IPV6 = Pattern.compile(
            "(?<![0-9A-Fa-f:.])[0-9A-Fa-f]{0,4}(?::[0-9A-Fa-f]{0,4}){2,8}(?![0-9A-Fa-f:])");
    private static final Pattern HEX_LETTER = Pattern.compile("[A-Fa-f]");
    private static final Pattern NUMBER = Pattern.compile("-?\\d+");

    private SnifferText() {}

    /**
     * Filter for the on-device log: hides api_token values, writes game server host names and
     * addresses as their labels (e.g. w05o), other addresses as [ip], and cuts the text short.
     */
    public static String sanitize(String text, Map<String, String> labels) {
        if (text == null) return "";
        String s = TOKEN.matcher(text).replaceAll("$1$2***");
        s = KC_HOST.matcher(s).replaceAll("$1");
        s = replaceIpv4(s, labels);
        s = replaceIpv6(s, labels);
        s = s.replace('\n', ' ').replace('\r', ' ').trim();
        if (s.length() > MAX_LENGTH) s = s.substring(0, MAX_LENGTH);
        return s;
    }

    private static String replaceIpv4(String s, Map<String, String> labels) {
        Matcher m = IPV4.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(label(m.group(), labels)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String replaceIpv6(String s, Map<String, String> labels) {
        Matcher m = IPV6.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String candidate = m.group();
            String replacement;
            if (colons(candidate) == 8 && !candidate.contains("::")) {
                // all eight groups and a port, as a socket address is written
                int port = candidate.lastIndexOf(':');
                replacement = label(candidate.substring(0, port), labels) + candidate.substring(port);
            } else {
                replacement = isIpv6(candidate) ? label(candidate, labels) : candidate;
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    // times like 21:41:12 have colons too; an address has "::", a hex letter or more groups
    static boolean isIpv6(String candidate) {
        if (candidate.contains("::")) return true;
        if (HEX_LETTER.matcher(candidate).find()) return true;
        return colons(candidate) >= 5;
    }

    private static int colons(String text) {
        int colons = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ':') colons++;
        }
        return colons;
    }

    private static String label(String ip, Map<String, String> labels) {
        String label = labels != null ? labels.get(ip) : null;
        return label != null ? label : "[ip]";
    }

    /** The label of a game server host name (w05o for w05o.kancolle-server.com), or null. */
    public static String hostLabel(String host) {
        if (host == null || !host.endsWith(KC_HOST_POSTFIX)) return null;
        String label = host.substring(0, host.length() - KC_HOST_POSTFIX.length());
        return label.isEmpty() ? null : label;
    }

    /** Only the numbers of a text (e.g. errno values) for Crashlytics, like "12,5". */
    public static String numbersOnly(String text) {
        if (text == null) return "";
        Matcher m = NUMBER.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find() && sb.length() < 40) {
            if (sb.length() > 0) sb.append(',');
            sb.append(m.group());
        }
        return sb.toString();
    }
}
