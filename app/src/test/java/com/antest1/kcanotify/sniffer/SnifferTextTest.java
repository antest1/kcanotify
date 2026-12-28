package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class SnifferTextTest {
    private final Map<String, String> labels = new HashMap<>();

    @Test
    public void hidesApiToken() {
        assertEquals("api_verno=1&api_token=***&x=2",
                SnifferText.sanitize("api_verno=1&api_token=abcdef0123&x=2", labels));
    }

    @Test
    public void hidesApiTokenInOtherForms() {
        assertEquals("api%5Ftoken=***&api%5Fverno=1",
                SnifferText.sanitize("api%5Ftoken=abcdef0123&api%5Fverno=1", labels));
        assertEquals("API_TOKEN=***", SnifferText.sanitize("API_TOKEN=abcdef0123", labels));
        assertEquals("api_token%3D***", SnifferText.sanitize("api_token%3Dabcdef0123", labels));
        assertEquals("api_token = ***", SnifferText.sanitize("api_token = abcdef0123", labels));
        assertEquals("{\"api_token\":\"***\",\"a\":1}",
                SnifferText.sanitize("{\"api_token\":\"abcdef0123\",\"a\":1}", labels));
        assertEquals("{'api_token': '***'}", SnifferText.sanitize("{'api_token': 'abcdef0123'}", labels));
        assertEquals("no api_token here", SnifferText.sanitize("no api_token here", labels));
    }

    @Test
    public void writesGameServerAddressesAsLabels() {
        labels.put("203.104.209.7", "w05o");
        assertEquals("connect to w05o:443 failed",
                SnifferText.sanitize("connect to 203.104.209.7:443 failed", labels));
        assertEquals("server w05o", SnifferText.sanitize("server w05o.kancolle-server.com", labels));
        assertEquals("server W05O", SnifferText.sanitize("server W05O.KANCOLLE-SERVER.COM", labels));
    }

    @Test
    public void hidesOtherAddresses() {
        assertEquals("from [ip] to [ip]", SnifferText.sanitize("from 10.1.10.1 to 8.8.8.8", labels));
        assertEquals("peer [ip] closed", SnifferText.sanitize("peer 2001:db8::1 closed", labels));
        assertEquals("peer [ip] closed", SnifferText.sanitize("peer fe80:0:0:0:0:0:0:1 closed", labels));
        // with a port, as a socket address is written
        assertEquals("connect to /[ip]:443 failed",
                SnifferText.sanitize("connect to /2001:db8:0:0:0:0:0:1:443 failed", labels));
        // at the end of a sentence, too
        assertEquals("could not connect to [ip].", SnifferText.sanitize("could not connect to 10.1.10.1.", labels));
        assertEquals("version 1.2.3.4.5", SnifferText.sanitize("version 1.2.3.4.5", labels));
    }

    @Test
    public void keepsTimesAndPorts() {
        assertEquals("at 21:41:12 port 443", SnifferText.sanitize("at 21:41:12 port 443", labels));
        assertFalse(SnifferText.isIpv6("21:41:12"));
        assertTrue(SnifferText.isIpv6("2001:db8::1"));
    }

    @Test
    public void cutsLongText() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 300; i++) sb.append('a');
        assertEquals(SnifferText.MAX_LENGTH, SnifferText.sanitize(sb.toString(), labels).length());
    }

    @Test
    public void keepsOneLine() {
        assertEquals("a  b", SnifferText.sanitize("a\r\nb", labels));
    }

    @Test
    public void hostLabels() {
        assertEquals("w05o", SnifferText.hostLabel("w05o.kancolle-server.com"));
        assertNull(SnifferText.hostLabel("example.com"));
        assertNull(SnifferText.hostLabel(".kancolle-server.com"));
    }

    @Test
    public void numbersOnly() {
        assertEquals("12,5", SnifferText.numbersOnly("tun 12 read error 5: I/O error"));
        assertEquals("", SnifferText.numbersOnly(null));
    }
}
