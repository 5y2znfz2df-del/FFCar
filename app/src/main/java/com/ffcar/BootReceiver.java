package com.ffcar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 车机通电自启。 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            try {
                Intent i = new Intent(context, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(i);
            } catch (Exception ignored) {
                // Android 10+ 后台启动被拒时可以接受：插棒子会走 USB_DEVICE_ATTACHED
            }
        }
    }
}
