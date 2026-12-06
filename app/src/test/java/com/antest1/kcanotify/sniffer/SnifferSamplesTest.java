package com.antest1.kcanotify.sniffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

public class SnifferSamplesTest {
    static final long NOW = 1_700_000_000_000L;

    @Test
    public void eachSampleGivesItsVerdict() {
        Set<String> codes = new HashSet<>();
        for (SnifferSamples.Sample sample : SnifferSamples.all(NOW)) {
            SnifferVerdict v = sample.verdict();
            // the name starts with the code: "mitm_stopped/bind", "no_server (app traffic)"
            assertTrue(sample.name + " -> " + v.fullCode(),
                    sample.name.equals(v.fullCode()) || sample.name.startsWith(v.code + " "));
            codes.add(v.code);
        }
        // every verdict has a sample
        assertEquals(15, codes.size());
    }
}
