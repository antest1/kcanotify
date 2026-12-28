package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.regex.Pattern;

public class MitmHostsTest {
    private static final String[] EXTRA = {"ooi.moe", "cn.kcwiki.org"};

    // as the addon does: the options split on spaces, the pattern searched in "host:port"
    private static boolean allowed(String option, String hostPort) {
        String[] parts = option.split("\\s+");
        assertEquals(2, parts.length);
        assertEquals("--allow-hosts", parts[0]);
        return Pattern.compile(parts[1], Pattern.CASE_INSENSITIVE).matcher(hostPort).find();
    }

    @Test
    public void onlyGameServersWithoutExtraHosts() {
        String option = MitmHosts.allowHostsOption(new String[0]);
        assertEquals("--allow-hosts \\.kancolle-server\\.com:", option);
        assertEquals(option, MitmHosts.allowHostsOption(null));
        assertTrue(allowed(option, "w05o.kancolle-server.com:443"));
        assertFalse(allowed(option, "ooi.moe:443"));
        assertFalse(allowed(option, "203.104.209.7:443"));
    }

    @Test
    public void extraHostsAndTheirSubdomains() {
        String option = MitmHosts.allowHostsOption(EXTRA);
        assertTrue(allowed(option, "w05o.kancolle-server.com:443"));
        assertTrue(allowed(option, "ooi.moe:443"));
        assertTrue(allowed(option, "www.ooi.moe:80"));
        assertTrue(allowed(option, "CN.KCWIKI.ORG:443"));
    }

    @Test
    public void otherHostsStayOut() {
        String option = MitmHosts.allowHostsOption(EXTRA);
        assertFalse(allowed(option, "example.com:443"));
        assertFalse(allowed(option, "notooi.moe:443"));
        assertFalse(allowed(option, "ooi.moe.example.com:443"));
        assertFalse(allowed(option, "ooixmoe:443"));
        assertFalse(allowed(option, "203.104.209.7:443"));
    }
}
