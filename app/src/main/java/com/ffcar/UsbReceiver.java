package com.ffcar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;

/**
 * USB 广播：插拔 / 授权。
 * 单独一个顶层类（不用内部类），因为 build-tools 34 的 d8 处理带 access$ 合成方法的
 * 内部类会崩。
 */
public class UsbReceiver extends BroadcastReceiver {

    private final MainActivity host;

    public UsbReceiver(MainActivity host) {
        this.host = host;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || host == null) {
            return;
        }
        String action = intent.getAction();
        if (MainActivity.ACTION_USB_PERMISSION.equals(action)) {
            UsbDevice dev = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
            if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && dev != null) {
                host.connect(dev);
            } else {
                host.log("USB 授权被拒绝");
                host.setState("需要 USB 权限才能读取画面");
            }
        } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)) {
            UsbDevice dev = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
            if (dev != null && host.isDongle(dev)) {
                host.log("检测到设备：" + dev.getDeviceName());
                host.tryConnect(dev);
            }
        } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) {
            host.log("棒子已拔出");
            host.teardown("USB 已拔出");
        }
    }
}
