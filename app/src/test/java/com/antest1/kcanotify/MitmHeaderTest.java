package com.antest1.kcanotify;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import com.antest1.kcanotify.remote_capture.MitmHeader;

import org.junit.Test;

public class MitmHeaderTest {
    @Test
    public void parsesFormat1() {
        MitmHeader h = MitmHeader.parse("1795943287283:44147:http_req:75");
        assertEquals(1795943287283L, h.tstamp);
        assertEquals(44147, h.port);
        assertEquals("http_req", h.msgType);
        assertEquals(75, h.length);
    }

    @Test
    public void parsesFormat2() {
        MitmHeader h = MitmHeader.parse("1795943287283:4:6:44147:http_rep:160");
        assertEquals(1795943287283L, h.tstamp);
        assertEquals(44147, h.port);
        assertEquals("http_rep", h.msgType);
        assertEquals(160, h.length);
    }

    @Test
    public void parsesRunningMessages() {
        assertEquals("running", MitmHeader.parse("1795943287283:0:running:0").msgType);
        assertEquals(0, MitmHeader.parse("1795943287283:4:6:0:running:0").length);
    }

    @Test
    public void rejectsWrongFieldCount() {
        assertThrows(IllegalArgumentException.class, () -> MitmHeader.parse("1795943287283:44147:75"));
        assertThrows(IllegalArgumentException.class, () -> MitmHeader.parse("1:2:3:4:5"));
        assertThrows(IllegalArgumentException.class, () -> MitmHeader.parse("1:4:6:44147:http_rep:160:7"));
    }

    @Test
    public void rejectsNonNumbers() {
        assertThrows(IllegalArgumentException.class, () -> MitmHeader.parse("abc:44147:http_req:75"));
        assertThrows(IllegalArgumentException.class, () -> MitmHeader.parse("1795943287283:44147:http_req:"));
        assertThrows(IllegalArgumentException.class, () -> MitmHeader.parse("1795943287283:4:6:port:http_rep:160"));
    }
}
