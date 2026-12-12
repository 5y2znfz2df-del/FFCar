package com.ffcar;

import android.view.SurfaceHolder;

/** Surface 生命周期回调：把 Surface 交给会话。顶层类，理由同 UsbReceiver。 */
public class SurfaceCallback implements SurfaceHolder.Callback {

    private final MainActivity host;

    public SurfaceCallback(MainActivity host) {
        this.host = host;
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        host.surfaceReady = true;
        if (host.session != null) {
            host.session.attachSurface(holder.getSurface());
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (host.session != null && host.surfaceReady) {
            host.session.attachSurface(holder.getSurface());
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        host.surfaceReady = false;
        if (host.session != null) {
            host.session.detachSurface();
        }
    }
}
