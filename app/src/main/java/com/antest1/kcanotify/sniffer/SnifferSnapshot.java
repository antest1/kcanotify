package com.antest1.kcanotify.sniffer;

import java.util.ArrayList;
import java.util.List;

/** The sniffer's state at one moment, read by the status screen, the main chip and notifications. */
public class SnifferSnapshot {
    public long now;

    public boolean sessionOpen;
    /** The id of the open session, or of the last one; log entries carry it. */
    public long sessionId;
    public long sessionStart;
    public String mode = KcaSnifferLog.MODE_OFF;
    public boolean tunnelDead;
    public String tunnelDeadCause;

    public String lastStopCause;
    public long lastStopTime;
    public long lastStopDuration;
    public boolean lastStopUnexpected;
    /** The addon stage when the last MITM session ended, e.g. "bind"; null for VPN mode. */
    public String lastStopMitmStage;
    public boolean acknowledged = true;
    public long lastNotifyTime;

    public KcaSnifferLog.MitmStage mitmStage = KcaSnifferLog.MitmStage.NONE;
    public long mitmStartTime;
    public long mitmRunningTime;
    public String caState;
    public String mitmAddonVersion;

    public long lastDispatched;
    public long undeliveredSince;
    public long lastGameTraffic;
    public long kcServerSeenTime;
    public long firstApiTime;
    public long problemSince;
    public int problemEpisodes;
    public long lastPassiveTime;
    /** Hosts found in the last address prefetch; -1 before the first one. */
    public int prefetchHostsOk = -1;
    public int prefetchHostsTotal;

    public long[] counters = new long[KcaSnifferLog.Counter.values().length];

    public long get(KcaSnifferLog.Counter c) {
        return counters[c.ordinal()];
    }

    /** Newest first. */
    public List<KcaSnifferLog.Entry> recent = new ArrayList<>();

    /** An unexpected stop the user has not seen on the status screen yet. */
    public boolean hasUnseenUnexpectedStop() {
        return !sessionOpen && lastStopUnexpected && !acknowledged;
    }
}
