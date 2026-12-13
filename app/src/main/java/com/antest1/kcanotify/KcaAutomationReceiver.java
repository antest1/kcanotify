package com.antest1.kcanotify;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.VpnService;
import androidx.preference.PreferenceManager;
import android.util.Log;

import com.antest1.kcanotify.sniffer.KcaSnifferLog;

import static com.antest1.kcanotify.KcaConstants.PREF_VPN_ENABLED;
import static com.antest1.kcanotify.KcaConstants.VPN_STOP_REASON;

public class KcaAutomationReceiver extends BroadcastReceiver {
    public static final String SNIFFER_ON_ACTION = "sniffer_on";
    public static final String SNIFFER_OFF_ACTION = "sniffer_off";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action != null) {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
            switch (action) {
                case SNIFFER_ON_ACTION:
                    try {
                        // the VPN does not start until the user allows it once from the app
                        if (VpnService.prepare(context) != null) {
                            Log.w("KCA", "sniffer_on: VPN permission is not granted");
                        }
                        prefs.edit().putBoolean(PREF_VPN_ENABLED, true).apply();
                        KcaVpnService.start("prepared", context);
                    } catch (Throwable ex) {
                        // prepare failed, or the service start was refused while the app is in background
                        Log.e("KCA", "sniffer_on: " + ex + "\n" + Log.getStackTraceString(ex));
                    }
                    break;

                case SNIFFER_OFF_ACTION:
                    prefs.edit().putBoolean(PREF_VPN_ENABLED, false).apply();
                    try {
                        KcaVpnService.stop(VPN_STOP_REASON, KcaSnifferLog.CAUSE_AUTOMATION, context);
                    } catch (Throwable ex) {
                        // the service start was refused while the app is in background
                        Log.e("KCA", "sniffer_off: " + ex + "\n" + Log.getStackTraceString(ex));
                    }
                    break;

                default:
                    break;
            }
        }
    }
}
