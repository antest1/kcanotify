package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class SnifferPacketTest {
    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    public void anApiRequestIsKept() {
        SnifferPacket.Request r = SnifferPacket.parseRequest(
                bytes("POST /kcsapi/api_port/port HTTP/1.1\r\nHost: a\r\n\r\napi_verno=1"));
        assertEquals("/kcsapi/api_port/port", r.uri);
        assertTrue(r.isApi());
        assertTrue(r.isKept());
        assertArrayEquals(bytes("api_verno=1"), r.body);
    }

    @Test
    public void aProxyRequestGivesThePath() {
        SnifferPacket.Request r = SnifferPacket.parseRequest(
                bytes("POST http://a.example/kcsapi/api_start2/getData HTTP/1.1\r\n\r\n"));
        assertEquals("/kcsapi/api_start2/getData", r.uri);
        assertEquals(0, r.body.length);
    }

    @Test
    public void theVersionCheckIsKeptButIsNoApi() {
        SnifferPacket.Request r = SnifferPacket.parseRequest(bytes("GET /kcs2/version.json HTTP/1.1\r\n\r\n"));
        assertTrue(r.isKept());
        assertFalse(r.isApi());
    }

    @Test
    public void aResourceIsNotKept() {
        SnifferPacket.Request r = SnifferPacket.parseRequest(bytes("GET /kcs2/img/a.png HTTP/1.1\r\n\r\n"));
        assertFalse(r.isKept());
    }

    @Test
    public void aSegmentWithoutTheHeaderEndIsSkipped() {
        assertNull(SnifferPacket.parseRequest(bytes("api_verno=1&api_token=x")));
        assertNull(SnifferPacket.parseResponse(bytes("svdata={}")));
        assertNull(SnifferPacket.parseResponse(new byte[0]));
    }

    @Test
    public void aTextResponseKeepsItsBody() {
        SnifferPacket.Response r = SnifferPacket.parseResponse(
                bytes("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Encoding: gzip\r\n\r\nsvdata={}"));
        assertTrue(r.isText());
        assertTrue(r.gzipped);
        assertArrayEquals(bytes("svdata={}"), r.body);
    }

    @Test
    public void theHeaderNamesAreReadInAnyCase() {
        SnifferPacket.Response r = SnifferPacket.parseResponse(
                bytes("HTTP/1.1 200 OK\r\ncontent-type: Text/Plain\r\n\r\nsvdata={}"));
        assertTrue(r.isText());
        assertFalse(r.gzipped);
    }

    @Test
    public void aResourceResponseHasNoBody() {
        SnifferPacket.Response r = SnifferPacket.parseResponse(
                bytes("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\n\r\n\u0089PNG"));
        assertFalse(r.isText());
        assertEquals("image/png", r.contentType);
        assertEquals(0, r.body.length);
    }

    @Test
    public void theDateHeaderIsTheServerTime() {
        SnifferPacket.Response r = SnifferPacket.parseResponse(bytes(
                "HTTP/1.1 200 OK\r\nDate: Sat, 12 Dec 2026 15:00:00 GMT\r\nContent-Type: text/plain\r\n\r\nsvdata={}"));
        assertEquals(1797087600000L, r.serverTime);
        assertEquals(-1, SnifferPacket.parseResponse(bytes("HTTP/1.1 204 No Content\r\n\r\n")).serverTime);
    }

    @Test
    public void aResponseWithoutTypeIsNoText() {
        SnifferPacket.Response r = SnifferPacket.parseResponse(bytes("HTTP/1.1 204 No Content\r\n\r\n"));
        assertEquals("(none)", r.contentType);
        assertFalse(r.isText());
    }

    @Test
    public void theSelfTestPasses() {
        String result = SnifferSamples.packetCheck();
        assertTrue(result, result.startsWith("OK\n"));
    }
}
