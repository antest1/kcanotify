/*
 * This file is part of PCAPdroid.
 *
 * PCAPdroid is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * PCAPdroid is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with PCAPdroid.  If not, see <http://www.gnu.org/licenses/>.
 *
 * Copyright 2022-24 - Emanuele Faranda
 */

package com.antest1.kcanotify.remote_capture;

import android.content.Context;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.widget.Toast;

import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;

import com.antest1.kcanotify.KcaVpnService;
import com.antest1.kcanotify.LocaleUtils;
import com.antest1.kcanotify.MainActivity;
import com.antest1.kcanotify.R;
import com.antest1.kcanotify.remote_capture.interfaces.MitmListener;
import com.antest1.kcanotify.mitm.MitmAPI;

import com.antest1.kcanotify.KcaVpnData;
import com.antest1.kcanotify.sniffer.KcaSnifferLog;
import com.antest1.kcanotify.sniffer.MitmHosts;

import static com.antest1.kcanotify.KcaConstants.VPN_STOP_REASON;
import static com.antest1.kcanotify.KcaVpnData.getDataFromNative;

import org.jetbrains.annotations.Nullable;

import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/* A receiver for the mitm addon messages.
 *
 * The mitm addon sends TCP messages via a socket, containing an header and the plaintext.
 *
 * The header is an ASCII string in one of the following formats (see MitmHeader):
 *   "timestamp:port:msg_type:msg_length\n" (addon 1.1 and older)
 *   "timestamp:ipver:ipproto:port:msg_type:msg_length\n" (addon 1.2)
 * - timestamp: milliseconds timestamp for the message
 * - port: the TCP local port used by the SOCKS5 client
 * - msg_type: type of message, see parseMsgType for possible values
 * - msg_length: the message length in bytes
 *
 * The raw message data follows the header.
 */
public class MitmReceiver implements Runnable, MitmListener {
    private static final String TAG = "MitmReceiver";
    public static final int TLS_DECRYPTION_PROXY_PORT = 7780;
    private Thread mThread;
    private final Context mContext;
    private final MitmAddon mAddon;
    private final MitmAPI.MitmConfig mConfig;
    private static final MutableLiveData<Status> proxyStatus = new MutableLiveData<>(Status.NOT_STARTED);
    private ParcelFileDescriptor mSocketFd;
    private volatile boolean mStopped = false;
    private BufferedOutputStream mKeylog;
    private final KcaSnifferLog mSnifferLog = KcaSnifferLog.get();

    private enum MsgType {
        UNKNOWN,
        RUNNING,
        TLS_ERROR,
        HTTP_ERROR,
        HTTP_REQUEST,
        HTTP_REPLY,
        TCP_CLIENT_MSG,
        TCP_SERVER_MSG,
        TCP_ERROR,
        WEBSOCKET_CLIENT_MSG,
        WEBSOCKET_SERVER_MSG,
        DATA_TRUNCATED,
        MASTER_SECRET,
        LOG,
        JS_INJECTED
    }

    public enum Status {
        NOT_STARTED,
        STARTING,
        START_ERROR,
        RUNNING
    }

    public MitmReceiver(Context ctx, String proxyAuth) {
        mContext = ctx;
        // mReg = CaptureService.requireConnsRegister();
        mAddon = new MitmAddon(mContext, this);

        mConfig = new MitmAPI.MitmConfig();
        mConfig.proxyPort = TLS_DECRYPTION_PROXY_PORT;
        mConfig.proxyAuth = proxyAuth;
        // only the game servers are decrypted, and the hosts of the extended IP filter when it is
        // on: another host that gets here (e.g. one sharing an address prefix with a game server)
        // passes through untouched, without a TLS error.
        mConfig.additionalOptions = MitmHosts.allowHostsOption(KcaVpnData.externalHosts());
        mConfig.dumpMasterSecrets = false;
        mConfig.shortPayload = false;

        /* upstream certificate verification is disabled because the app does not provide a way to let the user
           accept a given cert. Moreover, it provides a workaround for a bug with HTTPS proxies described in
           https://github.com/mitmproxy/mitmproxy/issues/5109 */
        mConfig.sslInsecure = true;

        // root capture uses transparent mode (redirection via iptables)
        mConfig.transparentMode = false;

        //noinspection ResultOfMethodCallIgnored
        getKeylogFilePath(mContext).delete();
    }

    public static File getKeylogFilePath(Context ctx) {
        return new File(ctx.getCacheDir(), "SSLKEYLOG.txt");
    }

    public boolean start() throws IOException {
        Log.d(TAG, "starting");
        proxyStatus.postValue(Status.STARTING);
        String installed = MitmAddon.getInstalledVersionName(mContext);
        mSnifferLog.mitmStarting(installed);

        if(!mAddon.connect(Context.BIND_IMPORTANT)) {
            mSnifferLog.event(KcaSnifferLog.Level.ERROR, "mitm_bind_failed",
                    "installed=" + (installed.isEmpty() ? "none" : installed));
            // the VPN service is not a BaseService: take the app language from here
            Toast.makeText(mContext, LocaleUtils.getLocalizedContext(mContext)
                    .getString(R.string.sniffer_ev_mitm_bind_failed), Toast.LENGTH_LONG).show();
            return false;
        }
        mSnifferLog.setMitmStage(KcaSnifferLog.MitmStage.BIND);

        // mReg.addListener(this);
        return true;
    }

    public void stop() throws IOException {
        Log.d(TAG, "stopping");
        mStopped = true;

        // mReg.removeListener(this);

        ParcelFileDescriptor fd = mSocketFd;
        mSocketFd = null;
        MitmUtils.safeClose(fd); // possibly wake mThread

        // send explicit stop message, as the addon may not be waked when the fd is closed
        mAddon.stopProxy();

        // on some devices, calling close on the socket is not enough to stop the thread,
        // the service must be unbound
        mAddon.disconnect();

        while((mThread != null) && (mThread.isAlive())) {
            try {
                Log.d(TAG, "Joining receiver thread...");
                mThread.join();
            } catch (InterruptedException ignored) {}
        }
        mThread = null;

        Log.d(TAG, "stop done");
    }

    @Override
    public void run() {
        if(mSocketFd == null) {
            Log.e(TAG, "Null socket, abort");
            proxyStatus.postValue(Status.NOT_STARTED);
            return;
        }

        Log.i(TAG, "Receiving data...");
        try(DataInputStream istream = new DataInputStream(new ParcelFileDescriptor.AutoCloseInputStream(mSocketFd))) {
            while(mAddon.isConnected()) {
                String msg_type;
                int port;
                int msg_len;
                long tstamp;

                // Read the header
                @SuppressWarnings("deprecation")
                String header = istream.readLine();

                if(header == null) {
                    // received when the addon is stopped; stop() clears the socket first
                    boolean stoppedHere = mSocketFd == null;
                    if (!stoppedHere) mSnifferLog.event(KcaSnifferLog.Level.WARN, "mitm_eof", "");
                    KcaVpnService.stop(VPN_STOP_REASON, stoppedHere ? null : KcaVpnService.CAUSE_MITM_EOF, mContext);
                    break;
                }

                //Log.d(TAG, "[HEADER] " + header);

                try {
                    MitmHeader h = MitmHeader.parse(header);
                    tstamp = h.tstamp;
                    port = h.port;
                    msg_type = h.msgType;
                    msg_len = h.length;
                } catch (IllegalArgumentException e) {
                    // CaptureService.requireInstance().reportError("[BUG] Invalid header received from the mitm plugin");
                    mSnifferLog.event(KcaSnifferLog.Level.ERROR, "mitm_bad_header",
                            "fields=" + header.split(":", -1).length);
                    KcaVpnService.stop(VPN_STOP_REASON, KcaVpnService.CAUSE_MITM_BAD_HEADER, mContext);
                    break;
                }

                if((msg_len < 0) || (msg_len > 67108864)) { /* max 64 MB */
                    Log.w(TAG, "Ignoring bad message length: " + msg_len);
                    istream.skipBytes(msg_len);
                    continue;
                }

                MsgType type = parseMsgType(msg_type);
                //Log.d(TAG, "MSG." + type.name() + "[" + msg_len + " B]: port=" + port);

                byte[] msg;
                try {
                    msg = new byte[msg_len];
                } catch (OutOfMemoryError ignored) {
                    Log.w(TAG, "Ignoring message causing OOM (length: " + msg_len + ")");
                    istream.skipBytes(msg_len);
                    continue;
                }
                istream.readFully(msg);

                if(type == MsgType.MASTER_SECRET) {
                    // do nothing: originally logMasterSecret(msg);
                } else if(type == MsgType.LOG) {
                    handleLog(msg);
                } else if(type == MsgType.RUNNING) {
                    Log.i(TAG, "MITM proxy is running");
                    proxyStatus.postValue(Status.RUNNING);
                    mSnifferLog.mitmRunning();
                } else if(type == MsgType.TLS_ERROR) {
                    // e.g. the game app does not trust the certificate
                    mSnifferLog.count(KcaSnifferLog.Counter.MITM_TLS_ERRORS);
                    mSnifferLog.eventWithText(KcaSnifferLog.Level.WARN, "mitm_tls_error", "", asText(msg));
                } else if(type == MsgType.HTTP_ERROR) {
                    mSnifferLog.count(KcaSnifferLog.Counter.MITM_HTTP_ERRORS);
                    mSnifferLog.eventWithText(KcaSnifferLog.Level.WARN, "mitm_http_error", "", asText(msg));
                } else if(type == MsgType.TCP_ERROR) {
                    // e.g. the addon could not connect to the server
                    mSnifferLog.count(KcaSnifferLog.Counter.MITM_TCP_ERRORS);
                    mSnifferLog.eventWithText(KcaSnifferLog.Level.WARN, "mitm_tcp_error", "", asText(msg));
                } else if(type == MsgType.DATA_TRUNCATED) {
                    mSnifferLog.count(KcaSnifferLog.Counter.MITM_TRUNCATED);
                } else {
                    // assuming that only kc traffic is received (defined in `assets/kc_server_hosts.json`)
                    if (type == MsgType.HTTP_REQUEST || type == MsgType.HTTP_REPLY) {
                        int pkt_type = (type == MsgType.HTTP_REQUEST) ? KcaVpnData.REQUEST : KcaVpnData.RESPONSE;
                        int sport = (type == MsgType.HTTP_REQUEST) ? port : 443;
                        int dport = (type == MsgType.HTTP_REQUEST) ? 443 : port;
                        getDataFromNative(msg, msg.length, pkt_type, null, null, sport, dport, tstamp);
                    }
                }
            }
        } catch (IOException e) {
            if(mSocketFd != null) // ignore termination
                e.printStackTrace();
        } finally {
            MitmUtils.safeClose(mKeylog);
            mKeylog = null;
        }

        if(proxyStatus.getValue() == Status.STARTING)
            proxyStatus.postValue(Status.START_ERROR);
        else
            proxyStatus.postValue(Status.NOT_STARTED);

        Log.i(TAG, "End receiving data");
    }

    private static String asText(byte[] msg) {
        return new String(msg, 0, Math.min(msg.length, 1024), StandardCharsets.UTF_8);
    }

    private static MsgType parseMsgType(String str) {
        switch (str) {
            case "running":
                return MsgType.RUNNING;
            case "tls_err":
                return MsgType.TLS_ERROR;
            case "http_err":
                return MsgType.HTTP_ERROR;
            case "http_req":
                return MsgType.HTTP_REQUEST;
            case "http_res": // format 1
            case "http_rep": // format 2
                return MsgType.HTTP_REPLY;
            case "tcp_climsg":
                return MsgType.TCP_CLIENT_MSG;
            case "tcp_srvmsg":
                return MsgType.TCP_SERVER_MSG;
            case "tcp_err":
                return MsgType.TCP_ERROR;
            case "ws_climsg":
                return MsgType.WEBSOCKET_CLIENT_MSG;
            case "ws_srvmsg":
                return MsgType.WEBSOCKET_SERVER_MSG;
            case "trunc":
                return MsgType.DATA_TRUNCATED;
            case "secret":
                return MsgType.MASTER_SECRET;
            case "log":
                return MsgType.LOG;
            case "js_inject":
                return MsgType.JS_INJECTED;
            default:
                return MsgType.UNKNOWN;
        }
    }

    private void handleLog(byte[] message) {
        try {
            String msg = new String(message, StandardCharsets.US_ASCII);

            // format: 1:message
            if (msg.length() < 3) return;

            int lvl = Integer.parseInt(msg.substring(0, 1));
            switch (lvl) {
                case android.util.Log.INFO:
                    Log.i(TAG, msg.substring(2));
                    break;
                case android.util.Log.WARN:
                    Log.w(TAG, msg.substring(2));
                    mSnifferLog.eventWithText(KcaSnifferLog.Level.WARN, "mitm_addon_log", "level=W", msg.substring(2));
                    break;
                case android.util.Log.ERROR:
                    Log.e(TAG, msg.substring(2));
                    mSnifferLog.eventWithText(KcaSnifferLog.Level.WARN, "mitm_addon_log", "level=E", msg.substring(2));
                    break;
            }
        } catch (NumberFormatException ignored) {}
    }

    public Status getProxyStatus() {
        return proxyStatus.getValue();
    }

    public static void observeStatus(LifecycleOwner lifecycleOwner, Observer<Status> observer) {
        proxyStatus.observe(lifecycleOwner, observer);
    }

    @Override
    public void onMitmServiceConnect() {
        mSnifferLog.mitmConnected();
        // Ensure that no other instance is running
        mAddon.stopProxy();

        // when connected, verify that the certificate is installed before starting the proxy.
        // will continue on onMitmGetCaCertificateResult.
        if(!mAddon.requestCaCertificate()) {
            mSnifferLog.event(KcaSnifferLog.Level.ERROR, "mitm_ca_request_failed", "");
            mAddon.disconnect();
        }
    }

    @Override
    public void onMitmGetCaCertificateResult(@Nullable String ca_pem) {
        // a reply that comes after the stop: the addon is gone and nothing is to start
        if (mStopped) return;
        boolean skipped = MitmAddon.isCAInstallationSkipped(mContext);
        if(!skipped && !MitmUtils.isCAInstalled(ca_pem)) {
            // The certificate has been uninstalled from the system
            mSnifferLog.setCaState(KcaSnifferLog.CA_MISSING);
            mSnifferLog.event(KcaSnifferLog.Level.WARN, "mitm_ca_missing", "");
            MitmUtils.showToastLong(mContext, R.string.cert_reinstall_required);
            MitmAddon.setDecryptionSetupDone(mContext, false);
            KcaVpnService.stop(VPN_STOP_REASON, KcaVpnService.CAUSE_MITM_CA_MISSING, mContext);
            return;
        }

        // Certificate installation verified, start the proxy
        mSnifferLog.setCaState(skipped ? KcaSnifferLog.CA_SKIPPED : KcaSnifferLog.CA_INSTALLED);
        mSnifferLog.setMitmStage(KcaSnifferLog.MitmStage.CA_OK);
        mSocketFd = mAddon.startProxy(mConfig);
        if(mSocketFd == null) {
            mSnifferLog.event(KcaSnifferLog.Level.ERROR, "mitm_proxy_start_failed", "");
            mAddon.disconnect();
            return;
        }
        mSnifferLog.setMitmStage(KcaSnifferLog.MitmStage.PROXY_REQUESTED);

        if (MitmAddon.isDozeEnabled(mContext)) {
            MitmUtils.showToastLong(mContext, R.string.mitm_doze_notice);
            mAddon.disableDoze();
        }

        if(mThread != null)
            mThread.interrupt();

        mThread = new Thread(MitmReceiver.this);
        mThread.start();
    }

    @Override
    public void onMitmServiceDisconnect() {
        mSnifferLog.event(KcaSnifferLog.Level.WARN, "mitm_disconnected", "kind=" + mAddon.getDisconnectKind());
        // Stop the capture if running, CaptureService will call MitmReceiver::stop
        KcaVpnService.stop(VPN_STOP_REASON, KcaVpnService.CAUSE_MITM_DISCONNECTED, mContext);
    }
}
