package com.antest1.kcanotify.sniffer;

import com.antest1.kcanotify.sniffer.KcaSnifferLog.Counter;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * The text a user sends to the developer: a short summary that also reads well in a screenshot,
 * and the log file. Item names are in the user's language; values and codes stay in English, so
 * the developer reads any language the same way.
 */
public final class SnifferReport {
    /** What the snapshot does not hold, read by the caller. */
    public static final class Info {
        public String appVersion = "";
        public String android = "";
        public String model = "";
        /** "off", "auto" or "on"; null when unknown. */
        public String privateDns;
        public boolean vpnPermission;
        public String addonVersion = "";
        public long pageSize;
    }

    // label keys, looked up in the user's language by the caller
    public static final String[] LABEL_KEYS = {
            "title", "verdict", "mode", "game", "official", "other", "private_dns", "vpn_permission",
            "https", "service", "addon", "connected", "running", "page", "on_for", "reloads",
            "last_delivery", "none", "server", "prefetch", "requests", "responses", "delivered",
            "undelivered", "recent", "last_stop",
    };

    /** Files kept in the folder of sent logs. */
    public static final int KEEP_FILES = 5;
    private static final String FILE_PREFIX = "sniffer_";

    private SnifferReport() {}

    /** e.g. "[Kcanotify] Sniffer inquiry · svc_off · 3.2r2" */
    public static String subject(String title, SnifferVerdict v, String appVersion) {
        return "[Kcanotify] " + title + " · " + v.fullCode() + " · " + appVersion;
    }

    public static String fileName(long now) {
        return FILE_PREFIX + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date(now)) + ".txt";
    }

    /** The sent logs to delete so that the newest {@code keep} stay; other files are left alone. */
    public static List<String> filesToDelete(List<String> names, int keep) {
        List<String> logs = new ArrayList<>();
        for (String name : names) {
            if (name.startsWith(FILE_PREFIX) && name.endsWith(".txt")) logs.add(name);
        }
        // the time in the name sorts as text
        Collections.sort(logs, Collections.reverseOrder());
        return logs.size() <= keep ? new ArrayList<>() : new ArrayList<>(logs.subList(keep, logs.size()));
    }

    public static String summary(SnifferSnapshot s, SnifferVerdict v, SnifferVerdict.Env env, Info info,
                                 Function<String, String> label) {
        List<String> lines = new ArrayList<>();
        lines.add(label.apply("title") + " · " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(s.now)));
        lines.add(label.apply("verdict") + " " + v.fullCode() + " · " + info.appVersion
                + " · Android " + info.android + " · " + info.model);

        String mode = env.passiveMode ? "passive" : s.sessionOpen ? s.mode.toUpperCase(Locale.US) : "off";
        lines.add(label.apply("mode") + " " + mode
                + " · " + label.apply("game") + " " + label.apply(env.officialApp ? "official" : "other")
                + " · " + label.apply("private_dns") + " " + (info.privateDns == null ? "-" : info.privateDns));
        lines.add(label.apply("vpn_permission") + " " + ox(info.vpnPermission)
                + " · " + label.apply("https") + " " + ox(env.httpsSetting)
                + " · " + label.apply("service") + " " + ox(env.serviceOn));

        boolean mitm = s.sessionOpen ? KcaSnifferLog.MODE_MITM.equals(s.mode) : env.httpsSetting;
        if (mitm) {
            String addon = info.addonVersion == null || info.addonVersion.isEmpty() ? "-" : info.addonVersion;
            lines.add(label.apply("addon") + " " + addon
                    + " · " + label.apply("connected") + " " + ox(s.mitmStage.ordinal() >= KcaSnifferLog.MitmStage.CONNECTED.ordinal())
                    + " · " + label.apply("running") + " " + ox(s.mitmStage == KcaSnifferLog.MitmStage.RUNNING)
                    + " · " + label.apply("page") + " " + (info.pageSize / 1024) + "K");
        }

        String onFor = s.sessionOpen ? KcaSnifferLog.formatDuration(s.now - s.sessionStart) : "-";
        String lastDelivery = s.lastDispatched == 0 ? label.apply("none") : KcaSnifferLog.formatClock(s.lastDispatched);
        lines.add(label.apply("on_for") + " " + onFor
                + " · " + label.apply("reloads") + " " + s.get(Counter.RELOADS)
                + " · " + label.apply("last_delivery") + " " + lastDelivery);

        String prefetch = s.prefetchHostsOk < 0 ? "-" : s.prefetchHostsOk + "/" + s.prefetchHostsTotal;
        lines.add(label.apply("server") + " " + ox(s.kcServerSeenTime != 0)
                + " (" + env.knownServers + ") · " + label.apply("prefetch") + " " + prefetch);

        StringBuilder dropped = new StringBuilder();
        appendCount(dropped, "svc_gone", s.get(Counter.DROPPED_SVC_GONE));
        appendCount(dropped, "svc_off", s.get(Counter.DROPPED_SVC_OFF));
        appendCount(dropped, "no_handler", s.get(Counter.DROPPED_NO_HANDLER));
        lines.add(label.apply("requests") + " " + s.get(Counter.REQ_TOTAL)
                + " · " + label.apply("responses") + " " + s.get(Counter.RES_TOTAL)
                + " · " + label.apply("delivered") + " " + s.get(Counter.DISPATCHED)
                + (dropped.length() == 0 ? "" : " (" + label.apply("undelivered") + " " + dropped + ")"));

        StringBuilder recent = new StringBuilder();
        int n = 0;
        for (KcaSnifferLog.Entry e : s.recent) {
            if (e.code.equals("vpn_cmd")) continue;
            if (recent.length() > 0) recent.append(" · ");
            recent.append(e.code).append(' ').append(KcaSnifferLog.formatClock(e.time));
            if (++n == 2) break;
        }
        lines.add(label.apply("recent") + " " + (recent.length() == 0 ? "-" : recent.toString()));

        if (s.lastStopCause != null) {
            lines.add(label.apply("last_stop") + " " + s.lastStopCause + " " + KcaSnifferLog.formatClock(s.lastStopTime)
                    + " (" + KcaSnifferLog.formatDuration(s.lastStopDuration) + ")");
        }
        return String.join("\n", lines);
    }

    private static String ox(boolean b) {
        return b ? "O" : "X";
    }

    private static void appendCount(StringBuilder sb, String name, long count) {
        if (count == 0) return;
        if (sb.length() > 0) sb.append(", ");
        sb.append(name).append(' ').append(count);
    }

    /** The log file: the summary, the checks, every counter, the log, and recent sniffer errors. */
    public static String logFile(String summary, List<String> checks, SnifferSnapshot s,
                                 List<String> logLines, List<String> errorRows) {
        StringBuilder sb = new StringBuilder();
        sb.append(summary).append("\n\n== checks ==\n");
        for (String c : checks) sb.append(c).append('\n');
        sb.append("\n== counters ==\n");
        for (Counter c : Counter.values()) sb.append(c.key).append(' ').append(s.get(c)).append('\n');
        sb.append("\n== log (oldest first) ==\n");
        for (String line : logLines) sb.append(line).append('\n');
        sb.append("\n== recent sniffer errors ==\n");
        if (errorRows.isEmpty()) sb.append("-\n");
        for (String row : errorRows) sb.append(row).append('\n');
        return sb.toString();
    }
}
