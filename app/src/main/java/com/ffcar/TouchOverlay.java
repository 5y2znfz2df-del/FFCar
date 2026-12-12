package com.ffcar;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;

import com.ffcar.core.Proto;

/**
 * 覆盖在视频上的触摸层：把 Android 的 MotionEvent 换算成 0..1 的归一化坐标，
 * 再按棒子的 14/15/16 动作码上行。视频层本身已经被摆成正确的宽高比，
 * 所以这里直接除控件尺寸就够。
 */
public class TouchOverlay extends View {

    public interface Handler {
        void onTouch(int action, float nx, float ny);
    }

    private Handler handler;

    public TouchOverlay(Context context) {
        super(context);
        setFocusable(false);
    }

    public void setHandler(Handler h) {
        this.handler = h;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (handler == null || getWidth() == 0 || getHeight() == 0) {
            return true;
        }
        float nx = clamp(event.getX() / getWidth());
        float ny = clamp(event.getY() / getHeight());
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                handler.onTouch(Proto.TOUCH_DOWN, nx, ny);
                break;
            case MotionEvent.ACTION_MOVE:
                handler.onTouch(Proto.TOUCH_MOVE, nx, ny);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handler.onTouch(Proto.TOUCH_UP, nx, ny);
                break;
            default:
                break;
        }
        return true;
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
