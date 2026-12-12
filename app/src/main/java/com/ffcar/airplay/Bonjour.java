package com.ffcar.airplay;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.util.Log;

/** 用 NsdManager 广播 AirPlay 服务，iPhone 才能在"隔空播放/CarPlay"里看到这台车机。 */
public final class Bonjour {

    private static final String TAG = "FFCar/Bonjour";

    private NsdManager manager;
    private NsdManager.RegistrationListener listener;

    public void advertise(Context context, String name, String deviceId, int port) {
        stop();
        manager = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
        if (manager == null) {
            Log.w(TAG, "没有 NsdManager");
            return;
        }
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceName(name);
        info.setServiceType("_airplay._tcp.");
        info.setPort(port);
        put(info, "deviceid", deviceId);
        put(info, "features", "0x5A7FFFF7,0x1E");
        put(info, "model", "AppleTV3,2");
        put(info, "srcvers", "220.68");
        put(info, "vv", "2");
        put(info, "flags", "0x4");

        listener = new BonjourListener();
        manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener);
    }

    private static void put(NsdServiceInfo info, String key, String value) {
        if (Build.VERSION.SDK_INT >= 21) {
            info.setAttribute(key, value);
        }
    }

    public void stop() {
        if (manager != null && listener != null) {
            try {
                manager.unregisterService(listener);
            } catch (Exception ignored) {
            }
        }
        listener = null;
        manager = null;
    }
}
