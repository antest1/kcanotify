package com.antest1.kcanotify.sniffer;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Stops the sniffer when the HTTPS capture addon does not start its proxy in time. Until then the
 * game's connections go to a proxy that is not there, so the game cannot reach its servers.
 */
public final class MitmStartWatch {
    public static final long TIMEOUT_MS = 30_000;
    public static final String CAUSE_MITM_START_TIMEOUT = "mitm_start_timeout";

    public interface Scheduler {
        void schedule(Runnable task, long delayMs);
    }

    private final KcaSnifferLog log;
    private final Scheduler scheduler;
    // each start replaces the check of the one before
    private final AtomicLong generation = new AtomicLong();

    public MitmStartWatch(KcaSnifferLog log, Scheduler scheduler) {
        this.log = log;
        this.scheduler = scheduler;
    }

    /** Called when the addon is bound; the check runs once, unless another start or cancel comes. */
    public void start(Runnable onTimeout) {
        long current = generation.incrementAndGet();
        scheduler.schedule(() -> {
            if (generation.get() != current) return;
            SnifferSnapshot s = log.snapshot();
            if (!s.sessionOpen || !KcaSnifferLog.MODE_MITM.equals(s.mode)
                    || s.mitmStage == KcaSnifferLog.MitmStage.RUNNING) return;
            log.event(KcaSnifferLog.Level.ERROR, CAUSE_MITM_START_TIMEOUT, "stage=" + s.mitmStage.key);
            log.noteStopCause(CAUSE_MITM_START_TIMEOUT);
            onTimeout.run();
        }, TIMEOUT_MS);
    }

    public void cancel() {
        generation.incrementAndGet();
    }
}
