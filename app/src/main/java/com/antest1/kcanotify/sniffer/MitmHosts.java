package com.antest1.kcanotify.sniffer;

/** The option that tells the MITM addon which hosts to decrypt; the others pass through untouched. */
public final class MitmHosts {
    private static final String KC_HOSTS = "\\.kancolle-server\\.com";

    private MitmHosts() {}

    /**
     * The game servers, and the given hosts with their subdomains. The addon matches the pattern
     * on the SNI or the Host header, as "host:port", and splits its options on spaces.
     */
    public static String allowHostsOption(String[] extraHosts) {
        StringBuilder sb = new StringBuilder("--allow-hosts ");
        if (extraHosts == null || extraHosts.length == 0) return sb.append(KC_HOSTS).append(':').toString();
        sb.append('(').append(KC_HOSTS);
        for (String host : extraHosts) {
            sb.append("|(^|\\.)").append(host.replace(".", "\\."));
        }
        return sb.append("):").toString();
    }
}
