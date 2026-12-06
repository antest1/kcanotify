package com.antest1.kcanotify.sniffer;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.antest1.kcanotify.KcaConstants;
import com.antest1.kcanotify.KcaService;
import com.antest1.kcanotify.KcaUtils;
import com.antest1.kcanotify.KcaVpnData;

/** The app settings and states the verdict needs, besides the sniffer log. Cheap to read. */
public final class SnifferEnv {
    private SnifferEnv() {}

    public static SnifferVerdict.Env read(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        SnifferVerdict.Env env = new SnifferVerdict.Env();
        env.officialApp = KcaConstants.KC_PACKAGE_NAME.equals(
                KcaUtils.getStringPreferences(context, KcaConstants.PREF_KC_PACKAGE));
        // like MainViewModel.getSnifferMode: the official app always uses the sniffer
        Integer mode = null;
        try {
            String value = KcaUtils.getStringPreferences(context, KcaConstants.PREF_SNIFFER_MODE);
            if (value != null) mode = Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
        }
        env.passiveMode = !env.officialApp && mode != null && mode != KcaConstants.SNIFFER_ACTIVE;
        env.serviceOn = KcaService.getServiceStatus() && prefs.getBoolean(KcaConstants.PREF_SVC_ENABLED, false);
        env.httpsSetting = KcaUtils.getBooleanPreferences(context, KcaConstants.PREF_USE_TLS_DECRYPTION);
        env.knownServers = KcaVpnData.knownServerCount();
        return env;
    }
}
