package com.ffcar.airplay;

import android.net.nsd.NsdServiceInfo;
import android.net.nsd.NsdManager;
import android.util.Log;

/** 顶层类：android.net.nsd 的注册回调（内部类会踩 d8 的坑）。 */
public class BonjourListener implements NsdManager.RegistrationListener {

    private static final String TAG = "FFCar/Bonjour";

    @Override
    public void onServiceRegistered(NsdServiceInfo info) {
        Log.i(TAG, "已广播 " + info.getServiceName());
    }

    @Override
    public void onRegistrationFailed(NsdServiceInfo info, int errorCode) {
        Log.w(TAG, "广播失败 " + errorCode);
    }

    @Override
    public void onServiceUnregistered(NsdServiceInfo info) {
    }

    @Override
    public void onUnregistrationFailed(NsdServiceInfo info, int errorCode) {
    }
}
